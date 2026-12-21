# MDC-03 — Load-path action bars

Repo: `apps/market-data-collector` (`market-data-collector/` Maven module).
Depends on: MDC-02 progress plumbing (`LxTerminalProgressInt progress` last-param
threading + `TerminalProgressSupport.tryStartChildStepProgress`) and the core
nested progress API (`startStepProgress(name, totalSteps, description,
parentProgress)`).

## Design decisions

- **Real parent always.** Every child bar is started with
  `tryStartChildStepProgress(progress, ...)` where `progress` is the threaded
  parent handle (the `"market-data-collection"` day bar in the load path,
  `"integrity-validation"` when the same helpers run under `$ validate-integrity`).
  Per the MDC-02 advisory, a `null` parent would attach to the innermost live
  session or create an ungated root bar, so every call site is guarded:
  `progress == null ? null : tryStartChildStepProgress(...)`. This preserves the
  "null progress = no bars" cosmetic contract — when the day bar degraded to
  `null`, no child bars appear at all.
- **Finalize on all paths.** Each bar uses the `outcome` variable +
  `try/catch/finally` + `TerminalProgressSupport.finishProgress(progress,
  outcome)` pattern already used for the day bar. `OUTCOME_COMPLETED` is set
  only on success paths; early `return`s inside `try` still hit `finally`.
- **Steps.** Countable items use item counts (frames, documents); phase bars
  use small fixed step counts. The archive download bar uses `totalSteps = 2`
  (daily fetch = step 1, monthly fallback = step 2); when the daily archive
  succeeds the unused fallback step is closed with `advanceSkippedStep` so the
  bar still reaches 100% (core steps mode counts completed + skipped).
- **Bar names** follow the existing kebab-case style (`market-data-collection`,
  `integrity-validation`); descriptions follow the
  `"... market [x], asset [y], date [y.m.d]."` convention.

## Bars added (load path, per day under `"market-data-collection"`)

| bar name | steps | location | action |
| --- | --- | --- | --- |
| `collection-preparation` | 2 | `Processing.java:154-173` | top-level sequential bar (started via `tryStartStepProgress` before the day bar exists) for `tryToUpdateCollectedAssetsDatesMap` + `getDateRange`; completes before `"market-data-collection"` starts |
| `klines-archive-download` | 2 | `DataHandler.fetchAndParseKlines` | daily archive GET + monthly fallback GET |
| `klines-archive-parse` | 3 | `DataHandler.parseKlinesArchive` | zip open → csv extract → csv-to-model parse |
| `aggtrades-archive-download` | 2 | `DataHandler.fetchAndParseAggTrades`, `openAggTradesClusters` | daily archive GET + monthly fallback GET |
| `aggtrades-archive-parse` | 3 | `DataHandler.parseAggTradesArchive` | zip open → csv extract → csv-to-model parse |
| `aggtrades-archive-open` | 2 | `DataHandler.buildAggTradesClusterParser` | zip open → csv extract for the streaming cluster parser (integrity path helper, barred here because it sits in MDC-03's file range) |
| `market-frames-merge` | 1 | `DataHandler.processing` | `MarketFrameParser.parse` merge/sort |
| `timestamps-parse` | `marketFrames.length` | `DateHandler.parseAllTimeStampsIntoMicroSecond` | per-frame timestamp normalization, `advanceStep` per frame |
| `market-data-json-build` | `marketFrames.length` | `DataHandler.saveMarketData` | per-frame `KlineJsonParser`/`AggTradesJsonParser` document build, `advanceStep` per frame (skipped frames still consume their step) |
| `documents-place` | `documents.size()` | `DocumentWriteSupport.placeDocsInBatches` | batched `adapter.placeDocs`, `advanceSteps(batchSize)` per batch; fires twice per day (klines + aggTrades databases) |
| `documents-replace` | `documents.size()` | `DocumentWriteSupport.replaceDocsInBatches` | batched `adapter.replaceDocsById`, `advanceSteps(batchSize)` per batch — shared writer, so integrity-path replace calls get the bar for free under `validationProgress` |
| `remote-report-update` | 1 | `DateHandler.updateRemoteServiceReport` | merge + `persistRemoteServiceReport` remote write per day |
| `remote-repaired-report-update` | 1 | `DateHandler.updateRemoteServiceRepairedReport` | same for the integrity repaired-report write (bonus coverage for MDC-04; `DateHandler` is not in MDC-04's file list) |

## Outcome semantics

- Download bars: `COMPLETED` when an archive body was downloaded (daily or
  monthly) or when archive absence is a determined successful outcome (COIN-M
  empty-archive path); `FAILED` on error returns/exceptions. The monthly
  fallback step is `advanceSkippedStep`-ed when never attempted.
- Parse bars: `COMPLETED` only when the csv-to-model parse result succeeds;
  zip/csv stage failures finalize `FAILED` with partial steps advanced.
- `buildAggTradesClusterParser`: its `finally` finalizes progress only —
  streams are still closed exclusively on the failure paths because the
  returned `AggTradesClusterParser` owns them on success (unchanged).
- `saveMarketData` is `void` and logs-and-continues on document/place
  failures; the json-build bar marks `COMPLETED` after the frame loop (matches
  existing semantics — per-frame skips are not failures).
- `updateRemoteServiceReport`/`updateRemoteServiceRepairedReport`: `FAILED`
  when the dates map is null (early return), `COMPLETED` after
  `persistRemoteServiceReport`.

## Files changed

- `processing/Processing.java` — `collection-preparation` top-level bar around
  the two pre-loop remote reads; day bar and per-day pipeline unchanged.
- `processing/handlers/DataHandler.java` — added
  `tools.progress.TerminalProgressSupport` import; child bars in `processing`
  (merge), `fetchAndParseKlines`, `fetchAndParseAggTrades`,
  `openAggTradesClusters`, `buildAggTradesClusterParser`, `parseKlinesArchive`,
  `parseAggTradesArchive`, `saveMarketData` (json build). All public
  progress-taking overloads keep their signatures; bars live inside the
  canonical overloads so `fetchKlines` (integrity path) gets download+parse
  bars under `validationProgress` automatically.
- `processing/handlers/DateHandler.java` — added
  `tools.progress.TerminalProgressSupport` import; bars in
  `parseAllTimeStampsIntoMicroSecond`, `updateRemoteServiceReport`,
  `updateRemoteServiceRepairedReport`.
- `tools/writers/DocumentWriteSupport.java` — added
  `tools.progress.TerminalProgressSupport` import; per-document bars in
  `placeDocsInBatches` and `replaceDocsInBatches`.
- `src/test/.../ProcessingTerminalProgressTest.java` — test doubles updated
  (see below).

## Test-double fix (required for green verify)

`ProcessingTerminalProgressTest` failed because its
`RecordingProgressController` returned one shared `RecordingTerminalProgress`
for every start and never reset `progressActive` on completion — unlike the
real `TerminalProgressController`, which purges final sessions. The new
preparation bar therefore (a) gated the day-bar start and (b) mixed all bars'
counters. The fake now mirrors real semantics:

- `startStepProgress` creates a new `RecordingTerminalProgress` per call,
  recorded in `getProgresses()`/`getProgressNames()`.
- `RecordingTerminalProgress` gained `finalState`/`isFinal()` set by all three
  `complete*()` methods; `hasActiveProgress()` returns true only while some
  started progress is non-final.
- Assertions updated: two top-level starts (`collection-preparation` then
  `market-data-collection`), per-bar advance/complete counts asserted on
  `getProgresses().get(0|1)`; `FailingStartProgressController` expectation
  updated to 2 start attempts.

`dev_tests/in_memory/RecordingProgressController` /
`RecordingTerminalProgress` were NOT changed — dev tests are not part of
`mvn verify`; MDC-05 owns extending them for nested sessions.

## Deliberately untouched (MDC-04 scope)

`IntegrityProcessing.java`, `ArchiveContentValidator.java`,
`ProcessingValidator.java`, and the integrity-only `DataHandler` helpers
(`recoverKlines`, `recoverAggTradesCluster`, `fetchDocsInBatches`,
`fetchKlinesDocs`, `fetchAggTradesDocs`, `replaceKlinesDocs`,
`replaceAggTradesDocs` — though `replaceDocsInBatches` inside
`DocumentWriteSupport` now bars their remote writes automatically).

## Verification

`cd apps/market-data-collector && mvn -B -ntp -f market-data-collector/pom.xml clean verify`
→ **BUILD SUCCESS**, 19 tests run, 0 failures.

Manual `$ load-binance-spot-market-data` run still recommended per the step
table (nested bars render only with the real terminal controller).

## Notes for MDC-04

- `openAggTradesClusters`/`buildAggTradesClusterParser` already emit
  `aggtrades-archive-download`/`aggtrades-archive-open` under
  `validationProgress`; MDC-04 should not double-bar those stages.
- `DocumentWriteSupport.replaceDocsInBatches` already emits
  `documents-replace`; MDC-04 only needs bars for fetch/validate/recover/
  compare stages.
- `updateRemoteServiceRepairedReport` already emits
  `remote-repaired-report-update`.
- Remaining silent integrity stages: `fetchDocsInBatches`, `recoverKlines`,
  `recoverAggTradesCluster`, `ProcessingValidator.validateIdsInBatches`,
  `ArchiveContentValidator.compare*`, `AggTradeBoundsDeriver`, and the
  `IntegrityProcessing` cluster while-loop — all MDC-04 targets.
