# NMT-02 review — command alignment (round 1)

- Step: NMT-02 (implementation, sections/14-command-naming-table.md)
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `docs/2.0.0/conventions/command-naming.md` (full read, 136 lines)
- `core/src/main/java/io/github/dp3510/core/setters/CommandSetterModule.java` — `grep -c placeCommand` = **29**; all call sites listed (lines 83–90 main ×7, 94–130 status ×15, 134–140 management ×7)
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/HelpCommand.java` (full read + `git diff HEAD`)
- `core/src/test/java/io/github/dp3510/core/terminal/available_commands/main/HelpCommandTest.java` (full read, NEW)
- `core/src/test/java/io/github/dp3510/core/terminal/TerminalModuleTest.java` (`git diff HEAD`; `testBuiltInCommandsAreRegistered` contains exactly 29 `fetchCommand` asserts incl. `$ log-sessions`, `$ exe-stats`, `$ exe-status`)
- Command classes: `LogSessionsCommand implements LxNonInteractiveCommandInt`, `LogsAuditCommand implements LxCommandInt`, `ExecutionStatsCommand`/`ExecutionStatusCommand implements LxNonInteractiveCommandInt`
- `plan/execution-management/STATUS.md` NMT-02 row + implementer notes; sections/14 NMT-02 acceptance
- `git status`/`git log`: HEAD `295d4cd`, no commits by this step; working tree shared with in-flight siblings (PERF-08, FND-11)

## Independent verification results

1. **Scope** — claimed files only: command-naming.md, HelpCommand.java, HelpCommandTest.java (new), TerminalModuleTest.java, STATUS.md. No `CommandSetterModule` changes needed or made (zero registration drift confirmed — my own grep found no other `placeCommand` producers in `core/src/main` besides `TerminalModule`/`LxTerminalInt` API surface).
2. **Registry accuracy** — 29 `placeCommand` calls == 29 registry rows (7 main + 15 status + 7 management), matched 1:1 by name/class/interactive flag. `$ exe-stats`→`stats`/`ExecutionStatsCommand`/no, `$ exe-status`→`status`/`ExecutionStatusCommand`/no — both correct per landed EXE-18 classes. `$ log-sessions`→`list`/`LogSessionsCommand`/no, `$ log-audit`→`action`/`LogsAuditCommand`/yes — correct vs AUD-02 classes. Proposed table retains only `$ exe-list` REJECTED and `$ perf-policy` OPEN, untouched.
3. **Proposed-table removal** — consistent with the doc's own rule: the section header states rows have "no `placeCommand` registration yet", so flipping status in place would contradict it; removal into the main tables is the ACTIVE signal. R3 `-status` bullet updated to "$ exe-status is the first user" (line 24); scope-code `exe` row lists both commands (line 67); count 27→29 correct.
4. **HelpCommand** — `$ log-sessions` row present (line 47), `$ log-audit` description now "interactively picks a log session and audits its log files." (line 48); all 29 registered names have `[$ name]` rows across the three tables.
5. **Tests** — `HelpCommandTest` hardcodes all 29 registered names (verified the array matches the `placeCommand` list exactly, 29/29) and asserts `commandText.contains("[$ name]")` — real R10 enforcement. `TerminalModuleTest` asserts all 29 registrations.
6. **Reviewer-produced evidence** — in-repo `mvn -B -ntp -f core/pom.xml clean verify` currently FAILS at compile on sibling PERF-08 in-flight files (`modules/perf/PerfMetricsRegistryModule.java:131` this-escape `-Werror`; `PerfMetricsPersistenceModule.java:150` `flush()` signature mismatch) — outside NMT-02 scope, documented turbulence pattern. Verified instead on `/tmp/nmt02-verify` = EXE-18's clean isolated copy + only NMT-02's touched files overlaid (CommandSetterModule and all other sources confirmed identical to worktree for the relevant scope; no code step landed between EXE-18 and NMT-02): targeted `test -Dtest='HelpCommandTest,TerminalModuleTest'` → **14/14 green**; full `clean verify` → **Tests run: 949, Failures: 1** — sole failure `LifecycleControllerModuleTest.testConcurrentTransitionsHaveExactlyOneWinner` ("round 35 expected:<1> but was:<2>"), the known concurrency flake documented in AUD-02/EXE-13 reviews; rerun standalone → **1/1 green**.

## Findings

No blocking findings. All acceptance criteria met: `$ help` lists `$ log-sessions`; registry statuses match `CommandSetterModule` ground truth (verified independently); build evidence reproduced modulo the known flake.

## Non-blocking observations

1. Doc line 73–74 states "Kind uses the R3 vocabulary: `stats`/`list`/`action`/`lifecycle`" but `$ exe-status` uses Kind `status` (kept verbatim from the NMT-01 PROPOSED row, flagged as judgment call b). Semantically correct per R3 `-status` suffix, but the enumeration line could add `status` for completeness — doc-owner nit, not this step's debt.
2. R4 scope-code prose (line 32) still says `exe` is "reserved, this initiative" though both commands are now registered — cosmetic staleness.
3. Help table lists `$ exe-*` rows before `$ log-*` rows while registration order is log-then-exe — cosmetic only.
4. `HelpCommandTest` hardcodes the 29 names rather than deriving them from `CommandSetterModule` — acceptable (the doc registry is not machine-readable); the test is precisely the drift tripwire intended.

## Deviations assessment

All three implementer judgment calls accepted: (a) moving rows into the main table instead of flipping status in place — required by the proposed-section header semantics; (b) `status` kind verbatim from the approved NMT-01 proposed row — see nit 1; (c) count bump covering both AUD-02 and EXE-18 registrations — matches ground truth.

## Re-review required?

No. Step may proceed to publication queue per pipeline rules.
