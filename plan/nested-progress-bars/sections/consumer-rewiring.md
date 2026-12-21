# Consumer rewiring — per-repo progress-bar adoption

## 1. Scope and assumptions

This section covers every consumer repo flagged by
`research/ecosystem-progress-audit.md` as needing progress work. It assumes the
sibling core section delivers a **nested/multi-session progress API** on
`LxTerminalProgressControllerInt` (parent session stays live while child bars
run). Until that lands, two fallback patterns exist and are used below:

- **Sequential sub-bars** — start and fully complete an inner bar before
  continuing; the current single-session controller already allows this.
- **Shared/parent progress param** — pass the caller-owned
  `LxTerminalProgressInt` down (QRE's `externalProgress` pattern,
  `WorkspaceRunService.java:151-157` → `SimulationRunner.java:143-146`).

Dependency labels used in the step table:

- `CORE-NESTED` — strictly requires the new core nested-bar API.
- `CORE-SEQ` — can ship before core nesting via sequential sub-bars, but the
  final UX wants `CORE-NESTED`.
- `NONE` — adds bars to previously-silent top-level actions; independent of
  core.
- `ASSESS` — decision/verification step, no behavior change expected.

All code sketches follow DP-3510 style: `ProcessingResult<T>` returns,
`// SECTION` comments, one-param-per-line signatures, no streams/lambdas.

Build prerequisite for every consumer verify command: the consumed
`-SNAPSHOT` artifacts must be installed locally first
(`mvn -B -ntp -f /home/main/Projects/Repositories/own/sdks/core/core/pom.xml install`,
then `sdks/infra-plane-integration-sdk/infra-plane-integration-sdk/pom.xml`,
then SDKs as needed). `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` and
`infra-plane-integration-sdk:1.5.1-beta-01-SNAPSHOT` are already in the local
repo; rebuild after core changes.

## 2. Per-repo work items

### 2.1 apps/market-data-collector — highest priority (user complaint)

Package root: `market-data-collector/src/main/java/io/github/dp3510/market_data_collector/`.
Two entry points: `$ load-binance-{spot,usdm,coinm}-market-data` →
`processing/Processing.java:125-133` and `$ validate-integrity` →
`processing/IntegrityProcessing.java:205-212`.

**Existing bars (keep as parents):**

- `"market-data-collection"`, `totalSteps = dates.length`, started at
  `Processing.java:162-165`.
- `"integrity-validation"`, `totalSteps = dates.length`, started at
  `IntegrityProcessing.java:255-258`.

**Silent actions to bar** (all evidence from the audit; spot-verified
`advanceStep` placement at `Processing.java:169` / `IntegrityProcessing.java:267`):

Load path (`Processing.processingWithResult`, `Processing.java:135-222`,
per-day stages in `processing/handlers/DataHandler.java`):

1. Pre-loop remote reads before the bar starts: `tryToUpdateCollectedAssetsDatesMap`
   (`Processing.java:152`), `dateHandler.getDateRange` (`:154`) — small;
   candidate for a short top-level bar or fold into parent start.
2. Archive download: `fetchKlinesDayArchive` daily GET + monthly fallback
   (`DataHandler.java:189-242`, `:201`, `:214`), `fetchAndParseAggTrades`
   (`:244-302`), `openAggTradesClusters` (`:304-348`).
3. Archive parse: zip open `BinanceRespopnseZipParser.parse`, CSV extract,
   `BinanceKlineScvParser.parse` / `BinanceAggTradeCsvParser.parse` inside
   `parseKlinesArchive` (`:487-525`) and `parseAggTradesArchive` (`:527-564`).
4. `MarketFrameParser.parse` merge/sort (`DataHandler.java:162-163`).
5. `dateHandler.parseAllTimeStampsIntoMicroSecond` (`Processing.java:188-189`;
   impl `DateHandler.java:~352-370`, per-frame × per-aggTrade loops).
6. Save: per-frame `KlineJsonParser`/`AggTradesJsonParser` then
   `DocumentWriteSupport.placeDocsInBatches` ×2 (`DataHandler.java:598-661`,
   `:625-656`; `tools/writers/DocumentWriteSupport.java:64-95`).
7. `dateHandler.updateRemoteServiceReport` (`Processing.java:205`;
   `DateHandler.java:379+`) — remote report write per day.

Integrity path (`IntegrityProcessing.processingWithResult`,
`IntegrityProcessing.java:205-708`):

8. `dataHandler.fetchKlines` full archive download+parse (`:277-284`).
9. `validator.validateKlines`/`validateAggTrades` → `validateIdsInBatches`
   loop of batched `adapter.existDocsById` (`ProcessingValidator.java:133-165`).
10. `aggTradeBoundsDeriver.begin/addCluster` per-cluster CPU bucketing
    (`:338`, `:391`; `tools/parsers/AggTradeBoundsDeriver.java`).
11. Cluster while-loop `IntegrityProcessing.java:377-495` — per cluster:
    `clusterParser.fetchNextCluster` (CSV stream), `validateAggTrades`,
    `recoverAggTradesCluster` (`DataHandler.java:740-819`), `fetchAggTradesDocs`
    (`fetchDocsInBatches` `DataHandler.java:916-977`),
    `contentValidator.compareAggTrades` (`ArchiveContentValidator.java:211+`),
    `replaceAggTradesDocs` (`DataHandler.java:864-888`).
12. Kline phase `IntegrityProcessing.java:524-687` — `getAggTradeBounds`,
    `recoverKlines` (`DataHandler.java:663-738`), `fetchKlinesDocs`
    (`:824-862`), `contentValidator.compareKlinesDay`/`checkBoundsDisjointness`
    (`ArchiveContentValidator.java:165,257+`), `replaceKlinesDocs`,
    `dateHandler.updateRemoteServiceRepairedReport` (`:687`).

**Bar plan:** keep the two day bars as parents; add child bars for each
action group above (download → unzip/csv-parse → model-parse → merge →
timestamp-parse → json-build → place-docs → report-write; and per-cluster /
per-phase equivalents in integrity). Inner bars need `CORE-NESTED`; a
sequential variant (each inner bar completes before the next) works under
`CORE-SEQ` but produces flicker between ~12 bars per day — acceptable
interim, ugly final UX.

**Plumbing prerequisite:** `DataHandler`, `DateHandler`,
`ProcessingValidator`, `ArchiveContentValidator`, `AggTradeBoundsDeriver`,
`DocumentWriteSupport`, and the cluster parser are all progress-unaware.
Introduce a progress context (either a passed
`LxTerminalProgressInt`/controller or a MDC-local sink interface modeled on
FE's `SavedDocumentsProgressInt`) threaded from `Processing` /
`IntegrityProcessing` through `dataHandler.processing`, `dateHandler.*`,
`validator.*`, and `DocumentWriteSupport.placeDocsInBatches`.

**`advanceStep`-at-top fix:** `Processing.java:169` and
`IntegrityProcessing.java:267` advance the day bar before the day's work —
the bar counts days *started*, hitting 100% when the last day begins. Move
`advanceStep` to after successful day completion (failed days still advance
via `advanceSkippedSteps` or count as completed-with-failure per the desired
semantic — decide in review). Independent of core (`NONE`).

**Do NOT copy a third `TerminalProgressSupport`:** MDC already has
`tools/progress/TerminalProgressSupport.java` (`hasActiveProgress` degrade at
`:47-50`). When touching this repo, evaluate promoting the helper into core
or the SDK per audit implication #5 — or at minimum extend it with
child-bar helpers once the core API exists.

### 2.2 apps/feature-engine — reference model, silent interior

Package root: `feature-engine/src/main/java/io/github/dp3510/feature_engine/`.
Existing bar: `"feature-engine-parse"` step bar started at
`processing/Processing.java:217-221`, steps = expected saved documents;
per-day reporter `tools/progress/ParseSavedDocumentsProgress.java`
(thread-safe, `STATE_LOCK` `:24,135`) shared across the bounded day executor
(`dispatchDaysInParallel` `Processing.java:546-695`).

Keep the saved-docs bar as the cosmetic parent. Add real child bars for:

- `TargetMarketTypesLoader.loadTargetMarketTypes`
  (`processing/handlers/TargetMarketTypesLoader.java:181+`) →
  `MarketDataLoader.loadValidatedMarketFrame`
  (`additional_modules/loaders/raw_market_data/MarketDataLoader.java:355+`):
  kline chunked remote fetches `:436-495`, aggTrade id expansion + chunked
  fetch `:622-717` — currently NO progress parameter in the loader chain.
- Warm-up assembly: `warmUpAssemblyHandler.assembleWarmUpInput`
  (`DataHandler.java:596-604`) → `WarmUpAssemblyHandler.java:323` day ×
  market-type remote doc loop.
- Batched compute: `processBatchedStrategy` (`DataHandler.java:709-855`) →
  `BatchedComputationHandler` slice loop (`:497` `sliceStart +=
  targetDayFeedMinutes`; warm-up slices `:829`) — per-slice fetch + per-minute
  compute + incremental persist.
- Schema sync: `synchronizeStrategySchema` → `SchemaDocumentPersistence.
  synchronizeSchema` (`DataHandler.java:921`; retry loop `:264`).
- Report save: `RemoteServiceReportCoordinator.markParsedSerialized` retry
  loop (`RemoteServiceReportCoordinator.java:943-1089`) — fetch/merge/
  serialize/replace/verify remote round-trips.
- `Processing.removeParsedFeatures` (`Processing.java:877-1025`, day loop
  `:932-993` → `AffectedStrategyFeatureDayCleanup`) — **no bar at all**;
  add a top-level step bar (days or affected-strategy-days granularity).
  `NONE` — no parent bar is active in this command.
- Legacy path `module.getExec().parse` (`DataHandler.java:656`) — single call,
  decide whether it needs a bar or is fast enough to skip (ASSESS).

Plumbing: thread an `LxTerminalProgressInt` (or extend
`SavedDocumentsProgressInt`-style sink / `BatchProcessingContext`
`DataHandler.java:360-362,466`) through `DataHandler`, the loaders,
`WarmUpAssemblyHandler`, `BatchedComputationHandler`,
`SchemaDocumentPersistence`, `RemoteServiceReportCoordinator`. All inner
bars `CORE-NESTED`; sequential fallback `CORE-SEQ`. `removeParsedFeatures`
bar is `NONE`.

### 2.3 apps/quant-research-engine — residual gaps only

Package root: `quant-research-engine/src/main/java/io/github/dp3510/quant_research_engine/`.
Most mature coverage (~15 named bars; see audit §3). Two residuals:

- `tools/loaders/KlineLoader.java:159` and `tools/loaders/AggTradesLoader.java:79`
  call `ChunkedFetchSupport.fetchDocsById(..., null)` — inner chunk fetches
  silent; only covered coarsely by the outer `"dataset-frames-load"` batch
  bar (`RemoteDatasetLoader.java:566-617`, advances per batch at `:594-603`).
  Fix: pass a per-chunk progress into `ChunkedFetchSupport`
  (`ChunkedFetchSupport.java:195-236` already supports
  `fetchDocsById(..., LxTerminalProgressInt progress, boolean
  advanceByItems)`). When invoked under an active parent bar the new inner
  bar needs `CORE-NESTED`; otherwise `NONE`. Open question whether the `null`
  was deliberate (audit §6) — confirm before "fixing".
- `RemoteDatasetLoader.java:~290` — bars "sit at 50% for the whole pre-pass"
  because load and feature phases run sequentially under one session;
  nested API would let a feature-phase child bar run alongside. `CORE-NESTED`,
  cosmetic improvement — lowest priority.
- `AsyncSimulationArtifactWriter` flush loop — daemon, probably fine; ASSESS
  only.
- Do not add a third `TerminalProgressSupport` copy; if promoted to core,
  migrate QRE's copy too (audit implication #5).

### 2.4 apps/runtime-market-data-collector — daemon + catch-up

Package root: `runtime-market-data-collector/src/main/java/io/github/dp3510/runtime_market_data_collector/`.
Only bar today: `"l2-bootstrap"` 5 steps
(`additional_modules/main/L2AppStarter.java:47-82`).

- `$ force-catch-up` (`additional_modules/commands/collection/ForceCatchUpCommand.java`)
  triggers `FrameScheduler` catch-up backlog (`processing/FrameScheduler.java`:
  `processOnce` daemon loop `:124-139`, `catchUpExecutor` `:40,70-71,196`,
  pending-minute enqueue `:309`) with NO progress — a multi-hour backlog
  shows nothing. Add a **per-catch-up-session bar** (minutes/frames
  remaining) scoped to the catch-up run, not a permanent daemon bar.
  `CORE-NESTED` if it must coexist with other bars; `NONE`/`CORE-SEQ` if it
  is the only active session.
- Per-frame observable actions inside catch-up: `MarketDataProcessing.java:39-110`
  (per-frame kline+aggTrade remote fetches) and `PersistenceHandler.java:85-119`
  (per-trade `placeDocumentDuplicateSafe` loop `:102-112`) — advance the
  catch-up bar per frame/trade batch rather than spawning per-frame bars
  (bar spam). `CORE-NESTED`.
- Continuous realtime loop (`processOnce` every 100 ms) should stay unbarred —
  bars are for bounded operator-visible work. Record this decision.

### 2.5 sdks/infra-plane-integration-sdk — assessment only

`infra-plane-integration-sdk/infra-plane-integration-sdk/src/main/java/.../main/L1AppStarter.java:47-95`
has the `"l1-bootstrap"` 6-step bar. `InfraPlaneAdapter` loops are arg
validation; `DocumentsRecover` is trivial. Audit verdict OK — **no work
expected**; SDK-01 is a verify-and-record step.

### 2.6 apps/infra-plane — assessment only

`additional_modules/L2AppStarterImpl.java:33-82` has `"l2-bootstrap"` 4
steps. `Universal_RepositoryImpl` chunked Mongo loops are request-scoped;
`fetchOwnedList` N+1 loops (`services/Configs_Service.java:142`,
`ServiceReports_Service.java:144`) are REST calls — bars belong to the
calling app's terminal, not the server. IP-01 confirms no server-side bars
are warranted; if any infra-plane terminal command later exposes these
flows, revisit.

### 2.7 Repos with no work
n
- Libraries: market-data-sdk, quant-sdk, custom-strategy-parser-01-sdk,
  silver-bullet-strategy-parser-sdk, hyperliquid-java-sdk, core-test-layer —
  N/A per audit.
- Legacy/stale: binance-data-collector, console-controller — excluded.
- Scaffolds (0 java files): network-controller, runtime-decision-engine,
  runtime-exchanges-order-messenger, runtime-feature-engine,
  order-execution-clients-messenger-tlg — record the "every observable action
  gets a bar" rule in their init plans; no steps here.
- hyperliquid-order-execution — trivial surface, nothing to bar.

## 3. Step table

Prerequisite for all verify commands: install core + SDK snapshots after any
core change (`mvn -B -ntp -f sdks/core/core/pom.xml install`,
`mvn -B -ntp -f sdks/infra-plane-integration-sdk/infra-plane-integration-sdk/pom.xml install`).

| id | title | repo path | target files | depends on | description | verification |
| --- | --- | --- | --- | --- | --- | --- |
| MDC-01 | Fix advance-at-top day-bar semantics | apps/market-data-collector | `processing/Processing.java:169`, `processing/IntegrityProcessing.java:267` | NONE | Move `advanceStep` after successful day completion; failed days use `advanceSkippedSteps` or equivalent | `cd apps/market-data-collector && mvn -B -ntp -f market-data-collector/pom.xml clean verify` |
| MDC-02 | Thread progress context through MDC handlers | apps/market-data-collector | `processing/handlers/{DataHandler,DateHandler}.java`, `processing/{ProcessingValidator,ArchiveContentValidator,IntegrityProcessing,Processing}.java`, `tools/{parsers/AggTradeBoundsDeriver,writers/DocumentWriteSupport}.java` | CORE-NESTED (API shape) | Add progress param/sink to all progress-unaware helpers; keep `ProcessingResult` contract | same as MDC-01 |
| MDC-03 | Load-path action bars | apps/market-data-collector | `DataHandler.java:139-348,487-661`, `DateHandler.java:~352-390`, `Processing.java:152-205` | MDC-02, CORE-NESTED | Child bars: archive download, zip/csv parse, frame merge, timestamp parse, JSON build, `placeDocsInBatches`, report write; short bar for pre-loop remote reads | same as MDC-01 + manual `$ load-binance-spot-market-data` run |
| MDC-04 | Integrity-path action bars | apps/market-data-collector | `IntegrityProcessing.java:255-708`, `ProcessingValidator.java:133-165`, `DataHandler.java:663-977`, `ArchiveContentValidator.java:165-257+` | MDC-02, CORE-NESTED | Child bars: fetch/validate, bounds derive, per-cluster fetch/validate/recover/compare/replace in `:377-495`, kline-phase stages `:524-687` | same as MDC-01 + manual `$ validate-integrity` run |
| MDC-05 | Progress dev-test coverage | apps/market-data-collector | `dev_tests/in_memory/{RecordingTerminalProgress,RecordingProgressController}.java`, `TerminalProgressSupportDevTest.java`, `IntegrityProgressDevTest.java` | MDC-03, MDC-04 | Extend recording doubles for nested sessions; assert bar start/advance/complete per action | `mvn -B -ntp -f market-data-collector/pom.xml test` (or repo's dev-test runner) |
| FE-01 | Thread progress through FE loader/handler chain | apps/feature-engine | `processing/handlers/{DataHandler,TargetMarketTypesLoader,WarmUpAssemblyHandler,BatchedComputationHandler,SchemaDocumentPersistence,RemoteServiceReportCoordinator}.java`, `additional_modules/loaders/raw_market_data/MarketDataLoader.java` | CORE-NESTED (API shape) | Progress param/sink plumbing alongside existing `SavedDocumentsProgressInt`/`BatchProcessingContext` | `cd apps/feature-engine && mvn -B -ntp -f feature-engine/pom.xml clean verify` |
| FE-02 | Market-data chunk fetch bars | apps/feature-engine | `MarketDataLoader.java:355-717` (kline `:436-495`, aggTrade `:622-717`) | FE-01, CORE-NESTED | Child bars per chunked remote fetch under the parse parent | same as FE-01 |
| FE-03 | Warm-up assembly day-loop bar | apps/feature-engine | `WarmUpAssemblyHandler.java:323`, call site `DataHandler.java:596-604` | FE-01, CORE-NESTED | Bar over warm-up days × market types | same as FE-01 |
| FE-04 | Batched-computation slice-loop bars | apps/feature-engine | `BatchedComputationHandler.java:497,829`, `DataHandler.java:709-855` | FE-01, CORE-NESTED | Bars for slice feed/compute/persist phases; preserve monotonic thread-safe updates under parallel day executor | same as FE-01 |
| FE-05 | Schema-sync + report-save bars | apps/feature-engine | `SchemaDocumentPersistence.java` (retry `:264`), `RemoteServiceReportCoordinator.java:943-1089`, call sites `DataHandler.java:921`, completion hook | FE-01, CORE-NESTED | Bars for schema sync retry loop and `markParsedSerialized` remote round-trips | same as FE-01 |
| FE-06 | `removeParsedFeatures` progress bar | apps/feature-engine | `processing/Processing.java:877-1025` (loop `:932-993`) | NONE | New top-level step bar over per-day cleanup; command has no active parent | same as FE-01 + manual `$ delete-parsed-features` run |
| FE-07 | Parallel-executor progress regression check | apps/feature-engine | `Processing.java:546-695`, `tools/progress/ParseSavedDocumentsProgress.java` | FE-02..FE-05 | Verify `STATE_LOCK` monotonic updates still hold with nested child bars under `BoundedDayExecutorInt` | same as FE-01 |
| QRE-01 | Per-chunk progress in KlineLoader/AggTradesLoader | apps/quant-research-engine | `tools/loaders/KlineLoader.java:159`, `tools/loaders/AggTradesLoader.java:79`, `tools/loaders/ChunkedFetchSupport.java:195-236` | CORE-NESTED (when parent active); confirm `null` was not deliberate | Pass real progress to `fetchDocsById` instead of `null`; chunk-granularity bars under `dataset-frames-load` | `cd apps/quant-research-engine/quant-research-engine && mvn -q clean compile` then dev tests per AGENTS.md |
| QRE-02 | Assess sequential-bar pre-pass UX | apps/quant-research-engine | `simulations/datasets/RemoteDatasetLoader.java:~290,566-617` | CORE-NESTED | Decide whether nested API should show load+feature phases concurrently; otherwise accept 50%-stall | compile + manual dataset-load run |
| QRE-03 | Artifact-writer flush loop assessment | apps/quant-research-engine | `simulations/.../AsyncSimulationArtifactWriter` (daemon) | ASSESS | Confirm daemon flush needs no bar | compile |
| RMDC-01 | Catch-up bar semantics decision | apps/runtime-market-data-collector | `processing/FrameScheduler.java:40-71,124-139,196,309`, `commands/collection/ForceCatchUpCommand.java` | ASSESS → CORE-NESTED | Decide per-catch-up-session bar vs per-frame ticks; keep realtime loop unbarred | `cd apps/runtime-market-data-collector && mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify` |
| RMDC-02 | Catch-up backlog progress bar | apps/runtime-market-data-collector | `FrameScheduler.java`, `ForceCatchUpCommand.java`, `processing/handlers/{MarketDataProcessing,PersistenceHandler}.java:39-119` | RMDC-01, CORE-NESTED | Session-scoped bar advanced per frame/trade batch during catch-up; per-frame fetch/persist loops advance it, not new bars | same as RMDC-01 + manual `$ force-catch-up` run |
| SDK-01 | Verify SDK needs no consumer work | sdks/infra-plane-integration-sdk | `main/L1AppStarter.java:47-95`, `tools/infra_plane/main/InfraPlaneAdapter.java` | NONE | Confirm audit verdict; record that callers own progress | `cd sdks/infra-plane-integration-sdk && mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify` |
| IP-01 | Verify infra-plane needs no server-side bars | apps/infra-plane | `additional_modules/L2AppStarterImpl.java:33-82`, `services/{Configs_Service,ServiceReports_Service}.java` | NONE | Confirm REST-scoped N+1 loops stay client-side concern | `cd apps/infra-plane && mvn -B -ntp -f infra-plane/pom.xml clean verify` |

## 4. Ordering and dependency notes

**Can proceed before the core nested API lands (`NONE` / sequential-first):**

- MDC-01 (advance-at-top fix) — pure bug fix, ship first; it is also required
  for correct bar semantics regardless of nesting.
- MDC-02 plumbing can start against today's
  `LxTerminalProgressControllerInt` + `LxTerminalProgressInt` — the signatures
  do not change when nesting lands; only the controller internals do.
- FE-06 (`removeParsedFeatures` bar) — standalone top-level bar.
- QRE-01 can land as sequential bars (complete each chunk bar before the
  next) under the existing controller, then upgrade to nested.
- RMDC-01 is a design decision step — do it early, it gates RMDC-02.
- SDK-01, IP-01, QRE-03 — verification/assessment, any time.

**Strictly need `CORE-NESTED` for the target UX:**

- MDC-03, MDC-04 — ~12 child bars per day cannot be sequential without
  severe flicker; also `hasActiveProgress` degrade
  (`TerminalProgressSupport.java:47-50`) silently drops every inner bar while
  the day bar is active, so sequential sub-bars are the only interim option.
- FE-02..FE-05 — same single-session ceiling; FE calls
  `startStepProgress` directly (`Processing.java:217`) and treats failure as
  cosmetic (`:222-226`).
- RMDC-02 — catch-up bar coexisting with bootstrap/other sessions.
- QRE-02 — concurrent load+feature phase visibility.

**Recommended order:** core nested API → MDC-01 + MDC-02 → MDC-03/04 →
FE-01..07 → QRE-01/02 → RMDC-01/02 → SDK/IP verification. MDC is the user's
concrete complaint and should not wait for FE/QRE polish.

**Cross-cutting:** promote the duplicated `TerminalProgressSupport` (MDC +
QRE identical copies) into core/SDK when the nested API lands rather than
adding a third copy (audit implication #5). Decide whether
`TerminalProgressCommandAdapter` becomes the adoption path for long
commands — currently dead code in production.

## 5. Risks and open questions

- **Single-session ceiling is the blocker**: every `hasActiveProgress`
  degrade site (MDC `TerminalProgressSupport.java:49`, QRE
  `TerminalProgressSupport.java:49`, FE `Processing.java:217-226`) silently
  drops inner bars until core nesting ships. Interim sequential bars are
  usable but flickery.
- **Bar granularity vs spam**: per-frame/per-trade bars in MDC integrity
  cluster loop and RMDC catch-up would flood the footer — plan aggregate
  per-cluster/per-batch bars with `advanceSteps`, not one bar per document.
- **Advance semantics on failure**: MDC-01 must decide whether a failed day
  counts as skipped or completed; affects `allDaysProcessed` outcome mapping
  to `complete/completeFailed`.
- **FE parallel executor**: nested child bars from worker threads must keep
  `ParseSavedDocumentsProgress.STATE_LOCK` monotonic guarantees; renderer
  thread-safety under `BoundedDayExecutorInt` needs a dedicated check (FE-07).
- **QRE `null` progress args** (`KlineLoader.java:159`,
  `AggTradesLoader.java:79`): deliberate or oversight? Confirm intent before
  changing — they may be intentionally silent under the batch bar.
- **RMDC daemon model**: bars assume bounded sessions; the 100 ms realtime
  loop must stay unbarred. Catch-up session lifecycle (start on
  `$ force-catch-up`, end on backlog drain) needs a defined owner — likely
  `ForceCatchUpCommand` or `FrameScheduler` session state.
- **infra-plane REST loops**: server-side chunked loops are not
  terminal-observable; do not add bars server-side (IP-01 confirms).
- **Logging regression risk**: nested sessions multiply footer/caption lease
  pressure on `ConsoleController` (`ACTIVE_FOOTER_OWNER` etc.) and
  `TransientProgressFooterController`'s single `INSTALLED_WRAPPER` guard —
  core section must preserve erase/redraw discipline so `LogOutput` and
  `System.out` logging keep working (mandate: logging must keep working
  equally well).
- **Version skew**: consumer builds pin `1.5.1-beta-01-SNAPSHOT`; core
  changes require `mvn install` of core then SDK before consumer verify
  commands pass.
