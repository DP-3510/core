# Review — net-1 (round 2, focused re-review)

- Step: net-1 — Bounded HTTP body-reader queue (F28)
- Stage: implementation re-review (B1 fix verification)
- Date: 2026-12-18
- Verdict: **APPROVED**

## Scope

Focused re-review of the single blocker B1 from `reviews/review-net-1.md`
(`awaitAnyReadStart` monitored only 2 of 3 latch streams). Production code was
already verified clean in round 1 and is untouched by this rework — only
`NetworkRequestSenderAuditRemediationTest.java` changed.

## Evidence inspected

- `git diff HEAD` of
  `core/src/test/java/io/github/dp3510/core/tools/network/NetworkRequestSenderAuditRemediationTest.java`
  (full test file diff plus direct reads of `awaitAnyReadStart` ~line 439,
  `awaitSendCount` ~line 428, `tallyQueueRejection`, `auditClientsModuleF28`,
  and both new tests at lines ~161-260).
- STATUS.md reviewer note updated to REVIEWING before verification.
- Reviewer-run verification (3 runs, defect is load-dependent):
  - `cd /home/main/Projects/Repositories/own/sdks/core && mvn -B -ntp -f core/pom.xml test -Dtest='NetworkRequestSenderAuditRemediationTest,ModulesDefaultsTest,ModulesNegativePathsTest' -DfailIfNoTests=false`
    → run 1: BUILD SUCCESS, **45 tests, 0 failures** (14:32:21)
    → run 2: BUILD SUCCESS, **45 tests, 0 failures** (14:32:31)
    → run 3: BUILD SUCCESS, **45 tests, 0 failures** (14:32:41)
  - Combined with implementer's reported 3× green, the prescribed trio
    command is now 6/6 green.

## B1 fix verification

The required fix was: "make the read-start wait cover all three latch streams
(e.g. extend `awaitAnyReadStart` to varargs and pass
`firstStream, secondStream, thirdStream` in both tests)."

Verified in the actual code:

- `awaitAnyReadStart` is now `private boolean awaitAnyReadStart(long timeoutSeconds, LatchInputStream... streams)`
  (line ~439) — the loop polls `streams[i].isReadStarted()` for every
  argument, so any subset size works.
- `testFullBodyReaderQueueRejectsWithWarning` (line 193) and
  `testWaitEnabledBodyReaderQueueTimesOutAndRejects` (line 240) both call
  `awaitAnyReadStart(10, firstStream, secondStream, thirdStream)` — all
  three latch streams are monitored, so whichever send's body-reader task
  wins the single pool thread is observed regardless of the
  `client.send()` arrival-order vs. reader-submission-order race that
  caused B1.
- `testCancelledQueuedBodyReaderTaskIsPurged` (line 284) correctly keeps
  two streams (`runningStream, queuedStream`) — only two latch streams
  exist at that point; unaffected as predicted in round 1.
- Assertions remain deterministic: pool size 1 + queue capacity 1 + three
  racing sends ⇒ exactly one reader runs, one task queues, one submit is
  rejected; `assertEquals(1, rejectedCount)` via `tallyQueueRejection`
  (which also pins WARNING status + `[body-read]`/`body-reader-queue-full`
  markers) is invariant to which send loses the race. `awaitSendCount(client, 3)`
  (line 194/241) now additionally guarantees all three sends reached the
  scripted client before `releaseLatch.countDown()`, removing any residual
  timing dependence on send dispatch.

## Findings

None. B1 is resolved as prescribed.

## Non-blocking observations

- The pre-existing `testWaitEnabledBodyReaderQueueTimesOutAndRejects`
  signature/order change (`awaitAnyReadStart(timeoutSeconds, streams...)`)
  is internal to the test class; no API impact.
- Round-1 non-blocking observations (unbounded `HTTP_BODY_READER_WAIT_MILLIS`,
  builder `<=0` convention, delegating-ctor default) stand unchanged and
  remain non-blocking.

## Re-review requirement

None — step is approved. Recommend the orchestrator mark net-1 DONE and
proceed to dependent steps.
