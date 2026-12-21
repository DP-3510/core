# Review — ki-09 (D3 emit onWorkloadFinished on force-finalize + discard)

**Verdict: APPROVED** (r1, source-level; reviewer lacked exec — orchestrator to rely on implementer's 127/0/0 execution-package run + final wave verify)

## Verified
- forceFinalizeRun: per-task claims -> aggregate FAILED/"shutdown-drain-exceeded" -> trySetTerminalOutcome loop -> notifyWorkloadFinishedListeners. Spec ordering matched.
- discardUnadmittedRun: finalized CAS -> aggregate/emit -> notify; both callers (admission-ceiling :432, dispatch-escape :1042) route through it.
- Exactly-once via shared WorkloadRun.tryClaimFinishedNotification CAS; RunAggregationListener latch countDown idempotent; rollbackEscapedRun cannot double-notify (activeRuns membership routes to exactly one path).
- Listener isolation: per-listener try/catch, siblings unaffected.
- Advisory fast-path (:265) confirmed pre-run-build, correctly silent.
- Tests non-vacuous (racing-caller ceiling test, reflection-invoked discard test, shutdown straggler test).
- Style compliant.

## Non-blocking
- LOW outcome-content race (implementer-flagged): straggler can win finished-notification claim in microseconds window -> honest aggregated result instead of forced FAILED message; exactly-once preserved. Accepted per spec's ordering nit.
- LOW listener-before-finalize ordering (pre-existing, spec-acknowledged).
