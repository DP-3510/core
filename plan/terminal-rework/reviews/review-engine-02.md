# Review — engine-02 (core meta-flag implementations + docs formatter)

- Step: engine-02 — implementation
- Review round: 1
- Date: 2026-12-22
- Reviewer: independent reviewer subagent

## Verdict: CHANGES_REQUESTED

One blocking finding (sensitive-example masking in the docs formatter — a
pinned contract obligation that is now implementable because contract-04
landed `TerminalCommandArgSpec.sensitive`). Everything else verified clean;
all three logged deviations adjudicated ACCEPTABLE (details below).

## Evidence inspected

Files read in full:

- `core/src/main/java/io/github/dp3510/core/terminal/engine/metaflags/YesApprovalMetaFlagModule.java` (98 lines)
- `core/src/main/java/io/github/dp3510/core/terminal/engine/metaflags/HelpMetaFlagModule.java` (119 lines)
- `core/src/main/java/io/github/dp3510/core/terminal/engine/metaflags/ChangeArgsMetaFlagModule.java` (271 lines)
- `core/src/main/java/io/github/dp3510/core/terminal/tools/CommandDocsFormatterModule.java` (189 lines)

Contract/spec sources:

- `interfaces/commands/LxTerminalMetaFlagInt.java` (landed contract-02)
- `terminal/invocation/TerminalMetaFlagOutcome.java`, `TerminalMetaFlagContext.java`,
  `TerminalCommandInvocation.java`, `TerminalCommandArgSpec.java`,
  `TerminalCommandDocs.java` (getter surface verified field-by-field)
- `terminal/engine/TerminalMetaFlagControllerModule.java` +
  `TerminalCommandLineParserModule.java` (engine-01, already on disk — used
  to verify the apply/extract contract the flags must satisfy)
- `tools/Output.java:213-310` (`formatTable` signature/behavior)
- `plan/terminal-rework/sections/command-contract.md` §1.4-1.5,
  `sections/command-line-engine.md` §2-4 + step engine-02,
  `sections/builtin-commands.md` §4 (formatter ownership/consumer contract),
  `STATUS.md` deviation log + implementer notes.

Reviewer-produced verification:

- `javac -nowarn -proc:none -cp core/target/classes -d /tmp/eng02-review`
  on all 4 new files → **clean, exit 0** (compiled against landed
  contract-01/02/04 classes in `target/classes`).
- `grep` confirms ZERO `placeMetaFlag`/`placeCommand`/`ModuleManager`
  registration calls inside the four files — loop-01 ownership respected.
- `List.of` usage matches repo convention (Java 21, `maven.compiler.release=21`).

## Acceptance criteria check

- Three `LxTerminalMetaFlagInt` impls: YES — tokens/syntax/description/
  takesArguments + `apply→ProcessingResult<TerminalMetaFlagOutcome>` all
  implemented; never-throw try/catch boundary per contract.
- `-y` semantics: YES — returns CONTINUE with a NEW immutable
  `TerminalCommandInvocation` (`approved=true`); original never mutated;
  audit `LogStatus.MESSAGE` emitted; touches nothing else.
- `--help`: YES — `--help` only (no `-h`, per contract DECIDE); resolves
  `invocation.fetchCommandName()` → `context.fetchTerminal().fetchCommand()`
  → `fetchCommandDocs()` → `CommandDocsFormatterModule.formatCommandDocs` →
  `TerminalMetaFlagOutcome.showHelp(helpText)`; unknown command, blank name,
  and absent terminal facade all degrade to REJECT outcomes (never throw).
  Verified engine-01's parser consumes `fetchHelpText()` via `writeHelpText`
  (`TerminalCommandLineParserModule.java:382-395,891+`) and that SHOW_HELP
  correctly wins over arg-validation errors (spec §2 rule 6, `:343-347`).
- `--change-args`: YES — `takesArguments=true` is REQUIRED (without it the
  flag tail would leak into the arg stream and fail parse validation);
  pair parser accepts `--arg value`, `--arg=value`, `-a value`; validates
  names against declared `TerminalCommandArgSpec`s (exact alias match +
  `--`+canonical-name; bare-name branch is unreachable-but-harmless since
  pair tokens must start with `-`); REJECTs undeclared names, missing
  values, and bare tokens; returns CONTINUE with a patched immutable copy
  copying `fetchApproved()` UNCHANGED — never self-approves (engine §4).
  Bare `--change-args` = documented no-op CONTINUE.
- `CommandDocsFormatterModule`: YES — standalone (imports only
  `terminal.invocation` DTOs + `tools.Output`; zero engine-01 dependency,
  verified by import list); renders `=== name ===` header, `Usage: $ name
  [arguments]`, short/long description, args table via
  `Output.formatTable("Arguments", headers, rows)` (signature verified at
  `Output.java:213`), conditional `=== Examples ===`/`=== Notes ===`
  bullet sections; null-tolerant throughout.
- No registration calls: YES (grep-verified).

## Blocking finding

### B1 — `CommandDocsFormatterModule` does not mask `sensitive` arg examples (contract §1.4 / ruling R2 obligation, now implementable)

`command-contract.md` §1.4 (landed via contract-04) defines
`TerminalCommandArgSpec.sensitive` as marking args "whose VALUES must be
masked in approval rendering, `--change-args` echoes, **`--help`
examples**, and the session-capture `maskedSegment`". Ruling R2 promoted
secret masking to an acceptance-level invariant.

`CommandDocsFormatterModule.appendArgumentsTable`
(`CommandDocsFormatterModule.java:139`) renders
`arg.fetchExample()` verbatim for every arg, and the class javadoc
(`:25-28`) carries a TODO deferring the mask "when
`TerminalCommandArgSpec.sensitive` lands". **It has landed** —
`fetchSensitive()` exists at `TerminalCommandArgSpec.java:78` and
contract-04 is IMPLEMENTED. The formatter is the SOLE renderer for both
`<cmd> --help` (HelpMetaFlagModule) and registry-driven `help <cmd>`
(cmd-01 consumes it per builtin-commands.md §4), so no downstream step
will fix this.

Required change (precise): in `appendArgumentsTable`, render the Example
cell as the mask token (e.g. `"***"`, matching the approval-echo mask
convention engine-03 will use) when `arg.fetchSensitive()` is true,
instead of `arg.fetchExample()`; remove/update the stale TODO. Add the
same guard for any other example-bearing surface the formatter emits.
This is ~3 lines inside an already-touched file.

## Deviation adjudication (implementer-logged D1–D3)

- **D1 — `autoApproved`/`forceEditableApproval` have no DTO carrier:
  ACCEPTABLE.** Verified: `TerminalCommandInvocation` carries only
  `approved`; `TerminalMetaFlagOutcome` carries kind/patchedInvocation/
  helpText/message; contract-04's bundle adds neither field. No consumer
  needs the distinction: (a) `approved=true` IS the only downstream-
  consumed approval state (audit/future use per contract §1.4); the
  auto-vs-prompted distinction has no identified reader — approval is
  engine-side and already completed before dispatch; (b)
  `forceEditableApproval` is redundant under the landed trigger rule —
  approval fires iff ≥1 SUPPLIED non-meta arg exists, and `--change-args`
  patches land IN the arg map, so patched invocations trigger approval
  identically; a bare no-op `--change-args` correctly needs no approval
  (docs-02 already pins "zero-arg inert" for users). The audit trail is
  covered by the `LogStatus.MESSAGE` results both flags emit, and
  engine-01's controller observes which flag applied per segment via
  `FlagApplication`. **Recommendation to orchestrator (non-blocking):**
  amend engine §3 prose to record that these audit states live in flag
  application logs/controller observation, not DTO fields — the landed
  contract is self-consistent as implemented.
- **D2 — `--change-args` `takesArguments=true` + pair parser:
  ACCEPTABLE.** Required by the contract: `flagArguments` exists precisely
  for flags that consume a tail; `false` would leave `--arg value` pairs
  in the arg stream → guaranteed parse REJECT. The pair grammar matches
  engine §4's approval-prompt grammar, making the parser reusable by
  engine-03 as intended.
- **D3 — `HelpMetaFlagModule` composes `helpText` into SHOW_HELP:
  ACCEPTABLE.** `TerminalMetaFlagOutcome.showHelp(helpText)` is the
  designed payload path ("null means the engine renders docs itself");
  composing avoids double-printing whichever path the parser takes, and
  engine-01's `writeHelpText` handles both null and composed text.

## Non-blocking observations

1. **Tail-consumption ordering (engine-01 interaction, not an engine-02
   defect):** `extract()` consumes ALL tokens after `--change-args` until
   the next registered meta-flag token. Command args placed AFTER
   `--change-args` are eaten as patch pairs — a bare positional there
   REJECTs ("Unexpected token"), and `--change-args` appearing before the
   command name swallows the name itself. Users must place
   `--change-args` after positional args. Worth a docs note (loop-06/
   docs-02) and possibly a line in the flag description; not this step's
   file to fix beyond javadoc.
2. **Pair-value ambiguity:** a patch value that itself starts with `-`
   is consumed as the value (`--a --b` → `a="--b"`), so a missing value
   followed by another pair silently binds wrong then likely REJECTs on
   the next bare token. Inherent to the value-grammar; acceptable.
3. **Spec-unresolvable degradation:** when terminal/command/docs are
   absent, `resolveCanonicalName` falls back to literal dash-stripped
   names, letting undeclared keys into the patched map. Bounded — the
   parser's own generic binding and downstream dispatch still guard;
   documented in the class javadoc.
4. **`resolveCanonicalName` bare-name branch** (`flagToken.equals(name)`)
   is unreachable (pair tokens must start with `-`); harmless defensive
   code.
5. Stale TODO at `CommandDocsFormatterModule.java:25-28` — resolved by
   B1.

## Verification evidence

- Reviewer-run: `javac` clean compile of all 4 files (exit 0) —
  stronger than implementer's claim since run independently against
  `target/classes`.
- Implementer's `javac` evidence (STATUS engine-02 notes) consistent with
  mine; consolidated `mvn` gate deferred to engine-05/test-05 per ruling
  R7/C3-B2 — appropriate.

## Re-review required

Yes — one focused re-review of B1 only after the implementer lands the
sensitive-example mask (and removes the stale TODO). No other changes
requested; D1–D3 adjudications stand.

---

# Round 2 — focused re-review of B1 only

- Review round: 2
- Date: 2026-12-22
- Reviewer: independent reviewer subagent

## Verdict: APPROVED

B1 is resolved correctly. All four verification points confirmed by direct
inspection; no other changes detected.

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/terminal/tools/CommandDocsFormatterModule.java`
  (200 lines, re-read in full)
- `core/src/main/java/io/github/dp3510/core/terminal/engine/TerminalCommandLineParserModule.java:96-102,673-691,754-763`
  (maskedSegment `"***"` token convention cross-check)
- `git status`/`git diff` on the file — the file is UNTRACKED (new this
  initiative), so no line-level git diff exists; change scope verified by
  full-file re-read against the round-1 description instead.
- `javac -nowarn -proc:none -cp core/target/classes -d /tmp/eng02r2-review`
  on the formatter → **clean, exit 0** (reviewer-produced, this round).

## B1 verification points

- **(a) Sensitive examples masked with the `"***"` token: YES.** New
  `formatExample(arg)` (`CommandDocsFormatterModule.java:186-193`) returns
  `"***"` when `arg.fetchSensitive()` is true — the identical literal the
  parser emits for `maskedSegment` (`TerminalCommandLineParserModule.java:754,763`
  `.append("***")`), satisfying the round-1 requirement of matching the
  approval-echo mask convention.
- **(b) Non-sensitive examples unchanged: YES.** Non-sensitive args return
  `nullToEmpty(arg.fetchExample())` — byte-identical to the prior
  `row.add(nullToEmpty(arg.fetchExample()))` behavior, now routed through
  the helper at `:139`.
- **(c) TODO removed: YES.** Zero `TODO` occurrences remain in the file;
  the class javadoc (`:25-28`) now documents the masking contract
  (`fetchSensitive()==true` ⇒ Example column renders `"***"`).
- **(d) Nothing else changed: YES.** Full-file re-read shows the only
  deltas vs round 1 are: the new javadoc paragraph, the `formatExample`
  call at `:139` (replacing the inline `nullToEmpty(...)`), the helper
  itself with its convention comment (`:184-193`), and the unchanged
  `// formatTable` comment. All methods, signatures, control flow, and
  formatting match the round-1 file structure; no scope creep.

## Other example-bearing surfaces

The round-1 finding also asked to guard "any other example-bearing
surface the formatter emits". The `=== Examples ===`/`=== Notes ===`
sections render `docs.fetchExamples()`/`docs.fetchNotes()` — command-level
free-text authored prose, not per-arg example values; contract §1.4 scopes
the mask obligation to per-arg examples, values, echoes, and
`maskedSegment`. Command authors own the prose; no structured sensitive
carrier exists there. **No further change required** (noted as non-blocking
observation below).

## Non-blocking observations (carried/new)

1. Round-1 observations 1–4 stand unchanged (tail-consumption ordering,
   pair-value ambiguity, spec-unresolvable degradation, unreachable
   bare-name branch) — none are engine-02 file defects.
2. NEW (informational): if a future command declares a sensitive arg AND
   authors a `docs.fetchExamples()` line embedding a real secret, the
   prose example would print verbatim. This is author-controlled content,
   outside the §1.4 per-arg mask contract; worth a docs note for command
   authors (loop-06/docs-02), not a code change here.

## Re-review required

No — B1 verified fixed; D1–D3 adjudications stand. engine-02 is ready for
the next dependent step per the plan graph.
