# Review — ki-11 (D5 opt-in abandon-timeout watchdog)

**Verdict: APPROVED** (r1, adversarial concurrency review)

## Verified
- Config: 12-arg ctor delegates to 13-arg (0L default); builder parses EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS, rejects <0.
- Stamps: cancelRequestedAtNanos CAS first-write-wins + abandonInterruptAtNanos volatile; stamped at ALL 4 entry points (requestWorkloadCancellation, requestGlobalShutdown wave-1, onAppActivityChanged, FAIL_FAST sibling).
- Watchdog: single lazy daemon (CAS-created only when timeout>0 && !shutdownInitiated), 100ms poll, escalation = stamp -> requestCancellation(escalation,hard) -> 250ms grace -> forceFinalizeRun("cancellation-abandoned").
- Exactly-once: finalized CAS authority; watchdog-vs-completion and watchdog-vs-shutdown races collapse correctly; checkAbandonDeadline rechecks finalized.
- Interrupt reaches stuck worker via token ancestry tracking (workload token included).
- Default-off: returns before CAS/thread; stamps still written (intended).
- Tests non-vacuous: escalation order proven via interrupt<finish timestamps; FAIL_FAST deterministic via gate; default-off asserts no watchdog.
- Docs complete (new argument page, READMEs, cancellation doc, contracts, known-issues, CHANGELOG).

## Non-blocking (5 LOW/INFO)
markAbandonInterruptSent single-writer assumption; shutdown-restart race self-corrects; escalation failure not retried (finalize still bounds); 100ms idle poll manager-lifetime; stamps written even when disabled.
