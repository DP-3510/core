# Review — test-04 (Built-in command suite sweep)

- Step: test-04, stage `tests`, review round 1, 2026-12-22
- Verdict: **APPROVED**
- Reviewer: independent fresh-context review; no fixes applied.

## Evidence inspected

- `core/src/test/java/io/github/dp3510/core/terminal/available_commands/status/TerminalStatsCommandTest.java` — NEW, 170 lines, 3 tests (full read).
- `git diff HEAD` on all 7 `available_commands/main/*CommandTest.java` files (full diff read).
- `core/src/test/java/io/github/dp3510/core/setters/CommandSetterModuleTest.java:111-227` — registry sweep retained from cmd-05.
- Coverage audit: `grep -rln fetchGroup()` across `available_commands/**` → all 29 test files; per-file contract-test bodies spot-read in main (7), status (MainStatus, AllStatus, LogsAudit, TerminalStats), mgmt (EnvVarInspect, EditEnvironmentVariable).
- Production cross-checks: `TerminalStatsCommand.java` (full read), `TerminalConfigurationsModule.java` (full read — 9-arg ctor field order verified), `ModuleManagerModule.java:294-399` (addModule/replaceModule/removeModule semantics), short-desc/group strings in all 6 touched main commands + HelpCommand.
- Commands run by reviewer:
  - `mvn -o -q test -Dtest='*CommandTest,CommandSetterModuleTest'` (in `core/`) → EXIT 0; surefire reports summed: **154 tests, 154 pass, 0 fail** across 29 `available_commands` classes + `CommandSetterModuleTest` — reproduces implementer claim exactly (incl. `TerminalStatsCommandTest` tests=3).
  - `mvn -o -B -ntp test` (full suite, in `core/`) → **BUILD SUCCESS, Tests run: 1904, Failures: 0, Errors: 0, Skipped: 0** (01:13 min). Note: implementer reported 1877; the count is now 1904 because test-02's +27 tests landed in the same tree — the claim is stale-low, not wrong; the suite is strictly greener.
  - `grep -rn "\.processing()"` and `LxNonInteractiveCommandInt|LxInterruptibleCommandInt` under `available_commands/**` test tree → zero hits (no stale call sites or deleted-interface references remain in the sweep domain).

## Findings

### Blocking

None.

### Verified acceptance items

1. **Coverage audit is real.** All 29 command test files carry per-file contract assertions (`fetchGroup()` + `fetchShortDescription()` + `fetchArgs()` + `fetchInteractiveInput()`): 7 main, 15 status, 7 mgmt. `CommandSetterModuleTest.testSetBuildInCommandsDeclaresDocsAndInteractiveFlags` (`:175-210`) additionally asserts non-null docs/group/short-desc and the exact interactive set {log-audit, env-var, env-edit} across all 29 placed commands — genuinely collective coverage, correctly retained untouched. Spot-checked short-descs across all three groups match production `fetchCommandDocs()` strings character-for-character (main: "clears terminal."/"invokes the garbage collector and reports freed heap."/"sets business activity of application to true./false."/"interrupts active terminal command processing."/"stops application."; status: "outputs main modules."/"outputs all modules."/"interactively picks a log session and audits its log files."/"Prints every effective TERMINAL_* configuration value."; mgmt: env-var/env-edit interactive=true with arg specs incl. sensitive `value`).

2. **TerminalStatsCommandTest is correct and complete.** Contract test asserts group `"Status"`, exact short-desc, empty args, `fetchInteractiveInput()==false` — all verified against `TerminalStatsCommand.java:55-69`. `testProcessingPrintsEveryEffectiveTerminalKnob` uninstalls both modules, captures `System.out`, asserts both section titles, `[INACTIVE]`, all 9 `TERMINAL_*` + all 8 `TERMINAL_PROGRESS_*` row names (cross-checked 1:1 against `TerminalStatsCommand.java:82-122`), default `300000`/`240`/`360`, `success`+`data==TRUE`. `testProcessingReportsActiveModuleAndConfiguredValues` installs `new TerminalConfigurationsModule(101,…,808080,909)` — arg order verified against the 9-param ctor (`:43-53`): 808080 lands on `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS`, 909 on `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES`; asserts `[ACTIVE]` + both configured values + `!contains("300000")` (no configured value or remaining default can produce that substring — verified). `@AfterEach` restores both modules.

3. **The 6 added contract tests match the cmd-02/03/04 convention** — `testCommandContractDeclaresMainDocs` asserting group `"Main"`, exact short-desc, empty args, `fetchInteractiveInput()==false`. HelpCommand legitimately already had `testFetchCommandDocsDeclaresMainGroupAndCommandArg` (1 `command` arg spec, positional, not required) plus `testAllMainCommandsExplicitlyDisableInteractiveInput` covering all 7 main commands.

4. **Module-install judgment call verified correct.** `ModuleManagerModule.java:294-313`: typed `addModule` is putIfAbsent (`exists`→false); `:315-354`: typed `replaceModule` is update-only (`!exists`→false without store). `installModule`/`restoreModule` (`TerminalStatsCommandTest.java:35-53`) correctly do remove-then-add; restore leaves the module absent when the original was null — faithful. Neither type is a fixed-root type, so removeModule is permitted (and the tests pass).

5. **mvn green claim verified** — see commands above; focused 154/154 and full suite 1904/0/0/0 BUILD SUCCESS, both reviewer-produced.

6. **Style conformance.** Package/import section comments (`// java`, `// mvn`, `// core`…), `// SUPPORT`/`// TESTS` markers, anonymous `Runnable` (zero lambdas — repo test convention), 4-space continuation indent, `ProcessingResult<Boolean>` truthfulness assertions — all conform to Appendix A test conventions.

## Non-blocking observations

- O1: `assertTrue(output.contains("240"))`/`"360"`/`"909"` are substring matches that could theoretically false-positive on unrelated digits; acceptable given the table format and the accompanying knob-name assertions pin the rows.
- O2: `lastResult` is captured via a mutable field written inside the anonymous `Runnable` — a slightly indirect pattern vs. returning the result, but it keeps `runWithCapturedOutput` signature-compatible with sibling test files; harmless.
- O3: Implementer's "1877 tests" figure predates test-02's landing; current truth is 1904 — evidence-log wording only, no action needed (test-05 will re-gate anyway).
- O4: `HelpCommandTest` gained a large rewrite (registry-driven listing tests) that belongs to cmd-01's landed work, not test-04's additions — verified the diff is consistent with the new contract and all 5 tests pass; noted only for provenance.

## Re-review

Not required.
