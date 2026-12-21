# S2 review — JVM liveness sentinel + NEVER_TERMINATE workability + terminate bypass

- Step: S2 (`core-survivable-liveness`), stage: implementation review (round 2 — includes the 2026-12-19 user-directed revision)
- Date: 2026-12-19
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## Evidence inspected

Read in full:

- `core/src/main/java/io/github/dp3510/core/lifecycle/JvmLivenessSentinelModule.java` (new, 177 lines)
- `git diff` of `CoreStarterModule.java`, `ModuleManager.java`, `ShutdownControllerModule.java`, `TerminalModule.java`, `TerminateCommand.java`
- `core/src/main/java/io/github/dp3510/core/lifecycle/TerminalKeepAliveModule.java` (full — required for the deviation scrutiny)
- `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` lines 160–304, 1120–1151 (resetForTests, marker fields/setters, initTerminal)
- `core/src/test/java/io/github/dp3510/core/lifecycle/JvmLivenessSentinelModuleTest.java` (new, 604 lines, 13 tests)
- `git diff` of `ShutdownSuppressionModeTest.java` (+157) and `TerminalKeepAliveModuleTest.java`
- `plan/core-survivable-liveness/sections/steps.md` S2 (revised), `sections/plan.md` Bug 2, `impl-notes/s2.md`, `research/jvm-liveness.md` §7
- Caller audit re-verified read-only: `apps/infra-plane/.../Main.java` calls `shutdown(1)` (failure status — correctly keeps flag verification); `apps/quant-research-engine/.../GracefulStopCommand.java:246` calls `shutdown(0)` (BC-preserved bypass); SDK has no production `ShutdownControllerModule` caller. Matches impl-notes claims.

Commands run by reviewer (evidence produced by me, not reused):

- `mvn -B -ntp -f core/pom.xml test -Dtest='JvmLivenessSentinelModuleTest,ShutdownSuppressionModeTest,TerminalKeepAliveModuleTest'` → **Tests run: 26, Failures: 0, Errors: 0 — BUILD SUCCESS** (untagged unit tests)
- `mvn -B -ntp -f core/pom.xml test -Pintegration-tests -Dtest='JvmLivenessSentinelModuleTest,CoreBootstrapFailsafeModeTest'` → **Tests run: 19, Failures: 0, Errors: 0 — BUILD SUCCESS** (incl. all 6 `@Tag("integration")` bootstrap-gate tests and the 5 failsafe-mode tests)

## Acceptance criteria verification

### 1. Sentinel — PASS

`JvmLivenessSentinelModule.java`:
- Thread `jvm-liveness-sentinel`, `setDaemon(false)` (lines 73–76), non-daemon confirmed by test assertion.
- Single-flight: whole engage sequence under `SENTINEL_LOCK` (line 58); idempotent re-engage on a live thread (line 64); concurrent-caller test proves exactly one thread.
- Interruptible ~30 s loop (lines 146–158): `Thread.sleep(sentinelPollIntervalMs)` (volatile, default 30000, line 30/36), exits on `isInterrupted()`, `SHUTTING_DOWN`, `TERMINATED` (lines 148, 160–176), and on unexpected error (logged, never escalates).
- NEVER initiates exit: no `SHUTDOWN_HANDLER`/`System.exit` reference anywhere in the class; shutdown invisibility is documented in the class comment (lines 9–24) and proven by `testShutdownZeroRunsNormallyWithSentinelEngaged` (handler receives status 0, sentinel exits only after TERMINATED is marked).
- Locking discipline sound: `sentinelThread` is volatile; `resetForTests()` clears the reference only when `sentinelThread == thread && !thread.isAlive()` under the lock (lines 115–118) — a concurrent re-engagement cannot be clobbered, and a join timeout leaves the pin reported as engaged (no double-start). `isSentinelEngaged()` is the engagement latch, matching impl-notes.

### 2. Gate — PASS

`CoreStarterModule.java:160–182`: both flags parsed via new `isJvmLivenessFlagEnabled` (lines 330–356) using `environment.parseBoolean(name, false)` with the same null/success/data null-safe contract as `isShutdownModeFlagEnabled`. Install point is after `BASIC_STARTED` (line 146) and BEFORE the `CORE_AUTO_START` early return (line 195) — covers `CoreBootstrapModule` and the L1 direct `CoreStarterModule` path, both auto-start modes. Flags off/unparsable → no thread (test `testBootstrapWithoutFlagsEngagesNoSentinel`, `testBootstrapWithUnparsableFlagEngagesNoSentinel` green). Unparsable flags do emit the env parser's own ERROR line — same contract as the existing suppression flag parse; acceptable.

### 3. NEVER_TERMINATE workability — PASS

`CoreStarterModule.java:177–182`: keep-alive engaged at bootstrap ONLY when `neverTerminateModeEnabled`; failure → `ProcessingResult.error(LogStatus.WARNING, ...)` and bootstrap continues (sentinel pin still holds). FAILSAFE gets no proactive engagement — proven by `testFailsafeModeDoesNotEngageKeepAliveThroughCoreBootstrap` (`isKeepAliveTerminalEngaged()` false, `getTerminal()` null). `testNeverTerminateModeEngagesSentinelThroughCoreBootstrap` asserts non-daemon `terminal-thread` alive after bootstrap returns — the terminal is genuinely workable.

### 4. terminate() bypass — PASS

- `ShutdownControllerModule.terminate()` (line 87) is additive `public static`; delegates to private `runShutdown(0, true)`. `shutdown(int)` signature unchanged, delegates with `false`. `stop()` (LxStoppableInt) routes through `terminate()`. `TerminateCommand` (`$ terminate`) routes through `terminate()`.
- Claim condition `status == 0 || intentionalTerminate` (line 119): identical behavior for every pre-existing caller — `shutdown(0)` already claimed immediately; the flag only makes the bypass explicit and future-proof.
- `shutdown(int)` for status != 0 still runs `evaluateShutdownSuppression` with full flag verification — infra-plane `Main.java` `shutdown(1)` failure paths unaffected; QRE `GracefulStopCommand` `shutdown(0)` semantics preserved (documented choice, verified at `GracefulStopCommand.java:246`).
- No signature removals; BC gate satisfied.

### 5. Suppression robustness — PASS (deviation verified sound)

The documented deviation is **correct and necessary**, verified against actual code:

- `TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` latches `ModuleManager.setKeepAliveTerminalEngaged(true)` at line 71, BEFORE `terminal.start()` at line 73 (comment lines 68–70 explains why: `start()` must not record a normal session). The latch is also never reset on a `start()` failure — `KEEP_ALIVE_TERMINAL_ENGAGED` is a one-way volatile latch (`ModuleManager.java:244–251`).
- Therefore reading `isKeepAliveTerminalEngaged()` AFTER the re-invoke could never distinguish "was already engaged" from "this attempt just latched it" — a first-attempt `start()` failure would look engaged and NEVER_TERMINATE would never fall through, breaking the `testKeepAliveFailureFallsThroughToNormalShutdown` contract. The pre-snapshot at `ShutdownControllerModule.java:240` is the only correct placement.
- `keepAliveAlreadyEngaged` is snapshotted before the ensure; on fresh ensure failure, suppression is vetoed only when `neverTerminateMode && !keepAliveAlreadyEngaged` fails — i.e., `neverTerminateMode && keepAliveAlreadyEngaged` still suppresses (lines 243–248), exactly per steps.md line 60. FAILSAFE path untouched: it still requires a fresh keep-alive success on every suppressed call (the `neverTerminateMode` guard on line 244 excludes it).
- New tests prove both directions: `testNeverTerminateSuppressionSurvivesKeepAliveReinvokeFailure` (marker true + `FailingStartTerminalModule` → still suppressed, handler untouched) and `testFailsafeSuppressionStillVetoedByKeepAliveFailure` (same setup under FAILSAFE → falls through, handler receives status 1).

**Residual risk assessed (non-blocking):** the engaged marker is a one-way latch that does not track terminal liveness. Two cases leave marker=true with no live terminal: (a) `start()` failed after the latch, (b) the session later died. Under NEVER_TERMINATE, failure-status shutdowns then stay suppressed even though nothing services the terminal. This is the spec'd semantic ("should not be vetoed solely because keep-alive result fails when it was already engaged"), the sentinel pins the JVM regardless, and every suppressed call re-invokes the ensure as a retry — so a recoverable terminal does come back. A permanently unstartable `System.in` yields a live-but-not-workable app, which is inherent to the NEVER_TERMINATE contract the user directed. Worth a sentence in the S4 env-var docs; not a code defect.

### 6. Marker fix — PASS

`TerminalModule.java:303`: `NORMAL_TERMINAL_SESSION_ESTABLISHED` now set only when `!daemonThread && !isKeepAliveTerminalEngaged()`. `daemonThread` is read at the same point `setDaemon(daemonThread)` was applied (line 291), and `ensureNonDaemon()` flips the volatile field pre-start, so the check is exact. Consumers verified by grep: only `ShutdownControllerModule.java:220` (failsafe window) plus tests — both updated (`ShutdownSuppressionModeTest` and `TerminalKeepAliveModuleTest` now use `initTerminal(false)` where a normal-session marker is required). New tests prove daemon start does NOT mark and non-daemon start DOES.

### 7. resetForTests / thread hygiene — PASS

`ModuleManager.resetForTests()` (lines 167–172) stops the sentinel FIRST, before `registry().resetForTests()` clears the lifecycle status the loop polls; guarded by `isSentinelEngaged()` so the common path is noise-free. `JvmLivenessSentinelModule.resetForTests()` interrupts + joins with 5 s bound, clears the ref only on confirmed death, restores the 30 s poll interval. Every engagement test ends in `@AfterEach` → `terminal.stopAndWait(5000)` + `ModuleManager.resetForTests()`; the suite ran green without surefire hanging, confirming no leaked non-daemon threads.

### 8. Style — PASS

- `ProcessingResult<T>` discipline throughout; every fallible method wrapped in try/catch → `ProcessingResult.error(LogStatus.EXCEPTION, ..., e)`.
- `// VARIABLES` / `// CONSTRUCTORS` / `// GETTERS & SETTERS` / `// OTHER` / `// TOOLS` section comments present; member ordering correct; validators N/A (no input args).
- No lambdas/streams/`var`/`Optional`/enhanced-for in new code (anonymous `Runnable` used, matching style).
- Messages end with periods; bracketed values used (`[flagName]`, `[status]`).
- `terminate()` is `public static` on a class of static shutdown entry points — consistent with `shutdown(int)`; javadoc-style comment block explains the contract (style forbids Javadoc tags, plain comments used).
- Implementer reports `-Xlint:all -Werror` clean; my test runs compiled clean.

### 9. Tests — PASS (run by reviewer)

26 untagged + 19 integration-profile tests green (see Evidence). Coverage matches steps.md line 64 plus the revision: flag on→non-daemon thread, flag off→none, both flags→single thread, unparsable→off, resetForTests stops, daemon/non-daemon marker, suppression window after daemon start, shutdown(0) invisibility, terminate/stop bypass, NEVER_TERMINATE suppression surviving keep-alive re-invoke failure, FAILSAFE veto preserved, FAILSAFE-no-proactive-keep-alive.

## Findings

**Blocking:** none.

**Non-blocking observations:**

1. `KEEP_ALIVE_TERMINAL_ENGAGED` is a one-way latch set before `start()` and never cleared on session death (`TerminalKeepAliveModule.java:71`, `ModuleManager.java:244–251`). Under NEVER_TERMINATE a permanently dead/unstartable terminal still yields suppression of failure-status shutdowns. This is the approved spec semantic and the sentinel pins the JVM anyway; recommend S4 docs mention that NEVER_TERMINATE suppression is marker-based, not liveness-based.
2. `JvmLivenessSentinelModule.ensureSentinelEngaged()` stores `sentinelThread` before `thread.start()` (line 77–78); a `start()` failure would leave `isSentinelEngaged()` true for a never-started thread until the next ensure/reset replaces it. Cosmetic edge case — `SecurityException` from `start()` is essentially unreachable here.
3. `private static volatile` (sentinel) vs `volatile static` (ShutdownControllerModule line 34, pre-existing) — trivial ordering inconsistency, matches `ModuleManager`'s own `private static volatile` usage; no action needed.
4. `terminate()` adds one INFO log line per call — intentional observability of the bypass, documented in impl-notes BC section.

## Re-review requirement

None — no changes requested.
