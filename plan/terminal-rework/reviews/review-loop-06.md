# Review — loop-06 (docs stage, round 1)

- Step: loop-06 — user-facing terminal docs
- Stage: docs
- Review round: 1
- Date: 2026-12-22
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## 1. Scope inspected

- `docs/2.0.0/usage/terminal.md` — full rewrite (325 lines, frozen `docs/<version>/` tree, no footer — correct per `check-freshness.py:36-37,69`).
- `docs/operations/terminal.md` — mirror (327 lines; identical body, evergreen `docs/core/*` links, `docs/operations/platform-support.md` sibling link, `**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22` footer matching sibling convention e.g. `known-issues.md:401`).
- `git diff`-equivalent comparison of the two pages: ONLY the three link-target rewrites + footer differ — mirror handling correct.
- Spec: `sections/terminal-loop.md` loop-06 (:399-415) + required content notes (a)-(g).

## 2. Evidence inspected

Files read directly (landed code, this reviewer's own inspection):

- `terminal/TerminalModule.java:742-857` — `processTerminalInput` order: continuation-fragment → interactive guard (`hasActiveInputCommand()` && !`$`-prefixed → `writeCommandInput` + `"command-answer"`) BEFORE parse → empty → parser → first-segment `fetchCommand` → `maskedLine()` capture → `approveChain` → `CHAIN_EXECUTOR.execute`. Matches doc's interactive-slot and approval claims exactly.
- `terminal/TerminalModule.java:861-888` — loop-level continuation: trailing-`\` (whitespace-tolerant) fragments joined with a single space; matches doc's simple-mode claim.
- `terminal/TerminalModule.java:963-984` — `normalizeCommandName`: one leading `$` stripped, lowercase; `$ help`/`$help`/`HELP` ≡ `help`. Matches doc.
- `terminal/TerminalModule.java:385-409` — `invokeCommand(TerminalCommandInvocation)` javadoc "TRUSTED PROGRAMMATIC BYPASS … never parses … never runs the approval flow". Matches doc.
- `terminal/engine/TerminalCommandLineParserModule.java:31-116` — grammar javadoc: whitespace tokenize, no quoting, `&&`/`&&*` atomic whitespace-separated, `--name v`/`--name=v`/`-n v`/`-n=v`/positionals, kebab `[a-z0-9][a-z0-9-]*`, caps 16/64 defaults, SHOW_HELP short-circuits arg validation (`cmd --help --bogus` prints help), `maskedSegment` `***` masking. All match doc.
- `terminal/engine/TerminalMetaFlagControllerModule` + `metaflags/{YesApproval,Help,ChangeArgs}MetaFlagModule.java` — tokens `-y`/`--help`/`--change-args` only (no `-h`), extraction anywhere in segment, `--change-args` takesArguments tail. Matches doc.
- `terminal/engine/TerminalApprovalControllerModule.java:187-234,293-301,329-471,544-593` — R1 supplied-args trigger (`fetchApproved()`→bare/empty-args→APPROVED without prompt, null answer source→DECLINE), SHOW_HELP/REJECT→SKIPPED, answer grammar y/yes · empty/n/no/q · `--change-args`≥1 pair · else invalid; `TERMINAL_APPROVAL_MAX_ATTEMPTS` cap; EOF (`fetchNextAnswerLine()==null`)→decline; prompt renders `Approve [y/N/--change-args ...]?` with spec-driven `***` masking; `maskSensitiveValuesInAnswer` before `captureApprovalAnswer`; `APPROVAL_ACTIVE`/`setHistorySuppressed` finally-reset. All match doc.
- `terminal/tools/TerminalInputStreamModule.java:726-812` — continuation: `\` must be last BUFFER char; backslash deleted with NO added space (`a\`+`b`→`ab`); `padContinuationOperatorSeparation()` inserts one space after bare `&&`/`&&*`. Matches doc's `loa\`⏎`d-data`→`load-data` claim and `&&`-pad claim.
- `terminal/tools/TerminalInputStreamModule.java:415-441,485-503` — editing keys: Ctrl+A(1)/Ctrl+E(5)/Ctrl+U(21)/Ctrl+C(3), Backspace 8/127, Delete `ESC[3~`, Home/End `H`/`F` + `1~`/`4~`/`7`/`8` forms; modified-arrow tails degrade via `skipSequenceTail`+pushback (literal-char quirk). Doc's key list and "known limitation" phrasing accurate.
- `terminal/tools/TerminalInputStreamModule.java:1090-1149,1177-1218` — TAB: common-prefix extension, unique-exact+`appendSpace`, ambiguous rows above input, `… +N more` overflow, `TERMINAL_COMPLETION_MAX_ROWS` cap. Matches doc (see N1 nit).
- `terminal/tools/TerminalInputStreamModule.java:1298-1325` — history admission: non-blank, not `historySuppressed`, not `interactiveInputActive` (throwing supplier fails SUPPRESS), consecutive-dup check; cap via `TERMINAL_HISTORY_MAX_SIZE` default 100. Matches doc.
- `terminal/tools/TerminalCompletionProviderModule.java:40-58` — candidate contexts COMMAND_NAME/CHAIN_COMMAND/ARGUMENT/NONE; arg flags `--name`+aliases+meta-flag tokens; values never completed; `$`-sigil + case-insensitive. Matches doc.
- `modules/TerminalConfigurationsModule.java:17-38` — all 9 `TERMINAL_*` knobs with defaults 100/8/64/100/16/64/3/300000/64. Doc table matches field-for-field.
- `terminal/available_commands/status/TerminalStatsCommand.java:83-124` — prints "Terminal configuration" (9 knobs + ARE_SET + ACTIVE/INACTIVE) and "Terminal progress" (8 `TERMINAL_PROGRESS_*`). Matches doc.
- `terminal/available_commands/main/HelpCommand.java:46-50,205-222` — group order Main → Status → Modules & secrets management → Application (DEFAULT_GROUP), alphabetical within. Matches doc.
- `interfaces/commands/LxCommandInt.java:95-109` — `fetchInteractiveInput()` default `true`, javadoc BC note for `LxNonInteractiveCommandInt` migrators. Matches doc.
- `interfaces/terminal/LxTerminalInt.java:53,118-120,133-142` — `fetchCommandNames()`, `invokeCommand(TerminalCommandInvocation)`, `placeMetaFlag`/`fetchMetaFlags`. Matches doc.
- `setters/CommandSetterModule.java` — 29 `placeCommand("$ …")` registrations incl. `$ term-stats`, `$ interrupt`, `$ rtm-stats`, `$ prf-stats`; all doc example command names exist.
- `terminal/invocation/TerminalCommandInvocation.java:42-96` — `EMPTY` + 5-arg convenience ctor used in doc's `invokeCommand` example is valid.
- `available_commands/modules_secrets_management/{EnvVarInspect,EditEnvironmentVariable}Command.java` — `env-var`/`env-edit` positional `name`/`value` specs (`value` sensitive, example `***`); doc examples `env-var --name MY_VAR`, `env-var MY_VAR`, `env-edit MY_VAR new-value` all bind correctly.
- Deleted interfaces confirmed absent: `LxNonInteractiveCommandInt.java`, `LxInterruptibleCommandInt.java` (git status `D`).

Reviewer-produced verification:

- `bash tools/docs/check-docs.sh` → **EXIT 0, "docs checks: OK"** — markdownlint 0 issues/579 files, check-links OK, check-mermaid OK (22 blocks), check-freshness OK (309 files, 254 exemptions, 0 warnings). Independently reproduces the implementer's GREEN claim.

Spec coverage vs loop-06 REQUIRED notes:

- (a) supplied-args approval + bare `env-var` interactive-consent → doc :102-110. ✓
- (b) `fetchInteractiveInput()` default-true BC + `LxNonInteractiveCommandInt` MUST-override-false → doc :143-146. ✓
- (c) kebab-name constraint → doc :10-11. ✓
- (d) `$` cosmetic sigil → doc :9-13. ✓
- (e) starvation + `$` escape hatch + `invokeCommand` trusted bypass → doc :136-141, :269-273. ✓
- (f) supplied-args trigger documented; `--change-args` zero-arg inert → doc :102-103, :113-114. ✓
- (g) `--` separator unsupported → doc :46-48. ✓

Prior-review notes incorporated: `--help` suppresses arg-validation errors (doc :50-51, matches parser javadoc :94-96); `--value=-y` inline escape for meta-flag-valued args (doc :43-45); `loa\`⏎`d-data` enhanced-vs-simple join difference (doc :89-93); modified-arrow literal-insert quirk (doc :158-159).

## 3. Findings

No blocking findings. All load-bearing claims verified against landed code.

### Non-blocking observations

- **N1 (nit):** doc :181-182 states "a unique exact match appends a trailing space" unconditionally. `TerminalInputStreamModule.java:1123-1139` appends the space only when `candidate.fetchAppendSpace()` — false for `-y`/`--help` (`fetchMetaFlagTakesArguments()=false`). A unique exact `--help`/`Tab`-completed `-y` match inserts no space. Suggest "usually appends a trailing space" or "appends a trailing space for value-taking candidates" in a future docs touch; not worth holding the step.
- **N2 (nit):** doc :167-168 says the session capture file "persists submitted input verbatim". Command-kind lines are actually persisted as `chain.maskedLine()` (sensitive arg values → `***`, `TerminalModule.java:827`); only non-command/invalid lines are verbatim. Mild tension with the masking claims two paragraphs earlier; the intent (input is persisted) is correct.
- **N3 (nit):** the `$ help env-var` example (doc :282) supplies the `command` arg → under the supplied-args rule it triggers an approval prompt. The generic rule is documented and docs-02 owns the migration note; a one-line "(prompts for approval — supplied args)" caveat on the Help examples would be clearer but is not required by loop-06's spec.
- **N4 (nit):** `--change-args`'s tail boundary ("consumes following tokens until the next registered meta-flag token", `TerminalMetaFlagControllerModule`) is not spelled out in the meta-flag table; acceptable simplification for a user page.

## 4. Disposition

- Verdict: **APPROVED**.
- Re-review: not required.
- N1-N4 are optional polish; orchestrator may fold them into docs-01/docs-02 or a follow-up docs commit at its discretion — they do not block loop-06.
