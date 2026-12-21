# Review — step E4 (feature-engine command renames), round 1

- Step: E4 — feature-engine terminal command renames
- Stage: REVIEW (impl output under review)
- Date: 2026-12-15
- Verdict: **APPROVED** (round 2 re-review; see Re-review section)

## Evidence inspected

- `git status` / `git diff` in `/home/main/Projects/Repositories/own/apps/feature-engine`:
  exactly 10 modified files, all inside the declared touch domain
  (`L2CommandSetter.java`, `L2HelpCommand.java`, `Processing.java`,
  `L2StartupValidator.java`, `DeleteParsedFeaturesCommand.java`,
  `ParseBinanceMarketDataCommand.java`, `TerminalRuntimeTest.java`,
  `L2StartupValidatorTest.java`, `StartupStatsAndTerminalDecisionTest.java`,
  `expl/environment/feature-engine-performance.env.example`).
  Two untracked `plan/` dirs are unrelated and were not swept.
- Rename table vs `sections/ecosystem-and-publication.md` feature-engine table:
  all 10 rows implemented verbatim — `prs-bn-md`, `del-parsed-feat`,
  `strat-stats`, `boot-stats`, `rl-rem-cfg`, `rem-cfg-stats`, `rl-rem-rpt`,
  `rem-rpt-stats`, `perf-stats` (single key replacing `performance-stats` +
  `parallelism-stats`), `mod-stats` via `replaceCommand` (replacing
  `modules-stats` + `feature-engine-modules-stats`).
- `L2CommandSetter.java`: `NONINTERACTIVE_COMMAND_KEYS`,
  `INTERRUPTIBLE_COMMAND_KEYS`, `L2_COMMAND_KEYS`, and `placedCommands` all
  consistent with the new set; `placedCommands`/`placeCommand` pairs match 1:1;
  `terminal.placeCommand("$ mod-stats", ...)` +
  `terminal.replaceCommand("$ mod-stats", ...)` preserves the core-override
  semantics (putIfAbsent would silently lose to core's built-in `$ mod-stats`);
  comment updated accordingly. Zero aliases remain.
- `L2StartupValidator.REQUIRED_COMMANDS` and `L2StartupValidatorTest`
  expected-command list updated identically (7 entries each).
- `L2HelpCommand` group tables updated 1:1 with registered commands.
- `Processing.java` diagnostic message and both command classes' embedded
  `[$ ...]` references updated (`boot-stats`, `strat-stats`, new exception
  strings).
- `TerminalRuntimeTest` asserts the new names; stale alias assertions
  (`assertSame` perf/parallelism, modules-stats/feature-engine-modules-stats)
  removed; collision test uses `$ strat-stats`; help-output test updated.
- `expl/environment/feature-engine-performance.env.example`: 3 refs →
  `$ perf-stats`.
- Repo-wide grep for all 11 old names: zero hits in `src/`; remaining hits are
  `target/` build output (stale, cleared by clean) and `CHANGELOG.md` (see
  finding).
- `feature-engine-delete-parsed-features` at `Processing.java:955` is a
  terminal-progress session name, not a command or ModuleManager key —
  correctly untouched.
- All new keys ≤ 24 chars, kebab-case, `-stats` suffix preserved.
- Independent verification: ran
  `mvn -B -ntp -f feature-engine/pom.xml test` → exit 0;
  surefire totals across 65 report files: **Tests run: 585, Failures: 0,
  Errors: 0, Skipped: 0** — reproduces the implementer's "585 green" claim.

## Findings

### Blocking

1. **`CHANGELOG.md` `[Unreleased]` section still documents the removed command
   names.** Lines 21, 25–28, 37, 64 reference `$ performance-stats`,
   `$ parallelism-stats`, `$ modules-stats`, and
   `$ feature-engine-modules-stats` — all of which no longer exist after this
   step. These are not historical released notes; they describe features added
   in the current unreleased cycle whose commands were just renamed, so the doc
   now points at nonexistent commands. The plan's post-rename verification
   requires "docs/notes updated where in scope" and the sibling step E3 updated
   its CHANGELOG for the same reason. Required change: update the `$ …`
   references in `CHANGELOG.md` `[Unreleased]` to the new names
   (`$ perf-stats`, `$ mod-stats`; drop the "hidden alias" prose for
   `parallelism-stats`/`feature-engine-modules-stats` since aliases were
   removed), matching how core's C8 CHANGELOG entry lists removed names.

## Non-blocking observations

- `Processing.java:955` progress session name
  `feature-engine-delete-parsed-features` (31 chars) exceeds the 24-char
  progress-name cap introduced by C3, but it is pre-existing, outside this
  step's command-rename scope, and not a `$` command — flag for a future
  cleanup step if desired.
- `StartupStatsAndTerminalDecisionTest` class name still says "StartupStats"
  though the command is now `boot-stats`; renaming test classes is out of
  scope and the name remains descriptive of the readiness-stats concept.

## Re-review required

Yes — one focused re-check of `CHANGELOG.md` after the fix; no code re-review
needed.

## Re-review — round 2 (2026-12-15)

- `git diff feature-engine/CHANGELOG.md` inspected: only `[Unreleased]` hunks
  changed. All `$` references now `$ perf-stats` / `$ mod-stats` (lines 21,
  25–26, 35, 62); old names `$ performance-stats`, `$ parallelism-stats`,
  `$ modules-stats`, `$ feature-engine-modules-stats` have zero hits in
  `CHANGELOG.md` (grep confirms; also zero hits anywhere else except
  `target/` build output and `plan/` history). Hidden-alias prose removed;
  command bullet rewritten coherently. Nothing else in the file touched.
- Blocking finding resolved. **Verdict: APPROVED.**
