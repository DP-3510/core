# Review — EXE-01 (round 1)

- Step: EXE-01 — Dispatch-state and shared-counter primitives
- Stage: implementation (section 01-execution-dispatch.md §3)
- Review round: 1
- Date: 2026-12-17
- Reviewer: independent (a4345150 assignment)
- Verdict: **APPROVED**

## Evidence inspected

- `git status` / `git diff` on `dev` branch, working tree (sibling steps' files present but untouched by this review).
- Full diff of the five in-scope files:
  - `core/src/main/java/io/github/dp3510/core/execution/models/TaskDispatchState.java` (new, 31 lines)
  - `core/src/main/java/io/github/dp3510/core/execution/models/TaskRun.java` (+76)
  - `core/src/main/java/io/github/dp3510/core/execution/models/WorkloadRun.java` (+23)
  - `core/src/main/java/io/github/dp3510/core/execution/TaskRunExecutionSupport.java` (+104)
  - `core/src/main/java/io/github/dp3510/core/execution/spi/{ExecutionSchedulerInt,ExecutionStrategyInt,TaskSchedulerInt,WorkerPoolInt}.java` (comments only)
- `ExecutionManagerModule.java:595-608` re-read: `activeRun.getTerminalTaskCount().get() == 0` heuristic still present (pending EXE-04, as required).
- Grep for `tryMark*|reconcileUndispatchedTaskRuns|failDispatchRejectedTaskRuns|tryArmPendingTaskCount|getPendingTaskCount|isPendingTaskCountArmed|getDispatchState|TaskDispatchState` across `core/src/main` + `core/src/test`: **zero references outside the five in-scope files** — no dispatcher/manager/scheduler call sites wired.
- `git diff --stat` on `ExecutionManagerModule`, `ParallelTaskSchedulerModule`, `SequentialTaskSchedulerModule`, `BatchDistributionStrategyModule`, `PartitioningStrategyModule`, `ExecutionSchedulerModule`: empty — untouched, as required for EXE-01.
- Commands run by reviewer (own evidence, not reused):
  - `mvn -B -ntp -f core/pom.xml -DskipTests compile` → BUILD SUCCESS (incremental, "nothing to compile").
  - Forced full recompile: deleted the four touched `.class` outputs under `core/target/classes/.../execution/` (no `mvn clean`), re-ran `mvn -B -ntp -f core/pom.xml -DskipTests compile` → **361 source files recompiled, BUILD SUCCESS** under `-Xlint:all -Werror` (`core/pom.xml:196-197`).
  - `mvn -B -ntp -f core/pom.xml -Pall-tests test -Dtest='TaskRunExecutionSupportCancellationTest'` → **Tests run: 2, Failures: 0, Errors: 0** — BUILD SUCCESS.

## Acceptance criteria check

1. **Compile with `-Werror`** — PASS (verified by forced full recompile, not just incremental no-op).
2. **`TaskRunExecutionSupportCancellationTest` 2/2 green under `-Pall-tests`** — PASS (re-run by reviewer).
3. **No dispatcher/manager call sites changed; `terminalTaskCount` heuristic still at `ExecutionManagerModule.java:598`** — PASS (grep + diff + source read).

## Semantic verification vs §1 D-EXE-1..4

- `TaskDispatchState` enum: exactly `NOT_SUBMITTED / SUBMISSION_IN_PROGRESS / ACCEPTED / REJECTED`; Javadoc style matches `TaskRunState` precedent.
- `TaskRun` marks (`TaskRun.java:168-220`): all four are `synchronized` check-and-set, allocate nothing, log nothing — preserves the submit-return linearization point. Verified rules:
  - `tryMarkSubmissionStarted`: requires `outcome == null` and `NOT_SUBMITTED` → `SUBMISSION_IN_PROGRESS`.
  - `tryMarkDispatchAccepted`: denied once `ACCEPTED` or `REJECTED`; denied for terminal outcome without execution evidence (`outcome != null && startedAtNanos <= 0`); **allows** instant completion with worker-start evidence (`outcome != null && startedAtNanos > 0`) — matches §2 item 2 exactly; a synthesized/force-finalized slot cannot be retro-labeled ACCEPTED.
  - `tryMarkDispatchRejected`: denied once `ACCEPTED` (REJECTED never overrides ACCEPTED) and denied on any `outcome != null` — matches D-EXE-5 policy.
  - `tryMarkExecutionStarted`: claims `ACCEPTED` from any non-accepted state as worker-start proof; denied only for terminal-without-execution-evidence — matches "execution start is proof of acceptance" and the non-retro-label rule.
- `WorkloadRun.pendingTaskCount` (`WorkloadRun.java:35,45,103-110`): `AtomicInteger(-1)` sentinel; `tryArmPendingTaskCount` is `compareAndSet(-1, count)` — idempotent double-arm with same size is a no-op, per D-EXE-3/OQ assumption. `getPendingTaskCount()` exposes the shared counter for `completeTaskRunSlot(AtomicInteger)` signature compatibility; `isPendingTaskCountArmed()` present.
- `TaskRunExecutionSupport.runTaskRunAndNotify` (`:65-70`): `tryMarkExecutionStarted()` placed after the `outcome != null` early return and before tracking/execution — exactly per §2 item 4. It is the only behavioral addition and is a volatile-field write with no functional effect on existing paths.
- `reconcileUndispatchedTaskRuns` (`:223-257`): null → `completeTaskRunSlot(run, pending)` (never through `failTaskRunDispatch`, avoiding the `run == null` decrement-without-fire hazard); `outcome != null` → skip; `ACCEPTED` → skip; otherwise `tryMarkDispatchRejected()` + `failTaskRunDispatch(taskRun, pending, reason)`. Matches D-EXE-4 verbatim. OOM isolated via `RuntimeDegradedModeModule.reportOutOfMemory` + `Throwable` → `ProcessingResult.error`, consistent with file convention.
- `failDispatchRejectedTaskRuns` (`:267-300`): synthesizes FAILED only for `REJECTED` + `outcome == null` slots plus null-slot accounting; never touches `NOT_SUBMITTED`/`SUBMISSION_IN_PROGRESS`/`ACCEPTED` — matches D-EXE-4 step 1. Same OOM/Throwable isolation.
- SPI files: diffs are pure javadoc `<p>` comment blocks documenting the marking contract and atomic accept-or-reject submit contract; zero signature or code changes.
- Style conformance: 4-space indent, section comments, indexed `for` loops (no enhanced-for/lambdas/streams/`var`), `) {` on own line, messages end with periods, enum Javadoc matches `TaskRunState` precedent. Helpers return `void` — consistent with sibling helpers in the same file (`runTaskRunAndNotify`, `completeTaskRunSlot`, `failTaskRunDispatch`).

## Findings

None blocking.

## Non-blocking observations

1. `isPendingTaskCountArmed()` reports `get() >= 0`, so it stays `true` after the counter drains to 0 (and would stay `true` even on a hypothetical negative over-decrement). Semantically it is an "was armed" latch, which is what the plan requires; just note it is not a "slots remaining" probe.
2. Theoretical double-accounting: if a terminal `outcome` is claimed between `reconcileUndispatchedTaskRuns`' `getOutcome()` check and `failTaskRunDispatch`'s `finally` decrement, the counter could be decremented twice (worker `finally` + fail path). This is the pre-existing D1 first-wins pattern already documented at `TaskRunExecutionSupport.java:164-167`, and is unreachable on conforming paths because a non-`ACCEPTED` slot cannot be in-flight under the atomic `WorkerPoolInt.submit` contract. EXE-06/07 tests should keep this interleaving in mind.
3. `tryMarkExecutionStarted` can transition `REJECTED → ACCEPTED` when a worker genuinely starts (proof of acceptance), while `tryMarkDispatchAccepted` refuses `REJECTED`. This asymmetry is intentional per §2 item 2 ("execution-start may claim ACCEPTED from any non-accepted non-terminal state") — worker-start evidence outranks a premature rejection mark, but a submit-return claim cannot override one.
4. `getPendingTaskCount()` exposes the mutable `AtomicInteger`; this is required by the existing `completeTaskRunSlot`/`failTaskRunDispatch` signatures and is the intended shared-counter hand-off, not a leak.

## Follow-up

Another review pass is **not** required for EXE-01. EXE-02/EXE-03 (scheduler/strategy instrumentation) and EXE-04 (manager reconciliation consuming these helpers) remain gated on their `depends_on` and need their own reviews.
