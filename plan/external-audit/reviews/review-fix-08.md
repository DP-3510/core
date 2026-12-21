# Review — fix-08 (round 1)

- Step: fix-08 — Terminal survives `Error` on both the loop path and the command-thread path
- Stage: implementation
- Review round: 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- Plan: `plan/external-audit/sections/01-defect-fixes.md:129-145` (fix-08 schema + acceptance), `research/memory-gc-oom.md` Claim H (§5, terminal thread dies on `Error`; OOM-degraded machinery explicitly out of scope per D4), `research/concurrency-contracts-time.md` claim T command-thread row (`executeCommand` caught `Exception` not `Throwable`, `:229` pre-fix).
- Diff (uncommitted, combined fix-08 + fix-09 tree):
  - `core/src/main/java/io/github/dp3510/core/terminal/TerminalModule.java` — loop catch at `:342-344`.
  - `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandControllerModule.java` — `executeCommand` catch at `:249-254`, `finally` cleanup `:255-267`; fix-09's deferred-result `startCommand`/`interruptActiveCommand` changes coexist in the same file.
  - `core/src/test/java/io/github/dp3510/core/terminal/TerminalModuleTest.java` — `testTerminalLoopSurvivesErrorThrownDuringInputProcessing` `:455-512`, `InjectedTerminalError` `:515-524`.
  - `core/src/test/java/io/github/dp3510/core/terminal/TerminalCommandControllerModuleTest.java` — `testCommandThreadSurvivesErrorThrownByCommandProcessing` `:165-212`, `InjectedCommandError` `:230-239`.
- Source cross-checks: `TerminalModule.processTerminalInput` inner `catch (Exception)` at `:387` (correctly unchanged); `FileLoggingControllerModule.recordTerminalSessionInput` at `tools/debugging/FileLoggingControllerModule.java:54-67` (the named seam — overridable, called per input line at `TerminalModule.java:368-370`); `ModuleManager.setFileLoggingControllerModule` at `ModuleManager.java:193`; worker-pool precedent `ExecutionWorkerPoolModule.java:419` (`catch (Throwable t)` + `ProcessingResult.error(LogStatus.EXCEPTION, …, t)`).
- Commands run by reviewer:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TerminalModuleTest,TerminalCommandControllerModuleTest'` → **Tests run: 21, Failures: 0, Errors: 0, BUILD SUCCESS** (TerminalModuleTest 14/0/0, TerminalCommandControllerModuleTest 7/0/0).
  - Surefire XML confirms both new tests executed and passed: `testTerminalLoopSurvivesErrorThrownDuringInputProcessing` (0.515 s), `testCommandThreadSurvivesErrorThrownByCommandProcessing` (0.004 s).
  - `git diff --check` → clean.

## Acceptance criteria check

1. **Loop catch widened to `Throwable`, logged, loop continues, no D4 machinery** — PASS. `TerminalModule.java:342` `catch (Throwable t)` → `ProcessingResult.error(LogStatus.EXCEPTION, "Throwable while processing terminal command.", t)`; the `while (terminalEnabled && !isInterrupted())` loop re-evaluates and continues. No OOM-degraded-state machinery added (correctly deferred to D4).
2. **`executeCommand` catch widened with finally preserved, no unlogged Error escape** — PASS. `TerminalCommandControllerModule.java:249` `catch (Throwable t)` keeps the interrupted-vs-error branch (`WARNING` when `isInterrupted()`, else `EXCEPTION`); `finally` at `:255-267` still clears `activeInputCommand*` under `COMMAND_LOCK` and clears `COMMAND_INPUT_STREAM`. No `ProcessingResult` is constructed inside the monitor in the `finally` (field clears + stream clear only).
3. **Regression tests cover BOTH paths deterministically** — PASS.
   - Loop path: anonymous `FileLoggingControllerModule` subclass throws `InjectedTerminalError` once from `recordTerminalSessionInput` (the spec-named seam); "junk-line" triggers it before command dispatch, then `$ survive-error-test-command` is still read and dispatched — pipe ordering makes this deterministic; latch proves survival.
   - Command-thread path: `InjectedCommandError` thrown from `processing()`; scoped default `UncaughtExceptionHandler` filtered to `terminal-command-*` threads records any escape (pre-fix the Error would reach it — deterministic discriminator); `waitForActiveCommand(2000)` joins the dead/finished thread before asserting, so the handler check cannot race; `hasActiveInputCommand()==false` proves finally cleanup; a second `startCommand` + latch proves subsequent commands still execute.
4. **`processTerminalInput` inner `catch (Exception)` left** — PASS (`:387`). An `Error` there propagates to the widened loop catch, which is the specified boundary.
5. **DP-3510 style** — PASS. Anonymous inner classes (no lambdas/streams/`var`), `ProcessingResult`-returning operational code unchanged, result variables/catch naming consistent, parameters one-per-line, `// TOOLS` sections, `serialVersionUID` on both `Error` subclasses (javac `-Werror` clean), single-statement `if` without braces on next line.
6. **Required mvn command green on combined tree** — PASS (21/0/0, evidence above).

## fix-09 interaction check (combined diff)

- fix-08's `executeCommand` hunk touches only the `catch` clause + log text; fix-09's deferred-result restructure of `startCommand`/`interruptActiveCommand` is orthogonal — the command thread still calls `executeCommand` outside `COMMAND_LOCK`, and the `finally`'s lock acquisition for active-state cleanup is unchanged. No `ProcessingResult` construction inside any `COMMAND_LOCK` block was introduced by fix-08. The two changes compose correctly.

## Findings

None blocking.

## Non-blocking observations

- `catch (Throwable)` in both sites will also swallow serious JVM-level `Error`s (e.g., `ThreadDeath`, `StackOverflowError`) and attempt to log them — inherent to the approved design and identical to the `ExecutionWorkerPoolModule:419` precedent; true-OOM reporting fragility is already recorded under D4/Claim H, not this step's scope.
- The command-thread test mutates the JVM-default `UncaughtExceptionHandler` globally; it is restored in `finally` and tests in the class run sequentially, so cross-test interference is not possible in the current Surefire configuration. Acceptable.
- The loop test calls `terminal.stop()`/`stopAndWait` both inside `try` and again in `finally` — harmless duplication matching the file's existing test style.
- Log message text changed "Exception while…" → "Throwable while…" in both catches — cosmetic, consistent with the widened catch, no API/signature change.

## Re-review required?

No. Step is approved as implemented.
