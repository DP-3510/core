# Review — ki-12 (D6 staged state-track consolidation)

**Verdict: APPROVED** (r2; r1 CHANGES-NEEDED 1 MEDIUM -> fix -> r2 APPROVED)

## r1 MEDIUM -> resolution verified r2
forceFinalizeRun per-task lifecycle drive now uses toTaskTerminalState(taskRun.getOutcome()) — identical mapping to RunAggregationListener (:2034); null-outcome impossible post-claim (first-wins outcome only written in synchronized trySetTerminalOutcome); enum exhaustive (4 values); defensive null -> STOPPED not NPE. Regression test non-vacuous (pre-claims COMPLETED, asserts state stays COMPLETED through forceFinalizeRun).

## Verified (r1)
- state field + setState fully deleted; zero .setState( in src/main; lifecycle bound before publication (volatile -> CHM safe publication); only 2 construction sites both bind.
- trySetTerminalOutcome narrowed 3-arg, synchronized, first-wins unchanged; all call sites updated.
- driveLifecycleToTerminal: idempotent, T-0002 clean, defensive terminal retry.
- Scheduler SPI diagnostic-only confirmed (zero production callers of mark*/fetch* taskRunStates).
- INFO items resolved: transient-window comments on getState() (both models), cancel-wins comment on driveLifecycleToTerminal.

## Non-blocking residual
- Designed transient window: getState() may lag outcome until listener drive (zero production readers; fetchWorkloadStates authoritative).
- STOP_REQUESTED -> cancel-wins STOPPED semantics (deliberate, documented).
