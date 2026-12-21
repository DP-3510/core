# MDC-04 — Integrity-path action bars

Repo: `apps/market-data-collector` (`market-data-collector/` Maven module).
Depends on: MDC-02 progress plumbing (`LxTerminalProgressInt progress` params +
`TerminalProgressSupport.tryStartChildStepProgress`), MDC-03 shared-helper
bars, and the core nested progress API.

## Design decisions

- **Real parent always.** Every new bar is a child of the threaded
  `validationProgress` (`"integrity-validation"` day bar) via
  `tryStartChildStepProgress(progress, ...)`, guarded by
  `progress == null ? null : ...` so a degraded `null` day bar produces no
  child bars (same cosmetic contract as MDC-03).
- **Bars live inside the helpers**, matching MDC-03: the helpers already carry
  the threaded `progress` param, so every integrity call site is covered
  without touching `IntegrityProcessing` except for the one action that has
  no helper boundary (the per-cluster CSV stream fetch).
- **Finalize on all paths.** Each bar uses the `outcome` variable +
  inner `try/finally` + `finishProgress(progress, outcome)` pattern. Early
  `return`s inside the inner `try` still hit `finally` and finalize `FAILED`.
- **Steps = item counts** where countable (ids, documents, aggTrades,
  klines); `advanceSteps(batchSize)` per processed batch, `advanceStep` per
  item. `continue`-paths that still consume their unit advance before
  continuing; per-batch remote failures inside `recover*` advance their batch
  then continue (non-fatal semantics preserved).
- **No duplicated coverage.** `documents-place`, `documents-replace`,
  `klines-archive-*`, `aggtrades-archive-*`, `remote-repaired-report-update`
  already emitted by MDC-03 helpers were NOT re-barred.

## Bars added (all under `"integrity-validation"`)

| bar name | steps | location | action |
| --- | --- | --- | --- |
| `aggtrades-cluster-parse` | `clusterSize` | `IntegrityProcessing.java` while-loop around `clusterParser.fetchNextCluster` | per-cluster CSV stream parse; `advanceSteps(cluster.length)` on success, `COMPLETED` on any successful fetch (incl. empty EOF cluster), `FAILED` on fetch error. Call-site wrap per MDC-02 note — parser untouched. |
| `aggtrade-bounds-derive` | `aggTrades.length` | `AggTradeBoundsDeriver.addCluster` | per-cluster CPU bucketing into kline windows; `advanceStep` per fed aggTrade (nulls still consume their step). |
| `aggtrade-bounds-build` | `klines.length` | `AggTradeBoundsDeriver.getAggTradeBounds`, `getIdBounds` | per-kline bounds/id-bounds materialization; `continue` paths converted to if/else so every kline advances exactly once. |
| `documents-validate` | `ids.size()` | `ProcessingValidator.validateIdsInBatches` | batched `existDocsById` presence check behind `validateKlines`/`validateAggTrades`; `advanceSteps(batchIds.size())` per batch. Fires once per day for klines plus once per aggTrades cluster. |
| `documents-fetch` | `ids.size()` | `DataHandler.fetchDocsInBatches` (backs `fetchKlinesDocs`/`fetchAggTradesDocs`) | batched `fetchDocsById`; `advanceSteps(end - start)` per batch, null-document batches still advance. |
| `documents-recover` | `idsToRecover.size()` | `DataHandler.recoverKlines`, `recoverAggTradesCluster` | batched `placeDocs` re-place of lost documents; `advanceSteps(batchIds.size())` on every batch exit path (empty batch, parse fail, place fail, success). Outcome `COMPLETED` only when `fullyRecovered`, else `FAILED`. Bars are not started for empty `idsToRecover` (early return precedes bar creation). |
| `documents-compare` | `refKlines.length` / `aggTrades.length` | `ArchiveContentValidator.compareKlinesDay`, `compareAggTrades` | per-document archive-vs-stored compare; loop `continue`s converted to `storedDoc != null` / mismatch `if` so `advanceStep` fires exactly once per item at loop bottom. |
| `kline-bounds-check` | `refKlines.length` | `ArchiveContentValidator.checkBoundsDisjointness` | pairwise O(n²) overlap scan is the dominant cost; one step per outer `i`. The two O(n) helper loops (malformed-range scan, mismatch emit) run inside the same bar window without extra steps. Outer `continue` converted to inverted `if` for single advance site. |

## Already-covered actions (not duplicated)

- `replaceKlinesDocs`/`replaceAggTradesDocs` → `documents-replace` via
  `DocumentWriteSupport.replaceDocsInBatches` (MDC-03).
- `openAggTradesClusters`/`buildAggTradesClusterParser` →
  `aggtrades-archive-download`/`aggtrades-archive-open` (MDC-03).
- `fetchKlines` → `klines-archive-download`/`klines-archive-parse` (MDC-03).
- `updateRemoteServiceRepairedReport` → `remote-repaired-report-update`
  (MDC-03).
- `AggTradeBoundsDeriver.begin` — O(1) state init, no observable loop, no bar.

## Outcome semantics

- Compare/validate/fetch/bounds bars: `COMPLETED` only when the loop finishes;
  any early `return ProcessingResult.error` finalizes `FAILED` with partial
  steps advanced.
- `documents-recover`: `COMPLETED` iff `fullyRecovered` — per-batch failures
  are non-fatal to the loop but mark the bar failed, matching the boolean
  contract.
- `aggtrades-cluster-parse`: `COMPLETED` on every successful
  `fetchNextCluster` (empty cluster = archive EOF is a normal outcome);
  `advanceSteps` by actual parsed length, so the final partial cluster and
  the terminating empty cluster complete below 100% steps — cosmetic only.

## Files changed

- `processing/IntegrityProcessing.java` — `aggtrades-cluster-parse` child bar
  around `clusterParser.fetchNextCluster` in the cluster while-loop.
- `processing/ProcessingValidator.java` — `documents-validate` bar in
  `validateIdsInBatches`; added `tools.progress.TerminalProgressSupport`
  import.
- `processing/ArchiveContentValidator.java` — `documents-compare` bars in
  `compareKlinesDay`/`compareAggTrades`, `kline-bounds-check` in
  `checkBoundsDisjointness`; loop `continue`s on the stepped paths converted
  to equivalent `if`/`else` so each item advances exactly once; added
  `tools.progress.TerminalProgressSupport` import.
- `processing/handlers/DataHandler.java` — `documents-fetch` in
  `fetchDocsInBatches`, `documents-recover` in `recoverKlines` and
  `recoverAggTradesCluster` (bar scope wrapped so the cluster id-map build in
  `recoverAggTradesCluster` is inside the `try`/`finally`).
- `tools/parsers/AggTradeBoundsDeriver.java` — `aggtrade-bounds-derive` in
  `addCluster`, `aggtrade-bounds-build` in `getAggTradeBounds`/`getIdBounds`;
  added `tools.progress.TerminalProgressSupport` import.

## Verification

`cd apps/market-data-collector && mvn -B -ntp -f market-data-collector/pom.xml clean verify`
→ **BUILD SUCCESS**, 19 tests run, 0 failures.

Manual `$ validate-integrity` run still recommended per the step table
(nested bars render only with the real terminal controller; dev-test doubles
are MDC-05 scope).

## Notes for MDC-05

- Per-cluster bars multiply under the day bar: ~5 child bars per aggTrades
  cluster (`aggtrades-cluster-parse`, `aggtrade-bounds-derive`,
  `documents-validate`, `documents-fetch`, `documents-compare`, plus
  `documents-recover`/`documents-replace` only when work exists). Recording
  doubles must tolerate many sequential child sessions per day.
- `IntegrityProgressDevTest` stubs were not touched; stub signatures already
  accept `LxTerminalProgressInt` (MDC-02) and ignore it, so dev tests still
  compile/pass unchanged.
