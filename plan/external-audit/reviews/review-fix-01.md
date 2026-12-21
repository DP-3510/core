# Review — fix-01 (round 1)

- Step: fix-01 — Atomic workload admission + active-run slot rollback
- Stage: implementation review
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- Diff (uncommitted on `dev`): `core/src/main/java/io/github/dp3510/core/execution/ExecutionManagerModule.java` (+171/-16 region), `core/src/test/java/io/github/dp3510/core/execution/ExecutionManagerModuleTest.java` (+319).
- Full reads: `ExecutionManagerModule.java` regions :237-648 (runWorkload/runWorkloadSync/shutdown), :820-926 (failAllTaskRuns/completeEmptyRun/forceFinalizeRun), :928-1050 (new helpers), :1560-1785 (driveLifecycleToTerminal/RunAggregationListener).
- Cross-checks: `ExecutionWorkerPoolModule.java:419` (`catch (Throwable)` precedent confirmed), `models/WorkloadRun.java:71` (`tryClaimFinishedNotification` CAS), `models/ActiveWorkloadRun.java:29,50,64` (latch), `modules/ExecutionModule.java:57-82` (constructor accepts any int — `<=0` reachable, D20 premise verified).
- Commands run by reviewer: `git diff`, `git diff --check` (clean), `git status --short` (only the two intended files modified; untracked `AGENTS.md`/`orch/` pre-existing), `mvn -B -ntp -f core/pom.xml test -Dtest=ExecutionManagerModuleTest` → **Tests run: 16, Failures: 0, Errors: 0 — BUILD SUCCESS** (reused implementer's clean-verify evidence for the full suite; targeted re-run produced independently).

## Acceptance criteria check

1. **Atomic admission / D20 ceiling — PASS.** `tryReserveInFlightSlot` (`ExecutionManagerModule.java:935-953`) is a CAS loop on `inFlightRuns`: `maxWorkloads > 0 && current >= maxWorkloads → false`, else `compareAndSet(current, current+1)`. `<= 0` reserves unconditionally (unlimited). The `:265-267` pre-check is now advisory-only and gated on `MAX > 0`. Reservation moved before `activeRuns.put` (`:428` vs `:437`), so every counted run is exactly the set that can finalize. Decrement sites unchanged and symmetric: listener `onWorkloadFinished` `:1773`, `forceFinalizeRun` `:912`, escape rollback `:990`. No interleaving can exceed a positive ceiling.
2. **Rollback correctness — PASS.** `catch (Throwable t)` at `:473-481` calls `rollbackEscapedRun(escapedRun, runSlotReserved)` (`:963-993`): run present in `activeRuns` → `forceFinalizeRun` (shared `finalized` CAS at `:888` ⇒ exactly-once vs listener `:1755` and shutdown `:603`); reserved-but-unregistered → `discardUnadmittedRun` (`:997-1049`) claims `finalized` CAS + `tryClaimFinishedNotification` WITHOUT firing, decrements `inFlightRuns` exactly once (`:990`), counts down latch (`:991`). Ceiling-rejected runs (`:430-433`) are unwound via `discardUnadmittedRun` with no counter touch — correct since reservation failed. `discardUnadmittedRun` omits `unregisterPoolOwnerQuietly`, which is safe: `registerOwnerToken` (`:439-440`) runs only after `activeRuns.put`, so the discard path is unreachable once an owner token could exist. No consumer notification fires from any rollback path (claim-without-notify mirrors `forceFinalizeRun:898`). Latch/`activeRuns` stay consistent; `runWorkloadSync` cannot hang.
3. **catch(Throwable) — PASS.** Justified by acceptance criterion and precedent: `ExecutionWorkerPoolModule.java:419`, `TaskRunExecutionSupport.java:68,89,161,248`, `ExecutionTaskProcessorAdapter.java` (5 sites), `TerminalProgressModule.java` (3 sites). The Error is logged via `ProcessingResult.error(LogStatus.EXCEPTION, ..., t)` — not silently swallowed; returning a result instead of rethrowing matches the module's no-throw contract.
4. **DP-3510 style — PASS.** `ProcessingResult` returns on public methods; private compensating helpers return `void`/`boolean` and catch-log internally, matching the existing `forceFinalizeRun` (`:884`, void) precedent. 4-space indent, `catch` on new line, params one per line, comment style and message conventions (`"... [value]."`) conform.
5. **Backward compat — PASS.** No public signature changes; only private helpers added and one private helper signature extended (`finalizeStragglerTaskProgressQuietly` gained `reason`, both call sites `:906`,`:1042` updated). Observable change = hard ceiling for `MAX>0` + unlimited for `<=0`, exactly the user-approved D20 semantics.
6. **Regression tests — PASS.** Three new tests, deterministic (no sleep-as-sync): `testConcurrentRunWorkloadNeverExceedsMaxWorkloadsCeiling` (6 callers vs MAX=2, blocking tasks hold slots until all futures resolve → exactly 2 admitted/4 rejected asserted; `maxActive<=2` monitored as supplement), `testNonPositiveMaxWorkloadsMeansUnlimited` (MAX=0 admits 3 concurrent; MAX=-1 sync run succeeds), `testScheduleEscapeRollsBackActiveRunSlot` (`EscapingScheduler` throws once from `scheduleWorkload` → error returned, `getActiveRunCount()==0`, zero consumer notifications, bounded elapsed, and with MAX=1 a subsequent legitimate `runWorkloadSync` succeeds — the leaked-slot regression). `newScheduler`/`newManager` seam refactor is minimal and the nonexistent `ExecutionManagerModuleModuleTest` deviation is correctly noted in STATUS.
7. **Verification — PASS (self-produced).** `mvn -B -ntp -f core/pom.xml test -Dtest=ExecutionManagerModuleTest` re-run by reviewer: 16 tests, 0 failures, BUILD SUCCESS.

## Non-blocking observations

- `tryReserveInFlightSlot` catch (`:949-952`) returns `false` on internal exception, which the caller reports as the ceiling-reached error — a mislabel for a near-impossible path (`AtomicInteger` ops do not throw). Cosmetic only.
- `rollbackEscapedRun`/`discardUnadmittedRun` catch `Exception`, not `Throwable` — an `Error` inside the rollback itself would propagate out of the `catch (Throwable)` handler. Vanishingly narrow; forceFinalizeRun has the same shape.
- Ceiling-rejected runs now build the full run (tokens, taskRuns, log brackets) before `discardUnadmittedRun` unwinds it — slightly more work per rejected overshoot call than the old early reject, but the advisory fast-path still short-circuits the common case. Acceptable trade-off for atomicity.

## Recommendation

Approve. No further review pass required for fix-01. Proceed to fix-02 per wave plan.
