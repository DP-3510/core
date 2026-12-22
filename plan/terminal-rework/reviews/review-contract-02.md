# Review — contract-02 (implementation stage)

- Step: contract-02 — Meta-flag contract and LxTerminalInt surface update
- Stage: implementation → review round 1
- Date: 2026-12-22
- Reviewer: reviewer subagent (independent inspection; implementer report not treated as proof)

## Verdict: APPROVED

All acceptance criteria satisfied; evidence supports the step. Two
non-blocking observations recorded below (one plan-adjudication item
already logged as a deviation, one javadoc nit).

## Evidence inspected

Spec: `sections/command-contract.md` §1.5–1.7, step contract-02
acceptance block; `sections/command-line-engine.md` §3, §5–6;
`STATUS.md` deviation log + verification evidence log.

Files inspected in full (direct reads):

- NEW `core/src/main/java/io/github/dp3510/core/interfaces/commands/LxTerminalMetaFlagInt.java` (91 lines)
- NEW `core/src/main/java/io/github/dp3510/core/terminal/invocation/TerminalMetaFlagOutcome.java` (148 lines)
- NEW `core/src/main/java/io/github/dp3510/core/terminal/invocation/TerminalMetaFlagContext.java` (96 lines)
- MOD `core/src/main/java/io/github/dp3510/core/interfaces/terminal/LxTerminalInt.java`
- MOD `core/src/main/java/io/github/dp3510/core/interfaces/commands/LxCommandControllerInt.java`
- Cross-checked `terminal/invocation/TerminalCommandInvocation.java`
  (`EMPTY`, `fetchInvocationId`, `fetchCommandName`, `fetchArguments`,
  `fetchApproved` all present — contract-01 approved),
  `tools/debugging/ProcessingResult.java` (`error(LogStatus, String)`
  exists at :199), `interfaces/commands/LxCommandInt.java` (style
  baseline: `public` on interface members, `public default` bridges).

Reviewer-produced verification:

- `javac -nowarn -proc:none -d /tmp/contract02-review-out -cp
  core/target/classes -sourcepath core/src/main/java` on all 5 touched
  files → **EXIT 0, no warnings** (LxTerminalInt↔TerminalMetaFlagContext
  package cycle compiles fine; `target/classes` already contains the
  contract-01 DTOs).
- `git diff` on the two modified files: only signature/javadoc changes
  within declared touches; no scope creep.
- `grep LxInterruptibleCommandInt|LxNonInteractiveCommandInt` over the
  5 touched files → **zero `{@link}` references** to deleted interfaces
  (only `{@code}` mentions in LxCommandInt.java, contract-01 approved
  style). The pre-existing dangling `{@link}`s in
  LxCommandControllerInt javadoc were fixed.
- `git status` under `interfaces/` + `terminal/invocation/` confirms
  exactly the declared touch set for this step.

## Findings by acceptance criterion

1. **`LxTerminalMetaFlagInt` matches §1.5** — CONFIRMED.
   `fetchMetaFlagTokens():List<String>`, `fetchMetaFlagSyntax():String`,
   `fetchMetaFlagDescription():String`,
   `fetchMetaFlagTakesArguments():boolean`,
   `apply(TerminalCommandInvocation, List<String>, TerminalMetaFlagContext)
   →ProcessingResult<TerminalMetaFlagOutcome>` — exact match. Javadoc
   pins never-throw, CONTINUE/SHOW_HELP/REJECT semantics, and
   null-tolerant context services, matching engine §3 extraction rules.

2. **`TerminalMetaFlagOutcome` / `TerminalMetaFlagContext`** — CONFIRMED.
   Immutable `final` DTO; nested `enum Kind {CONTINUE, SHOW_HELP, REJECT}`;
   optional `patchedInvocation`/`helpText`/`message`; factories
   `continueOutcome`/`showHelp`/`reject`; UPPER_SNAKE finals, `fetch*`
   getters, `@since 2.0.0-beta`. Context carries the three §1.5-named
   seams — `LxTerminalInt` (docs lookup via `fetchCommand→fetchCommandDocs`),
   `LineOutputInt` (output writer), `InvocationIdAllocatorInt` (invocation
   registry for id allocation) — all nullable-tolerant per spec. Sufficiency
   check vs the three built-in flags: `-y` needs only patchedInvocation
   (sets approved); `--help` needs docs lookup + output; `--change-args`
   is engine-side approval flow with the flag marking
   forceEditableApproval via patchedInvocation — no additional seam
   required. Sufficient.

3. **`LxTerminalInt` surface** — CONFIRMED.
   `invokeCommand(TerminalCommandInvocation)` replaces the String
   overload (no `invokeCommand(String)` overload added — matches §1.6
   DECISION "no"); `placeMetaFlag`/`fetchMetaFlags` added with
   `ProcessingResult<Boolean>`/`List` signatures per §1.6;
   `fetchCommandNames()` added returning sorted immutable snapshot
   (see deviation note below). Class javadoc documents `$`-alias
   normalization (strip ONE leading `$` + following whitespace →
   canonical bare kebab key) and the `[a-z0-9][a-z0-9-]*` +
   reserved-meta-flag-name registration rule per §1.1/§1.6. place/
   replace/remove/fetchCommand signatures unchanged. Interactive-method
   javadoc reworded to `fetchInteractiveInput()==true`.

4. **`LxCommandControllerInt`** — CONFIRMED.
   `startCommand(TerminalCommandInvocation, LxCommandInt)` (name sourced
   from `invocation.fetchCommandName()`); NEW
   `awaitCommandCompletion(TerminalCommandInvocation, long)` whose
   javadoc carries the FULL pinned retention lifecycle verbatim in
   substance: invocationId keying (unique-per-dispatch, NOT command
   name), bounded invocationId→Thread map capped by
   `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES` default 64, completed-retained-
   until-awaited / cap-evicted (oldest-first), single-awaiter,
   `"programmatic"`/untracked non-blocking `false`, outcome-map
   (invocationId→ProcessingResult) under the SAME cap+retention rule,
   timeout/self-await/interrupt→`false` with flag restored. Matches
   §1.7 + critic C4r2-N2/C2r2-3 pinning exactly. `interruptActiveCommand`
   javadoc now specifies unconditional `LxCommandInt.interrupt()` hook
   (no `instanceof`), matching §1.7.

5. **No dangling `{@link}` to deleted interfaces** — CONFIRMED by grep
   over all 5 touched files.

6. **Style conformance** — CONFIRMED. UPPER_SNAKE private finals,
   `fetch*` getters, `public` modifiers on interface members consistent
   with `LxCommandInt`, no lambdas/streams/`var`, section comments,
   `@since 2.0.0-beta` on new public types, `ProcessingResult` at
   boundaries. `TerminalMetaFlagOutcome`'s null-kind fallback to REJECT
   + discarded `ProcessingResult.error` log is harmless defensive code.

7. **`fetchCommandNames()` ownership flag** — see observations.

## Blocking findings

None.

## Non-blocking observations

- **O1 (plan adjudication, already logged):** `LxTerminalInt.
  fetchCommandNames()` landed in contract-02 although contract-04 §3
  formally assigns its declaration to contract-04. The step's own goal
  text and §1.6 cover it; contract-04's remaining touches
  (`TerminalCommandDocs.group`, `TerminalCommandArgSpec.sensitive`)
  are unaffected — no conflict. STATUS.md deviation log entry exists
  but records "orchestrator adjudication requested" without a ruling;
  orchestrator should close the entry formally. Implementation itself
  is correct either way (immutable sorted snapshot javadoc matches
  contract-04's acceptance text).
- **O2 (javadoc nit):** `LxTerminalInt.placeMetaFlag` javadoc says
  "place keeps an existing registration for the same tokens, replace
  upserts" — but no `replaceMetaFlag` method exists on the interface.
  §1.6 specifies only `placeMetaFlag`/`fetchMetaFlags`; the "replace"
  wording mirrors the command-family semantics note and could confuse
  implementers into expecting a replace method. Cosmetic; may be
  tightened in a later touch (e.g. contract-04 or docs pass). Not
  blocking.
- **O3:** `TerminalMetaFlagContext` constructor warns (not errors) on
  null terminal — deliberate null-tolerance per spec; consistent.

## Verification evidence produced by this reviewer

- javac clean compile of all 5 files (exit 0) — reproduces implementer's
  claim independently.
- git diff scope check, dangling-link grep, symbol cross-checks
  (ProcessingResult.error signature, TerminalCommandInvocation members).
- mvn NOT run — known-broken mid-rework tree (contract-01..engine-04b
  un-migrated consumers); consolidated gate deferred to engine-05/
  test-05 per ruling R7/C3-B2. Inspection-based acceptance applies.

## Follow-up

No further review pass required for contract-02. Orchestrator action
items: formally adjudicate/close the fetchCommandNames deviation-log
entry (O1); contract-04 should treat its `LxTerminalInt.java` touch as
already satisfied and limit itself to the two DTO amendments.
