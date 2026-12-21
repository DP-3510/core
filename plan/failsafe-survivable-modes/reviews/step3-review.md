# Step 3 review — shutdown suppression (round 1)

- Step: 3 — Shutdown suppression (`MAIN_MODULE_NEVER_TERMINATE_MODE` + `MAIN_MODULE_FAILSAFE_MODE` gating in `ShutdownControllerModule.shutdown(int)`)
- Stage: implementation review
- Date: 2026-12-19
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/lifecycle/ShutdownControllerModule.java` (full file + `git diff` vs HEAD)
- `core/src/main/java/io/github/dp3510/core/lifecycle/TerminalKeepAliveModule.java` (new, step-2 component consumed here)
- `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` diff (sticky markers, `resetForTests` clears, `getEnvironment`, `initTerminal(boolean)`)
- `core/src/main/java/io/github/dp3510/core/terminal/TerminalModule.java` diff (`ensureNonDaemon()`, NORMAL-session marker hook, volatile `daemonThread`)
- `core/src/main/java/io/github/dp3510/core/core/CoreBootstrapModule.java` diff (delegation to helper)
- `core/src/test/java/io/github/dp3510/core/lifecycle/ShutdownSuppressionModeTest.java` (all 557 lines)
- `core/src/main/java/io/github/dp3510/core/tools/Parse.java` `toBoolean` semantics; `EnvironmentModule.parseBoolean` overloads
- Callers: `TerminateCommand` → `shutdown(0)`; `stop()` → `shutdown(0)`; `ShutdownUnderLoadTest` re-shutdown leg uses `shutdown(9)` and asserts `assertSame` on the stored result — still valid because a completed shutdown returns `SHUTDOWN_RESULT` before any suppression logic.
- Reviewer-run verification: `cd core/core && mvn test -Dtest='*Shutdown*,*Failsafe*,*Terminate*' -Dtest.excluded.groups=` → surefire reports: `ShutdownSuppressionModeTest` 9/9, `ShutdownControllerModuleTest` 8/8, `CoreBootstrapFailsafeModeTest` 5/5, `ShutdownUnderLoadTest` 2/2, `ShutdownRegistryMutationCharacterizationTest` 2/2, `TerminateCommandTest` 3/3 — 0 failures/errors (29 tests, matching the implementer report).

## Race-safety analysis (scrutinized line by line)

`shutdown(int)` (lines 74–163):

1. **First lock (lines 85–109):** stored-result check → in-progress check → `status == 0` claims immediately → `status != 0` sets `suppressionCheckRequired` only. Latch state is always checked first; a caller arriving during a real shutdown never evaluates suppression. Correct.
2. **Suppression evaluation outside the lock (lines 111–115):** `evaluateShutdownSuppression` runs with no monitor held. Suppressed → returns WARNING `ProcessingResult` — no latch claim, no lifecycle marks, no teardown, no handler, `SHUTDOWN_RESULT` untouched. Correct per plan B/C.
3. **Decline path re-acquire + re-verify (lines 121–132):** re-checks `SHUTDOWN_RESULT` then `SHUTDOWN_IN_PROGRESS` and claims atomically inside the second `synchronized` block. Two concurrent declining `shutdown(1)` calls cannot both claim; the loser gets the in-progress WARNING. Correct.
4. **Latch lifecycle:** `SHUTDOWN_IN_PROGRESS` is set only inside the lock and always cleared in the post-sequence `synchronized` block (lines 153–156); `executeShutdownSequence` is wrapped in `catch (Throwable)` so even an `Error` releases the latch via the stored error result. No path leaves it stuck `true` (the only residual — `emitShutdownResult` inside that catch throwing — is pre-existing structure untouched by this diff).
5. **`SHUTDOWN_RESULT` can never be set by a suppressed call** — suppression returns before any claim/store. A later `shutdown(0)`/`shutdown(1)` re-evaluates fresh. Proven by tests asserting a full sequence runs after suppressed calls.
6. **Interleave analysis:** a `shutdown(1)` that passed the first lock before a concurrent `shutdown(0)` claimed may return "suppressed" while the real shutdown completes — the suppression message is then cosmetically inaccurate, but the process is terminating anyway via the handler; the plan's ordering spec explicitly accepts evaluation outside the lock. Benign, non-blocking.

**T-0002 verified:** inside `SHUTDOWN_LOCK` only boolean writes and returning the pre-constructed `SHUTDOWN_RESULT` occur; every `ProcessingResult` construction (suppression result, in-progress WARNING, flag-parse errors, keep-alive errors) happens outside the monitor.

## Suppression semantics

- Gate is `status != 0` — negative exit codes are treated as failure statuses and are suppressible; consistent with plan B ("status != 0"). `status == 0` (`$ terminate`, `stop()`, GracefulStop) claims inside the first lock and can never be suppressed — test proves it with BOTH flags on.
- In-progress result path intact for `status != 0` during a real shutdown (first-lock `SHUTDOWN_IN_PROGRESS` branch); the decline-path re-verify also returns in-progress/stored results correctly.
- `stop()` → `shutdown(0)` unaffected.

## Flag evaluation

- Env read **per call** via `ModuleManager.getEnvironment().parseBoolean(name, false)` — not cached; null-guarded; parse failure → `getSuccess()==false` → flag off (verified `Parse.toBoolean` returns error for invalid booleans, and unset → success(default=false)).
- `MAIN_MODULE_NEVER_TERMINATE_MODE` evaluated first and subsumes failsafe; the suppression message names the actual flag that fired. Documented in code comments.
- Failsafe gate `isKeepAliveTerminalEngaged() || !isNormalTerminalSessionEstablished()` matches plan C exactly, including the documented sticky-ENGAGED persistence after a survived bootstrap failure.

## Keep-alive interaction

`TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` is invoked on **every** call where a flag matched (line 202) — not short-circuited by the ENGAGED flag; the helper itself no-ops successfully on an already-active session. Suppression occurs only on `getSuccess()`; any failure (null result, error, exception → `null` via catch) falls through to the normal shutdown. `FailingStartTerminalModule` seam makes this deterministic.

## Tests (9/9 pass, deterministic)

- Prove: handler not called (`RecordingShutdownHandler.events` empty), `SHUTDOWN_RESULT` never stored (a later `shutdown(0)`/`shutdown(2)` runs the full sequence and returns a fresh result), lifecycle stays `NOT_STARTED` (no SHUTTING_DOWN/TERMINATED marks), latch free, keep-alive engaged marker set, normal-session marker unset.
- Determinism: `CountDownLatch` rendezvous via `BlockingPerformanceMonitor` parks the claiming `shutdown(0)` inside `stop()` — no timing sleeps; `PipedStreams` keeps terminal threads alive until `restoreAndClose()` in `finally`; `@AfterEach` stops the terminal (`stopAndWait(5000)`), resets the shutdown latch, restores the original environment, and calls `resetForTests()` (which clears both sticky markers — verified in `ModuleManager.resetForTests`).
- `FailingStartTerminalModule extends TerminalModule` with `super(false)` and always-failing `start()` — deterministic ensure failure; `stopAndWait` null-thread path returns true, `ensureNonDaemon` succeeds (already non-daemon), ENGAGED marked before the failing `start()` — correct fall-through.

## Findings

Blocking: none.

Non-blocking observations:

1. The suppressed-return path does not re-verify latch state after evaluation (per spec). A `shutdown(1)` evaluated concurrently with a completing `shutdown(0)` can return "suppressed … terminal kept alive" after the real shutdown ran — cosmetic only, since the handler exits the JVM regardless.
2. The decline-path re-verify branches (lines 121–132: stored-result and in-progress after a declined suppression) have no dedicated deterministic test; the logic is simple and mirrors the first-lock checks, and `ShutdownUnderLoadTest`'s `shutdown(9)`-after-completion leg exercises the stored-result return.
3. `testKeepAliveFailureFallsThroughToNormalShutdown` leaves `KEEP_ALIVE_TERMINAL_ENGAGED` latched within that test (marked before the failed `start()`); cleared by `resetForTests()` in `@AfterEach` — consistent with the mark-before-start contract.
4. Pre-existing (not this step): if `emitShutdownResult` inside `catch (Throwable)` itself threw, `SHUTDOWN_IN_PROGRESS` would stay true; unchanged by this diff, out of scope.

## Re-review required?

No — approved as-is.
