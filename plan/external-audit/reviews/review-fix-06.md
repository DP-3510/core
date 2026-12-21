# Review — fix-06 (round 1)

- Step: fix-06 — GC rate-limit check-and-record atomicity
- Stage: implementation
- Review round: 1
- Date: 2026-12-15
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## Evidence inspected

- `plan/external-audit/sections/01-defect-fixes.md` — fix-06 schema + acceptance (lines 96–110).
- `plan/external-audit/research/memory-gc-oom.md` — claim G / confirmed defect #1 (TOCTOU at old `GcControllerModule.java:230–246`).
- `plan/external-audit/STATUS.md` — step table, deviation log, implementer report for fix-06.
- Uncommitted diff: `core/src/main/java/io/github/dp3510/core/modules/perf/GcControllerModule.java` and `core/src/test/java/io/github/dp3510/core/modules/perf/GcControllerModuleTest.java` (other modified files — PerfMetrics* — belong to fix-07, out of scope).
- Full post-change source of `evaluateGcRequest` (`GcControllerModule.java:193–273`) and field/lock usage (grep: `POLICY_LOCK` only at :52, :82, :236; `ALLOWED_REQUEST_TIMES_MILLIS` only at :56, :87, :242–254; `lastAllowedRequestTimeMillis` only at :60, :91, :237–238, :255 — all inside the single monitor).
- Commands run by reviewer:
  - `mvn -B -ntp -f core/pom.xml test -Dtest=GcControllerModuleTest` → **Tests run: 20, Failures: 0, Errors: 0, BUILD SUCCESS** (18 existing + 2 new).
  - `git diff --check` on both in-scope files → clean.

## Acceptance-criteria verification

1. **Single `POLICY_LOCK` critical section covers cooldown + window check + record** — PASS. `GcControllerModule.java:236–259`: one `synchronized (this.POLICY_LOCK)` block now contains the cooldown check (:237–239), the inlined window prune + size check (:241–248), the trigger-verdict application (:250–251), and the `addLast`/`lastAllowedRequestTimeMillis` recording (:253–257). The previously separate record lock and the two-step prune are gone; `pruneAllowedRequestTimes` had no other callers (private, single use).
2. **No `ProcessingResult` inside the monitor (T-0002)** — PASS. Inside the lock only `String`/`boolean` locals and deque ops occur; `denyGcRequest(...)` and the allow `ProcessingResult.success` are constructed after release (:261–268). `isTriggerConditionMet` and `resolveRequestWindowMs` run before the lock and return plain data (their internal `ProcessingResult.error` calls are outside any monitor). This also removes a latent T-0002 issue: the deleted `pruneAllowedRequestTimes` catch constructed `ProcessingResult.error` while holding `POLICY_LOCK`.
3. **Deny precedence preserved (cooldown → window → trigger)** — PASS. The pre-lock `triggerDenyReason` is applied only when `denyReason == null` after cooldown and window checks (:250–251), exactly matching the old order. Record-only-on-allow preserved (`addLast` only when `denyReason == null`). Deny messages are byte-identical to the old strings.
4. **Verdict-only semantics unchanged** — PASS. Same `GcRequestDecision.allow/deny` payloads, same INFO-level results, same config-gate order (:204–211 untouched). Manual requests still skip the trigger check (`triggerDenyReason` only set when `context.isAutomatic()`, :226). `lastAllowedRequestTimeMillis` remains `volatile` — now only mutated/read under the lock; harmless.
5. **Removed `pruneAllowedRequestTimes` loses no behavior** — PASS. Its body (same `while` prune condition `now - peekFirst() > windowMs`) is inlined verbatim inside the critical section; it was private with a single call site.
6. **Regression tests deterministic (latch-gated, bounded)** — PASS. `countAllowedConcurrentEvaluations` uses a shared `CountDownLatch(1)` start gate, `ExecutorService` futures, and `get(30, SECONDS)` bounds; `executor.shutdown()` in `finally`. Test 1: COOLDOWN=0, MAX_PER_WINDOW=3, 16 threads → asserts exactly 3 allows (window floor is 60 s so all calls land inside one window). Test 2: COOLDOWN=60000, MAX_PER_WINDOW=0 → asserts exactly 1 allow. Both deterministic post-fix because check-and-record is atomic.
7. **`mvn -B -ntp -f core/pom.xml test -Dtest=GcControllerModuleTest` green** — PASS, re-run by reviewer: 20/0/0.

## Findings

No blocking findings.

## Non-blocking observations

- The trigger predicate is now evaluated before the lock for every automatic request, including ones that cooldown/window will deny — previously it was skipped on those paths. Outcome is identical (its deny reason is only applied after cooldown/window pass); the only delta is a possible `ProcessingResult.error` log inside `isTriggerConditionMet`'s catch on a path that previously never reached it. Pure predicate, no correctness impact.
- `countAllowedConcurrentEvaluations` calls `executor.shutdown()` but not `awaitTermination`; acceptable since all futures are `get()`-bounded and `evaluateGcRequest` never blocks. The latch `await()` inside callables is unbounded but the main thread always `countDown()`s after submitting all tasks.
- `lastAllowedRequestTimeMillis` could drop `volatile` (all access now under `POLICY_LOCK`); kept for minimal diff — harmless.

## Re-review requirement

None — no changes requested.
