# AUDIT — core library optimization

- created: 2026-12-13
- scope: `core/src/main/java/io/github/dp3510/core` (~14.3k lines, 117 files), `1.5.1-beta-01-SNAPSHOT`
- method: 3 independent audit lenses — perf/allocation, correctness/concurrency, design/API

## Cross-cutting theme

The biggest structural finding is not any single hot loop — it is that the
recent features (perf monitor, metrics row, file stats, GC command) were
built on top of the codebase's existing seams, and those seams have known
costs: `OUTPUT_LOCK` serializes console+file I/O, `ProcessingResult`
allocation happens on every `ModuleManager` getter call, and the footer
repaint does ~5 flushed writes per log line. Optimizing those primitives
improves every feature at once.

## HIGH

| # | Finding | Where | Effort |
|---|---------|-------|--------|
| H1 | `Terminal.stop()` cannot unblock the `INPUT_STREAM.read()` loop; `stopAndWait` always times out; non-daemon `terminal-thread` keeps JVM alive without `System.exit` | `terminal/Terminal.java:189-242`, `tools/terminal/TerminalInputStream.java:204` | M |
| H2 | Footer/metrics lease wedges forever if a progress owner dies without `complete*()` — every subsequent render returns "owned by another progress session" for process lifetime | `tools/terminal/ConsoleController.java:23-28,299`; `tools/progress/TerminalProgressController.java:160-169` | M |
| H3 | Every log line = erase + write + full footer repaint of up to 5 flushed `writeRawString` calls; each fragment also allocates a `ProcessingResult` via `captureDirectWrite` even when capture is inactive | `tools/terminal/TerminalInputStream.java:559-596`, `tools/terminal/ConsoleController.java:286-307,624-632` | M |
| H4 | `FileLogSink` flushes per line under `OUTPUT_LOCK`; `stripConsoleColors` recompiles the ANSI regex per line | `tools/debugging/FileLogSink.java:86,155` | S |
| H5 | `ModuleManager` is a god-object: ~14 typed volatile modules + a `Class`-keyed registry + a string-keyed `ADDITIONAL_MODULES` — three overlapping mechanisms; every new config module costs ~15 lines of boilerplate | `main/ModuleManager.java` | M |
| H6 | `TerminalProgress.java` >840-line monolith duplicating bar building already in `TerminalProgressLineBuilder` | `tools/progress/TerminalProgress.java:836-839` | M |

## MEDIUM

| # | Finding | Where | Effort |
|---|---------|-------|--------|
| M1 | `PerformanceMonitor` never stopped on shutdown — daemon dies with JVM but metrics lease/row abandoned mid-shutdown | `lifecycle/ShutdownController.java:39-47` | S |
| M2 | `HttpRequestSender` NPEs before validation (`request.uri()` deref; `CLIENTS_CONFIGURATIONS` null when unbuilt) | `tools/other/HttpRequestSender.java:84,101` | S |
| M3 | Shutdown hook accumulated per `ConsoleController.processing()` — never removed; repeated terminal install/restore leaks hooks + object graphs | `tools/terminal/ConsoleController.java:146-153` | S |
| M4 | `TerminalSessionCaptureController` flushes writer per byte-chunk (`write(int)` path = flush per byte); `writerFailed` latches permanently on one transient error | `tools/debugging/TerminalSessionCaptureController.java:391-406,492` | M |
| M5 | `FileLogSink` MIXED-mode write aborts on first filename failure — other files lose the line | `tools/debugging/FileLogSink.java:79-91` | S |
| M6 | ANSI primitives duplicated verbatim: colors/`padRight`/`fetchVisibleLength` in both line builders; `repeatChars` in 4 places | `tools/performance/PerformanceLineBuilder.java:19-22,219-259`; `tools/progress/TerminalProgressLineBuilder.java:21-24,258-298` | S |
| M7 | Three near-identical HTTP-client build methods (~75 lines → ~25 with one parameterized path); per-config build blocks repeated 7× in ModuleBuilderController | `builders/ModuleBuilderController.java:42-237` | M |
| M8 | 9 of 10 status commands + all secrets-management commands + HTTP classes + ShutdownController untested — the operator-facing surface is untested | `core/src/test` vs `terminal/available_commands/*` | M |
| M9 | Builder entry points inconsistent across the 7 configurations builders (static `processing()` vs instance-only) — no shared contract | `builders/env/configurations/*` | S |

## LOW

- `BigDecimal` allocations per progress frame (3-5/update) — long math suffices for display. `tools/progress/TerminalProgress.java:823-826`, `TerminalProgressLineBuilder.java:196-255`.
- `ModuleManager` getters allocate a `ProcessingResult` per call (ZonedDateTime + config reads) — fires twice in `getAdditionalModules`. Pure getters should return plainly.
- `PerformanceMetrics.capture()` re-fetches immutable VM name/start time + copies GC bean list per tick.
- `PerfStatsCommand` overloads toggle (console installed) vs print (not) — surprising for a `-stats` command; consider split.
- `Terminal.java:223` unconditional `sleep(500)` on every terminal start.
- Env naming: `PERF_*`/`FILE_LOGGING_*` prefixed but debugging vars bare (`INFO_OUT_PUT`, `TOGGLE_TIME_HOURS`); `mTLS_ENABLED` mixes case. Back-compat aliases possible.
- 17 `@Deprecated(forRemoval=true)` shims remain in 1.5.x (`VaultServerAddapter`, `builBasicConfigModules`, etc.) — schedule removal for 1.6.
- `SttyCommandExecutor` process streams never closed; Scanner churn per interactive command; partial escape-seq consumption on slow input; empty `catch (Exception ignored)` in FileLoggingController; `Output.java:20` duplicated `// own` header comment.

## Recommended order of work

1. **H4 + footer batch (H3)** — cheapest wins touching every log line: cached `Pattern`, relaxed flush, one-StringBuilder repaint.
2. **M1 + M2** — small correctness fixes from this feature's own surface.
3. **H1** — real usability bug: `stop()`/`stopAndWait` lying about terminal shutdown.
4. **H2 + M3** — lease/hook lifecycle hardening.
5. **M6 + M7 + H5** — shared helpers + builder registry collapse, reduces per-feature boilerplate going forward.
6. **M8** — test the status-command surface.
