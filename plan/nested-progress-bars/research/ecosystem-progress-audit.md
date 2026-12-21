# Ecosystem terminal-progress audit — every repo under own/apps and own/sdks

## 1. Mandate and scope

Mandate: audit EVERY repo under `/home/main/Projects/Repositories/own/` (`apps/*`, `sdks/*`)
for terminal progress bar usage and gaps, to feed an all-repo adoption plan for
"every observable action gets its own progress bar, always, at every layer"
(nested bars desired; reference = feature-engine's per-saved-document step progress).

For each repo: (a) where `TerminalProgress`/`LxTerminalProgressInt`/
`TerminalProgressRunner`/`TerminalProgressCommandAdapter`/`TerminalProgressSupport`-
equivalent is used (`path:line`), (b) long-running operations with NO progress bar,
(c) per-action vs one coarse bar, (d) verdict OK / needs work / N/A.

Priority detail: market-data-collector `$ load-binance-*-market-data` and
`$ validate-integrity` traced end-to-end; feature-engine's model verified including
gaps inside its "correct" reference.

All paths below are absolute under `/home/main/Projects/Repositories/own/` or repo-relative
where stated. Maintenance status from `git log` (last non-doc commit).

## 2. Confirmed facts — core constraint that shapes everything

Core `TerminalProgressController` enforces **exactly one active progress session**:
`sdks/core/core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressController.java:19`
(`volatile TerminalProgress activeProgress`), gate at `:241-254` — a second
`startProgress`/`startStepProgress` while one is non-final returns
`ProcessingResult.error(LogStatus.WARNING, "...already active.")` and creates nothing.
`hasActiveProgress()` at `:195-198`, `fetchActiveState()` at `:201-211`.
There is no session stack, no parent/child, no way to enumerate sessions
(`interfaces/LxTerminalProgressControllerInt.java` exposes only 4 starters + 2 queries).

Consequence: **nested bars are impossible today**. Every consumer degrades silently:

- `apps/market-data-collector/.../tools/progress/TerminalProgressSupport.java:47-50` —
  `hasActiveProgress()` → returns null (no bar) for any nested/concurrent caller.
- `apps/quant-research-engine/.../tools/progress/TerminalProgressSupport.java:47-50` —
  identical copy of the same helper.
- feature-engine does NOT use a support helper; it calls
  `progressController.startStepProgress` directly
  (`apps/feature-engine/.../processing/Processing.java:217`) — a second bar would get an
  error result and the parse simply continues without progress (`:222-226` treats it as
  cosmetic). QRE instead passes the parent bar down explicitly:
  `WorkspaceRunService.runSimulation(request, LxTerminalProgressInt parentProgress)`
  (`apps/quant-research-engine/.../simulations/workspaces/WorkspaceRunService.java:151-157`)
  → `runner.setExternalProgress(parentProgress)` (`:374`) → `SimulationRunner` advances the
  caller-owned bar per candle instead of starting a nested one
  (`simulations/runners/SimulationRunner.java:143-146,261-262`). This "shared parent bar"
  is the current ecosystem workaround for nesting.

`TerminalProgressCommandAdapter` (`sdks/core/.../terminal/tools/TerminalProgressCommandAdapter.java`)
exists in core (interruptible command wrapper that runs a task on a worker thread with a
progress bar and join/interrupt handling, `:107-198`) but is **unused by any production
code** — only core tests reference it. feature-engine commands implement
`LxInterruptibleCommandInt` directly instead (e.g.
`apps/feature-engine/.../commands/processing/ParseBinanceMarketDataCommand.java:27`).

Core bootstrap already has a bar: `CoreBootstrapProgressController`
(`sdks/core/.../main/CoreBootstrapProgressController.java:16-17`, `PROGRESS_NAME =
"core-bootstrap"`, `TOTAL_STEPS = 13`), started from `CoreStarter.java:62-66`.

## 3. Per-repo audit

### sdks/core — VERDICT: OK (it IS the progress infrastructure)

- `tools/progress/TerminalProgressController.java` — single-session controller (see §2).
- `tools/progress/TerminalProgress.java` (1126 lines) — session: PERCENT/STEPS modes,
  `updatePercent/updateSteps/advanceStep/advanceSteps/advanceSkippedSteps/markInterrupted/
  complete*/fetchState`.
- `tools/progress/TerminalProgressRunner.java:64-111` — wraps a
  `LxTerminalProgressTaskInt` in a step bar with guaranteed finalization.
- `terminal/tools/TerminalProgressCommandAdapter.java` — interruptible command+bar
  wrapper; **defined but unused in production** (gap: adoption path for commands exists
  but nothing calls it).
- `tools/progress/{InteractiveTerminalProgressRenderer,PreTerminalProgressRenderer,
  SimpleTerminalProgressRenderer,TerminalProgressRendererResolver,TerminalProgressLineBuilder,
  TerminalProgressState,TerminalProgressStatus,TerminalProgressMode,
  TerminalProgressFinalMessageContext}.java` — renderers/resolution.
- `main/CoreBootstrapProgressController.java` — 13-step `core-bootstrap` bar.
- `main/CoreStarter.java:62`, `builders/ModuleBuilderController.java:152` —
  `initTerminalProgressController` wiring; `main/ModuleManager.java` —
  `get/setTerminalProgressController`.
- interfaces: `LxTerminalProgressInt`, `LxTerminalProgressControllerInt`,
  `LxTerminalProgressTaskInt`, `LxTerminalProgressRendererInt`,
  `LxTerminalProgressRendererResolverInt`, `LxTerminalProgressContextualCompletionInt`.
- Long-running ops without bars: none of its own — core is bootstrap/library only.
- **Needs work for this initiative**: multi-session/nested support must be added HERE
  (controller gate, renderers, footer ownership) — see sibling artifact
  `research/core-progress-internals.md` for the full internals + options A–D.

### sdks/infra-plane-integration-sdk — VERDICT: OK (library; L1 bootstrap bar only)

- `main/L1AppStarter.java:47-95` — `TerminalProgressRunner` `"l1-bootstrap"`, 6 steps,
  `advanceStep` per module (core startup, http client, infra-plane adapter, etc.).
- `tools/infra_plane/main/InfraPlaneAdapter.java` (600 lines) — thin remote-call facade
  (`fetchDocsById`, `placeDoc(s)`, `existDocsById`, `replaceDocs`); loops at `:171` are
  arg validation only. No bars — correct for a library; callers own progress.
- `tools/infra_plane/recovery/DocumentsRecover.java` — small stack-walk (`:58-78`), trivial.
- No other long-running loops. Consumers (MDC/FE/QRE) must supply progress; today they
  mostly don't (see below).

### sdks/market-data-sdk — VERDICT: N/A (pure library)

- `io.github.dp3510.market_data_sdk.*` — models + `MarketFrames*Tools` pure functions.
  No terminal, no I/O loops that a bar could observe. Progress is a consumer concern
  (feature-engine wraps these computations; its only bar is saved-documents).

### sdks/quant-sdk — VERDICT: N/A (pure library)

- `io.github.dp3510.quant_sdk.*` — `CompraisionEngine`, `HyperCubeTools`,
  `FeatureVectorTools`, `Generator`, models, `dev_tests/` runners. CPU libraries;
  dev_tests are not operator flows.

### sdks/custom-strategy-parser-01-sdk — VERDICT: N/A (library consumed by feature-engine)

- `exec/CustomStrategyFeaturesExec`, `tools/ComputationThreadPool.java` (parallel row
  compute), `interfaces/BatchedFeatureStrategyInt` etc. Strategy compute runs INSIDE
  feature-engine's day loop; any bar must come from the consumer (FE) — currently silent
  inside the day (see FE gaps).

### sdks/silver-bullet-strategy-parser-sdk — VERDICT: N/A (same as above)

- `processing/SilverBulletParser`, `handlers/*`, `exec/SilverBulletFeaturesExec` —
  per-frame strategy compute library; no terminal surface.

### sdks/hyperliquid-java-sdk — VERDICT: N/A

- `Main.java` (522 lines) is a signing/demo `main`, adapters/encoders/wallets — library.
  No long-running batch ops.

### sdks/core-test-layer — VERDICT: N/A

- `io.github.dp3510.core_test.Main` — test harness for core; no production surface.

### apps/infra-plane — VERDICT: OK-ish (bootstrap bar; minor unbarred loops)

- `additional_modules/L2AppStarterImpl.java:33-82` — `TerminalProgressRunner`
  `"l2-bootstrap"`, 4 steps (env data, env secrets, remote secrets, command setter).
- Spring REST service (`controllers/*`, `services/*`, `repositories/*`). Server-side
  chunked Mongo loops in `repositories/implementations/Universal_RepositoryImpl.java`
  (`:80-96,155,214-220,274-290,348` — batched find/aggregate per id-range) are request-
  scoped and not terminal-observable; bars belong to the calling app.
- Minor gaps: `services/Configs_Service.java:142`,
  `services/ServiceReports_Service.java:144` (and siblings) `fetchOwnedList` do N+1
  per-id `QuickEntitiesAccess.fetch*` remote/DB reads — slow with many owned entities,
  no progress (but these are REST calls; a bar only makes sense if invoked from the
  infra-plane terminal commands, which currently don't expose them).
- Purge commands (`commands/additional/entities/purge/PurgeSaved*Command.java`) call
  `deleteAll()` — single-shot, fine without a bar.

### apps/feature-engine — VERDICT: needs work (reference model, but big silent interior)

Model confirmed: ONE step-progress bar per parse invocation, steps = expected saved
feature documents.

- `processing/Processing.java:165-227` — `parseProgress` started via
  `ModuleManager.getTerminalProgressController().startStepProgress("feature-engine-parse",
  totalSavedDocumentSteps, ...)` at `:217-221`; `ParseSavedDocumentsProgress` allocates a
  per-day step range = minute-candles × selected strategies (`countDayExpectedDocuments`
  `:471-517`); `completeDayRange` tops up skipped/failed days (`:523-539`).
- `tools/progress/ParseSavedDocumentsProgress.java` — thread-safe monotonic reporter:
  per-day `SavedDocumentsProgressInt.dayReporter(dayIndex)` (`:59-102`), shared STATE_LOCK,
  clamped per-day ranges, `completeDayRange` (`:109-124`). Parallel-safe across the bounded
  day executor.
- Report sites: `FeaturePersistence.java:370`,
  `IncrementalFeaturePersistenceSession.java:410` — `reportSavedDocuments(n)` after each
  synchronized batch. BatchedComputationHandler receives the sink via
  `BatchedComputationInt` (`interfaces/BatchedComputationInt.java:50`) and
  `DataHandler.BatchProcessingContext` (`DataHandler.java:360-362,466`).
- Completion: `complete()/completeInterrupted()/completeFailed()` at
  `Processing.java:298-312,346-360`.
- Bootstrap: `additional_modules/main/L2AppStarter.java:89-115` —
  `TerminalProgressRunner` `"l2-bootstrap"`, 7 steps, `advanceL2BootstrapProgress` per
  phase (`:227-242`).

**Silent interior (the real gaps even in the "correct" reference):**

- `DataHandler.processingInternal` (`processing/handlers/DataHandler.java:292-528`):
  - `targetMarketTypesLoader.loadTargetMarketTypes` (`:375-381`) →
    `TargetMarketTypesLoader.loadTargetMarketTypes` (`processing/handlers/
    TargetMarketTypesLoader.java:181+`) → per-market-type remote loads →
    `MarketDataLoader.loadValidatedMarketFrame` (`additional_modules/loaders/raw_market_data/
    MarketDataLoader.java:355+`) which does **chunked remote fetches**: kline chunks
    `:436-495`, aggTrade id expansion + chunked fetch `:622-717`. ALL silent — no
    progress parameter anywhere in the loader chain.
  - Warm-up assembly: `warmUpAssemblyHandler.assembleWarmUpInput`
    (`DataHandler.java:596-604`) → `WarmUpAssemblyHandler.java:323` loops warm-up days ×
    market types loading remote docs — silent.
  - Strategy compute: legacy path `module.getExec().parse` (`:656`); batched path
    `processBatchedStrategy` (`:709-855`) → `BatchedComputationHandler` slice loop
    (`processing/handlers/BatchedComputationHandler.java:497` `sliceStart +=
    targetDayFeedMinutes`, warm-up slices `:829`) — per-slice market-data fetch +
    per-minute compute + incremental persist — ALL silent except the saved-doc counter.
  - Schema sync: `synchronizeStrategySchema` → `SchemaDocumentPersistence.
    synchronizeSchema` (`DataHandler.java:921`) — retry loop `:264`, silent.
  - Report save: `completionHook.processing` → `RemoteServiceReportCoordinator`
    (`processing/handlers/RemoteServiceReportCoordinator.java`) — `markParsedSerialized`
    retry loop `:943-1089` with fetch/merge/serialize/replace/verify remote round-trips —
    silent.
- `Processing.removeParsedFeatures` (`Processing.java:877-1025`) — `$ delete-parsed-features`
  per-day cleanup loop (`:932-993` → `AffectedStrategyFeatureDayCleanup`) has **NO progress
  bar at all** (no `LxTerminalProgressInt` in the method).
- `RemoteConfigurationsSetter.java:78-83` — per-shared-config remote fetches on reload —
  small, silent (fine).
- Per-day loop itself (`Processing.java:238-293`) has no day-granularity bar either — the
  single bar IS the whole run measured in saved docs; days with zero expected docs
  contribute nothing until `completeDayRange` tops them up at day end.
- Parallel path: `dispatchDaysInParallel` (`:546-695`) shares the same reporter — good —
  but all inner stages remain silent.

### apps/market-data-collector — VERDICT: needs work (the user's concrete complaint)

Commands: `$ load-binance-{spot,usdm,coinm}-market-data` → `LoadBinanceMarketDataCommand`
→ `Processing.processing(...)` (`processing/Processing.java:125-133`);
`$ validate-integrity` → `ValidateIntegrityCommand` → `IntegrityProcessing.processing(...)`
(`processing/IntegrityProcessing.java:205-212`). Registered in
`additional_modules/setters/L2CommandSetter.java:31-35`.

**`$ load-binance-*-market-data` end-to-end (`Processing.processingWithResult`,
`processing/Processing.java:135-222`):**

- ONE coarse bar: `"market-data-collection"`, `totalSteps = dates.length`
  (`TerminalProgressSupport.tryStartStepProgress` `:162-165`).
- Per-day loop `:168-206`. **`advanceStep` is called at the TOP of each iteration
  (`:169`) — before the day's work — so the bar counts days *started*, not finished;
  it hits 100% when the last day begins.** Same pattern in IntegrityProcessing `:267`.
- Silent stages inside each day (all in `DataHandler.processing`,
  `processing/handlers/DataHandler.java:139-175`):
  1. `fetchAndParseKlines` (`:189-242`): daily archive HTTP GET
     `fetchKlinesDayArchive` (`:201`, adapter `BinanceArchiveAdapter`), monthly fallback
     `:214`; `parseKlinesArchive` (`:487-525`): zip open `BinanceRespopnseZipParser.parse`,
     csv extract `parseCsv`, `BinanceKlineScvParser.parse` — **download, unzip, CSV parse
     all silent**.
  2. `fetchAndParseAggTrades` (`:244-302`): same shape — daily/monthly archive download +
     `parseAggTradesArchive` (`:527-564`) zip/csv/`BinanceAggTradeCsvParser.parse` —
     **silent**. `openAggTradesClusters` variant (`:304-348`) used by integrity.
  3. `MarketFrameParser.parse` merge/sort (`:162-163`) — silent.
  4. Back in `Processing`: `dateHandler.parseAllTimeStampsIntoMicroSecond`
     (`Processing.java:188-189`; impl `DateHandler.java:~352-370`, per-frame × per-aggTrade
     loops) — silent.
  5. `dataHandler.saveMarketData` (`Processing.java:197`; `DataHandler.java:598-661`):
     per-frame `KlineJsonParser`/`AggTradesJsonParser` (`:625-645`), then
     `DocumentWriteSupport.placeDocsInBatches` ×2 (`:648-656`;
     `tools/writers/DocumentWriteSupport.java:64-95` batched `adapter.placeDocs`) —
     **silent**.
  6. `dateHandler.updateRemoteServiceReport` (`Processing.java:205`; `DateHandler.java:379+`)
     — remote report write per day — silent.
  7. Pre-loop: `dataHandler.tryToUpdateCollectedAssetsDatesMap` (`Processing.java:152`)
     and `dateHandler.getDateRange` (`:154`) run BEFORE the bar starts — silent.
- Recovery paths `recoverKlines` (`DataHandler.java:663-738`) and
  `recoverAggTradesCluster` (`:740-819`) do batched `adapter.placeDocs` with MESSAGE
  logs but no bar (used by integrity, see below).
- `fetchDocsInBatches` (`DataHandler.java:916-977`) — batched `fetchDocsById`, silent;
  backs `fetchKlinesDocs`/`fetchAggTradesDocs` (`:824-862`).

**`$ validate-integrity` end-to-end (`IntegrityProcessing.processingWithResult`,
`IntegrityProcessing.java:205-708`):**

- ONE coarse bar: `"integrity-validation"`, `totalSteps = dates.length` (`:255-258`).
- Per-day loop `:266-688`, `advanceStep` at top (`:267`) — same started-not-finished issue.
- Silent stages per day:
  1. `dataHandler.fetchKlines` (`:277-284`) — full archive download+parse (as above).
  2. `validator.validateKlines`/`validateAggTrades` (`ProcessingValidator.java:95-160`) —
     `validateIdsInBatches` loop `:133-165` of batched `adapter.existDocsById` remote
     calls — silent.
  3. `aggTradeBoundsDeriver.begin/addCluster` (`:338,391`; `tools/parsers/
     AggTradeBoundsDeriver.java`) — per-cluster CPU bucketing — silent.
  4. `dataHandler.openAggTradesClusters` (`:349-350`) — archive download + zip/csv open —
     silent.
  5. **Cluster while-loop `:377-495`** — per cluster: `clusterParser.fetchNextCluster`
     (CSV stream parse), `validateAggTrades` (batched exist), `recoverAggTradesCluster`
     (batched place), `fetchAggTradesDocs` (batched fetch), `contentValidator.
     compareAggTrades` (`ArchiveContentValidator.java:211+`), `replaceAggTradesDocs`
     (batched replace) — a long streaming loop with MANY observable actions, ALL silent.
  6. Kline phase `:524-687`: `getAggTradeBounds`, `recoverKlines` (batched place
     `DataHandler.java:692-731`), `fetchKlinesDocs` (batched fetch),
     `contentValidator.compareKlinesDay`/`checkBoundsDisjointness`
     (`ArchiveContentValidator.java:165,257+` — per-document CPU compare),
     `replaceKlinesDocs` (batched replace `DataHandler.java:864-888`),
     `dateHandler.updateRemoteServiceRepairedReport` (`:687`) — ALL silent.
- `TerminalProgressSupport.hasActiveProgress` single-bar degradation
  (`tools/progress/TerminalProgressSupport.java:47-50`): ANY inner bar added inside
  `DataHandler`/`IntegrityProcessing` today would silently no-op while the day bar is
  active — nested bars require the core extension first (sibling artifact
  `core-progress-internals.md`), or sequential sub-bars (complete inner bar before
  continuing) which the current single-session controller DOES allow.
- Dev-test doubles exist: `dev_tests/in_memory/RecordingTerminalProgress.java`,
  `RecordingProgressController.java`, `TerminalProgressSupportDevTest.java`,
  `IntegrityProgressDevTest.java` — useful harness for adoption.

### apps/quant-research-engine — VERDICT: OK (most mature per-action coverage; residual gaps)

`tools/progress/TerminalProgressSupport.java` — identical helper to MDC's
(`hasActiveProgress` degrade at `:47-50`). Bars found:

- `additional_modules/main/L2AppStarter.java` — `"l2-bootstrap"` 6 steps.
- `tools/loaders/FeaturesLoader.java:223-231,299-303` — `"features-load"` per chunk
  (`advanceSteps`/`advanceStep` via `ChunkedFetchSupport`).
- `tools/loaders/ChunkedFetchSupport.java:195-236` — shared chunked-fetch progress
  plumbing (`fetchDocsById(..., LxTerminalProgressInt progress, boolean advanceByItems)`).
- `simulations/datasets/RemoteDatasetLoader.java:566-617` — `"dataset-frames-load"`
  per fetched batch; `RemoteDatasetSliceProvider.java:143-212` —
  `"dataset-slice-load"`.
- `simulations/runners/SimulationRunner.java` — `"simulation-run"` per candle
  (`:133-146`), or caller-owned `externalProgress` (`WorkspaceRunService.java:151-157,374`;
  `SimulationRunner.java:143-146,261-262`) — the nested-bar workaround.
- `simulations/runners/ParallelSimulationRunner.java` — `"parallel-simulations"` per frame.
- `research/handlers/{ExtremumDetector,OptimizationHandler,ValidationHandler}.java` —
  `"extremum-detection"`, `"optimization-search"`, `"validation-run"` step bars.
- `simulations/workspaces/WorkspaceService.java:351-424,445-481` —
  `"workspace-inspect-load"`, `"workspace-list-load"`.
- `simulations/storage/repositories/{CandidatesRepository,ArtifactsRepository,
  EventsRepository,OwnRemoteReportRepository}.java` — `"candidates-load"`,
  `"artifact-chunks-load"`, `"artifact-positions-load"`, `"engine-events-load"`,
  `"own-report-update"`.
- `additional_modules/setters/{RemoteConfigurationsSetter,RemoteReportSetter}.java` —
  `"remote-configs-load"`, `"remote-report-load"`, `"remote-reports-load"`.

Residual gaps:

- `tools/loaders/KlineLoader.java:159` and `AggTradesLoader.java:79` call
  `ChunkedFetchSupport.fetchDocsById(..., null)` — inner chunk fetches are silent;
  covered only coarsely by the outer `"dataset-frames-load"` batch bar
  (`RemoteDatasetLoader.java:594-603` advances per batch, not per chunk). Acceptable
  under single-bar, but per-chunk granularity is lost.
- `RemoteDatasetLoader.java:~290` comment admits bars "sit at 50% for the whole
  pre-pass" — sequential bars can't show concurrent load+feature phases.
- Any dataset load invoked while a parent bar is active (e.g., inside a run or batch)
  degrades to no bar via `hasActiveProgress` — same single-session ceiling.
- Background `AsyncSimulationArtifactWriter` flush loop — daemon, no bar (probably fine).

### apps/runtime-market-data-collector — VERDICT: needs work (real code, daemon + catch-up)

- 89 java files; actively developed (last code commit "Added terminal progress tracking
  to L2 bootstrap" 2026-12-12).
- `additional_modules/main/L2AppStarter.java:47-82` — `TerminalProgressRunner`
  `"l2-bootstrap"`, 5 steps. **Only progress in the repo.**
- Long-running unbarred operations:
  - `processing/FrameScheduler.java` — daemon `processOnce` loop (`:124-139`), per-asset
    catch-up backlog: `catchUpExecutor` (`:40,70-71,196`), pending-minute enqueue loop
    (`:309` `while (minute <= lastClosedMinute && assetState.enqueuePendingMinute(minute))`).
    `$ force-catch-up` (`commands/collection/ForceCatchUpCommand.java`) triggers backlog
    processing with NO progress — a multi-hour catch-up shows nothing.
  - `processing/handlers/MarketDataProcessing.java:39-110` — per-frame kline+aggTrade
    remote fetches; `PersistenceHandler.java:85-119` — per-trade `placeDocumentDuplicateSafe`
    remote writes (`:102-112` loop) — per-minute observable actions, silent.
  - These are continuous/daemon flows; a bar model needs thought (per-catch-up-session
    bar vs per-frame spam) — flag for planners.

### apps/binance-data-collector — VERDICT: N/A (legacy predecessor of runtime-market-data-collector)

- 22 java files, old `binance_data_collector` package + old `core.tools.*` imports;
  last real commit 2026-07-11 ("Refactor"), only README commits since.
- `processing/Processing.java:46-52` infinite `while (IS_APP_ACTIVE)` realtime loop;
  `ProcessingController.java:12,24` while-loops. No progress infrastructure at all.
- Legacy realtime collector superseded by runtime-market-data-collector; adopt only if
  revived — otherwise exclude.

### apps/console-controller — VERDICT: N/A (legacy prototype)

- `com.example` Spring Boot operator console (`ConsoleController.java`,
  `commands/{StartCommand,ShowAppsCommand,...}`); last real commit 2026-03-05.
  Interactive command loop `for(;true;)` at `ConsoleController.java:53` — not a
  DP-3510-style app; no progress surface.

### apps/hyperliquid-order-execution — VERDICT: N/A (thin, minimal surface)

- 9 java files; last substantive change 2026-11-30 (PR merge).
- `additional_modules/main/L2ApplicationStarter.java`, single command
  `commands/exchange/AllMidsCommand.java`, `adapters/HyperliquidAdapter.java` (121 lines,
  no loops). No long-running batch ops; no bootstrap bar either (doesn't use
  TerminalProgressRunner) — trivial app, nothing to bar.

### apps/network-controller — VERDICT: N/A (scaffold, no code)

- 0 java files; `plan/network-controller-init/` research docs only; initial commit
  2026-12-08. When implemented it will need the standard bootstrap bar + per-action bars.

### apps/runtime-decision-engine — VERDICT: N/A (scaffold, no code)

- 0 java files; `plan/decision-engine-impl/` docs only; initial commit 2026-12-04.

### apps/runtime-exchanges-order-messenger — VERDICT: N/A (scaffold, no code)

- 0 java files; README/expl docs only; initial commit 2026-12-04.

### apps/runtime-feature-engine — VERDICT: N/A (scaffold, no code)

- 0 java files; `plan/runtime-feature-engine-init/` docs only; initial commit 2026-12-04.
  When implemented it will presumably wrap feature-engine — inherit its progress model.

### apps/order-execution-clients-messenger-tlg — VERDICT: N/A (scaffold, no code)

- 0 java files; `plan/telegram-client-notifications/` docs only; initial commit
  2026-12-04.

### apps/orch — NOT AUDITED

- Prohibited by mandate (never read orch/). Presumably the orchestration mailbox, not a
  runtime app.

## 4. Summary table

| Repo | Progress infra used | Per-action or coarse | Long ops without bars | Verdict |
|---|---|---|---|---|
| sdks/core | Controller/Runner/Adapter/Renderers/bootstrap bar | infra | none of its own | OK — must gain multi-session support |
| sdks/infra-plane-integration-sdk | L1 bootstrap bar (6 steps) | coarse | none (library) | OK |
| sdks/market-data-sdk | none | — | none (library) | N/A |
| sdks/quant-sdk | none | — | none (library) | N/A |
| sdks/custom-strategy-parser-01-sdk | none | — | compute inside FE (consumer-side) | N/A |
| sdks/silver-bullet-strategy-parser-sdk | none | — | compute inside FE (consumer-side) | N/A |
| sdks/hyperliquid-java-sdk | none | — | none | N/A |
| sdks/core-test-layer | none | — | test harness | N/A |
| apps/infra-plane | L2 bootstrap bar (4 steps) | coarse | fetchOwnedList N+1 loops (REST-scoped) | OK-ish |
| apps/feature-engine | l2-bootstrap 7 steps + feature-engine-parse saved-docs bar | one coarse cosmetic bar over everything | market-data chunked loads, warm-up, slice feed/compute, schema sync, report save, delete-parsed-features (no bar at all) | needs work |
| apps/market-data-collector | market-data-collection + integrity-validation day bars | one coarse day bar each | archive download/unzip/csv-parse, frame merge, timestamp parse, json parse, batched doc place/fetch/replace, per-cluster validate/compare/repair, remote report writes | needs work |
| apps/quant-research-engine | ~15 named bars across loaders/runners/research/repos/setters | per-action (batch/chunk/frame granularity) | inner chunk fetches pass null progress; parent-active degradation | OK (reference #2) |
| apps/runtime-market-data-collector | l2-bootstrap 5 steps only | coarse | frame scheduler catch-up backlog, per-frame fetch/persist loops | needs work |
| apps/binance-data-collector | none | — | realtime while-loop | N/A legacy |
| apps/console-controller | none | — | command loop | N/A legacy |
| apps/hyperliquid-order-execution | none | — | none | N/A |
| apps/network-controller | no code | — | — | N/A scaffold |
| apps/runtime-decision-engine | no code | — | — | N/A scaffold |
| apps/runtime-exchanges-order-messenger | no code | — | — | N/A scaffold |
| apps/runtime-feature-engine | no code | — | — | N/A scaffold |
| apps/order-execution-clients-messenger-tlg | no code | — | — | N/A scaffold |

## 5. Implementation implications for planners

1. **Core first**: nested bars are impossible until `TerminalProgressController`
   supports multiple live sessions (stack or map of sessions + renderer that draws
   parent+child). Sibling artifact `research/core-progress-internals.md` documents the
   single-session gate (`TerminalProgressController.java:19,241-254`), the render-lock/
   footer ownership, and extension options A–D. Until then, consumers can only do
   SEQUENTIAL bars (complete inner before outer continues) or the QRE
   `externalProgress`/shared-bar pattern.
2. **MDC adoption shape** (biggest win): keep `"market-data-collection"`/`"integrity-
   validation"` as parent day bars; add child bars for: archive download per file,
   zip/csv parse, kline/aggTrade CSV→model parse, MarketFrame merge, timestamp parse,
   JSON doc build, `placeDocsInBatches`/`fetchDocsInBatches`/`replaceDocsInBatches`,
   per-cluster validate/compare/repair in the integrity while-loop, per-day report
   write. Requires threading an `LxTerminalProgressInt` (or a progress-sink interface
   like FE's `SavedDocumentsProgressInt`) through `DataHandler`, `DateHandler`,
   `ProcessingValidator`, `ArchiveContentValidator`, `AggTradeBoundsDeriver`,
   `DocumentWriteSupport` — all currently progress-unaware.
3. **Fix the advance-at-top bug**: `Processing.java:169` and `IntegrityProcessing.java:267`
   advance the day bar BEFORE the day's work; move `advanceStep` to after successful
   day completion (or split into per-stage steps) so the bar reflects finished work.
4. **FE adoption shape**: keep `feature-engine-parse` as cosmetic parent; add real bars
   for `TargetMarketTypesLoader`/`MarketDataLoader` chunked fetches (kline chunks
   `MarketDataLoader.java:436`, aggTrade chunks `:622`), warm-up day loop
   (`WarmUpAssemblyHandler.java:323`), `BatchedComputationHandler` slice loop (`:497`),
   schema sync, report coordinator retry loop, and a bar for `removeParsedFeatures`
   (`Processing.java:932-993`) which currently has none. Reuse the
   `SavedDocumentsProgressInt`-style sink or QRE's `ChunkedFetchSupport` progress param.
5. **Copy the helpers, don't reinvent**: `TerminalProgressSupport` exists in TWO
   identical copies (MDC + QRE). A third copy should NOT be made — promote it into
   core/SDK (or a shared tools package) when touching these repos; it already encodes
   the cosmetic/null-safe/hasActiveProgress-degrade contract.
6. **`TerminalProgressCommandAdapter` is dead code** — either adopt it for
   interruptible long commands (MDC load/validate, FE parse/delete) or remove it;
   planners should decide whether command-level interruption+progress wrapping is the
   intended adoption path.
7. **runtime-market-data-collector**: decide bar semantics for daemon catch-up
   (per-session backlog bar vs per-minute ticks) before implementing.
8. **Scaffold repos** (network-controller, runtime-decision-engine,
   runtime-exchanges-order-messenger, runtime-feature-engine,
   order-execution-clients-messenger-tlg): no code yet — record the "every observable
   action gets a bar" rule in their init plans so first implementation includes it.
9. **Legacy repos** (binance-data-collector, console-controller): exclude from
   adoption; note as superseded.

## 6. Contradictions, risks, open questions

- **Single-session ceiling vs "nested bars always"**: the user rule demands nested
  bars; core forbids them. This is THE blocking design decision — see
  `core-progress-internals.md` §3 options. Every `hasActiveProgress` degrade site
  (MDC `TerminalProgressSupport.java:49`, QRE `TerminalProgressSupport.java:49`,
  FE `Processing.java:217-226`) silently drops inner bars today.
- **FE's bar is cosmetic-by-saved-docs**, not by real work: a day whose strategies
  produce zero docs still "completes" via `completeDayRange`; conversely a long
  market-data load phase shows ZERO progress until the first doc syncs. The
  "reference" is itself a coarse proxy — planners should not copy its granularity,
  only its plumbing.
- **Advance-at-top semantics** in MDC (`Processing.java:169`,
  `IntegrityProcessing.java:267`) make the existing day bars over-report completion;
  whether to fix as part of adoption or keep for compatibility is an open question.
- **Parallel day executor in FE** (`Processing.java:546-695`): progress updates from
  worker threads already rely on `ParseSavedDocumentsProgress.STATE_LOCK`
  (`ParseSavedDocumentsProgress.java:24,135`) — any nested-bar design must preserve
  monotonic thread-safe updates under `BoundedDayExecutorInt` parallelism.
- **QRE `null` progress args** (`KlineLoader.java:159`, `AggTradesLoader.java:79`):
  deliberate or oversight? They sit under the outer batch bar, but per-chunk
  granularity is lost — confirm intent before "fixing".
- **infra-plane REST loops** (`fetchOwnedList` N+1): bars are a terminal concept;
  infra-plane serves HTTP. Decide whether these need client-side progress only.
- **Maintenance status** (git log): actively developed — core, infra-plane,
  infra-plane-integration-sdk, feature-engine, market-data-collector,
  quant-research-engine, runtime-market-data-collector, custom-strategy-parser-01-sdk.
  Scaffold-only (0 java) — network-controller, runtime-decision-engine,
  runtime-exchanges-order-messenger, runtime-feature-engine,
  order-execution-clients-messenger-tlg. Legacy/stale — binance-data-collector
  (last code 2026-07-11), console-controller (2026-03-05). Library-only —
  market-data-sdk, quant-sdk, silver-bullet-strategy-parser-sdk,
  hyperliquid-java-sdk, core-test-layer. Small active — hyperliquid-order-execution.

## 7. Sources inspected

- `sdks/core/core/src/main/java/io/github/dp3510/core/tools/progress/` — all files;
  `terminal/tools/TerminalProgressCommandAdapter.java`;
  `main/{CoreStarter,CoreBootstrapProgressController,ModuleManager}.java`;
  `builders/ModuleBuilderController.java`; `interfaces/LxTerminalProgress*.java`.
- `sdks/infra-plane-integration-sdk/.../main/L1AppStarter.java`;
  `tools/infra_plane/main/InfraPlaneAdapter.java`;
  `tools/infra_plane/recovery/DocumentsRecover.java`.
- `apps/feature-engine/feature-engine/src/main/java/io/github/dp3510/feature_engine/` —
  `processing/Processing.java` (full), `processing/handlers/{DataHandler,
  TargetMarketTypesLoader,WarmUpAssemblyHandler,BatchedComputationHandler,
  RemoteServiceReportCoordinator,FeaturePersistence,
  IncrementalFeaturePersistenceSession,SchemaDocumentPersistence}.java` (targeted),
  `tools/progress/ParseSavedDocumentsProgress.java`, `interfaces/SavedDocumentsProgressInt.java`,
  `additional_modules/{main/L2AppStarter,loaders/raw_market_data/*,setters/*,commands/*}`.
- `apps/market-data-collector/market-data-collector/src/main/java/io/github/dp3510/
  market_data_collector/` — `processing/{Processing,IntegrityProcessing}.java` (full),
  `processing/handlers/{DataHandler,DateHandler}.java`, `processing/ProcessingValidator.java`,
  `processing/ArchiveContentValidator.java`, `tools/parsers/AggTradeBoundsDeriver.java`,
  `tools/writers/DocumentWriteSupport.java`, `tools/progress/TerminalProgressSupport.java`,
  `additional_modules/{commands,setters}/*`.
- `apps/quant-research-engine/quant-research-engine/src/main/java/io/github/dp3510/
  quant_research_engine/` — `tools/progress/TerminalProgressSupport.java`,
  `tools/loaders/{ChunkedFetchSupport,FeaturesLoader,KlineLoader,AggTradesLoader}.java`,
  `simulations/{datasets,runners,workspaces,storage/repositories}/*` (targeted),
  `research/handlers/*`, `additional_modules/{main,setters}/*`.
- `apps/infra-plane/infra-plane/src/main/java/io/github/dp3510/infra_plane/` —
  `additional_modules/L2AppStarterImpl.java`, `services/*`,
  `repositories/implementations/Universal_RepositoryImpl.java` (targeted).
- `apps/runtime-market-data-collector/.../{processing/FrameScheduler,
  processing/handlers/{MarketDataProcessing,PersistenceHandler},
  additional_modules/{main/L2AppStarter,commands/collection/ForceCatchUpCommand}}.java`.
- `apps/{binance-data-collector,console-controller,hyperliquid-order-execution,
  network-controller,runtime-decision-engine,runtime-exchanges-order-messenger,
  runtime-feature-engine,order-execution-clients-messenger-tlg}` — structure +
  git-log survey only (no progress code present / no code).
- `sdks/{market-data-sdk,quant-sdk,custom-strategy-parser-01-sdk,
  silver-bullet-strategy-parser-sdk,hyperliquid-java-sdk,core-test-layer}` — package
  survey only (libraries).
- `git log` per repo for maintenance status.
