# Step E3 review — market-data-collector command renames (round 1)

- Step: E3 (impl, consumer-repo command renames)
- Stage: EXECUTE / ecosystem renames
- Review round: 1
- Date: 2026-12-15
- Reviewer: independent reviewer agent (did not write the code)

## Verdict: APPROVED

## Evidence inspected

- `git status` / `git diff` in `/home/main/Projects/Repositories/own/apps/market-data-collector`:
  7 files modified, 27 insertions / 28 deletions — `L2CommandSetter.java`,
  `L2HelpCommand.java`, `README.md`, `CHANGELOG.md`,
  `market-data-collector/notes/qre-patterns-rollout.md`,
  `market-data-collector/notes/stored-document-contract.md`,
  `tools/writers/DocumentWriteSupport.java` (comment only). No scope creep,
  no unrelated files touched.
- Normative rename table: `plan/strict-output-commands/sections/ecosystem-and-publication.md`
  market-data-collector table (:33-49) and naming rule
  `sections/commands-and-output.md` (:3-23).
- Core mechanics: `sdks/core/core/src/main/java/io/github/dp3510/core/terminal/Terminal.java:106-112`
  (`placeCommand` = `COMMAND_PER_CLASS_MAP.putIfAbsent`), `setters/CommandSetter.java:63`
  (core registers `$ mod-stats`), `terminal/TerminalTest.java:97`
  (asserts `$ modules-stats` is null).
- Repo greps (excluding `.git`, `target/`, `plan/`):
  - Old names (`load-binance-*`, `validate-integrity`, `reload-remote-*`,
    `remote-config-stats`, `remote-report-stats`, `mdc-modules-stats`,
    `modules-stats`): ZERO hits in `src/`, `docs/`, `expl/`, `docker/`,
    `notes/`, `README.md`, `CHANGELOG.md`. Remaining hits are exclusively in
    `plan/archive-integrity-repair/` and `plan/qre-patterns-rollout/`
    historical plan docs — allowed per plan ("Plan-doc historical mentions
    may stay").
  - New names: all 10 registrations present in `L2CommandSetter.java:31-43`,
    all 9 documented rows present in `L2HelpCommand.java:22-34` (the removed
    `$ modules-stats` alias correctly has no help row — "NO aliases" rule).
- Test-dependency check: `src/test/` contains 3 JUnit tests
  (`AggTradeBoundsDeriverTest`, `ArchiveContentValidatorTest`,
  `ProcessingTerminalProgressTest`) — none reference command names.
  `dev_tests/StatsCommandsDevTest.java` exercises only static `buildRows()`
  of the three stats commands; no `fetchCommand`/name assertions anywhere.
  No test depends on the removed `$ modules-stats` line.
- Build (reviewer-produced): `mvn -B -ntp -f market-data-collector/pom.xml test`
  from repo root → BUILD SUCCESS, `Tests run: 19, Failures: 0, Errors: 0`.
  Reproduces the implementer's "19 tests green" claim.

## Findings

Blocking: none.

Non-blocking observations:

1. The plan table's parenthetical "`modules-stats` (putIfAbsent no-op vs
   core)" is slightly imprecise: core registers `$ mod-stats`, a different
   key, so `$ modules-stats` was not literally a no-op collision — it was a
   hidden alias of `MdcModulesStatsCommand`. Removal is still correct and
   required by the "NO aliases" naming rule and the explicit table row;
   the implementer followed the plan exactly. No action needed.
2. Command class names unchanged (`MdcModulesStatsCommand`,
   `ValidateIntegrityCommand`, etc.) — consistent with the spec renaming
   registration strings only (same precedent as approved E2 infra-plane).
3. Help description for `$ mdc-mod-stats` grew to mention core `$ mod-stats`
   — a deliberate, plan-sanctioned clarification ("update L2HelpCommand
   text"); still a single line in the strict table.

## Conformance checklist

- All 10 rename-table rows implemented verbatim: `$ ld-bn-spot`,
  `$ ld-bn-usdm`, `$ ld-bn-coinm`, `$ val-integrity`, `$ rl-rem-cfg`,
  `$ rem-cfg-stats`, `$ rl-rem-rpt`, `$ rem-rpt-stats`, `$ mdc-mod-stats`;
  `$ modules-stats` line removed. PASS.
- Names ≤ 24 chars, lowercase kebab-case, prefixes per dictionary
  (`ld-`, `val-`, `rl-`, `rem`, `cfg`, `rpt`, `mdc-`, `mod`). PASS.
- Help rows 1:1 with registered set; no undocumented/extra rows. PASS.
- `modules-stats` removal safe: `placeCommand` is `putIfAbsent`, core owns
  `$ mod-stats`, zero test/doc dependencies on the removed alias. PASS.
- Docs updated where in scope: README, CHANGELOG, both notes files,
  `DocumentWriteSupport` comment. PASS.
- Style: registration block structure and ordering preserved; no style
  violations introduced. PASS.

## Follow-up

No further review pass required for E3. Recommended next action: proceed to
E4 (feature-engine), which has additional hardcoded-name references
(`L2StartupValidator.REQUIRED_COMMANDS`, `TerminalRuntimeTest`) per the plan.
