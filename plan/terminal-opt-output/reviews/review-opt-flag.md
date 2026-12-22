# Review — Task A (`--opt` mandatory meta flag)

- Step: Task A — `--opt` meta flag (terminal-opt-output initiative)
- Stage: implementation review, round 1
- Date: 2026-12-22
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/terminal/engine/metaflags/OptMetaFlagModule.java` (new, 121 lines)
- `core/src/main/java/io/github/dp3510/core/terminal/engine/metaflags/HelpMetaFlagModule.java` (contract reference)
- `core/src/main/java/io/github/dp3510/core/terminal/tools/CommandDocsFormatterModule.java` (`formatArgsSummary` + `formatArgumentSummaryCell`, lines 89–157, 234–252)
- `core/src/main/java/io/github/dp3510/core/tools/Output.java` (`formatTable`/`formatTableCell` redaction path, lines 213–279, 764–792)
- `core/src/main/java/io/github/dp3510/core/terminal/invocation/TerminalCommandArgSpec.java` (spec fields — no value storage)
- `core/src/main/java/io/github/dp3510/core/terminal/TerminalModule.java` (ctor registration diff)
- Test diffs: `CoreMetaFlagsTest.java`, `TerminalModuleTest.java`, `TerminalCompletionProviderModuleTest.java`
- Grep for hardcoded flag lists across `core/src/main/java`
- Reviewer-run verification: `cd core && mvn -q test -Dtest='CoreMetaFlagsTest,TerminalModuleTest,TerminalCompletionProviderModuleTest'` → exit 0; surefire reports: CoreMetaFlagsTest 19/19, TerminalModuleTest 33/33, TerminalCompletionProviderModuleTest 15/15 — all green.

## Checklist results

1. **Contract mirror of HelpMetaFlagModule** — PASS. `OptMetaFlagModule` is line-for-line parallel to `HelpMetaFlagModule`: token list `List.of("--opt")` only, `fetchMetaFlagTakesArguments() == false`, `apply` resolves terminal via `context.fetchTerminal()`, degrades identically (absent terminal → error ProcessingResult + REJECT outcome; null/blank command name → REJECT; unknown command → REJECT; docs fetched then rendered via `DOCS_FORMATTER.formatArgsSummary` → `TerminalMetaFlagOutcome.showHelp`). Same try/catch → `ProcessingResult.error(LogStatus.EXCEPTION, …)` boundary. Stateless (`DOCS_FORMATTER` is documented stateless), thread-safe, never throws, zero lambdas/streams/`var`.

2. **formatArgsSummary is genuinely SHORT** — PASS. Output = `\n=== <name> ===\n\n` header + `Output.formatTable("Arguments", [Argument, Description], rows)` — 2 columns only. No usage line, no short/long description, no Examples/Notes sections (verified against `formatCommandDocs` which does render all of those). Null docs → "No documentation is declared for command […]" notice; null/empty args → "This command declares no arguments." Argument cell folds aliases via reused `formatAliases` plus `[required]`/`[posensitive]`→`[positional]` markers. Exception path returns degraded "Cannot format" text and logs via ProcessingResult, mirroring `formatCommandDocs`.

3. **Registration order** — PASS. `TerminalModule` ctor: `placeMetaFlag(new YesApprovalMetaFlagModule())`, `placeMetaFlag(new HelpMetaFlagModule())`, `placeMetaFlag(new OptMetaFlagModule())`, `placeMetaFlag(new ChangeArgsMetaFlagModule())` — i.e. `-y, --help, --opt, --change-args` as required; comment updated to "the four core meta flags".

4. **Tests + completion coverage** — PASS. `CoreMetaFlagsTest` adds 6 `--opt` tests covering: token/syntax/takesArguments contract, SHOW_HELP rendering with aliases/required/positional markers, no-leak assertions (long desc, examples, notes all asserted absent), empty-args notice, absent-terminal REJECT (error result), blank-name and unknown-command REJECT, null-docs notice. `TerminalModuleTest` updated to 4 flags incl. `--opt` token + `takesArguments=false`. `TerminalCompletionProviderModuleTest` adds `--opt` to `coreFlagsTerminal` and updates expected candidate order (`--opt` between `--help` and `--change-args`, no append-space). Grep confirms the completion provider and parser pick flags up dynamically via `fetchMetaFlags`/`matchMetaFlag` — no other hardcoded flag lists exist in main code (only javadoc enumerations in `LxTerminalInt`/`LxTerminalMetaFlagInt`, which are illustrative "e.g." lists, not functional).

5. **Spot-run** — PASS (evidence produced by reviewer, not reused): 67 tests green across the three classes.

6. **Style conformance** — PASS. UPPER_SNAKE finals (`META_FLAG_TOKENS`, `DOCS_FORMATTER`), `fetch*` getters, `ProcessingResult` discipline at every fallible boundary, no lambdas/streams/`var`, `@since 2.0.0-beta` present on both the new class and `formatArgsSummary`'s containing class.

## Sensitive-value check

`formatArgsSummary` renders only spec metadata: name, aliases, required/positional markers, and `fetchDescription()` — it does NOT render `fetchExample()` (so the `"***"` sensitive mask is not even needed) and `TerminalCommandArgSpec` holds no argument VALUES at all. `Output.formatTable` additionally runs `formatTableCell` with `redactSensitiveCells=true`, masking sensitive-looking cell text. No path exists for a sensitive arg value to reach `--opt` output — stricter than `--help` in this respect. PASS.

## Findings

None blocking.

## Non-blocking observations

- `formatArgsSummary` emits an `=== Arguments ===` section header inside the summary (inherited from `Output.formatTable`). This is consistent with the plan's "header + 2-column table" wording and keeps the summary compact; noted only for completeness.
- Javadoc enumerations of the three original flags in `LxTerminalInt.java` (lines ~23, ~123) and `LxTerminalMetaFlagInt.java` (lines ~13, ~39, ~47, ~59) still list only `-y`/`--help`/`--change-args`. These are illustrative examples ("e.g."), not functional lists; updating them is optional polish and could ride along with the docs stage.
- STATUS.md already flags that `docs/` pages enumerating meta flags need `--opt` added — correctly deferred to the docs stage per the pipeline.

## Re-review requirement

No further review pass required for Task A.
