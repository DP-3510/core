# Step E7 review — core-test-layer test updates

- Step: E7 (impl), stage: review round 1, date: 2026-12-15
- Reviewer: independent subagent (did not write this code)
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` in `/home/main/Projects/Repositories/own/sdks/core-test-layer` — exactly 3 modified files, all under `core-test-layer/src/test/java/io/github/dp3510/core_test/`: `Command_SetterTest.java`, `L1CommandSetterTest.java`, `InfrastructureConfigurationsTest.java`. No other files touched; no scope creep.
- Canonical command set cross-checked against real sources:
  - `core/core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java` — registers exactly the 26 canonical commands asserted in `Command_SetterTest.testAllBuiltInCommandsAreRegistered` (help, clear, gc, start, stop, interrupt, terminate / all-stats, main-stats, rtm-stats, dbg-stats, ntw-stats, vlt-stats, cli-stats, sec-stats, allsec-stats, prf-stats, mod-stats, log-audit / env, env-var, env-edit, rb-tools, rb-config, ld-ntw-sec, rm-sec). `cli-stats`, `sec-stats`, `allsec-stats`, `prf-stats`, `mod-stats`, `env*`, `rb-*`, `ld-ntw-sec`, `rm-sec`, `log-audit` all confirmed at CommandSetter.java:41-76.
  - `infra-plane-integration-sdk/.../setters/L1CommandSetter.java` — places `$ infra-stats` and `$ ld-infr-sec`, replaces `$ help` (L1HelpCommand) and `$ all-stats` (L1AllCommandStatus); old long names and aliases are gone. Matches `L1CommandSetterTest` assertions.
- Help-format assertions verified against real output code:
  - `core/.../tools/Output.java` `formatTable` (lines 224-312) emits `\n=== <normalizedTitle> <====…>\n\n` bordered tables; `formatSection` (lines 169-208) emits the same `=== Title ===…` header and `[key]` block names for map entries via `appendSectionBlockName`.
  - `core/.../main/HelpCommand.java` builds three `formatTable` groups titled `Main`, `Status`, `Configurations & secrets management` plus `=== CORE commands ===` — matches new `=== X` assertions and ordering checks.
  - SDK `L1HelpCommand.java:33` appends `Output.formatSection("INFRA-PLANE-INTEGRATION-SDK commands", commandGroups)` whose map keys `Status` / `Configurations & secrets management` render as `[Status]` / `[Configurations & secrets management]` block names — explains why the retained bracket assertions in `testL1HelpCommandOutputsGroups` still pass.
- `removedNames` list checked against pre-rename `CommandSetter` (`git show HEAD~1:.../CommandSetter.java`): every asserted name was a real old registration/alias and is now absent; all `assertNull` targets verified not registered anywhere (only `CommandSetter` places core commands; `L1CommandSetter` is the only other setter).
- `InfrastructureConfigurationsTest`: `SERVICES_*` constants no longer exist in SDK `EndPointConfigurations.java`; all asserted `UNIVERSAL_*` constants (`UNIVERSAL_EXIST_BY_ID_END_POINT`, `UNIVERSAL_FETCH_BY_ID_END_POINT`, `UNIVERSAL_FETCH_MANY_BY_ID_END_POINT`, `UNIVERSAL_PLACE_END_POINT`, `UNIVERSAL_REPLACE_BY_ID_END_POINT`, `UNIVERSAL_REMOVE_BY_ID_END_POINT`, etc.) confirmed present at `infra-plane-integration-sdk/.../configs/EndPointConfigurations.java:26-41`.
- Reviewer-run verification: `mvn -B -ntp -f core-test-layer/pom.xml test -Dtest='Command_SetterTest,L1CommandSetterTest,InfrastructureConfigurationsTest'` → **BUILD SUCCESS, Tests run: 29, Failures: 0, Errors: 0** (Command_SetterTest 19, L1CommandSetterTest 7, InfrastructureConfigurationsTest 3). Reproduces the implementer's claim.

## Findings

None blocking.

## Non-blocking observations

1. `removedNames` (Command_SetterTest.java:72-93) omits four genuinely removed names present in the pre-rename setter: `$ gc-collect` (old hidden alias, CommandSetter HEAD~1:27), `$ clnts-stats` and `$ clnt-stats` (old aliases, HEAD~1:59-60 — previously asserted *registered*, now silently unasserted), and `$ perf-stats` (old long name, HEAD~1:67). Every asserted name is correctly null, so the list is accurate but incomplete; adding the four would restore full NO-aliases regression coverage. Not blocking — no false assertion, tests green.
2. `L1CommandSetterTest.testL1HelpCommandOutputsGroups` mixes `=== X` table-title assertions with legacy `[Status]` / `[Configurations & secrets management]` block-name assertions. Both forms genuinely appear in the output (verified above), so the test is correct, but the mixed style is slightly confusing; a comment or consolidation could help future readers.
3. Out-of-scope full-verify failures noted by the orchestrator (TerminalProcessingTest/CoreStarterTest terminal-thread hangs, ResponseHandlerTest, DocumentsRecoverTest, AdditionlRequestsBuilderTest) are in test classes untouched by E7's diff; E7 modified only the three files above and cannot have caused them. Not re-run here (targeted suite was the assigned reproduction).

## Follow-up

No second review pass required. Optional: add the four missing removed names to `removedNames` in a future touch of the file.
