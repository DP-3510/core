# Review — EXE-04 (round 1)

- Step: EXE-04 — Manager schedule-error reconciliation (AUD-001 fix)
- Stage: implementation
- Review round: 1
- Date: 2026-12-17
- Reviewer: independent subagent review
- Verdict: **APPROVED** (conditional — see "Tree-compile blocker" below; no step defects found)

## Evidence inspected

- `git diff core/src/main/java/io/github/dp3510/core/execution/ExecutionManagerModule.java` — full hunk reviewed line-by-line.
- `ExecutionManagerModule.java:529-538` — `run.tryArmPendingTaskCount(builtTaskRuns.size())` armed once after the `registerTaskRun` loop and BEFORE `attachRegisteredListeners`, the admission paths, the `buildError` path (`:595-603`), the empty-run path (`:607-610`), and `scheduler.scheduleWorkload` (`:612`). Arming precedes every dispatch path. ✓
- `ExecutionManagerModule.java:595-603` — `buildError` path now calls `TaskRunExecutionSupport.reconcileUndispatchedTaskRuns(run, builtTaskRuns, run.getPendingTaskCount(), buildError)` — shared-counter reconcile, `failAllTaskRuns` gone. ✓
- `ExecutionManagerModule.java:614-656` — schedule-error branch implements D-EXE-4 exactly:
  1. `failDispatchRejectedTaskRunsQuietly` narrow pass first (REJECTED + outcome==null only, plus null-slot accounting).
  2. `countProvenAcceptedTaskRuns` = `dispatchState == ACCEPTED || startedAtNanos > 0` (`:1065`).
  3. `countAmbiguousTaskRuns` = `outcome == null && (NOT_SUBMITTED || SUBMISSION_IN_PROGRESS)` (`:1089-1094`).
  4. Three-way decision: `provenAccepted > 0` → WARNING log, falls through to success (`:632-639`); `provenAccepted == 0 && ambiguous == 0` → `could not be dispatched` error return (`:640-646`); `provenAccepted == 0 && ambiguous > 0` → WARNING + success, run stays tracked, **no FAILED synthesized for ambiguous slots** (`:647-655`). Matches §1 D-EXE-4/D-EXE-6 verbatim. ✓
- `TaskRunExecutionSupport.java:223-300` — `reconcileUndispatchedTaskRuns` skips ACCEPTED/outcome!=null slots; `failDispatchRejectedTaskRuns` touches only REJECTED+outcome==null. Both decrement via `completeTaskRunSlot` → shared `pendingTaskCount`. ✓
- `failAllTaskRuns` fully removed: zero references in `core/src/main` (only stale comments in `ExecutionManagerDispatchFailureRegressionTest.java`, owned by EXE-05). ✓
- `terminalTaskCount` diagnostic-only: only remaining use is `incrementAndGet` at `ExecutionManagerModule.java:2249`; `getTerminalTaskCount()` is never read for a dispatch decision. ✓
- Helpers (`:1040-1103`) each wrap bodies in try/catch with `ProcessingResult.error(LogStatus.EXCEPTION, ...)`; counting helpers return 0 on exception — collapses to the zero-accepted error branch, which cannot falsify slots (narrow pass already ran; accepted work finalizes via listeners). Exception isolation adequate. Style conforms (4-space, one-param-per-line, `catch`/`else` on new line, section placement where `failAllTaskRuns` lived).

## Commands run (evidence produced by this reviewer)

- `cd core && mvn -q -B -ntp -DskipTests compile` → **fails only in `core/RegistryBootstrapModule.java`** (32 errors, all `cannot find symbol: emitManagementResult` — the known CORE-3 sibling break; zero errors in `execution/**`). Expected; not an EXE-04 defect.
- Isolated `javac -proc:none` of all 67 `execution/**` sources against the Maven test classpath + `-sourcepath src/main/java` → **exit 0, clean**.
- Isolated `javac` of `ExecutionManagerFaultInjectionTest` + manual JUnit Platform launcher (6.1.3) → **4/4 tests pass** (Throwable/Error rollback path unchanged).
- Same harness: `TaskRunExecutionSupportTerminalOutcomeTest` → **7/7 pass** (first-wins CAS mechanism intact, D-EXE-5 preserved).
- Same harness: `ExecutionManagerDispatchFailureRegressionTest` → **1/4 pass, 3 fail** — inspected and confirmed as *expected* fallout owned by EXE-05: the fakes (e.g. `FailingScheduler` at test `:611-627`) return schedule errors with zero dispatch-state marks, so slots are legitimately `ambiguous` under D-EXE-6 and the manager correctly returns WARNING+success instead of synthesizing FAILED. EXE-05 (`depends_on: [EXE-04]`) exists precisely to re-express these fakes through the marking contract.

## Findings

None blocking.

### Non-blocking observations

1. On a (near-impossible) exception inside `countProvenAcceptedTaskRuns`/`countAmbiguousTaskRuns`, both return 0 → decision collapses to the proven-zero error branch. This cannot falsify any slot (the narrow REJECTED pass already ran and accepted work finalizes via listeners), so it is a cosmetic misreport at worst. Acceptable.
2. `failDispatchRejectedTaskRunsQuietly` catches `Exception` only; the underlying `TaskRunExecutionSupport.failDispatchRejectedTaskRuns` already catches `Throwable`/OOM internally, so coverage is complete.
3. The ambiguous>0 branch intentionally leaves the run tracked until real terminal events or force-finalization — this is the documented D-EXE-6/OQ-1 trade-off, not a defect.
4. Stale `failAllTaskRuns`/`terminalTaskCount` comments remain in `ExecutionManagerDispatchFailureRegressionTest.java` — explicitly owned by EXE-05 test-contract alignment.

## Tree-compile blocker (conditional note)

Full `mvn compile`/`test` cannot pass tree-wide until CORE-3's missing `emitManagementResult` helper lands (sibling step, completion agent in flight). EXE-04's acceptance compile/test criteria were verified via isolated javac of all execution sources (clean) and a manual JUnit run of the named test class (4/4). A final `mvn test -Dtest='ExecutionManagerFaultInjectionTest'` re-run is recommended once the tree compiles — expected to pass unchanged.

## Another review pass required?

No — unless the CORE-3 fix reveals interactions (unlikely; disjoint files). EXE-05 should re-verify the three failing regression tests after aligning fakes to the marking contract.
