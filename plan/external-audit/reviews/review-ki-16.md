# Review — ki-16 (R-1 permit-Error slot leak)

**Verdict: APPROVED** (r1)

## Verified
- All Throwable paths from acquirePermit fall through to task.run() with permitHeld=false/permitResult=null; release guard permitHeld && permitResult!=null prevents unheld/double release.
- OOM-before-Throwable ordering correct in both scopes; T-0002 preserved (locks exit before ProcessingResult construction).
- OOM-during-acquire running task is safe: completeTaskRunSlot decrement doesn't allocate; fireWorkloadFinished has own OOM catch.
- Outer catch(Throwable) consistent with "never silent thread death" contract; runTaskRunAndNotify finally unaffected.
- Test non-vacuous (pre-fix: StackOverflowError kills worker before task.run -> latch timeout).
- Style compliant.

## Residual (tracked, non-blocking)
- acquirePermitUnits: OOM during WorkerPermit construction after tryAcquire grant leaks semaphore units permanently (narrow window). Recorded in 03-hardening-backlog.md.
