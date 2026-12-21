# PLAN — execution-management

- Slug: execution-management
- Created: 2026-12-15
- Last updated: 2026-12-15
- STATUS: IN_REVIEW

## 1. Goal

Deliver core `2.0.0-beta-01-SNAPSHOT`: a module-oriented core where every class is interface-backed, plus a universal execution-management framework (workload/task/subtask/cycle orchestration, hierarchical configuration, batch/multi-task/data strategies, safe cancellation) and a perf-module (app + per-workload performance policies: CPU/memory/GC/adaptive/monitoring) — with a restructured global log-session tree, per-task logging, a two-command audit surface, a dedicated network adapter, and a complete docs/2.0.0 overhaul. SDK (`infra-plane-integration-sdk`) migrates to the new core.

## 2. Confirmed scope and non-goals

IN scope (24 confirmed requirements — full list in STATUS.md): module-orientation refactor (every class → role interface, `Module` suffix impls, new `core` root dir, builder/module registers, fixed root = terminal+progress+network-adapter); VERY DEEP rename configs→modules incl. class names, dirs, commands, env vars; version bump 2.0.0-beta-01-SNAPSHOT; execution framework per user spec (15 phases); perf-module per user spec; per-task progress bars; per-task log + perf files under `tasks/`; global log tree `<base>/<run-app-session>/<date-session>/` for ALL apps; audit split into list+audit commands; MESSAGE→progress preference + refactor; command-naming convention table; network adapter own dir + typed exceptions + detailed errors; docs/2.0.0 detailed with examples; SDK migration.

NON-goals: backward compatibility (explicitly waived); consumer app adoption beyond SDK (separate initiatives); controller-side `orch/` content; committing `orch/` mailbox.

## 3. Current-state constraints

From research/ (all evidence-backed):
- Core is greenfield for execution: no executor/workload/task/scheduler exists; only `ProcessingController` (uninstantiated 500 ms IS_APP_ACTIVE poll) and one private `ScheduledExecutorService` in PerformanceMonitor.
- `IS_APP_ACTIVE` is a bare volatile with NO listener mechanism — new `AppActivityControllerModule` required.
- `ModuleManager` = process-wide static typed+string registries; docs scope out multi-context.
- Configs are concrete POJOs (`XConfigurations` + `ARE_SET`), built by `builders/env/configurations/*Builder` via `Environment.parseX`/`Parse.toX`, orchestrated by `ModuleBuilderController`; env→default is the only fallback level today.
- Nested progress bars exist: `LxTerminalProgressControllerInt` parent-aware `startProgress`/`startStepProgress`, implicit-parent = innermost live session; `TerminalProgressRunner`/`TerminalProgressCommandAdapter` composition helpers.
- Logging: `FileLoggingController` creates `<base>/current-run/` → dated dir; `FileLogSink` modes ALL_IN_ONE/PER_TYPE/MIXED; `TerminalSessionCaptureController` wraps System.out/err → `terminal-session.log`; `LogOutput` single OUTPUT_LOCK + single FILE_SINK slot; audit engine `tools/debugging/audit/` behind `$ log-audit`; T-0002 rule: never construct ProcessingResult under CAPTURE_LOCK/write locks.
- Performance: `tools/performance` = display-only (PerformanceMonitor footer row + throttled file/session stats lines); `PerformanceMetrics.capture()` MXBean snapshot lacks direct memory/allocation-rate/history; `$ gc` command exists; no always-on metrics daemon (declared non-goal — perf design lifts it deliberately for collection, display stays console-bound).
- Threading: raw `new Thread` everywhere + one scheduled executor; no pools/semapors; non-daemon thread risks documented (T-0002 deadlock history).
- Tests: JUnit5, mirror packages, `TestSupport` helpers, ModuleManager state restore in `@AfterEach`; 84 test files; build `mvn -B -ntp -f core/pom.xml clean verify`.

## 4. Conventions implementation must follow

DP-3510 style exactly (ProcessingResult<T> everywhere incl. WithoutOutput hot-path variants, LogStatus, validators-after-getters, section comments, 4-space, no streams/lambdas/var/enhanced-for/Javadoc/Lombok/records, `try/catch` bodies). Progress bars for every observable action (nested). Prefer progress bars over MESSAGE spam (MESSAGE kept for milestones). Never construct ProcessingResult inside output-path locks. All engine threads daemon. `Module` suffix for impls; `Lx...Int` in `interfaces/`; kebab-case module keys; `$` command naming per new convention table.

## 5. Proposed structure

Post-refactor core layout (detail in sections/01–03):
- `core/` — NEW root package: ModuleManagerModule (composition root), CoreStarterModule, bootstrap, lifecycle root, fixed-root reserved registry keys.
- `modules/` — renamed from `configs/`: `XModule` config POJOs (Main/Debugging/FileLogging/Performance→Perf/Vault/Network/Clients/Execution/PerfModule...).
- `builders/env/modules/` — renamed builders; NEW BuilderRegistry + ModuleFactoryRegistry.
- `interfaces/` — role contracts: existing redesigned + ~18 new (`LxExecutableInt`, `LxInitializableInt`, `LxStoppableInt`, `LxWorkloadInt`, `LxTaskInt`, `LxSubtaskInt`, `LxExecutionContextInt`, `Lx*ConfigurationInt` ×8, `LxDataStrategyInt`, `LxDatasetPartitionerInt`, `LxBatchGeneratorInt`, `LxBatchDistributorInt`, `LxWorkerPoolInt`, perf roles, etc.).
- `execution/` — engine modules: ExecutionManagerModule, LifecycleControllerModule, CycleControllerModule, ExecutionWorkerPoolModule, ExecutionCancellationTokenModule, AppActivityControllerModule, ExecutionMetricsRegistryModule + strategy/scheduler modules.
- `modules/perf/` + perf runtime modules — PerformanceTuningModule (~30 PERF_* vars), MemoryManagerModule, GcControllerModule, AdaptivePolicyEngineModule, PerfMetricsRegistryModule.
- `tools/network/` — HttpRequestSenderModule + typed exception taxonomy (moved from tools/other/).
- `tools/debugging/` — FileLoggingControllerModule + TaskLogSessionController + restructured log tree + audit engine extensions.
- `terminal/`, `tools/progress/` — fixed root, module-oriented but non-replaceable.
- SDK: `infra-plane-integration-sdk` migrated to new API surface (own plan tree created).

## 6. Ecosystem integration

Core+SDK only this initiative. SDK-01 hard gate: needs built core 2.0.0-beta-01-SNAPSHOT jar for the API ledger before migration steps. Apps (MDC/FE/QRE/etc.) consume later via separate initiatives. ModuleManager additional-modules string registry remains the upper-layer injection seam.

## 7. Data contracts

Execution contracts (sections/04): LxWorkloadInt/LxTaskInt/LxSubtaskInt/LxTaskProcessorInt/LxCycleProcessorInt/LxExecutionContextInt/LxExecutionProfileInt; 8 hierarchical config contracts resolved by LxConfigurationResolverInt (task > workload > ExecutionDefaults > ExecutionModule clamps — global values are ceilings/floors, never overridable upward, clamps logged once per task-run); 4 data strategies; partitioner/generator/distributor/pool separation; sequential+parallel schedulers. Perf contracts (07–09): PerformanceTuningModule env surface, WorkloadPerformanceProfile runtime hints clamped to app ceilings, AdaptiveDirective bounded outputs. Logging contracts (10–12): LogSessionDirectoryNaming shared naming, TaskLogSessionController API (taskStarted/recordTaskLog/recordTaskPerformance/taskFinished), audit resolver listAuditableSessions/resolveDateSessionDirectory. Remote-config/report: not applicable beyond env-var modules (no remote execution config in scope).

## 8. Deployment plan

Library artifact only. Version `2.0.0-beta-01-SNAPSHOT` in core/pom.xml; CORE_VERSION flows via filtered core-version.properties (no code edit). `mvn install` required before SDK build. Docker env examples mirror renamed PERF_*/EXECUTION_* vars (REN-07 covers). No new deployable image.

## 9. Control and operational surface

New/changed `$` commands (naming per section/14 table, DOC-*/NMT-* steps): `$ log-sessions` (list auditable level-1 dirs, strict table) + reworked interactive `$ log-audit`; execution stats/status commands (names per naming table, `exe` scope reserved); `$ prf-stats`/`$ gc` retained (renamed per REN-04 rules if applicable); `$ start`/`$ stop` rewired to AppActivityControllerModule notify; help table updates. Stats read from ExecutionMetricsRegistryModule + PerfMetricsRegistryModule.

## 10. Step decomposition

93 steps total across prefixes — full schema details live in sections/*.md and STATUS.md step table. Wave overview:

- **Wave R (rename foundation)**: REN-01..08 — mechanical configs→modules rename, env vars, commands, version bump, test sweep, docs move. Gate: compile+verify green on old structure.
- **Wave F (module-orientation)**: FND-01..10 — role-interface catalog, core/ root package + ModuleManagerModule, builder/module registers, per-area orientation (terminal+progress fixed root first, then debugging/performance/processing/builders/tools), audit+docs. FND-04..09 parallelizable.
- **Wave N (network)**: NET-01..04 — tools/network move, exception taxonomy, detailed errors+progress, failure-matrix tests. After FND wave.
- **Wave E (execution)**: EXE-01..17 — contracts → resolver/config → data strategies → worker pool/cancellation/activity → lifecycle → cycle → metrics → manager → config modules/builder/registration. Depends on FND foundation ids.
- **Wave P (perf)**: PERF-01..11 — perf module config → memory/GC/adaptive → monitoring integration → docs. Depends on FND + EXE contracts where coupled.
- **Wave L (logging/audit)**: LOG-01..07, AUD-01..03 — shared naming → session tree → task logging → audit pair → engine emission contract (depends EXE-11/12, PERF-10). CNV-01..02 progress convention; NMT-01..02 naming table.
- **Wave D (docs)**: DOC-01..10 — docs/2.0.0 tree, per-feature pages gated on their feature steps, migration.md, examples.
- **Wave S (SDK)**: SDK-01..09 — gated on core artifact; API ledger → migration → SDK verify.
- **Wave V (verify+publish)**: PUB-01..02 + per-step gates — version-named branch, ordered commits, single push.

## 11. Verification plan

Per-step gates (section/17): G-compile `mvn -B -ntp -f core/pom.xml compile`; G-test `mvn -B -ntp -f core/pom.xml test`; G-verify `mvn -B -ntp -f core/pom.xml clean verify` (recorded green baseline: 540 tests pre-initiative); G-install `mvn -B -ntp -f core/pom.xml install` before SDK; SDK `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify`; G-release-shape (version strings, docs dir name); G-docs; G-sdk-verify. Wave gates run cheap commands before dependent waves. Tests follow JUnit5/TestSupport/ModuleManager-restore conventions; new tests per step acceptance.

## 12. Publication plan

Branch: version-named `2.0.0-beta-01` cut from **`dev` HEAD** (`295d4cd`, 8 commits ahead of `main` — contains required baseline) in core repo; SDK branch from **`dev` HEAD** (`eeacbaa`). OQ-VER-1 RESOLVED to dev base. Exact branch name form OQ-VER-3 pending at gate. Commit split by concern in dependency order: rename → module-orientation → network → execution → perf → logging/audit → docs → SDK → verification artifacts; version bump late in each repo's series; single push at end unless user directs otherwise. Never main.

## 13. Open questions

For user at gate:
- OQ-R5: env-var rename minimalism — bare names get `<MODULE>_` prefix only vs prefix all ~40 vars.
- OQ-VER-3: exact branch name (`2.0.0-beta-01` proposed; base = dev HEAD resolved).
- OQ-SDK-1: SDK-internal configs→modules rename mirroring (recommended) vs keep SDK terminology.
- OQ-1 (foundation): do immutable value types (ProcessingResult, LogEntry) get interfaces? Proposal: no.
- OQ-N1/N4: LxNetworkClientInt signature; non-2xx HTTP semantics.
- OQ-10.1: app-session dir naming override env var?
- OQ-11.1: `.perf.log` suffix ok?
- OQ-12.x: audit picker UX details; OQ-14.x: reserved command scopes.
- PERF-04 flagged possibly oversized — split at execution if needed.
