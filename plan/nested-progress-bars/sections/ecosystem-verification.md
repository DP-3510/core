# Ecosystem integration, data contracts, verification & publication

Scope of this section: everything that is NOT the core mechanism itself
(covered by `sections/core-nested-bars.md`) and NOT the per-repo rewiring plan
(covered by `sections/consumer-rewiring.md`). This document records: which
downstream call sites need changes later (with file:line evidence), the data
contract surface (module keys, config, remote reports), the exact verification
commands and required test coverage, the deployment/build order, and the
publication plan. Grounded in `research/core-progress-internals.md` and
`research/ecosystem-progress-audit.md`.

Task boundary reminder (T-0001): this initiative delivers the core capability
and API only. Rewiring consumer repos is separate follow-up work tracked in
`sections/consumer-rewiring.md` (step ids MDC-xx, FE-xx, QRE-xx, RMDC-xx,
SDK-01, IP-01). The tables below exist so the approval gate and later
initiatives have exact pointers.

## 1. Ecosystem integration

### 1.1 What changes for downstream repos (summary)

- `LxTerminalProgressControllerInt` gains additive overloads
  (`startProgress`/`startStepProgress` with explicit parent,
  `fetchActiveStates()`) — existing signatures keep compiling and keep
  per-session semantics (see `core-nested-bars.md` §2).
- Behavioral delta consumers must absorb: a second start while a session is
  active no longer fails with the WARNING "already active" — it becomes a
  nested child. Every `hasActiveProgress()`-style guard in the ecosystem now
  needs re-auditing: guards that previously *prevented* a duplicate bar will
  now produce real nested bars (desired), but guards that *skip work* on
  `hasActiveProgress()==true` would change behavior.
- `ModuleManager.getTerminalProgressController()` /
  `initTerminalProgressController()` (`main/ModuleManager.java:411-437`) are
  unchanged — consumers keep fetching the same module.

### 1.2 Rewiring hotspot table — repo → file:line → missing bar

All `path:line` evidence is from `research/ecosystem-progress-audit.md`;
step ids refer to `sections/consumer-rewiring.md` §3.

| Repo | File:line | What is missing / what changes later |
| --- | --- | --- |
| apps/market-data-collector | `processing/Processing.java:162-165` (bar), `:169` (`advanceStep` at top — bug), `:188-205` | Day bar `"market-data-collection"` stays parent; ~7 silent per-day stages need child bars: archive download (`DataHandler.java:189-242,244-302,304-348`), zip/csv parse (`:487-564`), `MarketFrameParser.parse` merge (`:162-163`), timestamp parse (`Processing.java:188-189` → `DateHandler.java:~352-370`), JSON build + `placeDocsInBatches` (`DataHandler.java:598-661`, `DocumentWriteSupport.java:64-95`), `updateRemoteServiceReport` (`Processing.java:205`). Steps MDC-01..MDC-04. |
| apps/market-data-collector | `processing/IntegrityProcessing.java:255-258` (bar), `:267` (`advanceStep` at top — bug), `:377-495`, `:524-687` | Day bar `"integrity-validation"` stays parent; silent cluster while-loop stages (fetch/validate/recover/compare/replace per cluster) and kline phase need child bars. `ProcessingValidator.java:133-165` batched `existDocsById`, `ArchiveContentValidator.java:165,211+,257+`, `AggTradeBoundsDeriver`, `DataHandler.java:663-977` all progress-unaware. Steps MDC-02..MDC-04. |
| apps/market-data-collector | `tools/progress/TerminalProgressSupport.java:47-50` | `hasActiveProgress()` degrade — returns null when a bar is active, silently dropping every inner bar. Must be removed/inverted after nesting lands (or extended with child-bar helpers). |
| apps/feature-engine | `processing/Processing.java:217-221` (bar), `:222-226` (failure treated as cosmetic), `:546-695` (parallel day executor), `:877-1025` (`removeParsedFeatures`, loop `:932-993`) | `"feature-engine-parse"` saved-docs bar stays cosmetic parent; silent interior needs child bars: `TargetMarketTypesLoader.java:181+` → `MarketDataLoader.java:355-717` (kline chunks `:436-495`, aggTrade `:622-717`), `WarmUpAssemblyHandler.java:323`, `BatchedComputationHandler.java:497,829`, `SchemaDocumentPersistence` retry `:264`, `RemoteServiceReportCoordinator.java:943-1089`. `removeParsedFeatures` has NO bar at all — new top-level bar, no parent. Steps FE-01..FE-07. |
| apps/quant-research-engine | `tools/progress/TerminalProgressSupport.java:47-50` (identical degrade), `tools/loaders/KlineLoader.java:159`, `tools/loaders/AggTradesLoader.java:79` | Per-chunk fetches pass `null` progress — silent under outer `"dataset-frames-load"` batch bar (`RemoteDatasetLoader.java:566-617`, advances per batch `:594-603`). Pass real progress via existing `ChunkedFetchSupport.fetchDocsById(..., progress, advanceByItems)` (`ChunkedFetchSupport.java:195-236`). |
| apps/quant-research-engine | `simulations/workspaces/WorkspaceRunService.java:151-157,374` → `simulations/runners/SimulationRunner.java:143-146,261-262` | **Shared-parent-bar workaround**: `runSimulation(request, LxTerminalProgressInt parentProgress)` → `runner.setExternalProgress(parentProgress)` advances the caller-owned bar per candle instead of nesting. After nesting lands, evaluate whether a true child `"simulation-run"` bar is wanted; `ParallelSimulationRunner` `"parallel-simulations"` and ~13 other named bars (`FeaturesLoader.java:223-231`, `RemoteDatasetLoader.java:566-617`, `RemoteDatasetSliceProvider.java:143-212`, research handlers, repositories, setters — full list in audit §3) need re-audit for the new "second start nests" semantics. Steps QRE-01..QRE-03. |
| apps/runtime-market-data-collector | `additional_modules/commands/collection/ForceCatchUpCommand.java`, `processing/FrameScheduler.java:40-71,124-139,196,309`, `processing/handlers/MarketDataProcessing.java:39-110`, `PersistenceHandler.java:85-119` | Only `"l2-bootstrap"` exists (`L2AppStarter.java:47-82`). `$ force-catch-up` backlog (multi-hour) shows nothing; per-frame fetch/per-trade persist loops silent. Needs a per-catch-up-session bar advanced per frame/batch — NOT per-frame bars (spam). Realtime 100 ms loop stays unbarred. Steps RMDC-01 (decision) → RMDC-02. |
| sdks/infra-plane-integration-sdk | `main/L1AppStarter.java:47-95` | `"l1-bootstrap"` 6-step bar only; `InfraPlaneAdapter` loops are arg validation — callers own progress. Verify-only, no work expected (SDK-01). |
| apps/infra-plane | `additional_modules/L2AppStarterImpl.java:33-82` | `"l2-bootstrap"` 4-step bar only; REST-scoped N+1 loops (`Configs_Service.java:142`, `ServiceReports_Service.java:144`) are not terminal-observable — no server-side bars (IP-01). |
| sdks/core (self) | `main/CoreBootstrapProgressController.java:16-17,72-80`, `main/CoreStarter.java:62-63`, `builders/ModuleBuilderController.java:152` | `"core-bootstrap"` 13-step bar becomes the natural root session; no signature changes needed. `TerminalProgressCommandAdapter` remains unused in production — adoption decision deferred to consumer sections (audit implication #6). |
| Repos with no work | market-data-sdk, quant-sdk, custom-strategy-parser-01-sdk, silver-bullet-strategy-parser-sdk, hyperliquid-java-sdk, core-test-layer (libraries); binance-data-collector, console-controller (legacy); 5 scaffold apps (0 java files) | N/A per audit; record the "every observable action gets a bar" rule in scaffold init plans. |

### 1.3 Cross-cutting consumer concerns (for later initiatives, not this task)

- **Duplicated helper**: `TerminalProgressSupport` exists as two identical copies
  (MDC + QRE). Do not add a third; evaluate promoting it into core/SDK when the
  nested API lands (audit implication #5). This is a consumer-side decision —
  this task does not move the helper.
- **`TerminalProgressSupport` degrade contract**: today it encodes
  "cosmetic/null-safe/hasActiveProgress-degrade". After nesting, the degrade
  branch is obsolete; consumers must switch to direct
  `getTerminalProgressController().start*Progress` calls or an updated helper.
- **FE parallel executor**: `ParseSavedDocumentsProgress.STATE_LOCK`
  (`ParseSavedDocumentsProgress.java:24,135`) guarantees monotonic updates
  across `BoundedDayExecutorInt` worker threads; nested child bars started from
  worker threads must preserve this (FE-07 regression check).
- **Bar granularity rule for consumers**: aggregate per-cluster/per-batch bars
  with `advanceSteps`, never one bar per document/frame (consumer-rewiring §5).

## 2. Data contracts

### 2.1 Remote config / remote report

**No remote-config or remote-report changes.** Confirmed by research:

- Progress bars are a terminal/file-sink concern only. Live frames never go
  through `LogOutput`/`ProcessingResult`; they are raw stream writes
  (`core-progress-internals.md` §2.7). Final lines reach the file sink via
  `LogOutput.print(..., consoleOutput=false)` — unchanged by this design.
- `TerminalSessionCaptureController` (`tools/debugging/TerminalSessionCaptureController.java:169-275`)
  keeps capturing every footer/caption byte via `captureDirectWrite`
  (`:333-357`) into `terminal-session.log`; `sanitizeCapturedText` (`:470-487`)
  already converts `\r`→`\n`, so multi-line nested frames land as readable
  lines. Session-log ordering across concurrent sessions is nondeterministic —
  documented, acceptable (core-nested-bars.md §1).
- No new collections, document models, or `notes/` entries are touched.
  `FileLoggingConfigurations` / `FileLoggingConfigurationsBuilder` are
  unchanged.

### 2.2 Module keys and wiring

- `ModuleManager` module key for the controller remains the interface class
  itself: `LxTerminalProgressControllerInt.class`
  (`main/ModuleManager.java:411-437`). No new `addAdditionalModules` keys.
  `initTerminalProgressController()` stays idempotent; the display controller
  is an internal detail of `TerminalProgressController`, not a module.
- `CoreBootstrapProgressController` and `CoreStarter`/`ModuleBuilderController`
  wiring unchanged (bootstrap bar becomes root session naturally).

### 2.3 Configuration / env vars

**No new env vars and no new `configs/` classes in this task.** The only
tunable introduced is the visible-row cap for nested bars: propose a
`static final int MAX_VISIBLE_PROGRESS_ROWS` constant (default proposal: 8,
matching `TerminalProgressLineBuilder`'s constants style at
`tools/progress/TerminalProgressLineBuilder.java:15-20`), placed on
`TerminalProgressDisplayController` or beside the line-builder constants.
Rationale: DP-3510 configs are for operator-tunable deployment settings;
footer height is a rendering invariant like `MIN_TERMINAL_WIDTH=13`. If the
user later wants it tunable, adding an env var is a trivial follow-up —
flagged as an open question in `core-nested-bars.md` §4, not assumed here.

### 2.4 Public API contract (summary — details in core-nested-bars.md §2)

- Additive only on `LxTerminalProgressControllerInt`: two parent-aware starter
  overloads + `fetchActiveStates()`. `LxTerminalProgressInt` unchanged.
- New internal/public-surface-adjacent types: `TerminalFooterBlock`,
  `TerminalProgressDisplayController`, `NestedTerminalProgressSessionRenderer`,
  `ConsoleController.renderFooterBlock/commitFooterBlock` overloads,
  `LxTerminalProgressRendererResolverInt` default overload.
- Semantic contract consumers rely on: parent = innermost non-final session
  (implicit) or explicit `LxTerminalProgressInt` parent; child completion
  returns display to parent rows; last final session releases the footer
  lease; `hasActiveProgress()` = any non-final session; `fetchActiveState()` =
  innermost state.

## 3. Verification strategy

### 3.1 Build layout and commands

Repo root: `/home/main/Projects/Repositories/own/sdks/core`. The Maven project
is `core/` (`core/pom.xml`; there is no root aggregator pom — verified).
GroupId `io.github.dp-3510`, artifact `core`, version
`1.5.1-beta-01-SNAPSHOT`, Java 21 (`maven.compiler.release=21`, enforcer
`[21,22)`), `-Werror` lint, JaCoCo bound to `test` phase, Surefire
`useModulePath=false`, JUnit 5 only (`research/core-progress-internals.md` §2.9).

Exact commands (run from repo root unless noted):

```bash
# full verify — THE gate for every step and the initiative
mvn -B -ntp -f core/pom.xml clean verify

# focused single-class runs during development
mvn -B -ntp -f core/pom.xml -Dtest=TerminalProgressControllerTest test
mvn -B -ntp -f core/pom.xml -Dtest='TerminalProgress*Test,TransientProgressFooterControllerTest' test
mvn -B -ntp -f core/pom.xml -DskipTests compile   # compile-only check

# install for downstream consumers (required before any consumer-repo build)
mvn -B -ntp -f core/pom.xml install
```

Equivalent from inside `core/`: `mvn -q compile`, `mvn test`,
`mvn -Dtest=<Class> test` (research §2.9). Prefer the `-f core/pom.xml` form
from repo root for unambiguous evidence in STATUS.md logs.

### 3.2 Required test coverage for the nested-bars implementation

Existing seams to reuse (do not reinvent):

- `TerminalProgressController(resolver, lineBuilder)` constructor injection
  (`tools/progress/TerminalProgressController.java:27-37`) — used by
  `TerminalProgressControllerTest`.
- Test doubles `RecordingTerminalProgressRenderer` (records rendered/committed/
  caption lines, can fail on render/commit, `isLive()=true`) and
  `RecordingTerminalProgressResolver`
  (`core/src/test/java/io/github/dp3510/core/tools/progress/`).
- Existing suites that must stay green unchanged or with minimal updates:
  `TerminalProgressControllerTest` (361 lines — single-active rejection test
  `testSecondNonFinalSessionIsRejectedWithWarning` :123 will need updating to
  the new nest-instead-of-reject semantics — this is an intended behavior
  change, record it in the deviation log), `TerminalProgressTest` (1058),
  `TerminalProgressRunnerTest` (318), `TerminalProgressRendererBehaviorTest`,
  `TerminalProgressLineBuilderTest` (561), `PreTerminalProgressRendererTest`,
  `TransientProgressFooterControllerTest` (440),
  `TerminalProgressCommandAdapterTest` (497),
  `TerminalProgressRendererResolverLifecycleTest`,
  `CoreBootstrapProgressControllerTest`, `CoreStarterProgressTest`,
  `TerminalProgressModuleWiringTest`.

New/updated coverage the implementation MUST add (maps to T-0001 acceptance):

1. **Nested start while parent active**: start parent step bar, start child
   (implicit parent = parent), assert both sessions registered,
   `fetchActiveStates()` returns root→leaf order, display block contains both
   rows.
2. **Child completion while parent live**: child `complete()` → child final
   line printed once, parent row remains and keeps re-rendering on
   `advanceStep`/`updateSteps`; `hasActiveProgress()` still true.
3. **Parent completion with live children**: complete parent while child is
   non-final → deterministic documented outcome (per core-nested-bars.md:
   child may outlive parent, registry drops final sessions lazily; child
   remains renderable or is finalized — whichever the approved design fixes,
   the test pins it).
4. **Abort/`quit` propagation**: `markInterrupted()`/`completeInterrupted()`/
   `completeFailed()` per session; `TerminalProgressCommandAdapter.interrupt()`
   marks only its own session (no cascade — pending user decision, test pins
   current choice).
5. **Sibling bars**: two sequential children of one parent; and two bars
   started with no explicit parent become children of innermost in start
   order (documented ordering semantics).
6. **Backward compatibility**: single-bar flows unchanged —
   `TerminalProgressRunner`, bootstrap `"core-bootstrap"` bar,
   `TerminalProgressCommandAdapter`, `hasActiveProgress`/`fetchActiveState`
   singular semantics for single-session callers.
7. **Non-TTY / degraded modes**: resolver yields `SimpleTerminalProgressRenderer`
   facades headless/narrow (< `MIN_TERMINAL_WIDTH=13`); sessions track state,
   no visible output, no exceptions; `PreTerminalProgressRenderer` path
   (`consoleAttached=false`) unchanged.
8. **Logging non-regression** (mandate: "logging must keep working equally
   well"):
   - `TransientProgressFooterController` mid-line writes: app
     `System.out.println`/partial-line writes between nested frames still
     produce erase→write→redraw of the whole block and readable scrollback
     (`writeAppChunk` discipline, `:292-355`).
   - `terminal-session.log` capture: every footer/caption byte still reaches
     `TerminalSessionCaptureController.captureDirectWrite`; multi-line frames
     sanitize to readable lines (`\r`→`\n`). Extend
     `TransientProgressFooterControllerTest` / session-capture tests for the
     N-line frame.
   - Final-line protocol: child final line prints after its live frame
     commits, triggers erase/redraw of remaining parent rows; file sink gets
     `LogOutput.print(..., consoleOutput=false)` exactly once per session.
   - Caption policy: innermost caption only; ancestor captions suppressed
     while descendants live — test asserts the documented policy.
   - Visible-row cap: depth > `MAX_VISIBLE_PROGRESS_ROWS` collapses ancestors
     to `… +N more` summary while `fetchActiveStates()` still returns all.
9. **Blink/render threads**: per-session blink daemons exit when their session
   finalizes; no leaked threads after all sessions complete.

### 3.3 Working-tree caveat (verification must tolerate it)

`git status` at planning time shows uncommitted changes belonging to **two
other approved initiatives** already in the working tree:

```
 M core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java
 M core/src/main/java/io/github/dp3510/core/tools/debugging/TerminalSessionCaptureController.java
 M core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMonitor.java
 M core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgress.java
 M core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilder.java
 M core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingIntegrationTest.java
 M core/src/test/java/io/github/dp3510/core/tools/debugging/TerminalSessionCaptureControllerTest.java
 M core/src/test/java/io/github/dp3510/core/tools/performance/PerformanceMonitorTest.java
 M core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilderTest.java
 M core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressTest.java
?? orch/
```

Implications:

- `mvn -B -ntp -f core/pom.xml clean verify` MUST pass with these changes
  present. Implementers must not revert, stash, or "fix" them; conflicts in
  `TerminalProgress.java`/`TerminalProgressLineBuilder.java` (both also touched
  by the nested-bars design surface) must be resolved by rebasing the new work
  onto the working tree, not by overwriting.
- `orch/` is untracked operational state — never stage or commit it (see §4).
- If a verify failure traces to the other initiatives' edits rather than this
  work, record it in STATUS.md verification log and escalate; do not silently
  absorb the fix into this initiative's commits.

### 3.4 Downstream verification (post-`mvn install`, separate initiatives)

Consumer verify commands (from consumer-rewiring §3; all require core +
SDK snapshots installed first):

```bash
mvn -B -ntp -f /home/main/Projects/Repositories/own/sdks/core/core/pom.xml install
mvn -B -ntp -f /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk/infra-plane-integration-sdk/pom.xml install

cd apps/market-data-collector && mvn -B -ntp -f market-data-collector/pom.xml clean verify
cd apps/feature-engine && mvn -B -ntp -f feature-engine/pom.xml clean verify
cd apps/quant-research-engine/quant-research-engine && mvn -q clean compile   # + dev tests per its AGENTS.md
cd apps/runtime-market-data-collector && mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify
cd sdks/infra-plane-integration-sdk && mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify   # SDK-01
cd apps/infra-plane && mvn -B -ntp -f infra-plane/pom.xml clean verify   # IP-01
```

Note the pom path asymmetry: core's pom is `core/pom.xml` relative to the core
repo root (`/home/main/Projects/Repositories/own/sdks/core/core/pom.xml`
absolute). Manual smoke runs: `$ load-binance-spot-market-data`,
`$ validate-integrity` (MDC), `$ delete-parsed-features` (FE),
`$ force-catch-up` (runtime-MDC) — recorded per consumer step.

## 4. Deployment

- **core is a library**, not a deployable. Deployment = `mvn install` of the
  `-SNAPSHOT` artifact into the local Maven repo; consumers resolve it at
  build time.
- **Build order** (DP-3510 rule, confirmed by consumer-rewiring §1):
  1. `mvn -B -ntp -f core/pom.xml install` (this repo) — required before ANY
     downstream build.
  2. `mvn -B -ntp -f infra-plane-integration-sdk/infra-plane-integration-sdk/pom.xml install`
     — SDK depends on core.
  3. Other SDKs as needed, then consumer apps (MDC, FE, QRE,
     runtime-market-data-collector, infra-plane).
- Version: `1.5.1-beta-01-SNAPSHOT` continues; per style rule, if the version
  is bumped, `MainConfigurations.CORE_VERSION` must move in the same commit —
  bump decision deferred to the docs/release step (CORE-08) and user approval.
- No docker image, no infra-plane remote deploy, no config rollout — nothing
  deployable changes in this task.

## 5. Publication plan

- **Work type**: `dev`. **Purpose branch**: `dev` — never `main` (STATUS.md,
  T-0001, global rules).
- **Publication trigger**: ONLY on explicit user request for that exact action.
  Planning/implementation completion does not imply commit/push permission.
  The mailbox task itself states: "Do not commit or push unless the
  builder-session user explicitly approves that exact action."
- **Pre-publication hygiene**: `orch/` (untracked) must never be staged;
  commit only the requested files; the two other initiatives' uncommitted
  changes in the working tree must NOT be swept into this initiative's
  commits — stage by explicit path.
- **Commit split** (one coherent concern per commit, short capitalized
  English sentence ending with a period, ordered so earlier commits provide
  what later ones use):
  1. **Interfaces**: `LxTerminalProgressControllerInt` +
     `LxTerminalProgressRendererResolverInt` additive signatures (with
     controller stub implementations if landed ahead of mechanism).
  2. **Footer geometry**: `TerminalFooterBlock` + `TerminalInputStream`
     multi-row + `ConsoleController` block APIs +
     `TransientProgressFooterController` multi-line frames (+ their tests if
     kept with the mechanism per repo convention).
  3. **Display + facade**: `TerminalProgressDisplayController`,
     `NestedTerminalProgressSessionRenderer`, resolver wiring.
  4. **Controller registry**: `TerminalProgressController` session
     registry/parent linkage + `ModuleManager`-visible behavior.
  5. **Tests**: nested lifecycle/logging regression suite
     (`TerminalProgressNestingTest` or equivalent) — may fold into 2–4 if the
     implementer keeps tests with code; split only if the diff is large.
  6. **Docs**: `docs/1.5.0/components/TerminalProgress.md` nesting semantics +
     version bump decision.
- **Downstream publication**: consumer rewiring ships as separate initiatives
  per repo (consumer-rewiring.md step table), each with its own branch/commit
  discipline under the same `dev` purpose-branch rule. Core must be `mvn
  install`ed before each consumer build; consumers pin
  `1.5.1-beta-01-SNAPSHOT`.
- **STATUS.md**: publication record section gets branch + commit descriptions
  + push result only after the user-approved publication actually happens.

## 6. Open questions carried to the approval gate

- Visible-row cap value (proposal 8) and collapse-label text — needs user
  confirmation (core-nested-bars.md §4).
- Interruption cascade parent→child: current proposal = no cascade; needs
  product decision (affects test #4 above).
- Whether "second start nests instead of rejects" is confirmed intended —
  it is the point of the initiative but changes `TerminalProgressSupport`
  semantics ecosystem-wide.
- `MAX_VISIBLE_PROGRESS_ROWS` as constant vs env var — this section proposes
  constant; confirm.
- Core version bump scope for this change (minor `1.5.1-beta-0x`?) and
  `MainConfigurations.CORE_VERSION` coordination.
