# Review — engine-01 (implementation, round 1)

- Step: engine-01 — TerminalCommandLineParserModule + TerminalMetaFlagControllerModule
- Stage: implementation → review round 1
- Date: 2026-12-22
- Reviewer: reviewer subagent (independent inspection + own javac/harness evidence)

## Verdict: CHANGES_REQUESTED

One blocking spec violation in the `\`-continuation joiner; everything else
verified correct by direct inspection and reviewer-produced execution.

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/terminal/engine/TerminalCommandLineParserModule.java` (1137 lines, full read)
- `core/src/main/java/io/github/dp3510/core/terminal/engine/TerminalMetaFlagControllerModule.java` (497 lines, full read)
- Spec: `plan/terminal-rework/sections/command-line-engine.md` §2-3, §8, §10 (engine-01); STATUS.md deviation log + engine-02 review adjudications (D1-D3, R1-R9 rulings)
- Contract DTOs verified against landed code: `TerminalCommandInvocation` (6-arg ctor + `fetchMaskedSegment`/`fetchRawSegment`), `TerminalCommandChain.maskedLine()`, `TerminalCommandSegment(invocation, gate)`, `TerminalMetaFlagContext(terminal, output, idAllocator)`, `TerminalMetaFlagOutcome.Kind{CONTINUE,SHOW_HELP,REJECT}` + `continueOutcome`, `ChainGate{FIRST,ON_SUCCESS,ALWAYS}`, `TerminalCommandArgSpec.fetchSensitive()`, `TerminalCommandDocs.fetchArgs()` (never null), `LxTerminalInt.fetchMetaFlags()/fetchCommand()`, `ModuleManager.getTerminal()/getModule/addModule/removeModule`, `TerminalConfigurationsModule` field names `TERMINAL_MAX_CHAIN_SEGMENTS`/`TERMINAL_MAX_SEGMENT_TOKENS`.
- Reviewer-produced evidence:
  - `javac -nowarn -proc:none -cp core/target/classes` on both new files (+ engine-02 metaflags/formatter for the harness) → **exit 0 clean**.
  - Hermetic smoke harness (`/tmp/Eng01Smoke*.java`, fake `LxTerminalInt`/`LxCommandInt`, real engine-02 meta flags): **24/25 checks pass** — chain split/gates, `&&*` precedence, glued-`&&*` rejection, chain+token caps via `TerminalConfigurationsModule` (incl. absent-module defaults), `-y` approval, `--name=value`/`-a v`/positional binding, unknown-arg/missing-value/positional-overflow rejects, lenient unknown-command parse, `--help` SHOW_HELP beating `--bogus` + `fetchLastSegmentOutcomes()` alignment + help text via `LineOutputInt`, `$`/`$ name` sigil forms, `--change-args` tail masking of BOTH overwritten duplicate values, unique `terminal-invocation-<n>` ids, empty/malformed-operator rejects, literal dash-value consumption, custom local-registry meta flag polymorphism.

## Findings (blocking)

### B1 — `\`+whitespace joiner glues `&&` to the next token; spec §2.2 chain-spanning-lines example fails

`prepareLogicalLine` (`TerminalCommandLineParserModule.java:858`) uses
`logicalLine.replaceAll("\\\\\\s+|\\\\$", "")` — it DELETES the backslash AND
the entire following whitespace run. Spec §2 rule 2 requires
"`cmd1 &&\<newline>cmd2` is one `TerminalCommandChain`" and rule 3 requires
chain operators to be whitespace-separated tokens.

Reviewer reproduction (no terminal facade → lenient path, but tokenization
is identical either way):

- `parse("ping &&\\\ndeploy")` → **1 segment**, `maskedLine=[ping &&deploy]`
  — the `&&` is glued to `deploy`, so no chain split occurs; `deploy` becomes
  an argument token of `ping` (with a real terminal this then fails
  "Unexpected argument" since `ping` declares no positionals).
- `parse("ping && \\\ndeploy")` (space before `\`) → correctly 2 segments.

So the literal spec example `cmd1 &&\<newline>cmd2` does NOT produce the
spec'd gated chain — a continuation that reaches the parser breaks
`&&`-chaining whenever the operator is glued to the `\`. This violates the
explicit §2.2 example and interacts fatally with the §2.3
whitespace-separated-operator rule.

Required fix (implementer's choice, must satisfy both): the joiner must
preserve token separation — e.g. strip only the `\` when followed by
whitespace (`replaceAll("\\\\(?=\\s)", "")`, leaving the whitespace run as a
separator) or replace `\`+whitespace with a single space. After the fix,
`ping &&\<newline>deploy` must yield 2 segments with gates
FIRST/ON_SUCCESS, and `ping \<newline> deploy` must still yield one
logical line. Add a regression check to the engine-05 suite.

## Judgment calls adjudicated (implementer-flagged a–e)

- **(a) Lenient generic bind for unresolved commands — ACCEPTABLE.**
  Spec §2.6/§5 require per-segment failure isolation (`&&*` chains, "each
  segment is independent"), and §6 routing decides the command path via
  "chain non-empty AND first segment resolves" — which presupposes parse
  SUCCEEDS for unresolved names so the router can emit the unknown-command
  `invalid` message. Whole-line parse rejection would break both. The
  lenient path binds args generically only when `docs == null`
  (unresolved command / absent terminal / absent docs); declared-command
  validation still REJECTs unknown args per §2.4. Verified: `nosuchcmd
  --foo bar` parses; `deploy --bogus` rejects.
- **(b) Meta `apply` AFTER full arg binding — ACCEPTABLE.** §3's
  "invocation-so-far" cannot literally mean a partially-bound invocation:
  `--help` must resolve the command name (which may follow the flag,
  e.g. `--help deploy`) and `--change-args` must patch the real arg map.
  Collecting bind errors and letting SHOW_HELP/REJECT win is the only
  reading under which `cmd --help --bogus` prints help, consistent with
  §2.6's "`--help` anywhere in a segment → SHOW_HELP". Verified live.
  Non-blocking note: worth one docs line (loop-06) that `--help` suppresses
  arg-validation errors for that segment.
- **(c) `--name value` consumes next token literally — ACCEPTABLE.**
  §2.4 grammar `--name value` + raw-string values + no quoting ⇒ literal
  consumption is the only unambiguous rule; matches engine-02's
  `--change-args` pair parser. Verified: `--value -weird` binds `-weird`.
  Corollary (spec-consistent, non-blocking): a meta-flag token can never be
  an arg value in space form (`deploy --value -y` → `-y` is extracted as a
  meta flag, leaving `--value` valueless → REJECT unless `--help` also
  present); `--value=-y` is the escape. Worth a docs note.
- **(d) takesArguments tail greedy until next registered flag token —
  SPEC-CONFORMANT** (§3: "consumes it (+ tail args if
  fetchMetaFlagTakesArguments())"; scan is left-to-right, tail ends at next
  flag token). Malformed `--change-args` tails are rejected by the flag's
  own pair parser (engine-02).
- **(e) Duplicate named arg last-wins (`LinkedHashMap.put`) — ACCEPTABLE**;
  spec silent, last-wins is the conventional choice. Overwritten sensitive
  values are still masked via the bound-values set (verified s1+s2 case).

## Acceptance-criteria checklist (engine-01 §10)

- `ProcessingResult<TerminalCommandChain>`; `maskedLine()` re-renders all
  segments' `maskedSegment`s joined by gate tokens — YES (contract-01 DTO +
  verified `maskedLine` output hides later-segment secrets).
- `&&*` checked before `&&` — YES (`splitChain`, verified glued rejection).
- Meta flags stripped pre-validation — YES (`extract` before `bindArguments`).
- Caps via `ModuleManager.getModule(TerminalConfigurationsModule.class)`
  with absent-module defaults 16/64 — YES (`resolveMaxChainSegments`/
  `resolveMaxSegmentTokens`, verified with module installed and removed).
- Unique invocation ids — YES (`AtomicLong`, `terminal-invocation-<n>`).
- Token-exact `***` masking of `sensitive=true` values incl. overwritten
  duplicates and `--change-args` tail pairs; `maskedLine()` chain-level —
  YES (three-source sensitive-value collection + token/`--name=value`
  masking; verified).
- SHOW_HELP segments retained; `fetchLastSegmentOutcomes()` exposed — YES
  (verified index-aligned `Kind` list).
- Meta flags fully polymorphic via `LxTerminalMetaFlagInt` — YES (registry
  merge terminal-first then local; custom `--zap` flag verified; zero
  hardcoded flag names in either file).
- Style: no lambdas/streams/`var`; `ProcessingResult` discipline (never
  throws; catch→error result); DP-3510 javadoc/format conventions — YES.

## Non-blocking observations

1. `fetchLastSegmentOutcomes()` exposes only `Kind`; which meta flags
   applied per segment is not surfaced. Engine-02's D1 adjudication made
   `autoApproved`/`forceEditableApproval` engine-side concerns, but no API
   currently carries them — if loop-01/engine-03 needs per-segment flag
   provenance it must re-derive. Acceptable for now; flag for
   orchestrator awareness.
2. SHOW_HELP `helpText` is printed at parse time via the injected
   `LineOutputInt` (ctor arg, nullable) — permitted by §1's "output via
   injected writer" allowance; loop-01 must pass a writer or rely on flag
   self-rendering.
3. `recordSensitiveValue`/masking catch blocks construct discarded
   `ProcessingResult.error(...)` — consistent with repo logging idiom.
4. `parse("")` returns success with an EMPTY chain (MESSAGE) rather than an
   error — reasonable; loop-01 should treat empty chain as no-op.
5. `maskedSegment` for docs-less segments is the raw text (nothing can be
   sensitive without specs) — correct.

## Re-review

Required after fix: focused pass on B1 only (joiner regex + a
chain-across-lines regression check). All other criteria already verified.
