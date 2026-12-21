# MDC-05 — Progress dev-test coverage

Repo: `apps/market-data-collector` (`market-data-collector/` Maven module).
Depends on: MDC-03/MDC-04 nested child bars, CORE-NESTED session API.

Scope: extend the infra-free dev-test doubles for nested sessions and assert
bar start/advance/complete per action on BOTH entry paths — load
(`Processing.processingWithResult`) and integrity (`IntegrityProcessing`).
Result: **all dev tests green, `mvn clean verify` green**; one new dev test
file, one new adapter double, both recording doubles rewritten to the
per-session model.

## Doubles (`dev_tests/in_memory/`)

### `RecordingTerminalProgress` — extended

- `finalState`/`isFinal()` set by all three `complete*()` methods, mirroring
  the real controller's final-session purge semantics (same fix MDC-03 made
  in `ProcessingTerminalProgressTest`).
- Step-unit accounting: `advancedStepUnits` (`advanceStep` +1,
  `advanceSteps(n)` +n), `skippedStepUnits` (`advanceSkippedSteps(n)` +n),
  `advanceStepsInvocationCount`, `lastUpdateSteps`. Existing invocation
  counters kept for backward compatibility.

### `RecordingProgressController` — rewritten to per-session model

- Every `startProgress`/`startStepProgress` overload now creates its own
  `RecordingTerminalProgress` (previously one shared instance whose
  `progressActive` flag never reset — it could not model nested sessions).
- Parallel recordings per session: `progresses`, `progressNames`,
  `progressTotalSteps`, `parentProgresses` (the `parentProgress` argument of
  nested starts; `null` for top-level starts, which is how tests distinguish
  day bars from children).
- `hasActiveProgress()` scans sessions for any non-final progress — mirrors
  `TerminalProgressController` purge semantics, so `tryStartStepProgress`'s
  single-active-bar degrade still works and finalized children free the gate.
- Helpers: `getProgressByName`, `getProgressesByName` (bars repeat per day /
  per cluster, e.g. `documents-place`, `aggtrades-cluster-parse`).
- Constructor is now no-arg; all dev-test call sites updated.

### `StubInfraPlaneAdapter` — new

`InfraPlaneAdapter` subclass (no-arg ctor is side-effect free) so the REAL
`ProcessingValidator.validateIdsInBatches`, `DataHandler.fetchDocsInBatches`/`recover*`,
`DocumentWriteSupport.place/replaceDocsInBatches` and
`DateHandler.persistRemoteServiceReport` run infra-free:

- `existDocsById` → ObjectNode `{id: bool}` from a configurable
  `missingExistenceIds` list (all-present by default).
- `fetchDocsById` → ArrayNode looked up from a precomputed
  `fetchableDocuments` id→JsonNode map (docs built by the production
  `KlineJsonParser`/`AggTradesJsonParser`, so content compare sees exact
  stored-vs-archive truth).
- `placeDocs`/`replaceDocsById`/`replaceOwnedReportContentById` → success,
  invocation counters for assertions.

## `TerminalProgressSupportDevTest` — extended

Existing lifecycle tests ported to the per-session controller; new tests:

- `testInterruptedOutcome` — `OUTCOME_INTERRUPTED` → `completeInterrupted()`
  once, no `complete()`/`completeFailed()`, `isFinal()`.
- `testAdvanceCountsMatchWorkUnits` — 2×`advanceStep` + `advanceSteps(5)` →
  7 units / 3 calls; `advanceSkippedStep` → 1 skipped unit.
- `testChildProgressBindsToParent` — child started via
  `tryStartChildStepProgress(parent, ...)` records the exact parent progress
  object; child completes while parent stays active
  (`hasActiveProgress()` still true), parent finalizes after.
- `testInvalidStartArguments` — blank/zero-step child starts degrade to null.

## `ProcessingProgressDevTest` — new (load path)

Drives `Processing.processingWithResult` over 2 collected days. The per-day
`dataHandler.processing` archive pipeline is stubbed (it needs remote binance
archives — download/parse/merge bars are covered by
`ProcessingTerminalProgressTest` fakes and manual runs); everything after it
runs REAL production code against `StubInfraPlaneAdapter` + real `DateHandler`:

- `collection-preparation` top-level bar: 2 steps, 2 advances, completes
  before the day bar exists.
- `market-data-collection` day bar: 2 steps, advance-at-end semantics
  (MDC-01), `complete()` on success / `completeFailed()` + 1 skipped unit on
  injected day failure.
- Per-day children ALL bound to the day-bar session object: `timestamps-parse`
  (1 unit/frame), `market-data-json-build` (1 unit/frame),
  `documents-place` ×2/day (1 kline doc + 2 aggTrade docs → units 1,2),
  `remote-report-update` (1 unit). Failed-day run asserts only day-1 children
  exist and the day bar counts the failure as skipped.
- `requireAllSessionsFinalized`: every session `isFinal()` with exactly one
  of complete/completeFailed/completeInterrupted.

Note: `publishRemoteState()` is invoked per test because
`updateRemoteServiceReport` mutates the shared collected-dates map (first
version of the test caught this — second run saw 0 days to download).

## `IntegrityProgressDevTest` — extended (integrity path)

Stubs reduced to the infra-bound surface only: `fetchKlines` (scripted
klines + injected day failure) and `openAggTradesClusters` (null parser for
the tolerated COIN-M gap path, or `StubAggTradesClusterParser` — a real
`AggTradesClusterParser` subclass yielding one scripted cluster then the
empty EOF cluster). `fetchKlinesDocs` override REMOVED → real
`fetchDocsInBatches`; `StubProcessingValidator` REMOVED → real
`ProcessingValidator` over `StubInfraPlaneAdapter`. `StubDateHandler` now
receives the adapter because `DateHandler.adapter` is static and the
repaired-report persist needs it.

Three scenarios:

1. **Clean run** (null cluster parser, 2 days): day bar advances 2×,
   completes; per-day children `documents-validate`, `documents-fetch`,
   `documents-compare`, `aggtrade-bounds-build`, `kline-bounds-check` —
   1 session/day each, 1 unit each, all bound to the day bar.
2. **Failed day**: day-1 children only, day bar `completeFailed()` + 1
   skipped unit.
3. **Nested cluster bars** (NEW): 3-aggTrade in-window cluster per day,
   middle aggTrade reported missing → exercises the full per-cluster chain:
   `aggtrades-cluster-parse` ×2/day (data cluster advances 3 units, EOF
   cluster 0, totalSteps = resolved `MDC_CLUSTER_SIZE`),
   `aggtrade-bounds-derive` (3 units), `documents-validate` ×2/day
   (klines 1 + aggTrades 3 units), `documents-fetch` ×2/day,
   `documents-recover` (1 unit, COMPLETED — placeDocs succeeds),
   `documents-compare` ×2/day, `aggtrade-bounds-build`,
   `kline-bounds-check`, `remote-repaired-report-update` (REPAIRED day
   outcome). Asserts 26 child sessions over 2 days all parented to the day
   bar, unit totals per bar name, `replaceOwnedReportContentById` ×2,
   every session finalized exactly once. Stored kline doc carries the
   non-empty bounds `{first,last}` the deriver produces, so content compare
   stays clean and the repair comes only from the injected missing doc.

## Verification

- `cd apps/market-data-collector && mvn -B -ntp -f market-data-collector/pom.xml clean verify`
  → **BUILD SUCCESS**, Tests run: 19, Failures: 0, Errors: 0, Skipped: 0.
- Dev-test runner
  (`cd market-data-collector && mvn -q clean compile && mvn -q dependency:build-classpath -Dmdep.outputFile=/tmp/mdc-cp.txt && java -cp "target/classes:$(cat /tmp/mdc-cp.txt)" io.github.dp3510.market_data_collector.dev_tests.RunAllDevTests`)
  → **ALL_MDC_DEV_TESTS_OK** (all 7 markers incl. new
  PROCESSING_PROGRESS_DEV_TEST_OK).

## Files changed

- `dev_tests/in_memory/RecordingTerminalProgress.java` — rewritten (final
  state + unit accounting).
- `dev_tests/in_memory/RecordingProgressController.java` — rewritten
  (per-session model + parent recording).
- `dev_tests/in_memory/StubInfraPlaneAdapter.java` — NEW.
- `dev_tests/TerminalProgressSupportDevTest.java` — ported + 4 new tests.
- `dev_tests/ProcessingProgressDevTest.java` — NEW (load path).
- `dev_tests/IntegrityProgressDevTest.java` — rewritten stubs + 1 new
  cluster scenario + nested assertions on all 3 tests.
- `dev_tests/RunAllDevTests.java` — registered `ProcessingProgressDevTest`.

## Notes / residual

- Archive download/parse/merge bars (`klines-archive-*`,
  `aggtrades-archive-*`, `market-frames-merge`) are NOT exercised by dev
  tests — they require remote binance archive fetches; covered by
  `ProcessingTerminalProgressTest` fakes at signature level and by the
  recommended manual `$ load-binance-*` / `$ validate-integrity` runs.
- `documents-replace` and the `documents-recover` FAILED outcome are not
  triggered (all writes succeed, compares stay clean by construction);
  `TerminalProgressSupportDevTest` covers `completeFailed`/`completeInterrupted`
  finalization generically.
- Tests are deterministic: no threads, no network, fixed fixtures; global
  state (ModuleManager, Remote* statics) saved/restored in `finally`.
