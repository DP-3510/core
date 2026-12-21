# MDC-02 — Thread progress context through MDC handlers

Repo: `apps/market-data-collector` (`market-data-collector/` Maven module).
Depends on: CORE-NESTED API shape (core `1.5.1-beta-01-SNAPSHOT` in `~/.m2`,
`LxTerminalProgressControllerInt.startStepProgress(name, totalSteps,
description, parentProgress)` verified at
`sdks/core/core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressControllerInt.java:39-44`).
Plumbing only — no new bars are emitted by this step.

## Design decision: what is threaded

MDC has no progress-int sink interface of its own; consumers already use the
core `LxTerminalProgressInt` directly (day bars in `Processing` /
`IntegrityProcessing`, helpers in `tools/progress/TerminalProgressSupport`).
Following the plan's "passed `LxTerminalProgressInt`" option and QRE's
`externalProgress` precedent, the **parent day-bar session**
(`collectionProgress` / `validationProgress`) is threaded as a new last
parameter `LxTerminalProgressInt progress` through every progress-unaware
helper listed in `consumer-rewiring.md` §2.1. MDC-03/04 will turn it into
child bars via the new `TerminalProgressSupport.tryStartChildStepProgress`
(added here as plumbing; unused until then — a `null` progress simply means
"no bars", same cosmetic contract as today).

Every touched method keeps its previous signature as a delegating overload
(`..., null`) so existing callers, dev tests and unit tests compile
unchanged; the progress-taking overload is canonical. `ProcessingResult<T>`
contracts are unchanged. No streams/lambdas/`var`/enhanced-for introduced.

## Files changed

- `tools/progress/TerminalProgressSupport.java`
  - New `tryStartChildStepProgress(parentProgress, progressName, totalSteps)`
    and `tryStartChildStepProgress(parentProgress, progressName, totalSteps,
    progressDescription)` overloads. They call the new core 4-arg
    `startStepProgress(..., parentProgress)`; `null` parent attaches to the
    innermost live session per core semantics. Same null-tolerant,
    non-fatal style as `tryStartStepProgress`.
- `processing/handlers/DataHandler.java` — progress param added (canonical
  overload + `null`-delegating old signature) to:
  - `processing(...)` → 7-arg `(asset, interval, year, month, day, market,
    progress)`; threads into `fetchAndParseKlines`, `fetchAndParseAggTrades`.
  - `fetchKlines(...)` → 7-arg; `fetchAndParseKlines` (private) → progress.
  - `openAggTradesClusters(...)` → 6-arg `(asset, year, month, day, market,
    progress)`; `buildAggTradesClusterParser` (private) → progress.
  - `parseKlinesArchive` / `parseAggTradesArchive` (private) → progress.
  - `saveMarketData(...)` → 4-arg `(asset, market, marketFrames, progress)`;
    passes progress into both `DocumentWriteSupport.placeDocsInBatches` calls.
  - `recoverKlines(...)` → 5-arg; `recoverAggTradesCluster(...)` → 5-arg.
  - `fetchKlinesDocs` / `fetchAggTradesDocs` → 4-arg; private
    `fetchDocsInBatches` → progress param.
  - `replaceKlinesDocs` / `replaceAggTradesDocs` → 4-arg; pass progress into
    `DocumentWriteSupport.replaceDocsInBatches`.
  - The `fetch*Klines*Archive` / `fetch*AggTrades*Archive` adapter dispatchers
    (single remote GET each) intentionally got NO progress param — they are
    leaf calls; the bar boundary belongs to the caller stage (MDC-03).
- `processing/handlers/DateHandler.java`
  - `parseAllTimeStampsIntoMicroSecond` → 5-arg (+progress).
  - `updateRemoteServiceReport` → 4-arg `(asset, installedDate, market,
    progress)`; `updateRemoteServiceRepairedReport` → 4-arg.
  - `getDateRange` / `getAllCollectedDates` / `getAllDatesInRange` unchanged —
    pre-loop remote-report reads; MDC-03 may wrap them in a top-level bar
    without needing a param.
- `processing/ProcessingValidator.java`
  - `validateKlines(List, collection, market)` → 4-arg (+progress);
    `validateAggTrades(List, collection, market)` → 4-arg;
    private `validateIdsInBatches` → progress param.
  - The `MarketFrame[]` convenience overloads are unchanged; they delegate
    through the progress-aware path with `null` (they are not used by the
    integrity pipeline).
- `processing/ArchiveContentValidator.java`
  - `compareKlinesDay` → 4-arg (+progress); `compareAggTrades` → 3-arg;
    `checkBoundsDisjointness` → 3-arg. Old signatures delegate with `null`.
- `tools/parsers/AggTradeBoundsDeriver.java`
  - `begin` → 2-arg; `addCluster` → 2-arg; `getAggTradeBounds` → 1-arg;
    `getIdBounds` → 1-arg (all +progress; old signatures delegate `null`).
- `tools/writers/DocumentWriteSupport.java`
  - `placeDocsInBatches` → 6-arg (+progress); `replaceDocsInBatches` → 6-arg.
- `processing/Processing.java` — per-day pipeline now passes
  `collectionProgress`: `dataHandler.processing`, `dateHandler.
  parseAllTimeStampsIntoMicroSecond`, `dataHandler.saveMarketData`,
  `dateHandler.updateRemoteServiceReport`.
- `processing/IntegrityProcessing.java` — all 19 progress-aware call sites in
  the day loop now pass `validationProgress`: `fetchKlines`,
  `validateKlines`, `boundsDeriver.begin`, `openAggTradesClusters`,
  `addCluster`, `validateAggTrades`, both `recoverAggTradesCluster` calls,
  `fetchAggTradesDocs`, `compareAggTrades`, `replaceAggTradesDocs`,
  `getAggTradeBounds`, both `recoverKlines` calls, `fetchKlinesDocs`,
  `compareKlinesDay`, `checkBoundsDisjointness`, `replaceKlinesDocs`,
  `updateRemoteServiceRepairedReport`.
- Test/dev-test stubs updated to the new canonical signatures (production now
  calls the progress-taking overloads):
  - `dev_tests/IntegrityProgressDevTest.java` — `StubDataHandler.fetchKlines`
    (7-arg), `fetchKlinesDocs` (4-arg), `openAggTradesClusters` (6-arg);
    `StubProcessingValidator.validateKlines`/`validateAggTrades` (4-arg);
    added `LxTerminalProgressInt` import.
  - `src/test/.../ProcessingTerminalProgressTest.java` —
    `TwoDayDatesHandler.parseAllTimeStampsIntoMicroSecond` (5-arg),
    `updateRemoteServiceReport` (4-arg); `CountingDataHandler.processing`
    (7-arg), `saveMarketData` (4-arg). (`LxTerminalProgressInt` was already
    imported.)

Unchanged callers that still compile via the `null`-delegating overloads:
`ArchiveContentValidatorTest`, `ArchiveContentValidatorDevTest`,
`AggTradeBoundsDeriverTest`, `MarketFrameParserDevTest`,
`TerminalProgressSupportDevTest`, `L2ModuleSetter`, `ProcessingService`.

## `hasActiveProgress` gate re-audit

Only one gate exists in MDC: `TerminalProgressSupport.tryStartStepProgress`
(`tools/progress/TerminalProgressSupport.java:49-50`). Under the core nested
API a second start now becomes a child instead of an error, so each call
site was re-decided:

| call site | decision | rationale |
| --- | --- | --- |
| `tryStartStepProgress` gate itself (`:49-50`) | **KEEP** | It is the top-level entry used once per command run (`Processing.java:162`, `IntegrityProcessing.java:255`). Keeping it preserves the single-top-level-bar degrade for any unforeseen/concurrent caller and the existing dev-test contract (`TerminalProgressSupportDevTest` asserts `null` while a bar is active — MDC-05 will re-audit). Child bars bypass it via `tryStartChildStepProgress`, which has no gate. |
| `Processing.java:162` `"market-data-collection"` | gate applies via helper | Command-entry bar; in the single-threaded terminal no other session is live at this point, so the gate is effectively dormant. If a parent session ever is live, degrading to no bar is acceptable and matches today's behavior; alternatively MDC-03+ could switch this call to an explicit-child start if a wrapper command ever needs it. |
| `IntegrityProcessing.java:255` `"integrity-validation"` | same as above | Same reasoning. |

No other `hasActiveProgress` call sites exist in MDC (`DataHandler` "progress"
matches are log-message text only).

## Verification

`cd apps/market-data-collector && mvn -B -ntp -f market-data-collector/pom.xml clean verify`
→ **BUILD SUCCESS**, 19 tests run, 0 failures.

## Notes for MDC-03/04

- Start child bars with
  `TerminalProgressSupport.tryStartChildStepProgress(parentProgress, name,
  totalSteps, description)` where `parentProgress` is the threaded `progress`
  param (or the day bar at the `Processing`/`IntegrityProcessing` level);
  finalize with `finishProgress(child, outcome)` and advance with
  `advanceStep`/`advanceSteps`/`advanceSkippedStep`.
- `progress` params are currently unused inside helpers — intentional;
  MDC-03/04 add the `tryStartChildStepProgress` call sites.
- The pre-loop remote reads (`tryToUpdateCollectedAssetsDatesMap`,
  `getDateRange`/`getAllCollectedDates`) still take no progress param; if
  MDC-03 bars them, a top-level `tryStartStepProgress` before the day bar
  (sequential sub-bar) or an explicit parent overload is needed — decide
  then.
- `AggTradesClusterParser.fetchNextCluster` (per-cluster CSV stream inside
  `IntegrityProcessing`'s while-loop) was NOT in the MDC-02 target list; if
  MDC-04 wants a per-cluster-fetch bar it can wrap the call site in
  `IntegrityProcessing` without touching the parser.
