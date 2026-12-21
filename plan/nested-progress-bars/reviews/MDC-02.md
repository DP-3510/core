# Review — MDC-02 (Thread progress context through MDC handlers)

**Verdict: APPROVED**

Reviewer: independent subagent. Read-only inspection + `mvn clean verify` re-run.
Date: 2026-12-14.

## Scope separation

`git status`/`git diff` in `apps/market-data-collector` shows a working tree mixing
THREE initiatives: `archive-integrity-repair` (approved; `ArchiveContentValidator`,
`AggTradeBoundsDeriver`, `DocMismatch`, dry-run paths, `MarketFrameParser` fix,
WARNING-status archive-gap errors — several are untracked new files), MDC-01
(approved; moved `advanceStep`, `advanceSkippedStep` helper, recording-double
counters), and MDC-02 (this step). Only MDC-02's claimed changes were judged.

MDC-02-attributable changes verified:

- `tools/progress/TerminalProgressSupport.java:66-106` — new
  `tryStartChildStepProgress(parentProgress, name, totalSteps[, desc])` pair.
  Calls the core 4-arg
  `startStepProgress(name, totalSteps, description, parentProgress)`
  (`LxTerminalProgressControllerInt.java:39-44`). Verified against core impl
  `TerminalProgressController.startProgressInternal` (~:310-370): `null` parent
  attaches to `fetchInnermostSessionUnsafe()` (implicit parent = innermost live
  session); a non-null parent that is not a live session returns a WARNING
  `ProcessingResult.error`, which the helper swallows to `null` — non-fatal,
  cosmetic contract preserved. No `hasActiveProgress` gate on the child path —
  correct, nesting is the point.
- `processing/handlers/DataHandler.java` — `LxTerminalProgressInt progress` added
  as last param with old signatures kept as `..., null` delegating overloads:
  `processing` (7-arg), `fetchKlines` (7-arg), private `fetchAndParseKlines` /
  `fetchAndParseAggTrades`, `openAggTradesClusters` (6-arg), private
  `buildAggTradesClusterParser` / `parseKlinesArchive` / `parseAggTradesArchive`,
  `saveMarketData` (4-arg, forwards to both `placeDocsInBatches` calls :699,:704),
  `recoverKlines` / `recoverAggTradesCluster` (5-arg), `fetchKlinesDocs` /
  `fetchAggTradesDocs` / `replaceKlinesDocs` / `replaceAggTradesDocs` (4-arg) and
  private `fetchDocsInBatches`. Progress is threaded, never consumed — matches the
  "plumbing only" claim; `DocumentWriteSupport.placeDocsInBatches` /
  `replaceDocsInBatches` 6-arg overloads accept and ignore it.
- `processing/handlers/DateHandler.java` — `parseAllTimeStampsIntoMicroSecond`
  (5-arg), `updateRemoteServiceReport` (4-arg),
  `updateRemoteServiceRepairedReport` (4-arg chain: 2-arg → market default →
  null → progress). Old signatures delegate `null`. `getDateRange` /
  `getAllCollectedDates` correctly left unchanged (pre-loop reads, MDC-03 scope).
- `processing/ProcessingValidator.java` — `validateKlines`/`validateAggTrades`
  List overloads gained 4-arg progress variants delegating to
  `validateIdsInBatches(..., progress)`; `MarketFrame[]` convenience overloads
  unchanged and route through the null path, exactly as reported.
- `processing/ArchiveContentValidator.java` (untracked, archive-repair file) —
  `compareKlinesDay`/`compareAggTrades`/`checkBoundsDisjointness` each have a
  progress overload; old signatures delegate `null`.
- `tools/parsers/AggTradeBoundsDeriver.java` (untracked) — `begin`/`addCluster`/
  `getAggTradeBounds`/`getIdBounds` same pattern.
- `processing/Processing.java` — 4 call sites pass `collectionProgress`:
  `dataHandler.processing`, `parseAllTimeStampsIntoMicroSecond`,
  `saveMarketData`, `updateRemoteServiceReport` (:177-206).
- `processing/IntegrityProcessing.java` — 19 call sites pass `validationProgress`
  (verified by grep: fetchKlines :282, validateKlines :322, boundsDeriver.begin
  :341, openAggTradesClusters :354, addCluster :398, validateAggTrades :413,
  recoverAggTradesCluster :424/:455, fetchAggTradesDocs :436,
  compareAggTrades :466, replaceAggTradesDocs :484, getAggTradeBounds :532,
  recoverKlines :554/:592, fetchKlinesDocs :569, compareKlinesDay :606,
  checkBoundsDisjointness :618, replaceKlinesDocs :657,
  updateRemoteServiceRepairedReport :702). 23 total call sites — matches claim.
- Test stubs updated to canonical signatures: `IntegrityProgressDevTest`
  (`StubDataHandler.fetchKlines`/`fetchKlinesDocs`/`openAggTradesClusters`,
  `StubProcessingValidator.validateKlines`/`validateAggTrades`) and
  `ProcessingTerminalProgressTest` (`parseAllTimeStampsIntoMicroSecond`,
  `updateRemoteServiceReport`, `processing`, `saveMarketData`). Progress-fake
  additions (`advanceSkippedSteps` counters, `RecordingProgressController`
  overloads) belong to approved MDC-01.

## Checklist results

1. **Files/signatures** — all claimed files changed; every overload pair checked
   delegates old → new with `null`; no call site passes progress where it
   shouldn't (only the two day-bar sessions are threaded).
2. **`tryStartChildStepProgress`** — correct core API usage, correct arg order
   `(name, steps, desc, parent)`; failure modes all degrade to `null` with a log;
   explicit dead-parent edge handled by core WARNING → null.
3. **`hasActiveProgress` gate** — kept only inside `tryStartStepProgress`
   (`TerminalProgressSupport.java:49-50`); the only two top-level call sites
   (`Processing.java:162`, `IntegrityProcessing.java:255`) still go through it.
   No child-bar call sites exist yet, so no spam path is live. Advisory for
   MDC-03/04: a `null` parent with no live session would silently create a
   *root* bar bypassing the gate — callers must always thread the real parent.
4. **No behavior change** — grep of the full diff finds no new
   `startProgress`/`startStepProgress`/`advanceStep` calls attributable to
   MDC-02 (the `advanceStep` moves are approved MDC-01; new
   `startStepProgress` overloads in dev-test fakes are interface stubs).
   `progress` params are unused inside helpers — intentional plumbing.
5. **DP-3510 style** — `ProcessingResult<T>`/`try`-`catch` discipline kept,
   section comments, one-param-per-line signatures, no streams/lambdas/`var`.
   Unused-parameter plumbing is a deliberate, documented exception.
6. **Build** — re-ran
   `mvn -B -ntp -f market-data-collector/pom.xml clean verify`:
   **BUILD SUCCESS, Tests run: 19, Failures: 0, Errors: 0** (7.5 s).

## Non-blocking notes

- Report's claim "old signatures kept as null-delegating overloads" holds for
  every public method touched; private helpers changed signature directly
  (no overload needed) — consistent.
- `validateIdsInBatches` accepts `progress` but does not use it yet — fine for
  MDC-04.
