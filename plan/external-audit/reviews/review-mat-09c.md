# Review — mat-09c (mat-08 deferred partials: commands, setter, log sink)

**Verdict: APPROVED**

Reviewer: independent subagent review, 2026-12-16.
Scope: 7 new test files under `core/src/test/java/io/github/dp3510/core/` —
`terminal/available_commands/main/{StartCommandTest, StopCommandTest,
TerminateCommandTest, InterruptCommandTest, ClearCommandTest}`,
`setters/CommandSetterModuleTest`, `tools/debugging/ConsoleLogSinkModuleTest`.
Claimed 30 `@Test` methods, tests-only.

## 1. Non-vacuity — confirmed

- **CommandSetterModuleTest** (`setters/CommandSetterModuleTest.java`):
  `testSetBuildInCommandsPlacesEveryBuiltInCommand` (lines 97–161) asserts
  `placedCommands.size() == 28` AND enumerates all 28 `$ kebab` names with a
  per-name `assertCommandPlaced(name, expectedType)` — I diffed the list
  against `CommandSetterModule.setMainCommands/setStatusCommands/
  setModulesAndSecretsManagementCommands` (src lines 82–140): 7 + 14 + 7 = 28,
  names and types match 1:1, no omissions, no extras possible (size assert).
  `testSetBuildInCommandsBindsInterruptCommandToTheTerminal` (164–178) invokes
  the placed `InterruptCommand.processing()` and asserts the recording
  terminal's `interruptCalls == 1` — proves constructor binding, not just
  placement. `testExecuteWithSeededTerminalIsIdempotent` (181–202) and
  `testSetBuildInCommandsKeepsPreExistingCommandEntries` (205–222) verify the
  real `TerminalModule.placeCommand` putIfAbsent semantics
  (`TerminalModule.java:139-143`) via `assertSame` on `$ help` — a genuine
  sentinel check, not a tautology. Null-terminal and null-built-in guards
  return failed `ProcessingResult`s as specified.
- **TerminateCommandTest**: the exactly-once claim is a real latch proof —
  `ShutdownControllerModule.SHUTDOWN_RESULT`/`SHUTDOWN_IN_PROGRESS` static
  latch (`ShutdownControllerModule.java:78-117`) means the second
  `processing()` returns the stored result without re-running steps; the test
  asserts `shutdownCalls == 1 && receivedStatus == 0` after two invocations.
  `@BeforeEach` removes `LxExecutionManagerInt` so the drain step cannot hit a
  real manager; perf monitor / file-logging / `ExecutionModule` are nulled for
  determinism. Handler-exception test asserts non-propagation (the sequence
  catches per-step, `ShutdownControllerModule.java:183-189`).
- **StartCommandTest / StopCommandTest**: cover delegation success, the
  `MainModule.IS_APP_ACTIVE` fallback write on app-activity failure, the
  both-unavailable error path (no section printed, no throw), and exception
  non-propagation with the flag provably untouched — all matching the actual
  `requestActivation`/`requestDeactivation` control flow in the command
  sources.
- **InterruptCommandTest**: null-terminal guard, delegation count, exception
  swallow, repeat-safety with no active command, and a real end-to-end leg —
  `invokeCommand` on a `TerminalModule` spawns the command thread
  (`TerminalCommandControllerModule.startCommand`), `CountDownLatch`es prove
  start → interrupt → thread death → `waitForActiveCommand` clears.
- **ClearCommandTest**: ANSI sequence `\u001B[H\u001B[2J\u001B[3J` asserted in
  the no-terminal and no-console-controller fallbacks, delegation into a
  `ConsoleControllerModule`'s own stream via `TestSupport.installConsoleController`,
  and the delegate-throws leg correctly asserts the ANSI fallback is skipped
  (exception aborts the try before the fallback write — matches
  `ClearCommand.java:10-24`).
- **ConsoleLogSinkModuleTest**: stdout/stderr routing is asserted
  bidirectionally (present in one stream, absent in the other); the 3-arg
  `LxLogSinkInt` overload passthrough is verified; broken-console leg uses
  `PrintStream` over throwing `OutputStream`s and asserts no throw.

## 2. Seams / isolation — correct

- `TerminalModule` is a fixed-root type: tests correctly use
  `ModuleManager.setTerminal` / `TestSupport.uninstallFixedRootModule
  (TerminalModule.class, TERMINAL_KEY)` for install/removal, and never
  `storeModule` for it (`ModuleManagerModule.storeModule` skips fixed roots,
  lines 498-520).
- Non-fixed types (`LxAppActivityInt`, `MainModule`, `LxExecutionManagerInt`,
  `CoreLifecycleStatus`) use `getModuleRegistry().storeModule` / typed setters.
- Every class has `@AfterEach` restore: Start/Stop capture originals as
  instance fields (fresh per-test JUnit instance) and store them back;
  TerminateCommandTest additionally calls `ShutdownControllerModule.
  resetToDefault()` (resets handler AND the static latch — required, verified
  at `ShutdownControllerModule.java:48-64`) and restores perf monitor, file
  logging controller, and lifecycle status; Clear/CommandSetter restore the
  terminal via `setTerminal` or `uninstallFixedRootModule`.
- `System.out`/`System.err` captures all restore in `finally` /
  `@AfterEach`. No cross-test ModuleManager pollution found.

## 3. Matrix consistency — verified

- `feature-test-matrix.md`: Commands section = 28 rows, all `covered`
  (subtotal line 437: 28/0/0). MOD-SET-01 and MOD-DBG-02 rows flipped to
  `covered` with accurate test descriptions (lines 300, 333). MOD subtotal
  recount = 86 `MOD-` rows, all covered (line 378: 86/0/0). Summary table:
  78+11+11+86+13+28+2 = 229 rows; covered 69+11+11+86+13+28+2 = 220;
  partial 7 (interfaces only), none 2 — internally consistent with
  229 = 220/7/2.

## 4. src/main untouched by mat-09c — confirmed

All 7 deliverables are new untracked test files. The src/main files under
test (`CommandSetterModule`, the five commands, `ConsoleLogSinkModule`,
`ShutdownControllerModule`, `TerminalModule`) carry working-tree
modifications, but their mtimes (08:17–18:14) all predate the mat-09c test
wave (19:50–19:56) — those edits belong to earlier audit steps / sibling
substeps, not mat-09c.

## 5. Spot-run — green

`mvn -B -ntp -f core/pom.xml test -Dtest='StartCommandTest,StopCommandTest,
TerminateCommandTest,InterruptCommandTest,ClearCommandTest,
CommandSetterModuleTest,ConsoleLogSinkModuleTest'` →
**Tests run: 30, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS**
(run at 20:00 while sibling substeps were active; no transient compile
interference observed).

## Minor observations (non-blocking)

- `TerminateCommandTest.testProcessingDoesNotPropagateShutdownHandlerException`
  asserts only non-propagation, not the aggregated error result — acceptable
  given the sequence's per-step isolation is exercised elsewhere.
- `RecordingTerminal.placeCommand` in CommandSetterModuleTest does not
  normalize case or dedupe like the real terminal; harmless because asserted
  names are exact and unique, and putIfAbsent semantics are covered by the
  dedicated sentinel tests against a real `TerminalModule`.
