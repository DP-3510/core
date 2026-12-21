# Review — net-1 (round 1)

- Step: net-1 — Bounded HTTP body-reader queue (F28)
- Stage: implementation review
- Date: 2026-12-18
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/modules/ClientsModule.java`,
  `core/src/main/java/io/github/dp3510/core/builders/env/modules/ClientsModuleBuilder.java`,
  `core/src/main/java/io/github/dp3510/core/tools/network/NetworkRequestSenderModule.java`,
  `core/src/test/java/io/github/dp3510/core/tools/network/NetworkRequestSenderAuditRemediationTest.java`,
  `ModulesDefaultsTest.java`, `ModulesNegativePathsTest.java` (full files read where needed).
- PLAN.md step net-1 acceptance; STATUS.md.
- Reviewer-run verification:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='NetworkRequestSenderAuditRemediationTest,ModulesDefaultsTest,ModulesNegativePathsTest' -DfailIfNoTests=false`
    → **FAILED 3/3 runs**: `testWaitEnabledBodyReaderQueueTimesOutAndRejects:235 no body reader started within the wait window` (10.10 s elapsed = await timeout).
  - Same test solo → PASS (1.44 s). `NetworkRequestSenderAuditRemediationTest` alone → PASS (10/10).
  - `NetworkRequestSenderAuditRemediationTest,ModulesDefaultsTest` → PASS (30/0); `...,ModulesNegativePathsTest` → PASS (25/0).
  - `bash tools/docs/check-docs.sh` → `docs checks: OK` (516 files, markdownlint 0 issues, links OK, freshness OK).
- Surefire XML/system-out of the failing run: exactly one `[body-read] ... body-reader-queue-full` WARNING and two `Terminal progress ... interrupted after 00:00:10` entries — consistent with the diagnosis below, not with a production-code hang.

## Findings

### B1 (blocking) — New queue tests are nondeterministically broken: `awaitAnyReadStart` monitors only 2 of 3 latch streams

`NetworkRequestSenderAuditRemediationTest.java`:

- `testWaitEnabledBodyReaderQueueTimesOutAndRejects` (~line 235) and `testFullBodyReaderQueueRejectsWithWarning` (~line 190) both call
  `awaitAnyReadStart(firstStream, secondStream, 10)` while THREE sends race on `thirdStream` too.
- `ScriptedHttpClient.SCRIPT` is a `ConcurrentLinkedQueue` (`core/src/test/java/io/github/dp3510/core/fault/http/ScriptedHttpClient.java:107`): the stream bound to each send is decided by `client.send()` arrival order, but body-reader task submission order is scheduled independently afterwards. Under load the send draining `thirdStream` can win the single pool thread while the sends holding `firstStream`/`secondStream` end up queued and rejected — so neither monitored stream ever starts and the helper times out at 10 s even though the production behavior is correct.
- Reproduced: the prescribed trio command failed 3/3 reviewer runs on exactly this assertion; the same test passes in isolation and in every pairwise combination. Surefire output shows the expected single `body-reader-queue-full` WARNING plus two sends still legitimately in-flight (one running on the unmonitored `thirdStream`, one queued) when the assertion fired.

Required fix (test-only): make the read-start wait cover all three latch streams — e.g. extend `awaitAnyReadStart` to varargs/`LatchInputStream...` and pass `firstStream, secondStream, thirdStream` in both tests (or await `awaitSendCount(client, 3)` first and then poll any of the three). `testCancelledQueuedBodyReaderTaskIsPurged` is unaffected (only two latch streams exist at that point).

## Production-code deep-check (all verified clean)

- **Permit lifecycle**: `tryAcquire(waitMillis)` happens before `executor.submit`; release is exactly-once via `AtomicBoolean.compareAndSet` in `releaseBodyReaderPermit` (NetworkRequestSenderModule.java:1494-1510). Covered paths: wrapped `run()` releases when the task leaves the queue (line ~1249-1256), `RejectedExecutionException` catch releases + closes + WARNING-rejects (1264-1270), stall-cancel path does `cancel(true)` + `executor.purge()` + CAS release (1283-1288). No double-release (CAS), no leak on the rejection/timeout paths.
- **Interrupt/RuntimeException catch paths** (1327-1335) do not explicitly release, but the submitted task remains queued/running and releases via the wrapped `run()`; if the executor is later recreated the stale semaphore is discarded with it. No permanent permit leak in practice — non-blocking note only.
- **Bounded queue is the hard cap**: `new LinkedBlockingQueue<Runnable>(queueCapacity)` (1452); semaphore permits == resolved queue capacity, both from the same immutable `ClientsModule` config, so `permits-held == queued-not-running tasks <= queueCapacity` — the semaphore can never admit a task the queue cannot hold, and queue-full ⇒ all permits held ⇒ `tryAcquire` fails. WAIT_ENABLED semantics are coherent (permits guard queue slots only; running readers release immediately).
- **Executor recreation race**: semaphore is published before the executor inside the creation lock (1420-1421); a submit racing a shutdown executor lands in the `RejectedExecutionException` catch → bounded WARNING. Sound.
- **BC**: all five pre-existing `ClientsModule` constructors still exist and delegate down the chain to the new 26-arg ctor (verified full file, lines 88-515); the previous longest ctor delegates with `DEFAULT_HTTP_BODY_READER_QUEUE_CAPACITY, false, 0` (equivalent to the `<=0 → default` send-time fallback used by the no-arg ctor's `0`).
- **Builder**: all three env vars parsed (`HTTP_BODY_READER_QUEUE_CAPACITY` default 256, `HTTP_BODY_READER_WAIT_ENABLED` default false, `HTTP_BODY_READER_WAIT_MILLIS` default 0), all three added to the single `getSuccess()` gate, `validatePositiveLong` + `Integer.MAX_VALUE` bound on capacity, `validateNonNegativeLong` on wait millis, `(int)` cast safe after the bound check. Env names match the module field names.
- **Docs**: 6 new pages under `docs/2.0.0/arguments/clients/` and `docs/reference/configuration/variables/clients/` plus README index updates; `check-docs.sh` green (reviewer-run).

## Non-blocking observations

- `HTTP_BODY_READER_WAIT_MILLIS` has no upper bound and `WAIT_ENABLED=true` with `WAIT_MILLIS=0` degrades to a non-blocking `tryAcquire(0)` — acceptable, matches "bounded wait" contract.
- Builder rejects env `HTTP_BODY_READER_QUEUE_CAPACITY=0` via `validatePositiveLong` even though the module doc says `<=0` falls back — same convention as the pre-existing `HTTP_BODY_READER_POOL_SIZE`; consistent, no action.
- Delegating ctor passes the resolved default (256) rather than `0` for queue capacity — behaviorally identical at send time.

## Re-review requirement

Yes — after B1 is fixed, a focused re-run of the trio test command (preferably repeated, since the defect is load-dependent) is required before approval.
