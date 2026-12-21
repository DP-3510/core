# Review — mm-1 (round 1)

- Step: `mm-1` — ModuleManager hardening (F44, F45, F43-stage-1, F16)
- Stage: implementation review
- Date: 2026-12-18
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` and `core/src/main/java/io/github/dp3510/core/core/ModuleManagerModule.java` (uncommitted on `dev`; other agents' concurrent edits ignored — only the two listed production files plus their tests/docs reviewed).
- Full reads: `ModuleManager.java` (registry()/storeModule/getModule regions 55–80, 160–200, 352–450, 866–945, 1090–1130), `ModuleManagerModule.java` (560–720), `CoreStarterModule.java` (all 16 `setCoreLifecycleStatus` sites, lines 61–286), `ShutdownControllerModule.java` (full file — `markLifecycleStatus` 202–217, shutdown latch 69–121).
- `CoreLifecycleState.java` enum: `NOT_STARTED, BASIC_STARTED, STARTED, FAILED, SHUTTING_DOWN, TERMINATED`.
- Repo-wide greps: `setCoreLifecycleStatus(`, `setCoreLifecycleStatusForTests(`, `setOutOfMemoryDetected(`, `resetOutOfMemoryDetectedForTests(`, `getExecutionWorkerPool(`, `initWorkerPool(`, `this.MODULE_STORE.` across `core/src`.
- Test file `ModuleManagerRuntimeTest.java` (transition tests at 348–416; grep confirms **no** `Thread`/`Executor`/`CountDownLatch`/`concurrent` usage anywhere in the file; 15 `@Test`s).
- Plan: `plan/audit-remediation-c/PLAN.md` step mm-1 + §3 invariants + §8 open-questions decision ("FAILED latches like TERMINATED, SHUTTING_DOWN→TERMINATED allowed, NOT_STARTED/BASIC_STARTED/STARTED forward-only, tests get reset seam"); research `verify-secrets-oom-diagnostics.md` F44/F45/F16 and `verify-execution.md` F43.
- Docs diffs: `docs/core/bootstrap-and-lifecycle.md`, `docs/core/modules/ModuleManager.md`, `docs/2.0.0/components/ModuleManager.md`.
- Reviewer-run verification: `mvn -B -ntp -f core/pom.xml test -Dtest='ModuleManagerRuntimeTest,ModuleManagerModuleTest,RuntimeDegradedModeModuleTest,ShutdownControllerModuleTest,TerminateCommandTest' -DfailIfNoTests=false` → **BUILD SUCCESS**, 45 tests, 0 failures/errors (RuntimeDegradedModeModuleTest 4, ModuleManagerRuntimeTest 15, TerminateCommandTest 3, ShutdownControllerModuleTest 8, ModuleManagerModuleTest 15).

## Acceptance criteria check

1. **F44 — `setOutOfMemoryDetected` mark-only** — PASS. `ModuleManager.java:199-205`: `false` writes return early, `true` latches. Only production caller is `RuntimeDegradedModeModule.java:60` with `true` — verified by grep; zero remaining `setOutOfMemoryDetected(false)` callers in `core/src/main`. Reset paths are both documented test-scoped: `resetForTests()` (:165-170, pre-existing) and new `resetOutOfMemoryDetectedForTests()` (:177-179). All test migrations verified: every `setOutOfMemoryDetected`/`resetOutOfMemoryDetectedForTests` call site outside `ModuleManager.java` is under `core/src/test`; lifecycle restores migrated to `setCoreLifecycleStatusForTests` in 8 test files.
2. **F45 — lifecycle transition guard** — PASS on correctness (see transition-table audit below). Enum has 6 states; `isCoreLifecycleTransitionPermitted` (:419-441) + `lifecycleProgressRank` (:443-455) implement exactly the plan §8 decision. New `CORE_LIFECYCLE_LOCK` (:355) serializes the read-check-write pair (:370-380); `setCoreLifecycleStatusForTests` (:396-403) bypasses validation for restores and does not re-emit the FAILED milestone — documented.
3. **F43-stage-1 — `getExecutionWorkerPool` deprecation** — PASS. `@Deprecated` + dangerous-use javadoc at :869-883; signature unchanged (BC kept per plan §2). Sole internal caller `initExecutionScheduler` rerouted to `initWorkerPool()` + `getModule` (:937-938); no production or test callers of the deprecated getter remain (grep-verified). Docs updated honestly in all three touched pages.
4. **F16 — ignored `ProcessingResult`s checked** — PASS. `ModuleManagerModule.java`: `storeFixedRootModule(Class,String,T)` batch `mutateUnlocked` result checked :635-639; `storeFixedRootModule(String,Object)` `replace` checked :680-684; `storeModule(Class,T)` `remove`/`replace` checked :707-721. All other `MODULE_STORE` mutation sites either return `.getSuccess()` or are seed/test paths (`applySeedBatch` :812, `clearForTests` :765). Failure now surfaces `ProcessingResult.error` while void signatures are preserved.
5. **Concurrency tests for lock/shared-state change** — **FAIL** (blocking, see B1).

## F45 transition-table audit against real writers (adversarial check)

Enumerated every production writer: `CoreStarterModule` (16 sites: FAILED from every bootstrap step, BASIC_STARTED :144, STARTED :280) and `ShutdownControllerModule.markLifecycleStatus` (SHUTTING_DOWN :96, TERMINATED :118 — always in that order inside one claimed shutdown latch, :83-114).

- Single bootstrap run: NOT_STARTED → (FAILED on any step failure) or BASIC_STARTED → STARTED. All writes permitted. FAILED written at most once per run (every failure path returns immediately).
- Shutdown from any pre-terminal state incl. NOT_STARTED/BASIC_STARTED: SHUTTING_DOWN permitted (`to == SHUTTING_DOWN → true`), then TERMINATED permitted (`from == SHUTTING_DOWN → to == TERMINATED`). The real shutdown sequence can never produce TERMINATED-without-SHUTTING_DOWN — the only TERMINATED writer always follows a SHUTTING_DOWN write in the same claimed sequence.
- FAILED/TERMINATED latch: no outgoing transitions, including FAILED→FAILED and TERMINATED→TERMINATED (same-state idempotence applies only to non-terminal states — matches the implementer's claim and plan decision).
- Rejected-transition handling: setter logs `ProcessingResult.error` and returns without storing; callers ignore the void return, so bootstrap/shutdown results are unaffected — rejection is telemetry-safe.
- **No legit production path rejected.** A repeated bootstrap after STARTED would get an ERROR log on its BASIC_STARTED re-mark (:144) but still complete (STARTED same-state write permitted); a repeated run failing writes FAILED (STARTED→FAILED permitted) and latches — consistent with the conservative plan decision. Shutdown after FAILED leaves state at FAILED but the cleanup sequence itself is unaffected (`markLifecycleStatus` is explicitly best-effort telemetry, :200-217).

## Lock ordering

`setCoreLifecycleStatus` acquires `CORE_LIFECYCLE_LOCK` → `getModule`/`storeModule` → `registry()` (brief `ModuleManager.class` only on first lazy init) → `MODULE_STORE` internals (`MUTATION_LOCK`). Established order: `CORE_LIFECYCLE_LOCK → MUTATION_LOCK`. Reverse path does not exist: the only two callers of `setCoreLifecycleStatus` (`CoreStarterModule.processing`, `ShutdownControllerModule.markLifecycleStatus`) hold neither `MUTATION_LOCK` nor `ModuleManager.class`, and no `ModuleManager.class`-synchronized method calls `setCoreLifecycleStatus` (verified by reading all `synchronized (ModuleManager.class)` sites). No deadlock cycle.

## Findings

### B1 — No concurrency test for the new `CORE_LIFECYCLE_LOCK` (blocking)

The step adds a brand-new monitor (`CORE_LIFECYCLE_LOCK`, `ModuleManager.java:355`) whose entire purpose is to make the lifecycle read-check-write atomic — shared mutable state under concurrency. PLAN.md §3 mandates: "Concurrency tests mandatory for lock/shared-state changes," and `ModuleManagerRuntimeTest` contains zero concurrency constructs (grep-verified: no `Thread`/`Executor`/`CountDownLatch`/`synchronized` test code; no jcstress scenario covers lifecycle). This is the same defect class for which perf-1 was returned CHANGES_REQUESTED (`reviews/review-perf-1.md` B1): a regression that drops the `synchronized` block — or moves the validation outside it — would pass the entire current suite while reintroducing the check-then-act race the lock exists to prevent.

**Required:** add a concurrency test proving concurrent `setCoreLifecycleStatus` calls serialize correctly — e.g., park two threads inside overlapping legal/illegal transition attempts (or N threads racing `SHUTTING_DOWN` vs `STARTED` from `STARTED`) and assert the stored state is always one of the legally reachable outcomes and no illegal transition is ever stored. Single-threaded transition coverage already exists; only the interleaving case is missing.

## Non-blocking observations

1. `docs/core/bootstrap-and-lifecycle.md` says "`FAILED` is reachable from any pre-terminal state" — `SHUTTING_DOWN → FAILED` is actually rejected (`from == SHUTTING_DOWN` admits only `TERMINATED`). Reading `SHUTTING_DOWN` as post-terminal makes the sentence defensible, but a one-word tightening ("any progress state") would be more precise. Not worth a re-spin alone.
2. `ShutdownControllerModule.markLifecycleStatus` emits its `LogStatus.CORE` milestone unconditionally after `setCoreLifecycleStatus` returns — during shutdown-from-FAILED the state stays FAILED while the log claims the shutdown boundary. Pre-existing best-effort telemetry semantics; acceptable.
3. A repeated full bootstrap after a prior `STARTED` logs a spurious `ERROR "Cannot transition ... STARTED to BASIC_STARTED"` mid-run (non-fatal; run still completes via the permitted STARTED same-state write). If repeated starter runs are a supported flow, consider documenting this; the plan's conservative latch decision stands.
4. `setCoreLifecycleStatusForTests` skips the FAILED milestone event — intentional and documented in the seam's javadoc; tests that assert the milestone must use the production setter.

## Re-review required?

Yes — focused re-review of the added concurrency test (and its green run) is sufficient; production code needs no further changes for this verdict.
