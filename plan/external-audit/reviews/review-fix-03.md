# Review — fix-03 (round 1)

- Step: fix-03 — Wire cancellation thread tracking so interrupt escalation works (D19 RESOLVED: enable)
- Stage: implementation → review
- Review round: 1
- Date: 2026-12-15
- Reviewer: independent reviewer subagent

## Verdict: APPROVED

## Evidence inspected

- Diff: `git diff core/src/main/java/io/github/dp3510/core/execution/TaskRunExecutionSupport.java` (uncommitted, branch `dev`)
- New test: `core/src/test/java/io/github/dp3510/core/execution/TaskRunExecutionSupportCancellationTest.java` (untracked, 288 lines)
- Token internals: `core/src/main/java/io/github/dp3510/core/execution/ExecutionCancellationToken.java` (full read)
- Execution-site token source: `ExecutionManagerModule.java:296,347-379` (workload token + per-task `createChildToken` → `taskRun.setCancellationToken`)
- Token consumer consistency: `TaskRunExecutionSupport.executeTaskRun` reads the same `taskRun.getCancellationToken()` at `:205`
- Funnel coverage (grep `runTaskRunAndNotify|executeTaskRun` over `src/main`): all four schedulers/strategies call `TaskRunExecutionSupport.runTaskRunAndNotify` — `ParallelTaskSchedulerModule.java:119`, `SequentialTaskSchedulerModule.java:117`, `BatchDistributionStrategyModule.java:112`, `PartitioningStrategyModule.java:129`; `executeTaskRun` is `private` with the sole call site at `TaskRunExecutionSupport.java:73`
- Cooperative-path audit (grep `requestCancellation(` in `ExecutionManagerModule.java`): `:547,575,721,812,1034,1741` all pass `interruptThreads=false`; only shutdown escalation `:589` passes `true`; single-arg form escalates at `ExecutionCancellationToken.java:154-155`
- Independently re-ran: `mvn -B -ntp -f core/pom.xml test -Dtest='TaskRunExecutionSupportCancellationTest,ExecutionCancellationTokenModuleTest'` → **Tests run: 14, Failures: 0, Errors: 0, BUILD SUCCESS** (new class 2/0/0; escalation observed via "Task sleep was interrupted" WARNING + CANCELLED outcome). `git diff --check` clean.

## Acceptance criteria check

1. **Funnel + pairing — PASS.** Tracking is wired inside `runTaskRunAndNotify`, the single funnel for all four built-in schedulers/strategies. `trackCurrentThread()` runs at `TaskRunExecutionSupport.java:69-71` only after the null check (`:50-53`) and the already-terminal early return (`:59-60`), so terminal slots are never tracked. `untrackCurrentThread()` runs in the existing `finally` at `:85-86`, before `completeTaskRunSlot` — covers `Throwable` escapes via the `catch (Throwable)` at `:81` and every early-return path after tracking. `trackedToken` is a method-local initialized to `null`, so no leak on any path.
2. **Concrete-token narrowing — PASS.** `resolveTrackableToken` (`:415-431`) resolves `taskRun.getCancellationToken()` and returns it only when `instanceof ExecutionCancellationToken`; foreign `LxCancellationTokenInt` implementations stay untracked (cooperative-only). This matches the step spec ("the token must be the concrete `ExecutionCancellationToken`") and the engine always installs a concrete child token (`ExecutionManagerModule.java:347-379`).
3. **Cooperative semantics preserved — PASS.** `requestCancellation(reason,false)` never calls `interruptTrackedThreads` (`ExecutionCancellationToken.java:180-181`); all manager cooperative paths pass `false`. Only the single-arg form (`:155`) and the `:589` shutdown escalation pass `true` — exactly the D19-approved observable change. Tasks ignoring interrupts are unaffected.
4. **Thread-safety — PASS.** `trackedThreads` is a `ConcurrentHashMap`-backed set (`ExecutionCancellationToken.java:58`); `trackCurrentThread`/`untrackCurrentThread` (`:281-297`) walk the identical ancestor chain symmetrically, so add/remove pairs are balanced per token. `interruptTrackedThreads` snapshots via `toArray` (`:302`) — weakly consistent, safe.
5. **Tests deterministic — PASS.** Both tests use bounded 10 s poll deadlines (not sleeps-as-synchronization); test 1 asserts tracked counts reach 1 on task+workload tokens before cancelling, asserts CANCELLED outcome and tracked counts return to 0 (`:77-79`); test 2 asserts COMPLETED and 0 tracked on both tokens (`:112-114`). Re-run green.
6. **Style / API compat — PASS.** DP-3510 conventions held: `ProcessingResult` returns, try/catch, `// TOOLS` section placement, parameter-per-line signatures, English messages with periods, no Javadoc/Lombok/streams/lambdas-in-prod (test fakes use anonymous `Runnable` per repo test idiom — acceptable; `import static ...Assertions.*` matches existing test files). No public API change: only a `private static` helper added; `runTaskRunAndNotify` signature unchanged.
7. **Verification — PASS.** Reviewer independently executed the required command; 14/0/0 green.

## Findings

No blocking findings.

## Non-blocking observations

1. `interruptTrackedThreads` snapshots `trackedThreads` (`ExecutionCancellationToken.java:302`); a thread untracked between snapshot and `interrupt()` can still receive a stray interrupt flag that may surface on its next pool task. Inherent to the interrupt-escalation design (same class of race as `executor.shutdownNow()`); harmless in practice since interrupt state is per-blocking-call and cooperative checkpoints re-check the flag. No action required.
2. `resolveTrackableToken` degrades to `null` (untracked) if `getCancellationToken()` throws — the task still runs cooperatively rather than failing. Reasonable fail-open choice; logged via `ProcessingResult.error`.
3. New test file omits the `// own` import-section comment used in some sibling test files; section comments (`// java`, `// mvn`, `// core`) are present and consistent with test-side looseness. Cosmetic only.

## Follow-up

No further review pass required for fix-03. Proceed to next step per orchestrator.
