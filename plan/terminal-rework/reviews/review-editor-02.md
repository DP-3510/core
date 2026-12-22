# Review — editor-02 (round 1)

- Step: editor-02 — Tab completion: provider seam + editor TAB + candidate rows
- Stage: implementation → review
- Date: 2026-12-22
- Reviewer: independent reviewer subagent

## Verdict: CHANGES_REQUESTED

One blocking style violation (B1). All functional acceptance criteria verified
clean by direct inspection and reviewer-produced evidence.

## Evidence inspected

Files read in full:

- `core/src/main/java/io/github/dp3510/core/interfaces/terminal/LxTerminalCompletionProviderInt.java` (42 lines)
- `core/src/main/java/io/github/dp3510/core/terminal/invocation/TerminalCompletionContext.java`
- `core/src/main/java/io/github/dp3510/core/terminal/invocation/TerminalCompletionCandidate.java`
- `core/src/main/java/io/github/dp3510/core/terminal/invocation/TerminalCompletionResult.java`
- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalCompletionProviderModule.java` (469 lines)
- `git diff` of `terminal/tools/TerminalInputStreamModule.java` (+339) and
  `terminal/TerminalModule.java` (wiring hunk only; rest belongs to prior approved steps)
- Full current `TerminalInputStreamModule.java` regions: processKey (:329-388),
  escape/delete paths (:390-450), insert/backspace/delete/clear (:452-512),
  cursor moves (:514-538), loadHistoryEntry (:540-568), submitLine (:570-609),
  drawInputLine/geometry (:611-678), redraw composition (:700-778),
  TAB completion block (:780-1040), resolveCompletionMaxRows tail.
- Spec: `sections/line-editor.md` §2.1-2.3, §3, step editor-02 (:424-439),
  A-editor-2 (:506); `STATUS.md` editor-02 agent notes (:1936-2025).
- Dependency surfaces verified against sources: `LxTerminalInt.fetchCommandNames()
  (:268)/fetchCommand(:259, normalizes)/fetchMetaFlags(:142)`,
  `LxTerminalMetaFlagInt` (:43/:55/:63), `TerminalCommandDocs.fetchArgs/fetchShortDescription`,
  `TerminalCommandArgSpec.fetchName/fetchAliases/fetchDescription`,
  `TerminalConfigurationsModule.TERMINAL_COMPLETION_MAX_ROWS/_MAX_CANDIDATES`
  (:18-19, defaults 8/64 at :31-32), `AnsiText.truncate(String,int,char)` (:89),
  `ConsoleControllerModule.fetchTerminalWidth()` (:103),
  `ProcessingResult.getSuccess()/getData()/success/error`.

Reviewer-produced verification (not reused implementer evidence):

- `javac -nowarn -proc:none -cp target/classes -d /tmp/ed02-review` on all 4 new
  files + TerminalInputStreamModule + TerminalModule → **EXIT 0, clean**
  (reproduces implementer's claim).
- Re-ran implementer's hermetic harness `/tmp/ed02test/Smoke.java` compiled
  against `/tmp/ed02-review:target/classes` → **25/25 PASS, 0 FAIL**
  (empty→all names, `h`→[help,history], `he`→[help], `HE` case-insensitive,
  `$`/`$he` sigil, `env-var `→[--name,-n,--value,-y,--help,--change-args],
  `--na`→[--name], `-`→all flags, bogus→NONE, `&&`/`&&*` chain contexts,
  meta-flag-first and `--change-args` tail scans).
- `/tmp/ed02test/CapCheck.java` → candidate list capped at configured 2;
  appendSpace/description carried correctly.

## Findings

### Blocking

- **B1 — lambda expression in production code**
  `terminal/tools/TerminalInputStreamModule.java:822`:
  `candidates.removeIf(candidate -> candidate == null
      || !matchesCompletionPrefix(candidate.fetchInsertText(), currentToken));`
  Appendix-A style rule: "Production code must not use: … lambdas …". This is
  the identical violation class that forced `review-cmd-01.md` B1
  (CHANGES_REQUESTED): every other new file in this rework has zero lambdas
  (grep-verified across all editor-02 files — this is the only `->` outside
  comments). Required fix: replace with an indexed loop building a filtered
  list (or `ListIterator`/manual removal) — no lambdas, no method refs, no
  streams. Re-review: focused pass on this hunk only.

### Non-blocking observations

- **O1 — `$ ` sigil-space edge**: a lone `$` token before the current token is
  treated as the command-name token (`fetchCommand("$")` → null → NONE), so
  completion after the legacy `$ cmd` spaced form degrades. `$he`/`$ he`-style
  current-token sigils work (stripped for matching). Cosmetic edge, not
  spec-required; acceptable.
- **O2 — `completionTokenPrefix` is write-only**: stored per the §2.2 field
  list but refresh is recompute-based; harmless spec-fidelity field.
- **O3 — cursor moves repaint conservatively**: `positionCursorRespectingCompletion`
  triggers a full `drawInputLine()` on ANY arrow/Home/End while a list is
  visible, even when the position is unchanged (e.g. Home at column 0). Correct
  and bounded; judgment call (d) adjudicated ACCEPTABLE below.
- **O4 — enhanced-for loops** in provider/DTOs match the established precedent
  of already-approved rework files (engine-01 parser, engine-03, loop-01
  TerminalModule all use them pervasively); not flagged.
- **O5 — DTO null-normalization logs** via `ProcessingResult.error` inside
  constructors — consistent with the repo's log-via-ProcessingResult pattern.

## Acceptance criteria check (line-editor.md :433-437 + §2.1-2.3)

1. **Contexts/candidates** — VERIFIED. Provider tokenizer mirrors engine §2
   (whitespace-separated atomic tokens, `&&`/`&&*` whole-token equality —
   `&&*` cannot collide with `&&` since matching is `equals`, no quoting, no
   parser dep). Segment scan finds the last chain op before the current token;
   command-name position scan skips registered meta-flag tokens and honors
   `fetchMetaFlagTakesArguments()` tails (tail ends at next registered meta
   flag — engine §3 rule mirrored). Contexts: first segment → COMMAND_NAME,
   post-chain → CHAIN_COMMAND, post-resolvable-command → ARGUMENT (unresolvable
   → NONE empty), else NONE. Arg candidates = `--<name>` for every declared
   spec (positional included — matches spec table "positional arg names as
   `--<name>` hints" and engine arg binding) + verbatim aliases + meta-flag
   tokens; `appendSpace` = true for arg flags, `fetchMetaFlagTakesArguments()`
   for meta flags. Command candidates carry `fetchCommandDocs().fetchShortDescription()`
   display text + appendSpace. `fetchCommand` normalizes `$`/case so raw tokens
   resolve correctly.
2. **Geometry diff** — VERIFIED complete. `completionRowsDrawn` folded into
   `hasDrawnFooterRowUnsafe` (:627-630), `fetchFooterBlockDrawn` (:154-159 —
   ruling 9 satisfied), `appendEraseSequenceUnsafe` row count (:649-653),
   `markFooterRowsErasedUnsafe` reset (:676). Ordering in
   `appendRedrawSequenceUnsafe` (:703-720): metrics → progress →
   `appendCompletionRowsUnsafe` → input, with the input-row `"\n"` correctly
   gated on the just-recomputed `completionRowsDrawn`. `appendCompletionRowsUnsafe`
   (:900-947) reseeds `completionRowsDrawn=0` per redraw (no stale counts),
   seeds `lineBreakNeeded` from metrics/progress exactly like
   `appendProgressRowsUnsafe`, caps at lazy `TERMINAL_COMPLETION_MAX_ROWS`
   (default 8, absent-module fallback), emits `… +N more` overflow row,
   ANSI-aware `AnsiText.truncate(..., width-1, '…')` rows with dim description
   column. `insertChars` fast-path (:466-468) correctly requires
   `completionRowsDrawn == 0` so a visible list always erases+repaints.
   Erase math verified: `rowsAboveCursor` derives from drawn-row count, so
   completion rows above the input row keep cursor-up correct; the
   `inputLineDrawn==false` branch (`footerCount-1`) remains consistent since
   completion rows only exist while `lineActive`.
3. **Bounded results** — VERIFIED. `TERMINAL_COMPLETION_MAX_CANDIDATES`
   lazy-resolved (default 64, `>0` guard) enforced in both candidate builders;
   reviewer CapCheck reproduced cap=2. Result DTO copies to unmodifiable list.
4. **TAB algorithm (§2.2)** — VERIFIED. Byte-9 branch at :369-371 before the
   printable range; `handleTabCompletion` (:783-876) runs under the
   CONSOLE_CONTROLLER monitor, no-ops when `!lineActive` or provider null
   (null also clears any stale list — reasonable). Common-prefix extension →
   exact-single (+space) → ambiguous list ordering matches spec; empty
   candidates clear a visible list and repaint (spec decision "clear it").
   `clearCompletionList` invoked on EVERY mutation path — verified by grep of
   all `BUFFER.` writes: insertChars:458, backspace:477, deleteAtCursor:489,
   clearLine:497, clearLineBeforeCursor:506, loadHistoryEntry:546 (before its
   BUFFER writes at :558-564), submitLine:593 (after footer erase that still
   counts drawn rows — correct), cursor moves via
   `positionCursorRespectingCompletion` (:514-538). Second-TAB re-render on
   unchanged buffer falls out of recompute (mutation clears state anyway) —
   equivalent to spec.
5. **Wiring (§2.1/§2.6)** — VERIFIED. `TerminalModule.start()` only: inside the
   `inputStream instanceof TerminalInputStreamModule` branch (:502-510),
   `setCompletionProvider(new TerminalCompletionProviderModule(this))`;
   `InterruptibleInputStreamModule` (simple mode) gets none. Setter is
   CONSOLE_CONTROLLER-synchronized; null = TAB no-op preserves test/simple
   constructions. `ConsoleControllerModule` untouched (setter injection — as
   spec'd, no ctor change).
6. **Seam/DTO contract** — VERIFIED. `fetchCandidates(String linePrefix,
   int cursorOffset) → ProcessingResult<TerminalCompletionResult>` matches
   §2.1 verbatim; provider never throws (catch-all → success(none()));
   result/context/candidate DTOs immutable with unmodifiable lists and
   null-tolerant factories; enum has exactly COMMAND_NAME/ARGUMENT/
   CHAIN_COMMAND/NONE.

## Judgment-call adjudications

- **(a) Overflow row** — ACCEPTABLE. Spec "Row cap MAX_ROWS; overflow renders
  a final `… +N more` row" is ambiguous between "≤MAX_ROWS total rows" and
  "≤MAX_ROWS candidates + marker". Implementer chose the latter (max 9 rows at
  default). Bounded either way; the literal reading is defensible and
  documented in javadoc.
- **(b) Exact-single trailing space** — ACCEPTABLE. Appending only `" "`
  when the token already equals `insertText` avoids duplicating the token;
  the literal "insert insertText + space" reading would produce `helphelp `.
  `$`-prefixed full tokens compare via sigil-stripped match — consistent with
  the cosmetic-alias contract.
- **(c) Two-TAB flow** — ACCEPTABLE (spec-literal). §2.2's ordered cases mean
  `he`+TAB extends to `help` (step 3 returns before step 4 can apply since
  token ≠ insertText yet); the second TAB hits exact-single and appends the
  space. Note for orchestrator: the step-table acceptance bullet "partial
  `he`+TAB completes `help`+space" is satisfied only across two TAB presses
  under the spec algorithm — flagging so the consolidated test-05 suite
  asserts the spec-faithful two-press behavior, not a one-press `help `.
- **(d) Assignment scope question (arg VALUES)** — the approved plan
  explicitly scopes values out: line-editor.md A-editor-2 (:506) "TAB
  completes arg FLAGS (`--name`, aliases) and meta flags, never arg VALUES.
  Value completion … is a possible follow-up, out of scope", and §2.1 (:104)
  "Arg VALUES are never completed (commands interpret raw strings;
  documented limitation)". The implementation correctly follows the approved
  plan. The Kali-style value-completion reading of the original user
  description is superseded by plan approval — orchestrator adjudicates the
  scope question; no code change required from this step.
- **(e) `completionTokenPrefix` write-only field** — ACCEPTABLE (spec field
  list fidelity; recompute-based refresh is correct).
- **(f) Enhanced-for / null-normalizing DTO logs** — ACCEPTABLE per precedent
  (see O4/O5).

## Thread-safety / boundedness

- All editor completion state touched only under `CONSOLE_CONTROLLER`
  (setter synchronized; `handleTabCompletion` runs inside `processKey`'s
  monitor block). Provider is stateless apart from the final terminal
  reference; registry reads return immutable snapshots. No new threads,
  locks, or shared mutable state.
- Resident structures bounded: candidate list ≤ MAX_CANDIDATES (64),
  rendered rows ≤ MAX_ROWS+1 (9), `completionCandidates` unmodifiable copy
  cleared on every mutation. No O(history) accumulation.

## Required after B1 fix

Focused re-review of the `removeIf` lambda replacement only; no re-verification
of the rest needed unless the fix touches other logic.

---

# Review — editor-02 (round 2)

- Step: editor-02 — Tab completion: provider seam + editor TAB + candidate rows
- Stage: implementation → re-review (focused on B1 fix only, per round-1 scope)
- Date: 2026-12-22
- Reviewer: independent reviewer subagent

## Verdict: APPROVED

B1 resolved. No new findings.

## Evidence inspected (reviewer-produced)

- `grep -n -- '->'` across all six editor-02 files
  (`LxTerminalCompletionProviderInt`, `TerminalCompletionContext`,
  `TerminalCompletionCandidate`, `TerminalCompletionResult`,
  `TerminalCompletionProviderModule`, `TerminalInputStreamModule`) plus
  `TerminalModule.java` wiring — **zero lambdas**; only comment/prose
  arrow hits (`root->leaf`, `absent name -> nothing`) remain.
- `grep -nE 'removeIf|\.stream\(|\.parallelStream\(|::'` on the same six
  files → **no matches** (EXIT 1) — no method refs or streams either.
- Read `TerminalInputStreamModule.java:784-949` — the rewritten filter:
  `handleTabCompletion` (:784) now builds `candidates` via a plain
  enhanced-for over `candidatesResult.getData().fetchCandidates()`
  (:816-825), adding only candidates where `candidate != null &&
  matchesCompletionPrefix(candidate.fetchInsertText(), currentToken)`.
  Semantics identical to the removed `removeIf`: null candidates dropped,
  non-matching insertTexts dropped, original list order preserved,
  `matchesCompletionPrefix` (`$`-sigil/case-insensitive) unchanged.
  Downstream logic (:828-879 empty-clear → common-prefix extension →
  exact-single+space → ambiguous list) and all round-1-verified
  geometry/clear/redraw functions (:884-949+) are untouched in behavior.
- Diff scope: `git diff --stat` shows `TerminalInputStreamModule.java`
  +342 (round-1 was +339; the +3 delta is the for-each loop replacing the
  single-line `removeIf` — consistent with the fix being confined to this
  hunk). No other file's editor-02 content changed; other dirty files
  belong to other pipeline steps.
- `javac -nowarn -proc:none -cp core/target/classes -d /tmp/ed02-r2` on
  all editor-02 sources → **EXIT 0, clean**.

## Findings

None blocking. Round-1 non-blocking observations O1-O5 stand unchanged
(cosmetic `$ ` sigil-space edge, write-only `completionTokenPrefix`
field, conservative cursor-move repaint, enhanced-for precedent,
null-normalizing DTO logs).

## Required after fix

None — step complete. Round-1 note for the consolidated test-05 suite
still applies: assert the spec-faithful two-TAB behavior for partial
completion (first TAB extends to common prefix, second TAB appends
space).
