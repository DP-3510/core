# Verification — EXE-09 (AUD-001 full verification sweep)

- Step: EXE-09 (tests/verification stage, spec sections/01-execution-dispatch.md §3 ~lines 259-272)
- Agent: 26c6652f (verification-only; no source edits)
- Date: 2026-12-17
- Verdict: **VERIFIED**

## Commands run and results

| # | Command | Result |
|---|---------|--------|
| 1 | `mvn -B -ntp -f core/pom.xml clean verify` (run 1) | FAIL — 1364 tests, 21 errors, all `NoClassDefFoundError`/`ClassNotFoundException` for anonymous inner test classes in `CommandSetterModuleTest`, `TerminalCommandControllerModuleTest`, `TerminalModuleTest`, `EnvironmentInspectorToolTest`, `InterruptibleInputStreamModuleTest` |
| 1 | `mvn -B -ntp -f core/pom.xml clean verify` (retry ~60s later) | **PASS** — `Tests run: 1364, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS (~1:08 min) |
| 2 | `mvn -B -ntp -f core/pom.xml -Pconcurrency-tests test -Dtest='ExecutionManagerPartialDispatchAccountingTest,ExecutionManagerDispatchReconciliationTest,ExecutionManagerDispatchFailureRegressionTest,TaskRunExecutionSupportTerminalOutcomeTest,TaskRunExecutionSupportCancellationTest,ShutdownUnderLoadTest'` | **PASS** — `Tests run: 29, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS (22s). Per-class: PartialDispatchAccounting 9, DispatchReconciliation 5, DispatchFailureRegression 4, ShutdownUnderLoad 2, TerminalOutcome 7, Cancellation 2 |
| 3 | `mvn -B -ntp -f core/pom.xml -Pconcurrency-tests verify` | **PASS** — `Tests run: 1406, Failures: 0, Errors: 0, Skipped: 0` (+42 concurrency-profile tests), full verify incl. jar/cyclonedx/japicmp-compat-report: BUILD SUCCESS (~1:06 min) |

## Analysis of the transient first-run failure

Concurrent-build interference on `core/target/`, not an EXE regression:

- Surefire report for `TerminalModuleTest` finalized at 18:43:24.613, but anonymous inner-class `.class` files (`TerminalModuleTest$1.class` … `$12.class`) were written at 18:43:24.757+ — `test-classes/` was being rewritten after the test JVM had run and reported `ClassNotFoundException`.
- Retry with no competing build: all 1364 tests pass, including every previously erroring class.
- All 21 errors were in terminal/setter/tooling test classes — unrelated to the execution domain — consistent with sibling in-flight activity (~50 modified files across registry/security/execution areas at the time).

## Classification

- No execution-domain failures in any run.
- First-run anomalies classified as concurrent `target/` interference (sibling in-flight); resolved on retry.
- Compilation of all 366 main + 227 test sources succeeded on every run.

## Notes

- Working tree remained dirty with in-flight AUD-001/SEC work; all gates green against tree state as of 18:46.
- Orchestrator lesson recorded: serialize Maven builds across sibling agents to avoid `target/` interference.
