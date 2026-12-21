# Review — post-publication docs alignment wave + README `## Features`

- step: post-publication docs alignment (docs/1.5.0 sweep) + README `## Features` section
- stage: docs (post-PUBLISHED initiative maintenance, branch `dev`)
- review round: 1
- date: 2026-12-13
- verdict: **APPROVED**

## Evidence inspected

Commands run by this reviewer (repository is read-only for review; no builds needed — docs-only wave):

- `git status` / `git diff` / `git diff --stat` on branch `dev`:
  11 modified files (`README.md`, `docs/1.5.0/README.md`,
  `docs/1.5.0/components/{CommandSetter,ConsoleController,ModuleManager,README,TerminalProgress}.md`,
  `docs/1.5.0/getting-started.md`, `docs/1.5.0/integration/README.md`,
  `docs/1.5.0/terminal/README.md`, `docs/1.5.0/usage/terminal.md`) + 1 new file
  (`docs/1.5.0/components/PerformanceMonitor.md`). Every changed file is a Markdown
  document; no source, test, or build file touched.
- Full diff read of `README.md` (+63 lines) and all `docs/` diffs (+38/-17).
- Source-of-truth spot checks against `core/src/main/java/io/github/dp3510/core/`:
  `setters/CommandSetter.java`, `main/ModuleManager.java`,
  `tools/performance/{PerformanceMetrics,PerformanceLineBuilder,PerformanceMonitor}.java`,
  `terminal/available_commands/status/{PerfStatsCommand,AllStatusCommand}.java`,
  `terminal/available_commands/main/HelpCommand.java`,
  `terminal/tools/{ConsoleController,TerminalInputStream,TerminalProgressCommandAdapter}.java`,
  `main/{CoreBootstrap,CoreStarter,CoreBootstrapProgressController}.java`,
  `tools/Environment.java`, `secrets/SecretManager.java`,
  `loaders/remote/secrets/NetworkSecretsLoader.java`,
  `builders/ModuleBuilderController.java`, `builders/clients/` (3 builders),
  `tools/other/HttpRequestSender.java`, `setters/SslSetter.java`,
  `tools/{Output,Environment}.java`, `tools/debugging/{ExceptionDiagnostics,LogOutput,FileLoggingController,FileLogSink,TerminalSessionCaptureController}.java`,
  `lifecycle/{CoreLifecycleStatus,CoreLifecycleState,ShutdownController,ShutdownHandler}.java`,
  `interfaces/LxAppStarterInt.java`, `tools/progress/` (13 classes incl.
  `TerminalProgressRunner`, `TerminalProgressLineBuilder`).
- `grep -rn "runtime-stats" docs/` — 12 hits audited one by one; every
  enumeration context now contains `$ perf-stats`, single-command contextual
  mentions correctly untouched.
- `grep -rln "progress row plus input" docs/` — one remaining hit
  (`TerminalProgress.md:107`), which is the already-updated sentence that names
  the optional metrics row.
- Relative-link resolution script over all 12 changed/new docs — zero broken
  links.
- `grep -rn "alias" docs/ README.md` — hidden aliases appear only as
  parenthetical "(hidden alias)" notes (`PerformanceMonitor.md`,
  `usage/terminal.md`); all command-list tables enumerate canonical names only.

## Findings

### Blocking

None.

### Verified acceptance checks

1. **Docs-only scope** — `git status` confirms the working tree contains only
   Markdown changes plus the new `PerformanceMonitor.md`; no `.java`, `pom.xml`,
   or resource files modified.

2. **README `## Features` section** — present exactly between the
   "Feature highlights of the current development line" bullet block and
   `## Requirements` (README.md:83-146). All 12 group bullets verified accurate
   (more than the required ~8 spot checks):
   - Bootstrap: `CoreBootstrap`/`CoreStarter` exist; `CoreBootstrapProgressController`
     uses `PROGRESS_NAME = "core-bootstrap"` and `TOTAL_STEPS = 13`;
     `processingWithResult()`/`build*WithResult()`/`load*WithResult()` return
     `ProcessingResult<Boolean>`.
   - Configuration: `*Configurations` + `builders/env/` +
     `ModuleBuilderController` confirmed; `Environment` is immutable
     (`Collections.unmodifiableMap`) with all six claimed parsers
     (`parseBoolean`, `parseInt`, `parsePort`, `parseLong`, `parseString`,
     `parseCharArray`).
   - Secrets: `SecretManager` stores `char[]`, `use`/`useAndClear` confirmed;
     `NetworkSecretsLoader` orders custom -> default -> trust-everyone client,
     the last gated by `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT` (explicit opt-in);
     `@Sensitive` exists.
   - Network/HTTP: three builders in `builders/clients/`; `HttpRequestSender`
     retry/timeout/stall-aware stream-body buffering confirmed;
     `SslSetter implements WebServerFactoryCustomizer<TomcatServletWebServerFactory>`.
   - Terminal: command lists match `CommandSetter.java` EXACTLY — main
     (`$ help`, `$ clear`, `$ start`, `$ stop`, `$ interrupt`, `$ terminate`),
     status (9 commands incl. `$ perf-stats`), management (6 commands);
     `$ interrupt` -> `terminal.interruptActiveCommand()`;
     `TerminalCommandController` spawns `terminal-command-*` daemon threads
     (async claim true); `TerminalInputStream` has cursor/history fields.
   - Progress: three renderers + `TerminalProgressRunner` +
     `TerminalProgressCommandAdapter` (in `terminal/tools/`) confirmed;
     `TerminalProgressLineBuilder` renders `[####....] NN.NN %` and colors
     INTERRUPTED/FAILED red; `finalizeProgress` exactly-once paths confirmed.
   - Live performance metrics: claims fully verified (see check 3).
   - Operational output: `Output.printSection`/`formatSection` route through
     synchronized `LogOutput` (`OUTPUT_LOCK`, volatile replaceable `SINK`);
     `ExceptionDiagnostics` root-cause walk confirmed.
   - Logging: `RUN_FOLDER_NAME = "<run>"`, `yyyy.MM.dd` + `-NN` archives,
     `!`-prefix for interrupted runs, `terminal-session.log` default,
     `FileLogSink.stripConsoleColors` — all confirmed.
   - Shared state: `addModule`/`getModule`/`requireModule`/
     `requireAdditionalModule`/`addAdditionalModules`/`getAdditionalModules`
     all exist on `ModuleManager`.
   - Lifecycle: `CoreLifecycleStatus` (state + message, `CoreLifecycleState`),
     `CoreRuntimeStatus.capture()`, `ShutdownController`/`ShutdownHandler` —
     all exist.
   - Ecosystem: `LxAppStarterInt` exists; no invented APIs found anywhere.

3. **PerformanceMonitor.md accuracy** — every identifier verified:
   all 20 snapshot field names match `PerformanceMetrics.java` exactly;
   `capture()`, `processing(metrics, terminalWidth)`,
   `LOAD_GREEN_LIMIT`/`LOAD_RED_LIMIT` (0.50/0.80), `REFRESH_INTERVAL_MS`
   (1000), thread name `perf-monitor-refresh`, `LxPerformanceMonitorInt`
   contract (`processing`/`stop`/`isActive`), `ModuleManager`
   `init/get/setPerformanceMonitor`, console metrics API
   (`renderMetricsLine`/`commitMetricsLine`/`releaseMetricsLease`,
   `metricsLineColoredText`/`metricsLineActive`), command messages
   ("Performance monitor was enabled./disabled."), `Output.printSection`
   `"Performance"` one-shot, `$ all-stats` inclusion
   (`AllStatusCommand.java:22`), `$ help` Status-group entry
   (`HelpCommand.java:35`), hidden `$ prf-stats` alias
   (`CommandSetter.java:66`). Line-format example matches the builder's
   segment order. GC/threads/runtime/system groupings all correct;
   `-1.0`/`n/a` semantics correct.

4. **Status-command lists + footer descriptions** — `CommandSetter.md`,
   `terminal/README.md` status table, `getting-started.md` §10, and
   `integration/README.md` all include `$ perf-stats`; every
   `runtime-stats` enumeration context audited. Footer-block descriptions in
   `usage/terminal.md`, `terminal/README.md`, `TerminalProgress.md`, and
   `ConsoleController.md` all describe the optional metrics row above the
   progress row — consistent with the real redraw order
   (metrics -> progress -> input).

5. **Links / aliases / typos** — zero broken relative links across all
   changed files; `$ prf-stats` handled consistently (canonical-only lists,
   alias noted inline); no misspelled command names found.

## Non-blocking observations

- `docs/1.5.0/getting-started.md:251` — `$ modules-stats` column is aligned
  with 3 spaces while the rest of the block uses a ~21-char column.
  Pre-existing misalignment (not introduced by this wave).
- `docs/1.5.0/integration/README.md:250` is 139 chars — slightly over the
  tree's ~120-char wrap convention; cosmetic only.
- `PerformanceMonitor.md:34` — the example line inside a fenced code block is
  134 chars; intentional (a full-width row illustration).

## Follow-up

No correction loop needed. The docs wave may proceed to the pipeline's
publication decision.
