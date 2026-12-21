# QRE-01 — Per-chunk progress in KlineLoader/AggTradesLoader

Repo: `apps/quant-research-engine` (module `quant-research-engine/quant-research-engine`).
Status: **implemented, compiled, all 29 dev tests green.**

## Was `null` deliberate?

Investigated via `git log`/`git show 378b6b9` ("Added bounded chunked remote
fetches with fetch progress bars", the commit that introduced
`ChunkedFetchSupport` and switched both loaders to it). The `null` was **not
commented or documented as deliberate**, but the call structure shows it was
*effectively* correct at the time and would have been harmful if "fixed"
naively:

- `KlineLoader.loadManyById` is called once per frame batch from
  `MarketFrameLoader.loadManyById` (`tools/loaders/MarketFrameLoader.java:152-154`),
  which is called once per batch from `RemoteDatasetLoader.loadFramesForAsset`
  (`simulations/datasets/RemoteDatasetLoader.java:594`) and
  `RemoteDatasetSliceProvider.java:241`. The batch size is
  `QRE_DATASET_FRAMES_BATCH_SIZE` — the **same config value** the loader uses as
  its fetch `chunkSize` (`KlineLoader.resolveFetchChunkSize`,
  `SimulationPerformanceConfigurations.java:51`). So `ids.size() <= chunkSize`
  always holds in production → `countChunks == 1` → the chunk loop in
  `ChunkedFetchSupport.fetchDocsById` (`tools/loaders/ChunkedFetchSupport.java:216-242`)
  runs exactly once and a per-call bar would just duplicate the parent
  `"dataset-frames-load"` bar's granularity (bar spam: one extra bar per batch
  per asset).
- `AggTradesLoader.loadManyById` is called **per candle** inside
  `MarketFrameLoader.loadAggTrades`' while-loop (`MarketFrameLoader.java:227-267`),
  with `batchCount <= QRE_DATASET_AGG_TRADES_BATCH_SIZE` = the loader's own
  fetch `chunkSize` (`AggTradesLoader.resolveFetchChunkSize`). Again
  `countChunks == 1` always → `null` was observably identical to any progress.
  A per-call bar here would be thousands of tiny bars per dataset load.

Conclusion: `null` was not an explicit decision but was structurally harmless;
the real gap was that **no bar existed at all for the case where a fetch
genuinely splits into multiple chunks**, and that QRE's
`TerminalProgressSupport` suppressed every nested bar via `hasActiveProgress`.

## Changes made

All in `quant-research-engine/src/main/java/io/github/dp3510/quant_research_engine/`:

1. `tools/loaders/KlineLoader.java`
   - `loadManyById(IdSourceInt, ...)` now mirrors `FeaturesLoader.loadManyById`
     exactly: computes `chunkCount = ChunkedFetchSupport.countChunks(ids.size(),
     fetchChunkSize)`; only when `chunkCount > 1` starts a
     `TerminalProgressSupport.tryStartStepProgress("klines-load", ids.size(),
     "Loading klines [" + collectionName + "].")` bar; passes it to
     `ChunkedFetchSupport.fetchDocsById(..., klinesProgress, true)`
     (`advanceByItems=true` → one step per kline id, advanced by each chunk's
     id count); `progressOutcome`/`finishProgress` in `finally`.
   - Added imports: `LxTerminalProgressInt`, `TerminalProgressSupport`.

2. `tools/loaders/AggTradesLoader.java`
   - Same pattern in `loadManyById(IdSourceInt, ...)`: guarded
     `"agg-trades-load"` bar (`"Loading aggregate trades [" + collectionName +
     "]."`), `advanceByItems=true`, `finally` finalization. Comment notes that
     callers batching ids at/below the fetch chunk size never reach the bar —
     which is every current caller, so this is forward-safe coverage for
     multi-chunk fetches rather than new visible noise.
   - Added imports: `LxTerminalProgressInt`, `TerminalProgressSupport`.

3. `tools/progress/TerminalProgressSupport.java`
   - Removed the `hasActiveProgress()` early-return in `tryStartStepProgress`
     (was lines 47-50). **This was required for the step's goal**: with core
     `1.5.1-beta-01-SNAPSHOT` (verified installed in `~/.m2`; interface has the
     new parent-aware overloads + `fetchActiveStates()`), a second
     `startStepProgress` while `"dataset-frames-load"` is active now creates a
     nested child session of the innermost bar instead of being rejected —
     exactly the re-audit `core-nested-bars.md` §4 demanded of consumers.
     Without this change the new loader bars (and the existing
     `"features-load"` bar) would remain suppressed whenever a parent bar is
     live, i.e. always in the dataset-load path.
   - Behavioral delta to be aware of: **every** QRE `tryStartStepProgress`
     call made while another bar is active now produces a visible nested child
     bar instead of silently skipping. This is the intended ecosystem
     semantics ("every observable action gets its own bar"), but reviewers
     should sanity-check bar stacking depth in real runs (core caps visible
     rows at `MAX_VISIBLE_PROGRESS_ROWS` with `… +N more` collapse).

`ChunkedFetchSupport.java` needed **no changes** — it already accepts
`LxTerminalProgressInt progress` + `advanceByItems` and advances per
chunk/item (`:233-236`).

## Verification

- `cd apps/quant-research-engine/quant-research-engine && mvn -q clean compile` → clean.
- `mvn -q dependency:build-classpath -Dmdep.outputFile=/tmp/qre-cp.txt` then
  `java -cp "target/classes:$(cat /tmp/qre-cp.txt)" io.github.dp3510.quant_research_engine.dev_tests.RunAllDevTests`
  → all 29 `NextGen*DevTest`s printed `*_DEV_TEST_OK` (incl.
  `NEXT_GEN_CHUNKED_FETCH_DEV_TEST_OK`, `NEXTGEN_DATASET_SLICE_DEV_TEST_OK`),
  exit 0. Dev-test output shows progress bars rendering/completing normally.
- No commits made. Working tree has only the 3 modified files (plus
  pre-existing untracked `plan/`, `logs-to-review/`, `simulation-to-validate/`
  dirs unrelated to this step).

## Notes / follow-ups for reviewers

- On current production paths both new bars are unreachable (`countChunks`
  is always 1, as analyzed above) — they are insurance for future callers
  that pass oversized id sources, matching how `"features-load"` is already
  guarded. If reviewers prefer zero dead code, the alternative is threading a
  parent-progress parameter through `MarketFrameLoader` — rejected as it would
  double-advance `"dataset-frames-load"`'s per-frame step accounting.
- `RemoteDatasetLoader.java:289-292` comment ("a coarse 2-steps-per-pair bar
  would suppress them via hasActiveProgress") is now stale — suppression no
  longer exists; left untouched as it documents historical intent and remains
  accurate that no wrapper bar was added. QRE-02 owns the sequential-vs-nested
  UX decision.
- `AggTradesLoader` per-candle invocation means even a multi-chunk fetch
  would produce a bar per candle-batch; if that ever becomes real, consider a
  shared/parent-progress design instead of per-call bars.
