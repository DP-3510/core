# Review ki-02 — Atomic first-wins terminal-outcome claim on TaskRun (D1+D2)

- step: ki-02 | stage: implementation | round: 1 | date: 2026-12-16
- verdict: **CHANGES_REQUESTED** (one small spec-literal fix)

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/execution/models/TaskRun.java` — `volatile outcome/state/finishedAtNanos/errorMessage` (L22–30); `synchronized trySetTerminalOutcome(outcome,state,finishedAtNanos,errorMessage)` at L96–111: returns `false` when `outcome != null`, else writes all four fields as one unit. No `ProcessingResult` inside monitor (T-0002 satisfied). Public non-atomic setters retained at L58–74 (compat; D6 documented divergence).
- `TaskRunExecutionSupport.java`: L59 straggler early-exit `getOutcome() != null`; L152–158 `failTaskRunDispatch` claims first, early-returns on loss (slot consumed via finally L182); notification at L175 gated on `tryClaimTerminalNotification()`; L253–258 `executeTaskRun` claims before building result, snapshot L260–271 reads back recorded values, `Math.max(0L, …)` clamp L267, `failureResultSummary` only when claimed L270; L281–307 exception path identical claim; L78 `tryClaimTerminalNotification()` before `notifyTaskRunFinished`.
- `ExecutionManagerModule.java` `forceFinalizeRun` L884–964: `finalized` CAS gate → `run.tryClaimFinishedNotification()` claimed without firing (D3 preserved, cites EXE-11) → per-slot `tryClaimTerminalNotification()` on every slot early (L908–913) → `aggregateWorkloadResult(FAILED, "shutdown-drain-exceeded")` → `finalizeStragglerTaskProgressQuietly` (discriminates on `outcome == null` at L1517 — ordering honored: runs BEFORE outcome claims) → `trySetTerminalOutcome(FAILED,...)` on still-open slots (L931–943). No `onWorkloadFinished` — D3 intact.
- Grep: only remaining `taskRun.setState(RUNNING)`/`setStartedAtNanos` at L197–198 (non-terminal, correct). `run.setOutcome/...` hits are WorkloadRun-level (guarded by tryClaimFinishedNotification) — out of D1/D2 scope. **All TaskRun terminal write paths route through the claim.**
- `discardUnadmittedRun` (L1046–1089) does not claim per-slot outcomes — justified: never-admitted runs have no in-flight workers.
- Test file `TaskRunExecutionSupportTerminalOutcomeTest.java`: 3 latch-based tests (no sleeps in race paths): 25-iteration two-thread claim race; deterministic dispatch-failure-vs-in-flight-worker via LatchTask; reflection-invoked `forceFinalizeRun` mid-flight → FAILED/`shutdown-drain-exceeded` recorded, zero task/workload notifications post-finalize.

## Concurrency analysis

- `synchronized` check-and-set + `volatile` fields: atomic, no lost updates; all three terminal writers funnel through it.
- Two-phase ordering in `forceFinalizeRun` is race-safe: worker winning outcome claim still loses notification claim → suppressed but records real outcome. `tryClaimTerminalNotification` claimed by exactly one of {fail path, worker, force-finalize} → exactly-once notification holds in every interleaving.
- Double counter-slot consumption (worker finally + fail path finally → counter can reach −1) is pre-existing and now harmless: `fireWorkloadFinished` triggers only on `==0`, and outcome claim precedes notification/decrement. Non-blocking.
- Theoretical nit: exception-path duration `recordedFinished - recordedStarted` huge if `startedAtNanos==0` — unreachable in practice. Non-blocking.

## Blocking finding

| # | Severity | Finding | Required fix |
|---|---|---|---|
| 1 | Minor / spec-literal | Spec requires losing claim to be "ignored (logged at debug/info level, not an error)" — currently claim loss is fully silent: `trySetTerminalOutcome` returns `false` with no log, and neither `executeTaskRun` (L253) nor `failTaskRunDispatch` (L152) logs on claim loss. | Add an INFO-level `ProcessingResult` log on claim loss at the call sites, e.g. `ProcessingResult.successWithoutOutput(LogStatus.INFO, "Terminal outcome already claimed for task run [" + id + "]; keeping recorded outcome.", true)`. DP-3510 has no DEBUG level → INFO satisfies "debug/info". |

## Non-blocking observations

- Optional: claim `tryClaimTerminalNotification` per slot in `discardUnadmittedRun` for symmetry — unreachable today, out of scope.
- Test 2 asserts `remainingTaskRuns` → −1 (double consumption); correct as documentation of existing semantics.

## Verification

Reviewer lacked exec. Implementer evidence in STATUS.md: targeted 26/0/0 and full `clean verify` 999/0/0. Orchestrator re-ran focused suite.

## Re-review needed

Yes — trivial re-check after the INFO log is added (single pass over claim-loss sites). No test changes needed.
