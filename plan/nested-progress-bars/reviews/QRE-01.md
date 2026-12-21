# Review — QRE-01: Per-chunk progress in KlineLoader/AggTradesLoader

**Verdict: APPROVED**

Reviewer re-verified every claim independently; compile clean, all 29 dev
tests green (`NEXT_GEN_*_DEV_TEST_OK` ×29, exit 0).

## Findings

1. **Diff scope is exactly as reported.** `git status`/`git diff` show only
   the three claimed files modified:
   `tools/loaders/KlineLoader.java`, `tools/loaders/AggTradesLoader.java`,
   `tools/progress/TerminalProgressSupport.java`. `ChunkedFetchSupport.java`
   untouched — confirmed it already exposes
   `fetchDocsById(..., LxTerminalProgressInt, boolean advanceByItems)`
   (`ChunkedFetchSupport.java:198-249`) and `countChunks` (`:252-266`).

2. **`hasActiveProgress()` removal — the behavioral delta — is safe.** Core
   `1.5.1-beta-01` semantics verified in
   `core/tools/progress/TerminalProgressController.java:341-345`: a plain
   `startStepProgress` with `parentProgress == null` attaches to the
   innermost live session, so suppression removal turns former silent skips
   into nested child bars, never errors. Audited **all 22
   `tryStartStepProgress` call sites** in QRE: every one is a bounded,
   real operation started at method top-level — none sits inside a
   per-item/per-frame loop. Worst-case nesting sources:
   - `ParallelAssetDetection` → per-asset `ExtremumDetector.detect`
     (`IdealSearchHandler.java:531`) — concurrent bars bounded by the
     configured thread count, sequential siblings otherwise.
   - `RemoteDatasetSliceProvider` `dataset-slice-load`/`features-load`
     (`:175`, `:290`) and `RemoteDatasetLoader` `dataset-frames-load`/
     `features-load` (`:624`, `:235`) — one bar per batch/pair, each
     completes before the next starts; previously these were fully silent
     whenever a run bar was live. This is the intended "every observable
     action gets a bar" semantic, and the composite display caps visible
     rows at `MAX_VISIBLE_PROGRESS_ROWS = 8` with `… +N more` collapse
     (`TerminalProgressDisplayController.java:28,385-390`).
   - `simulation-run` fallback (`SimulationRunner.java:143-145`) only fires
     when `externalProgress == null`; all batch callers pass the aggregate
     bar (`WorkspaceRunService.java:374`, `ParallelSimulationRunner.java:106`),
     standalone commands have no live parent. No per-simulation bar storm.
   - Repo loads (`candidates-load`, `artifact-*-load`, `engine-events-load`)
     and `own-report-update` are per-command/per-analysis-call, sequential.
   No caller relied on suppression to avoid nesting; no bar-spam vector
   found.

3. **New bars' guard/finalize logic is correct.** Both loaders mirror
   `FeaturesLoader.loadManyById`/`loadStatementsByIds` exactly:
   `countChunks(ids.size(), fetchChunkSize) > 1` gate, `totalSteps =
   ids.size()`, `advanceByItems=true` advances `end - start` per chunk so
   steps sum exactly to `totalSteps` (`ChunkedFetchSupport.java:233-234`),
   `progressOutcome` defaults `OUTCOME_FAILED`, set `OUTCOME_COMPLETED`
   only after fetch success, `finishProgress` in `finally` — null-safe.
   Early returns (`ids.size()==0`, validation, `chunkedFetch == null`)
   either precede bar start or finalize FAILED correctly.

4. **"Unreachable on current paths" claim verified, acceptable.**
   `NextGenCommandSupport.java:515-518` passes
   `QRE_DATASET_FRAMES_BATCH_SIZE` as `batchSize` to every
   `loadDataset` call; `KlineLoader.resolveFetchChunkSize` reads the same
   config (`KlineLoader.java:191`), so `batchCount <= chunkSize` →
   `countChunks == 1`. `MarketFrameLoader.loadAggTrades` batches by
   `QRE_DATASET_AGG_TRADES_BATCH_SIZE` (`MarketFrameLoader.java:225-237`)
   = `AggTradesLoader.resolveFetchChunkSize` (`AggTradesLoader.java:136`).
   The bars are forward-safe insurance for oversized id sources — same
   pattern `features-load` already uses. Dead-today code is justified;
   the alternative (threading parent progress) would double-advance the
   parent bar's accounting, as the report argues.

5. **DP-3510 style: PASS.** Import sections ordered (`// core` before
   `// sdk`/`// own`), `// cosmetic progress:` step comments, one-param-
   per-line signatures untouched, `ProcessingResult` contract preserved,
   `finally`-finalize idiom identical to `FeaturesLoader`. No streams,
   lambdas, or new misspellings introduced.

6. **Verification re-run.** `mvn -q clean compile` clean (426 files);
   `RunAllDevTests` → 29 `*_DEV_TEST_OK`, exit 0. Note: my first dev-test
   invocation crashed with `NoClassDefFoundError` on
   `NextGenGracefulStopResearchResumeDevTest` because the earlier
   `-q clean compile` had not materialized all classes; a full
   `mvn clean compile` (BUILD SUCCESS, 426 sources) fixed it — environmental,
   not related to this change.

## Non-blocking observations

- `progressOutcome = OUTCOME_COMPLETED` is set before `parser.parse(...)`;
  a parse failure still renders the bar completed. Identical pre-existing
  pattern in `FeaturesLoader.java:235` — cosmetic, consistent.
- `RemoteDatasetLoader.java:325-328` comment still references
  `hasActiveProgress` suppression — now stale; report flags it and QRE-02
  owns the sequential-vs-nested UX decision. Acceptable to leave.
- Report's follow-up note stands: if `AggTradesLoader.loadManyById` ever
  receives multi-chunk id sources per candle, per-call bars could get
  noisy — a shared/parent-progress design would then be preferable.
