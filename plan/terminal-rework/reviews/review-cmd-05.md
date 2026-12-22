# Review — cmd-05 (CommandSetterModule registration verification + test rewrite)

- Step: cmd-05, stage implementation, review round 1, 2026-12-22
- Reviewer verdict: **APPROVED**

## Evidence inspected

- `core/src/test/java/io/github/dp3510/core/setters/CommandSetterModuleTest.java` (full file, 359 lines)
- `core/src/main/java/io/github/dp3510/core/setters/CommandSetterModule.java` (`git diff` — full delta)
- `core/src/main/java/io/github/dp3510/core/interfaces/terminal/LxTerminalInt.java` (contract, 11 methods)
- `core/src/main/java/io/github/dp3510/core/interfaces/commands/LxCommandInt.java` (`fetchCommandDocs`/`fetchInteractiveInput` defaults)
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/**` (`fetchInteractiveInput` return values, all 28 built-ins + TerminalStatsCommand)
- `core/src/main/java/io/github/dp3510/core/terminal/invocation/TerminalCommandDocs.java` (`fetchGroup`/`fetchShortDescription`)
- Spec: `plan/terminal-rework/sections/builtin-commands.md` §cmd-05 (:311-321); `STATUS.md` cmd-05 agent notes (:2189-2240)
- Commands run by reviewer (all self-produced):
  - `mvn -q compile` → EXIT 0
  - `mvn test-compile` → BUILD FAILURE, ONLY residual errors:
    `TerminalCommandControllerModuleTest.java:[6,49]` and `:[7,49]` —
    `cannot find symbol LxInterruptibleCommandInt` / `LxNonInteractiveCommandInt`
    (engine-05 owned per command-line-engine.md:444; file untouched by cmd-05 — verified)
  - Isolated `javac -proc:none -nowarn -cp target/classes:<deps> -sourcepath src/test/java -d /tmp/tc CommandSetterModuleTest.java` → EXIT 0
  - JUnit Platform launcher run of `CommandSetterModuleTest` → **7 tests, 7 pass, 0 fail**

## Findings

### Acceptance criteria — all verified

1. **RecordingTerminal implements all 11 LxTerminalInt methods** — VERIFIED.
   `fetchCommand`, `fetchCommandNames`, `placeCommand`, `replaceCommand`,
   `removeCommand`, `invokeCommand(TerminalCommandInvocation)`, `placeMetaFlag`,
   `fetchMetaFlags`, `interruptActiveCommand`, `hasActiveInputCommand`,
   `fetchTerminalEnabled` — signatures match `LxTerminalInt` exactly
   (test file :288-357 vs interface :42-165). Isolated javac EXIT 0 confirms.

2. **Count 29 correct** — VERIFIED. `CommandSetterModule.java` contains
   exactly 29 `placeCommand` calls; `git diff` shows the ONLY change is
   config-01's `"$ term-stats" → new TerminalStatsCommand()` line at :132.
   Test asserts `assertEquals(29, ...)` (:112, :180) and
   `assertCommandPlaced(terminal, "$ term-stats", TerminalStatsCommand.class)`
   (:162) plus explicit `assertFalse(termStats.fetchInteractiveInput())` (:209).

3. **Docs/flags test correct** — VERIFIED.
   `testSetBuildInCommandsDeclaresDocsAndInteractiveFlags` (:175-210) asserts
   non-null `fetchCommandDocs()` with non-null `fetchGroup()` and
   `fetchShortDescription()` for every placed command, and
   `fetchInteractiveInput()==true` exactly for
   {LogsAuditCommand, EnvVarInspectCommand, EditEnvironmentVariableCommand}.
   Cross-checked against source: grep of `fetchInteractiveInput` bodies across
   `available_commands/` shows `return true` ONLY in those three files;
   `TerminalStatsCommand.java:55-57` returns `false`; all other 25 return
   `false`. Set is exactly correct per builtin-commands.md §3.

4. **Sentinel anonymous impl migrated** — VERIFIED (:257-265):
   anonymous `LxCommandInt` implements
   `processing(TerminalCommandInvocation) → ProcessingResult<Boolean>` via
   `ProcessingResult.successWithoutOutput`; `fetchCommandDocs`/
   `fetchInteractiveInput` rely on interface defaults (legal — sentinel is
   never docs/flag-asserted; it replaces `$ help` BEFORE
   `setBuildInCommands`, and `placeCommand` keeps existing entries).
   `interruptCommand.processing()` → `processing(TerminalCommandInvocation.EMPTY)` (:224).

5. **CommandSetterModule.java diff = only term-stats line** — VERIFIED.
   `git diff` output contains a single hunk: +3 lines (comment +
   `placeCommand("$ term-stats", ...)`) at end of `setStatusCommands`.

6. **Compile/test-compile claims** — VERIFIED independently.
   `mvn -q compile` EXIT 0; `mvn test-compile` fails ONLY on
   `TerminalCommandControllerModuleTest.java` :6-7 (deleted interfaces,
   engine-05 owned). No residual errors in CommandSetterModuleTest.

7. **7/7 hermetic tests pass** — VERIFIED. Fresh javac compile of the test
   (plus TestSupport via `-sourcepath`) into `/tmp/tc`, JUnit Platform
   launcher run: 7 found / 7 successful / 0 failed.

8. **Style conformance** — conforms: sectioned imports
   (`// java` / `// mvn` / `// core`), `ProcessingResult` returns, assertion
   message style, `@AfterEach` state restore via TestSupport — consistent
   with repo test conventions and sibling migrated tests.

## Non-blocking observations

- O1 (nit): `import ...status.TerminalStatsCommand` (:49) sits AFTER
  `...status.VaultStatusCommand` (:48), breaking the otherwise-alphabetical
  status import block (T < V). Cosmetic only; no style gate enforces it.
- O2 (environmental): `target/test-classes/` currently holds error-tolerant
  ECJ-compiled classes for this test ("Unresolved compilation problem:
  TestSupport cannot be resolved" on a naive classpath run). Fresh javac
  compile + launcher run is green; the stale ECJ artifact is the same class
  of issue already accepted for cmd-04. Not a cmd-05 defect.
- O3: `fetchCommandNames()`/`fetchMetaFlags()` fakes return empty lists —
  adequate for this test's scope (registry contents asserted via
  `placedCommands` map, not the facade reads). Acceptable.

## Deviations

None claimed; none found. `CommandSetterModule.java` needed no textual change
beyond config-01's already-landed registration — verified.

## Re-review required?

No. cmd-05 review complete: IMPLEMENTED + APPROVED (r1).
