# Review — MDC-05 Progress dev-test coverage

Verdict: **APPROVED**

Reviewer: independent subagent. Scope judged: MDC-05 test/double files only
(`dev_tests/in_memory/{RecordingTerminalProgress,RecordingProgressController,
StubInfraPlaneAdapter}.java`, `TerminalProgressSupportDevTest.java`,
`ProcessingProgressDevTest.java`, `IntegrityProgressDevTest.java`,
`RunAllDevTests.java`). The working tree mixes uncommitted
archive-integrity-repair + MDC-01..04 + user `DataHandler` edits; those were
not reviewed here.

## Checklist results

1. **Scope map** — `git status`/`git diff` confirm the MDC-05 file set matches
   the report. `RunAllDevTests.java` also gained registrations for
   `MarketFrameParserDevTest`/`ArchiveContentValidatorDevTest` — those belong
   to the archive-integrity-repair initiative sharing the same runner; harmless
   and required for `ALL_MDC_DEV_TESTS_OK`.

2. **Double fidelity vs core contracts** — verified against
   `core/interfaces/LxTerminalProgressInt.java`,
   `LxTerminalProgressControllerInt.java`, and
   `core/tools/progress/TerminalProgressController.java`:
   - Per-session model is correct: every `startProgress`/`startStepProgress`
     overload (incl. the `parentProgress` variants added by CORE-NESTED)
     creates a new `RecordingTerminalProgress`; `parentProgresses` records the
     exact parent object per session.
   - `hasActiveProgress()` scans for any non-final session, matching the real
     controller's lazy purge of final sessions (`purgeFinalSessionsUnsafe`,
     `TerminalProgressController.java:456`). Finalized children free the gate —
     exercised by `testChildProgressBindsToParent`.
   - `finalState` set by all three `complete*()` methods mirrors real final
     semantics; `advanceStep`/`advanceSteps(n)`/`advanceSkippedSteps(n)` unit
     accounting matches the interface contract.
   - Minor accepted divergence: the fake records `parentProgress == null` for
     the no-parent overloads, while the real controller attaches such starts
     to the innermost live session. In practice unreachable here —
     `tryStartStepProgress` gates on `hasActiveProgress()` and all child bars
     go through `tryStartChildStepProgress` with an explicit parent.
   - `fetchState()` returns null; `TerminalProgressSupport.finishProgress`
     only uses it for the interrupted check, so outcome routing
     (completed/failed/interrupted) is faithfully tested.

3. **Non-vacuous assertions** — assertions check exact bar names
   (`timestamps-parse`, `market-data-json-build`, `documents-place`,
   `documents-validate`, `documents-fetch`, `documents-recover`,
   `documents-compare`, `aggtrades-cluster-parse`, `aggtrade-bounds-derive`,
   `aggtrade-bounds-build`, `kline-bounds-check`,
   `remote-report-update`, `remote-repaired-report-update`,
   `collection-preparation`, `market-data-collection`,
   `integrity-validation`), exact session counts per day-pair (incl. 26 nested
   child sessions in the cluster scenario — hand-verified against
   `IntegrityProcessing.java:382-495` and helper bar sites), exact advance
   calls and step units (e.g. `documents-validate` 4 calls/8 units =
   kline 1 + aggTrades 3 per day), parent identity (`parentProgress ==
   collectionProgress` for EVERY child), finalize-once per session
   (`isFinal()` + exactly one of complete/completeFailed/completeInterrupted),
   skipped-step semantics on injected day failure, and `totalSteps ==
   MDC_CLUSTER_SIZE` for cluster-parse bars. Not "a bar existed" testing.

4. **`StubInfraPlaneAdapter` coverage** — overrides only the infra boundary
   (`existDocsById` → `{id: bool}` map honoring `missingExistenceIds`;
   `fetchDocsById` → id→doc lookup; `placeDocs`/`replaceDocsById`/
   `replaceOwnedReportContentById` → success + counters). Signatures verified
   against `InfraPlaneAdapter.java:209-545`; the one-arg
   `replaceOwnedReportContentById(JsonNode)` overload overridden is exactly
   what `DateHandler.java:180` calls. Real `ProcessingValidator.
   validateIdsInBatches`, `DataHandler.fetchDocsInBatches`/`recoverKlines`/
   `recoverAggTradesCluster`, `DocumentWriteSupport.placeDocsInBatches`,
   `ArchiveContentValidator.compare*`, `AggTradeBoundsDeriver`, and
   `DateHandler` report persist all execute. Stored docs are built by the
   production `KlineJsonParser`/`AggTradesJsonParser`, so content compare sees
   real parser output. Accepted limitation (documented in report): `placeDocs`
   does not make docs fetchable afterwards, so the "unfetched ids" second
   recovery path is not exercised — the fixture pre-populates all cluster docs
   as fetchable, which is why `documents-recover` correctly sees exactly 1
   session/day. `documents-replace` and recover-FAILED outcome remain
   uncovered (noted as residual; generic finalize covered by
   `TerminalProgressSupportDevTest`).

5. **`RunAllDevTests` registration** — `ProcessingProgressDevTest.processing()`
   added between `TerminalProgressSupportDevTest` and
   `IntegrityProgressDevTest`; runner prints `ALL_MDC_DEV_TESTS_OK`.

6. **DP-3510 style** — section comments, import header order, one-param-per-
   line signatures, indexed for-loops (no streams/lambdas), one-line getters,
   `// TESTS`/`// ASSERTIONS`/`// TOOLS` grouping, global-state save/restore in
   `finally`. `require()` helper throwing `RuntimeException` matches existing
   dev-test convention (main()-based infra-free tests, not surefire).

7. **Verification re-run (this review)** —
   - `mvn -B -ntp -f market-data-collector/pom.xml clean verify` →
     **BUILD SUCCESS**, Tests run: 19, Failures: 0, Errors: 0.
   - Dev-test runner (`dependency:build-classpath` +
     `java -cp target/classes:... RunAllDevTests`) → all 7
     `*_DEV_TEST_OK` markers incl. `PROCESSING_PROGRESS_DEV_TEST_OK`, then
     **ALL_MDC_DEV_TESTS_OK**.

## Notes (non-blocking)

- Archive download/parse/merge bars remain uncovered by dev tests (need
  remote binance archives) — covered at signature level by
  `ProcessingTerminalProgressTest` and manual runs; acceptable per report.
- `IntegrityProgressDevTest` stubs now cut to the infra-bound surface only
  (`fetchKlines`, `openAggTradesClusters`); real `ProcessingValidator`,
  `fetchDocsInBatches`, recover, compare, and repaired-report write all run —
  coverage strengthened vs the pre-MDC-05 stubs, not weakened.
