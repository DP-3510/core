# ir-02a — docs actuality audit findings (arguments / components / conventions / usage / integration / top-level / root / expl)

Scope: `docs/2.0.0/{arguments,components,conventions,usage,integration}/**` plus top-level docs
(`getting-started.md`, `migration.md`, `platform-support.md`, `docs/2.0.0/README.md`) and root
docs (`README.md`, `RELEASING.md`, `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, `SECURITY.md`,
`STYLE_GUIDE.md`, `expl/**.md`). Audited against `dev` HEAD (384e1b9 — `interfaces` split into the
11 role subpackages `lifecycle, commands, terminal, progress, logging, execution, configuration,
performance, modules, environment, network`).

Out of scope (owned by ir-02b, untouched here): `docs/2.0.0/{execution,performance,terminal,
network,logging,architecture}/**`, `known-issues.md`, `CHANGELOG.md`.

Method: every in-scope markdown file read; factual claims (class/method names, env-var names,
defaults, types, required-when rules, counts, command names, links/anchors, version strings,
package names) verified against source under `core/src/main/java/io/github/dp3510/core/`.

## Per-file results

### arguments/ (~117 files)

- Canonical env-var table extracted from all 10 `builders/env/modules/*ModuleBuilder.java` and
  `builders/clients/*` parse calls; every documented name/default/type/required-when in
  `arguments/**` matched the builder (spot-checked `MainModuleBuilder`, `ClientsModuleBuilder`,
  `NetworkModuleBuilder`, `VaultModuleBuilder`, `DebuggingModuleBuilder`,
  `ExecutionModuleBuilder`, `FileLoggingModuleBuilder`, `PerformanceTuningModuleBuilder`,
  `VaultSecretsEnvLoaderModule` `NTW_VAULT_SECRET_*`, `NetworkSecretsEnvLoaderModule`
  `KEY_STORE_PWD`/`TRUST_STORE_PWD`). No discrepancies found.
- `arguments/README.md` — verified: index tables match builder defaults; "Since 1.5.0" runtime
  `LxEnvironmentInt` claim is consistent with the CHANGELOG `[1.5.0]` "Runtime environment storage
  in `ModuleManager`" entry (the `$ env*` commands themselves landed in 1.5.1 but the paragraph
  does not claim a version for them — acceptable, noted below).
- `arguments/execution/README.md` — "All 12 variables" count verified (8 ceilings + 4 toggles).
- `arguments/perf-module/README.md` — FIXED: claimed the `PERF_*` surface belongs to
  `io.github.dp3510.core.modules.perf`; `PerformanceTuningModule` is actually
  `io.github.dp3510.core.modules.PerformanceTuningModule` (the `.perf` subpackage holds engine
  internals). Now names both packages. "All 35 variables" count verified.
- `arguments/file-logging/FILE_LOGGING_{TERMINAL_CAPTURE,BASE_DIRECTORY,ENABLED,
  TERMINAL_SESSION_FILE_NAME}.md` — FIXED: referenced `FileLoggingControllerModule.startWithResult()`
  which does not exist; real methods are `start()`/`stop()`/`stopInternal()` — replaced.

### components/ (43 files)

All verified against source. Fixes applied:

- `CoreBootstrapModule.md` — FIXED: builder `environment(...)` parameter typed `Environment` →
  `LxEnvironmentInt` (real signature).
- `CoreStarterModule.md` — FIXED: bootstrap progress is a **14**-unit `STEPS` session
  (`CoreBootstrapProgressModule.TOTAL_STEPS = 14`); "six full-bootstrap units" → seven
  (`advanceSkippedSteps(7)` path).
- `CoreRuntimeStatus.md` — FIXED: runtime-tools field list was missing `MAIN_MODULE_AVAILABLE`,
  `CORE_LIFECYCLE_STATUS_AVAILABLE`, `SECRET_MANAGER_AVAILABLE`.
- `LogOutputModule.md` — FIXED: sink example used nonexistent `LogOutputModule.Sink` + static
  `setSink`; real contract is `LxLogSinkInt` (`interfaces.logging`) via
  `LogOutputModule.getInstance().setSink(...)` / `resetSink()`.
- `PerformanceMonitorModule.md` — FIXED: `PerformanceMetrics` field list missing
  `DIRECT_BUFFER_USED_BYTES` and `ALLOCATION_RATE_BYTES_PER_SEC`; `build(...)` returns
  `ProcessingResult<TerminalFooterLine>`, not a bare line.
- `ProcessingResult.md` — FIXED: `LogOutputModule.setSink/resetSink` →
  `getInstance().setSink/resetSink`.
- `TerminalProgress.md` — FIXED: same 13→14 unit / six→seven skipped-units corrections in the
  "Core bootstrap" section.

Verified with no changes (spot list): `ModuleManager.md` (all ~89 accessors incl. fixed-root
registry guards, `storeFixedRootModule`, `init*/get*/set*` pairs), `Modules.md` (9 config POJOs,
field names incl. `HTTP_RESPONSE_MAX_BODY_BYTES`, `PERF_STATS_LOG_*`, volatile
`CORE_AUTO_START`/`IS_APP_ACTIVE`, no `APP_VERSION` field), `ExecutionModule.md` (12
`EXECUTION_MODULE_*` fields, `LxConfigurableInt`), `EnvironmentModule.md` (full source/parse API
incl. `isOverridden`/`fetchOverriddenKeys`/`withAll`), `Parse.md` (`toSha256` overloads, port range
1–65535), `Output.md` (all `format/formatSection/formatTable/print*` signatures, limits 6/100/500,
`OutputStatus` colors, `printCommandOutput`, `successWithDataOutput`), `HttpClients.md`
(TLS requirement matrix vs `CustomHttpClientBuilder`), `FileLogging.md` (361 lines — two-level tree,
`current-run[-N]`/`yyyy.MM.dd-NN`/`!`-archive naming, recovery rules, `FLUSH_EVERY_LINES = 10`,
immediate-flush statuses, `BuildModulesCommand.restartFileLoggingIfNeeded`, audit commands,
`TaskLogSessionControllerModule`, `LogAuditTargetResolverModule.listAuditableSessions`/
`selectLogFiles`), `TerminalProgress.md` (row grammar, `MAX_VISIBLE_PROGRESS_ROWS = 8`,
`PROGRESS_DESCRIPTION_MAX_LENGTH = 48`, `MIN_BAR_WIDTH = 10`, runner/adapter signatures,
`LxProgressTaskInt.processing`), `LifecycleControllerModule.md` (state machine table matches
`ALLOWED_TRANSITIONS`; `TaskLogFinishStatus` has COMPLETED/FAILED/CANCELLED/INTERRUPTED),
`ExecutionSchedulerModule.md` (SEQUENTIAL/PARALLEL/MIXED), `AppActivityControllerModule.md`
(50 ms watch floor), `CommandSetterModule.md`, `ConsoleControllerModule.md`,
`CoreLifecycleStatus.md`, `ExceptionDiagnostics.md`, `ExecutionStrategies.md`,
`NetworkRequestSenderModule.md`/`NetworkRequestStage.md`, `SecretManagerModule.md`,
`ShutdownControllerModule.md`, `SslSetterModule.md`, `TaskLogging.md`,
`TerminalInputStreamModule.md`, `CallerUtil.md`, `Sensitive.md`, `DataLoadControllerModule.md`,
`ModuleBuilderControllerModule.md`, `VaultServerAdapterModule.md`, `Execution*Module.md` family,
`README.md` (index — all 43 rows' packages verified against real package declarations).

### conventions/ (3 files)

- `command-naming.md` — verified: `setMainCommands`/`setStatusCommands`/
  `setModulesAndSecretsManagementCommands` exist; `TerminalModule.normalizeCommandName` exists;
  exactly 29 `placeCommand` registrations match the registry table; interactive flags verified
  per command class (`EnvVarInspectCommand`, `EditEnvironmentVariableCommand`,
  `LoadNetworkSecretsCommand`, `LogsAuditCommand` implement `LxCommandInt`; `EnvListCommand`,
  `LogSessionsCommand`, `RemoveSecretsCommand`, `ExecutionStatsCommand`,
  `ExecutionStatusCommand` implement `LxNonInteractiveCommandInt`).
- `README.md`, `coding-style-pointer.md` — index/pointer only; links resolve.

### usage/ (8 files)

- `configuration.md` — verified: nine config objects, `EnvironmentModule.system()/of()/with()`,
  TLS/mTLS requirement tables consistent with `CustomHttpClientBuilder`, `$ env-edit`/`$ rb-modules`
  flow.
- `terminal.md` — verified: `invokeCommand`/`interruptActiveCommand` signatures, exact strings
  `"Input is empty."`, `"Input must start with [$] to invoke a terminal command."`,
  `"The terminal command [<name>] does not exist."`.
- `execution-quickstart.md` — verified: `LxWorkloadInt`/`LxTaskInt`/`LxTaskProcessorInt`/
  `LxCycleProcessorInt`/`LxExecutionListenerInt`/`LxExecutionContextInt` signatures all match
  `interfaces/execution/`.
- `logging-and-diagnostics.md` — verified: two-level tree, `log-sessions-scan`/`log-audit`
  progress sessions, prompt strings, audit file-set rules, output-toggle names.
- `output-and-modules.md` — verified: `Output.OutputStatus` values (doc lists 7 of 9; `SKIPPED`/
  `UNKNOWN` exist but the doc does not claim exhaustiveness — acceptable), `addModule`/`getModule`/
  `requireModule`.
- `progress-and-messages.md` — verified: runner/adapter contracts, nested-session semantics.
- `performance-tuning.md` — verified: `io.github.dp3510.core.modules.perf` engine package exists;
  `PERF_*` surface; `WorkloadPerformanceProfile` is programmatic (no env vars).
- `README.md` — index; all links resolve.

### integration/ (5 files)

- `README.md` — verified: groupId `io.github.dp-3510` matches `core/pom.xml`; builder chain
  `CoreBootstrapModule.builder().appVersion().environment().startTerminal().build().start()`;
  `new CoreStarterModule("1.0.0", env).processingWithResult()`; `ModuleManager.initTerminal()`/
  `getTerminal()`/`getScanner()`/`getEnvironment()`/`getCoreLifecycleStatus()`/
  `addAdditionalModule`/`requireAdditionalModule`/`addModule`/`requireModule` all exist;
  `ShutdownControllerModule.setShutdownHandler(ShutdownHandler)`/`resetToDefault()`;
  `CoreRuntimeStatus.capture()`; legacy-names-removed claim consistent with migration.md.
- `interfaces.md` — verified: `LxAppStarterInt`/`LxExecutableInt`/`LxProcessingInt`/`Processing`
  in `interfaces.lifecycle`; `LxCommandInt extends LxExecutableInt` with default `execute()`;
  `LxDataLoadControllerInt` 4 methods; `LxModuleBuilderControllerInt` `buildLxModules`/`buildLxTools`.
- `lx-layers.md`, `modules.md` — verified: all `ModuleManager` string-keyed and type-keyed API
  names (`addAdditionalModule`, `replaceAdditionalModule`, `getAdditionalModules`,
  `existAdditionalModules`, `removeAdditionalModule`, `getAdditionalModulesKeySet`,
  `requireAdditionalModule`, `addModule`, `replaceModule`, `getModule`, `existModule`,
  `removeModule`, `getTypedModuleTypes`, `requireModule`); `TerminalModule.start()`;
  removed-plural-methods note consistent with migration.md.
- `docker-java-21.md` — verified: template tree matches `docker/java-21/`; compose/env claims
  consistent with `expl/docker/java-21-template-expectations.md`.

### Top-level docs/2.0.0

- `getting-started.md` — verified: `EnvironmentModule` is `io.github.dp3510.core.tools`
  (import correct); `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` default `core.log`; `LxNonInteractiveCommandInt`
  example; `ModuleManager.initTerminal()/getTerminal().start()`; command list matches registry.
- `migration.md` — FIXED (3 edits): rename-table and §8 removed-API rows still used flat
  `interfaces.LxX` shorthand for the progress contracts and `interfaces.LxLogAuditVisitorInt`;
  updated to the role subpackages (`interfaces.progress.LxProgressSessionInt` etc.,
  `interfaces.logging.LxLogAuditVisitorInt`). Historical `interfaces.LxX` left-column style kept.
- `platform-support.md` — verified: `ConsoleControllerModule`/`sh -c "stty ... < /dev/tty"` claims
  consistent with source; file-logging naming semantics match `FileLogging.md`.
- `docs/2.0.0/README.md` — verified: `CoreBootstrapModule`/`ModuleManager.initTerminal()`/
  `CoreRuntimeStatus.capture()`/`ModuleManager.setAppVersion`/`SslSetterModule` imports; doc map.

### Root docs

- `README.md` — FIXED (2 edits): `TerminalSessionCaptureController` →
  `TerminalSessionCaptureControllerModule` (real class in `tools.debugging`); `Terminal.placeCommand`
  → `TerminalModule.placeCommand` (no `Terminal` class exists). Rest of the file already uses the
  post-rename API (`CoreBootstrapModule`, `CoreStarterModule`, `ModuleManager`,
  `*Module` names); the "legacy names removed in 2.0.0" claim is consistent with migration.md §8 —
  the earlier suspected stale-API problem was already resolved before this audit pass.
- `RELEASING.md` — verified: `publishingServerId=central` matches `core/pom.xml`; artifact names
  `core-2.0.0-beta-01-SNAPSHOT{,-sources,-javadoc}.jar`; `Automatic-Module-Name:
  io.github.dp3510.core` matches pom manifest entry.
- `CONTRIBUTING.md` — verified: build commands, style-guide pointers, `-Xlint:all -Werror`,
  JaCoCo path.
- `CODE_OF_CONDUCT.md`, `SECURITY.md`, `STYLE_GUIDE.md` — process/style docs; no API references to
  go stale. Link targets (`SECURITY.md` GitHub advisories URL, `STYLE_GUIDE.md`) resolve.

### expl/ (4 markdown files + consumer-maven)

- `expl/README.md` — verified: canonical layout matches the real tree; JUnit `6.1.3`/Surefire
  `3.6.1` match `expl/consumer-maven/pom.xml`; consumer sources use post-rename imports
  (`CoreBootstrapModule`, `interfaces.progress.LxProgressSessionInt`/`LxProgressTaskInt`,
  `tools.EnvironmentModule`).
- `expl/docker/java-21-template-expectations.md` — verified against `docker/java-21/` tree and
  `integration/docker-java-21.md`.
- `expl/vault/vault-expectations.md` — FIXED (2 edits): `VaultServerAdapter` →
  `VaultServerAdapterModule`, `NetworkSecretsLoader` → `NetworkSecretsLoaderModule` (prose class
  names). URL shape `<protocol>://<host>:<port>/v1/<path>` verified against
  `VaultServerAdapterModule` (`VAULT_ADDR + "/v1/" + path`, `X-Vault-Token` header,
  `/data/data` JSON pointer); earlier link fix `VaultServerAdapter.md` →
  `VaultServerAdapterModule.md` retained.
- `expl/downstream/integration-expectations.md` — FIXED (3 edits): `../docs/...` →
  `../../docs/...` link (line ~114); `ShutdownController.shutdown` →
  `ShutdownControllerModule.shutdown`; replaced the stale "only one live progress session may be
  active per controller" claim with the current nested-session semantics (a second start nests
  under the innermost live session; `core-bootstrap` still completes before terminal startup).
  Verified: Maven coordinate, imports, `@Import(SslSetterModule.class)`, scan string, Jackson 3
  (`tools.jackson`) alignment note, lifecycle-state names (`BASIC_STARTED`/`STARTED`/`FAILED`).

## Issues found and fixed (this audit)

| # | File | Issue | Fix |
|---|------|-------|-----|
| 1 | `arguments/file-logging/FILE_LOGGING_{TERMINAL_CAPTURE,BASE_DIRECTORY,ENABLED,TERMINAL_SESSION_FILE_NAME}.md` | nonexistent `FileLoggingControllerModule.startWithResult()` | `start()` (real method) |
| 2 | `arguments/perf-module/README.md` | wrong package for `PERF_*` surface (`modules.perf` vs `modules`) | name `PerformanceTuningModule` in `modules`, engine in `modules.perf` |
| 3 | `components/CoreBootstrapModule.md` | `environment(Environment)` param type | `LxEnvironmentInt` |
| 4 | `components/CoreStarterModule.md`, `components/TerminalProgress.md` | stale 13-unit bootstrap session / 6 skipped units | 14 units / 7 skipped (matches `TOTAL_STEPS`) |
| 5 | `components/CoreRuntimeStatus.md` | missing 3 runtime-tool status fields | added |
| 6 | `components/LogOutputModule.md`, `components/ProcessingResult.md` | nonexistent `LogOutputModule.Sink`/static `setSink` | `LxLogSinkInt` via `getInstance().setSink/resetSink` |
| 7 | `components/PerformanceMonitorModule.md` | missing 2 `PerformanceMetrics` fields; wrong `build` return type | added fields; `ProcessingResult<TerminalFooterLine>` |
| 8 | `docs/2.0.0/migration.md` | flat `interfaces.LxX` targets for moved contracts | role-subpackage FQNs (`interfaces.progress.*`, `interfaces.logging.*`) |
| 9 | `README.md` (root) | `TerminalSessionCaptureController`, `Terminal.placeCommand` | `TerminalSessionCaptureControllerModule`, `TerminalModule.placeCommand` |
| 10 | `expl/vault/vault-expectations.md` | `VaultServerAdapter`, `NetworkSecretsLoader` | `*Module` names |
| 11 | `expl/downstream/integration-expectations.md` | broken `../docs` link; `ShutdownController`; single-session progress claim | fixed link; `ShutdownControllerModule`; nested-session text |
| 12 | `expl/{downstream,integration-expectations,vault/vault-expectations}.md` (earlier pass) | 2 broken relative links | corrected depths/names |

## OPEN QUESTIONS / notes for reviewers

1. **`arguments/README.md` "Since 1.5.0" for runtime `LxEnvironmentInt`** — consistent with the
   CHANGELOG `[1.5.0]` entry for runtime environment storage; the `$ env*` inspection/edit
   commands themselves are a 1.5.1 feature but the paragraph does not date them. Left as-is;
   flag only if the intent was to date the whole paragraph to 1.5.1.
2. **`usage/performance-tuning.md` line 3** says "Core's perf-module
   (`io.github.dp3510.core.modules.perf`)" — accurate for the engine package; the `PERF_*` env
   surface technically configures `modules.PerformanceTuningModule`. Same nuance as fix #2 but
   phrased acceptably ("perf-module … tunes runtime performance"); left unchanged.
3. **CHANGELOG.md (ir-02b scope, NOT edited)** — contains stale names observed while cross-checking:
   "`CoreBootstrapProgressController`" and "13-unit `core-bootstrap`" (actual:
   `CoreBootstrapProgressModule`, 14 units), and "$ env and $ log-audit implement
   `LxNonInteractiveCommandInt`" (actual: `LogsAuditCommand implements LxCommandInt` — interactive,
   consistent with `conventions/command-naming.md`). Hand off to the ir-02b auditor.
4. **`components/README.md` index** lists 43 rows; all package claims verified. `Output.md`
   documents 7 of 9 `OutputStatus` values without claiming exhaustiveness — acceptable.
5. `git diff --check` clean. No commits made. Out-of-scope modified files in the worktree
   (`architecture/`, `execution/`, `network/`, `performance/`, `known-issues.md`) belong to the
   concurrent ir-02b audit and were not touched.
