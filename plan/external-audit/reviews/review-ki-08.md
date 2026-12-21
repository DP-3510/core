# Review — ki-08 (docs pointers for kept limitations)

**Verdict: APPROVED** (r2; r1 CHANGES-NEEDED -> fix-cycle -> r2 APPROVED)

## r1 findings -> resolution
1. MEDIUM broken LogStatus table in ProcessingResult.md — FIXED (paragraph moved below table, 6 rows contiguous, verified r2).
2. LOW exactly-once overstatement — FIXED in known-issues.md, multi-task-and-cancellation.md, contracts.md (CAS-race caveat: straggler can deliver honestly-aggregated result; exactly-once holds).
3. LOW stale ModuleManagerModule.java comment — FIXED ("absent from the consumer contract docs; see known-issues.md").

## Verified accurate (r1 spot-checks)
All referenced symbols exist (trySetTerminalOutcome, tryClaimFinishedNotification, resetForTests x2, QUEUE_CAPACITY=8192, SHUTTING_DOWN/TERMINATED, all 8 new env vars); retry grammar matches sender verbatim; kept limitations D4/D5/D6/D16 + MAX_WORKLOADS gap all retained; resolved items moved to preamble; anchors resolve; no contradictions with untouched pages.

## Caveat
Docs describe ki-09/ki-14 behavior that is implemented-but-uncommitted; if later review forces changes, execution docs need a re-pass (wording already softened for the known CAS race).
