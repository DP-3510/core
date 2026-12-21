# LOG-04 review — TaskLogSessionControllerModule per-task writers

- Step: LOG-04 (implementation)
- Stage: implementation
- Review round: 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `plan/execution-management/sections/11-task-logging.md` read in full (§3 design, §3.1 files/markers, §3.2 API, §3.3 sink decision, §4 lifecycle, LOG-04 block, OQ-11.3).
- `STATUS.md` LOG-04 row + implementer notes (line ~350); deviation log scanned — no LOG-04 deviations filed; judgment calls (LogStatus enum param per OQ-11.3 lean, quiet accepted writes, cap 256) are documented there.
- `git status` / `git log`: HEAD `295d4cd`, **no commits**; LOG-04 files are untracked/modified inside the larger uncommitted initiative wave (sibling AUD-01 also in flight — expected turbulence).
- Files read in full:
  - `core/src/main/java/io/github/dp3510/core/tools/debugging/TaskLogSessionControllerModule.java` (840 lines)
  - `core/src/main/java/io/github/dp3510/core/tools/debugging/TaskLogTaskContext.java`
  - `core/src/main/java/io/github/dp3510/core/tools/debugging/TaskLogFinishStatus.java`
  - `core/src/main/java/io/github/dp3510/core/tools/debugging/LogSessionDirectoryNaming.java` (`sanitizeSlug` extension)
  - `core/src/test/java/io/github/dp3510/core/tools/debugging/TaskLogSessionControllerModuleTest.java` (9 tests)
- Discipline/reference reads: `FileLogSinkModule.java` (full), `LogOutputModule.java` (`printStreamFailure` reporter, FILE_SINK slot), `ProcessingResult.java` (`logBuilder`, `successWithoutOutput` suppression at lines 84-85), `FileLoggingControllerModule.java` (wiring surface), `LogLineParserModule.java` HEADER_PATTERN, `LxStoppableInt`/`LxStartableInt`.
- Repo-wide grep: `TaskLogSessionController` referenced ONLY inside `FileLoggingControllerModule` (field/ctor/getter/updateModule) — no ModuleManager accessor, no engine callers (LOG-06 scope), no `setFileSink`/`LogOutput` registration anywhere.
- Reviewer-produced verification: `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 920, Failures: 0, Errors: 0, Skipped: 0** (~36s). Matches the implementer's claim exactly; no flake this run.

## Acceptance criteria check

1. **Separate channel, FILE_SINK untouched — PASS.** `TaskLogSessionControllerModule` does not implement `LxLogSinkInt`, is never registered with `LogOutputModule.setFileSink`, and writes only via its explicit API. `LogOutputModule`'s `FILE_SINK` slot (line 30) and sink dispatch are unchanged; global `ProcessingResult` lines cannot leak into task files (task files receive only explicit `recordTask*`/marker writes).
2. **T-0002: zero `ProcessingResult` under `TASK_LOG_LOCK` — PASS.** Audited every `synchronized (TASK_LOG_LOCK)` block (start/stop/taskStarted/recordTaskLog×2/recordTaskPerformance×2/taskFinished/taskClosed): inside-lock code performs only I/O, map mutation, `buildLogLine` (pure string work + `FileLogSinkModule.ANSI_COLOR_PATTERN`), and `reportFailure` (field set only). All `ProcessingResult.*` constructions sit after lock release; `emitDeferredFailure()` re-acquires the lock briefly to drain `deferredFailureException`, releases it, THEN calls `LogOutputModule.getInstance().printStreamFailure` — which is queue-based on a dedicated daemon reporter thread (LogOutputModule lines 88-140), non-blocking even if the caller holds `OUTPUT_LOCK`. `fetchToggleTimeHours()` (ModuleManager access) is fetched BEFORE the lock in every public method. The re-entrant-sink test (test 9) exercises exactly this ABBA scenario.
3. **Writer discipline vs FileLogSink — PASS with one nit.** Mirrored faithfully: ANSI strip via shared `FileLogSinkModule.ANSI_COLOR_PATTERN` applied to the whole built line (same as `stripConsoleColors` on full output); `CREATE`+`APPEND` UTF-8 `Files.newBufferedWriter` (same as `fetchWriter`); `FLUSH_EVERY_LINES=10` shared counter → `flushAllWritersLocked`; immediate flush on ERROR/EXCEPTION/SECURITY (`requiresImmediateFlush` identical switch); per-file try/catch isolation (`fetchWriterLocked`/`appendTaskRecordLocked`/`flushWriterLocked`/`closeWriterLocked` each catch → `reportFailure`); deferred failure reporting with `failureWasReported` one-shot guard, identical to FileLogSinkModule lines 219-248.
4. **Lifecycle — PASS.** `taskStarted` lazily creates the slug's `TaskLogWriters` entry and the `.log` `BufferedWriter` on first write; `.perf.log` only on first perf record (verified by test 1 asserting `beta.perf.log` absent). `taskFinished` writes the finish marker, flushes both writers of the slug, keeps writers open. `taskClosed` writes an `abandoned status=UNFINISHED` marker for an open run, closes both writers, removes the registry entry, keeps the per-slug `seq` counter (runs map survives). `stop()` marks ALL open runs abandoned/UNFINISHED then closes everything and clears state; post-stop calls return `success(false)` no-ops. Gating: `isWritableLocked` = `active && tasksDirectory != null && module != null && FILE_LOGGING_ENABLED && FILE_LOGGING_TASK_LOGS_ENABLED` — `start()` additionally short-circuits disabled config before `createDirectories` (test 7 proves no dir is created). `MAX_OPEN_TASK_WRITERS=256` cap returns null → caller gets `success(false)` "writer limit reached"; excess tasks degrade to shared session files per critic N3.
5. **Marker grammar + audit-compatible header — PASS.** Markers `[task-run <taskId> #<seq> started|finished|abandoned <ISO-8601> status=<STATUS>]` written as the message part of a standard header line `[yyyy-MM-dd] [HH:mm:ss.SSS]\t[LEVEL-padded]\t<msg>` — byte-identical format to `ProcessingResult.logBuilder` (verified against `ProcessingResult.java:232-238` + `getColoredPrefix`), `TOGGLE_TIME_HOURS` applied. `LogLineParserModule.HEADER_PATTERN` (`^\[date\] \[time\]\t\[([A-Z]+)\]\s*\t(.*)`) parses the stripped line correctly — `[INFO]     ` padding is consumed by `\s*`. `#seq` is controller-owned per slug and survives `taskClosed`. Raw `taskId` preserved in markers even when the slug is sanitized (test 3).
6. **`sanitizeSlug` extension — PASS.** `LogSessionDirectoryNaming.sanitizeSlug(value, fallbackSlug)` holds the single slug-rules owner; `sanitizeAppSessionSlug` delegates with `"app"` — semantics identical to the LOG-01-approved implementation (ASCII-lowercase, `[a-z0-9._]` word chars, `-`/invalid collapse, edge trim, `not-set`/empty/all-invalid → fallback). Task path uses fallback `"task"` per §3.1 via `TASK_SLUG_FALLBACK`. No behavior change for app slugs.
7. **`FileLoggingControllerModule` wiring surface only — PASS.** Exactly four touch points: field (line 35), eager construction + `setModule` in ctor (46-47), `getTaskLogSessionController()` accessor (52), `setModule` propagation in `updateModule` (98-99). Repo-wide grep confirms zero `start`/`stop`/`stopInternal`/`closePartiallyStartedResources` references — lifecycle wiring correctly deferred to LOG-05.
8. **Tests — PASS.** 9 tests, all real: two-tasks→two-file-pairs + lazy perf file; same-slug `#seq` append; slug sanitize + raw taskId; ERROR immediate flush vs buffered threshold; `stop()` abandoned/UNFINISHED; `taskClosed` early close; disabled config → every call false + no dir; not-started inert; T-0002 re-entrant sink deadlock probe. Covers every LOG-04 acceptance bullet.
9. **Style — PASS.** Post-rename naming (`TaskLogSessionControllerModule`, `*Module` suffix consistent with wave), `ProcessingResult<T>` returns everywhere except the interface-fixed `stop()`, validators log-then-false, try/catch→`ProcessingResult.error(EXCEPTION,...)`, no exceptions thrown, no streams/lambdas/var/enhanced-for, `// java`/`// mvn`/`// own` import sections, UPPER_SNAKE lock/constants, `) {` param style, UPPER-CASE section comments. Minor: `TASK_LOG_LOCK` is an instance field named UPPER_SNAKE — consistent with `CAPTURE_LOCK` precedent in `TerminalSessionCaptureControllerModule`.
10. **Build — PASS (reviewer-reproduced).** `mvn -B -ntp -f core/pom.xml clean verify` → BUILD SUCCESS, 920/920 green.

## Findings

**Blocking:** none.

**Non-blocking observations:**

1. `flushTaskWritersLocked` (taskFinished/taskClosed path) resets the shared `unflushedWrites` counter after flushing only that slug's two writers; other slugs' buffered lines lose their counted progress toward the 10-line threshold. No data-loss risk (next threshold crossing or `stop()` flushes everything; `BufferedWriter.close()` flushes the tail), only delayed flushing. FileLogSinkModule's counter reset always accompanies a flush-ALL, so this is a small fidelity divergence — LOG-05/LOG-06 may wish to note it.
2. `active` and `tasksDirectory` are plain fields mutated under `TASK_LOG_LOCK` but read without it by `isActive()`/`getTasksDirectory()` — benign staleness for status accessors (same pattern family as FileLogSinkModule's `closed`).
3. `start()` activates the controller when `module == null` (the disabled-config early return requires non-null module); writes stay gated by `isWritableLocked`'s `module != null` check so behavior is still correct — just a slightly odd active-but-inert state. `FileLoggingControllerModule` always sets the module in its ctor, so unreachable in practice.
4. `taskFinished` without a prior `taskStarted` writes a `finished` marker with `#0`/context-seq and no open run — best-effort edge, acceptable per the never-throw contract.
5. No dedicated unit test for the `"task"` fallback slug itself (all-invalid taskId → `task.log`); the sanitize path is covered indirectly. Coverage nit only.
6. `TaskLogTaskContext.progress` is typed `LxProgressSessionInt` (post-rename progress type) vs §3.2's `LxTerminalProgressInt` — correct per the REN wave; stored opaquely, never touched by the controller. `workloadId`/`startedAtNanos` are carried but unused for markers — per OQ-11.2 deferred-to-engine contract.

## Another review pass required?

No. All acceptance criteria verified with reviewer-produced build evidence; findings are non-blocking polish items that can be folded into LOG-05/LOG-06 if desired.
