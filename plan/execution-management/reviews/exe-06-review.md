# Review — EXE-06 (round 1)

- Step: EXE-06 — AppActivityControllerModule (IS_APP_ACTIVE propagation)
- Stage: implementation
- Review round: 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `plan/execution-management/sections/05-execution-engine.md` §5.2 (lines 28–52) + EXE-06 step block (lines 217–230).
- `plan/execution-management/STATUS.md` EXE-06 row + implementer notes + deviation log.
- New/changed code:
  - `core/src/main/java/io/github/dp3510/core/execution/AppActivityControllerModule.java` (new, 356 lines)
  - `core/src/test/java/io/github/dp3510/core/execution/AppActivityControllerModuleTest.java` (new, 11 tests)
  - `core/src/main/java/io/github/dp3510/core/interfaces/LxAppActivityInt.java` + `LxAppActivityListenerInt.java` (landed via EXE-01; verified signature parity with §5.2 contract)
  - `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` lines 473–500 (`getAppActivity`/`initAppActivity`, additive)
  - `core/src/main/java/io/github/dp3510/core/core/CoreStarterModule.java` line 80 (`initAppActivity()` after basic modules)
  - `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/StartCommand.java` + `StopCommand.java` (rewired)
- Commands run by reviewer: fresh isolated copy `tar` of `core/` (minus `target/`) to `/tmp/exe06-review`, then `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 676, Failures: 0, Errors: 0**; `AppActivityControllerModuleTest` 11/11 green. The sibling EXE-09 flaky test noted by the implementer passed this run.
- `git status` confirms no commits; worktree is the shared uncommitted initiative tree (siblings in flight — verification isolated as instructed).

## Acceptance criteria check

1. **Flag flip via command notifies subscribers synchronously; direct flag write propagates within watchdog interval** — PASS. `requestDeactivation`/`requestActivation` → `changeAppActivity` flips `MainModule.IS_APP_ACTIVE` then calls `notifyListeners` synchronously on the caller thread, only on actual state change (lines 242–251). Watchdog `watchdogLoop` polls `isAppActive()` every `WATCH_INTERVAL_MILLIS` and notifies on detected transitions (lines 304–329). Covered by tests `testRequestDeactivationFlipsFlagAndNotifiesSynchronously`, `testWatchdogDetectsDirectFlagWrite`.
2. **Throwing listener logged via `ProcessingResult.error(EXCEPTION)` and does not affect other listeners or the flag** — PASS. Per-listener try/catch in `notifyListener` (lines 290–301); flag write happens before notify and is never rolled back. Test `testThrowingListenerDoesNotAffectOthersOrFlag` proves isolation.
3. **Watchdog thread is daemon named `app-activity-watchdog`; tests green** — PASS. `setName(WATCHDOG_THREAD_NAME)` + `setDaemon(true)` (lines 193–194); test `testWatchdogThreadIsDaemonAndNamed` asserts both. Build green as above.

## Detailed verification

- **Contracts**: `LxAppActivityInt` matches §5.2 signature verbatim (`isAppActive`, `subscribe`→id, `unsubscribe`, `requestDeactivation(reason)`, `requestActivation`). `LxAppActivityListenerInt.onAppActivityChanged(boolean, String)` minimal, void, non-blocking contract documented. Module implements `LxAppActivityInt + LxStartableInt + LxStoppableInt`; `start()`/`stop()` signatures satisfy the role interfaces.
- **Subscriber semantics**: `ConcurrentHashMap<String, ListenerEntry>` registry; lock-free `keySet().toArray` snapshot iteration with per-id re-`get` (unsubscribe-during-dispatch safe). Subscription ids unique via `AtomicLong` + containsKey guard.
- **Notify-on-change-only**: two-layer dedupe — `previousActive != active` gate on the request path plus `lastNotifiedActive`/`notificationStateValid` check-and-set under `NOTIFICATION_LOCK`, which correctly prevents the watchdog from re-notifying a state the command path already delivered (test `testCommandAndWatchdogDoNotDoubleNotify`).
- **T-0002**: confirmed — `NOTIFICATION_LOCK` wraps only the volatile-field check-and-set; all listener dispatch and `ProcessingResult` construction happen outside it. `WATCHDOG_LOCK` guards only start/stop thread lifecycle. No `ProcessingResult` is constructed under any listener-map lock.
- **Watchdog**: plain daemon `Thread` (perf-monitor precedent), interval constructor-injectable defaulting to `DEFAULT_WATCH_INTERVAL_MILLIS = 250` — deviation vs `EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS` env var is justified: `ExecutionModule`/EXE-15/16 do not exist yet; EXE-17 owns config wiring. `stop()` interrupts; loop exits via `InterruptedException`→break and `finally` clears `watchdogRunning`. `start()` seeds `watchdogLastKnownActive` from the live flag so no spurious initial notify.
- **Command rewiring**: `StartCommand`→`appActivity.requestActivation()`, `StopCommand`→`appActivity.requestDeactivation("$ stop command")`. On module absence or request failure both fall back to the legacy direct `mainModule.IS_APP_ACTIVE` write (watchdog propagates within one interval) — old behavior preserved. Commands still `implements LxNonInteractiveCommandInt` with `public void processing()` satisfying `LxCommandInt`. Output section printing unchanged.
- **ModuleManager convergence**: `getAppActivity()` lazy-inits like `getNetworkClient()`; `initAppActivity()` double-checked-locking registers `LxAppActivityInt`→`AppActivityControllerModule` and calls `start()` outside the class lock. Additive only; name/signature matches the EXE-17 slot so it converges cleanly.
- **CoreStarterModule**: `initAppActivity()` placed after basic-module success check (MainModule guaranteed present) and before file-logging start; runs regardless of `CORE_AUTO_START`. Reasonable placement.
- **Style**: section comments (VARIABLES/CONSTRUCTORS/GETTERS & SETTERS/VALIDATORS/OTHER/TOOLS), `ProcessingResult<T>` returns with `Result`-suffixed locals, try/catch→`ProcessingResult.error(EXCEPTION, ..., e)` everywhere required, indexed `for` loops, anonymous `Runnable` (no lambdas/streams/var), import header order `// java`/`// mvn`/`// own`. Compliant.

## Findings

Blocking: none.

Non-blocking observations:

1. `initAppActivity()` ignores the `start()` result (ModuleManager.java:497). If `start()` ever failed, the module would be registered but the watchdog dead while the command path still works. Low risk (start only fails on double-start, which the guard prevents, or an unexpected exception already logged as EXCEPTION).
2. `requestDeactivation`/`requestActivation` return `success(true)` even when the state did not change — correct for command semantics (idempotent), and no notification is emitted, matching "notify only on state change".
3. New subscribers receive no replay of the current state — §5.2 does not require it; engine subscribers (EXE-11) read `isAppActive()` at init anyway.
4. Watchdog interval is not yet env-configurable (`EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS` pending EXE-15/16/17) — documented judgment call, constructor injection leaves the wiring point ready.

## Re-review required?

No. Step is approved as implemented.
