# Review — engine-03 (approval controller)

- Step: engine-03 — implementation
- Review round: 1
- Date: 2026-12-22
- Reviewer: independent reviewer subagent

## Verdict: APPROVED

All acceptance criteria verified by direct inspection; reviewer independently
reproduced the clean `javac` compile. All four requested judgment calls
adjudicated ACCEPTABLE/spec-conformant (details below). No blocking findings.

## Evidence inspected

Files read in full:

- `core/src/main/java/io/github/dp3510/core/terminal/engine/TerminalApprovalControllerModule.java`
  (1011 lines — the only new file; `git status` confirms `terminal/engine/` is
  untracked new work, no other files touched by this step)

Dependency surface verified against landed code:

- `tools/debugging/ProcessingResult.java` (full) — confirmed the
  "discarded" `ProcessingResult.success/error(...)` calls at
  `:361-364,387-390,405-408,452-455,590,694,823,841,857,870,890` are NOT dead
  code: the constructor emits the log event (`emitLogEvent()` `:307-311`), so
  construction IS the audit-log emission — the DP-3510 "log via result
  construction" convention. Audit messages carry command name + invocation id
  + decision/count only — no arg values, no raw answer lines.
- `terminal/invocation/TerminalCommandInvocation.java` — 6-arg ctor used by
  `copyWithApproval` (`:880-887`) matches exactly; ctor re-copies the arg map
  (immutable snapshot preserved).
- `terminal/invocation/TerminalMetaFlagOutcome.java` — `Kind.{CONTINUE,
  SHOW_HELP, REJECT}`, `fetchPatchedInvocation()`, `reject(msg)` all used
  correctly.
- `terminal/invocation/TerminalMetaFlagContext.java` — 3-arg ctor
  `(terminal, lineOutput, allocator)` at `:335` correct; null-terminal WARNING
  is ctor-side behavior (see O4).
- `terminal/engine/metaflags/ChangeArgsMetaFlagModule.java` (full) —
  `apply(invocation, pairs, context)` signature, pair grammar, canonical-name
  resolution, `approved` copied unchanged (`:165`), patched copy keeps
  original `rawSegment`/`maskedSegment` (`:166-167`) — the approval
  controller's delegation is verbatim-correct.
- `terminal/engine/TerminalCommandLineParserModule.java:591-618,187` —
  `buildAliasLookup` is byte-equivalent logic to the approval controller's
  (`:723-753`); `fetchLastSegmentOutcomes()` returns
  `List<TerminalMetaFlagOutcome.Kind>` aligned to `chain.fetchSegments()` —
  the `approveChain` param type matches.
- `tools/Output.java:224-229` — `formatTable(title, ArrayList<String>,
  ArrayList<ArrayList<String>>, boolean redactSensitiveCells)` signature and
  the documented reason for `redactSensitiveCells=false` (cell redactor would
  hide legitimate arg NAMES via `isSensitiveName`) — usage at `:583-584`
  correct.
- `modules/TerminalConfigurationsModule.java:23,36` —
  `TERMINAL_APPROVAL_MAX_ATTEMPTS` field exists, default 3.
- `terminal/invocation/TerminalCommandArgSpec.java` — `fetchName()`/
  `fetchAliases()`/`fetchSensitive()` surface; aliases stored verbatim with
  dashes (same convention parser + ChangeArgs use).
- `interfaces/terminal/LxTerminalInt.java:42` — `fetchCommand(name)` exists.

Spec sources: `sections/command-line-engine.md` §4 (approval flow), §5
(up-front approvals), §8 (knob), step engine-03 acceptance; `STATUS.md`
implementer notes + deviation log (no deviations claimed — verified: single
new file inside declared touches).

Reviewer-produced verification:

- `javac -nowarn -proc:none -cp core/target/classes:<full ~/.m2 dep cp>
  -d /tmp/eng03-review TerminalApprovalControllerModule.java` → **clean,
  exit 0** (independent re-run of implementer's claim).
- `grep` confirms ZERO `System.in`/`Scanner`/`System.out` references in the
  file (only javadoc mention).

## Acceptance criteria check

- **Renders args via `Output.formatTable`: YES** — `renderApprovalPrompt`
  (`:544-593`) builds Argument/Value rows from `invocation.fetchArguments()`
  and calls `Output.formatTable("Arguments", headers, rows, false)`; the
  `redactSensitiveCells=false` choice is correct and documented (`:580-582`)
  because spec-driven masking is applied per-cell first — the name-based
  cell redactor would over-hide legitimate arg names.
- **Masks `sensitive=true` values in echo: YES** — `:568-575` renders
  `SENSITIVE_MASK_TOKEN` (`"***"`, same literal as parser `maskedSegment`
  and engine-02 formatter) iff `spec.fetchSensitive()`; masking keys off the
  declared spec, never name heuristics.
- **Masks inside `approval-answer` capture lines BEFORE capture: YES** —
  `captureApprovalAnswer(maskSensitiveValuesInAnswer(answer, docs))`
  (`:377-378`); the position-aware token walk (`:600-698`) handles
  `--arg v`, `--arg=v`, `-a v`/alias forms, masks only the value token,
  keeps the rest of the line byte-verbatim (span-copy rebuild `:669-691`),
  and returns the line unchanged when docs/specs are unresolvable.
- **Approval answers injected, no `System.in`/scanner: YES** — all input via
  `ApprovalAnswerInputInt.fetchNextAnswerLine()`; output via
  `LineOutputInt`; capture/suppression via dedicated seams.
- **Approval-active state for history suppression: YES** —
  `volatile boolean APPROVAL_ACTIVE` + public `isApprovalActive()`
  (`:118,173-175`), held true for the whole prompt (`:342`) and reset in
  `finally` (`:469`); `HistorySuppressionInt.setHistorySuppressed(true/false)`
  brackets the same window (`:343,468`). No compile dep on editor-04 (C4r3-F2
  satisfied — runtime flag + injected seam).
- **Trigger rule R1: YES** — `approveInvocation` (`:187-234`):
  `fetchApproved()` → APPROVED/prompted=false (`-y` path); empty
  `fetchArguments()` → APPROVED/prompted=false (bare invocation — interactive
  prompting is consent); `ANSWER_INPUT==null` → WARNING + DECLINED
  fail-safe; otherwise `runApprovalLoop`. Order is correct: `-y` wins even
  with args, bare never prompts.
- **`approveChain` index-aligned `List<SegmentApproval>`: YES** —
  (`:267-326`) iterates `chain.fetchSegments()` in order, SHOW_HELP/REJECT
  outcome kinds → `SKIPPED` without prompting (`:293-301`), CONTINUE/missing
  → `approveInvocation`, results collected into an unmodifiable list aligned
  by index; per-segment failure of `approveInvocation` (null invocation /
  exception) fails the whole chain with an error result — reasonable
  contract for engine-04a.
- **Answer grammar: YES** — `y`/`yes` (case-insensitive) → immutable approved
  copy via `copyWithApproval`; empty/`n`/`no`/`q` → DECLINED; `--change-args`
  detected by first token (`:505-517`), requires ≥1 pair (`:486-491`),
  delegates to `ChangeArgsMetaFlagModule.apply` with the SAME pair parser
  (`:496-497`) — patched invocation's `approved` is copied unchanged so it
  NEVER self-approves, and the loop `continue`s to re-render + re-prompt;
  successful edits don't consume attempts (`:431-434`), malformed edits and
  unrecognized answers increment `invalidAttempts` (`:438,446`); cap from
  `resolveMaxApprovalAttempts()` (`:794-810`, lazy module lookup +
  absent-module default 3) → DECLINED; `null` answer (EOF/closed input or
  seam exception `:350-357`) → fail-safe DECLINED.
- **"approval-answer" capture of ALL answers: YES** — every non-null answer
  is masked then captured before grammar dispatch (`:374-378`), matching
  spec §4.4.
- **Audit logs name/id/decision only: YES** — verified every emitted message:
  approval granted/declined carry `fetchCommandName()` +
  `fetchInvocationId()`; attempt-exhausted and input-closed carry id only;
  ChangeArgs rejection messages surface flag tokens/bare tokens (never
  paired values) via `fetchMessage()`; arg VALUES appear nowhere in logs.

## Judgment-call adjudications (requested)

- **(a) `approveChain` prompts ALL segments even after an earlier decline:
  ACCEPTABLE — spec-conformant.** Spec §5 pins "approvals for ALL arg-bearing
  segments are collected up-front, in order" and "each segment approved
  exactly once"; the declined→NOT-RUN / `&&`-gate / `&&*`-runs semantics are
  explicitly delegated to the executor (engine-04a). The spec itself
  documents the cost ("user may approve segment N+1 that `&&` later skips —
  acceptable, documented"). No early-abort is specified; implementing one
  would deviate from the pinned up-front collection.
- **(b) Unresolvable docs → verbatim values: ACCEPTABLE — safe.** R2 masking
  is ArgSpec-driven; with no resolvable specs there is no declared-sensitive
  arg to mask — the identical degradation engine-01 applies to
  `maskedSegment` (lenient path) and engine-02 applies to
  `--change-args` (literal-name patching). A registered command with
  sensitive args MUST declare them in `fetchCommandDocs()` (the default
  returns `TerminalCommandDocs.empty`, args list empty — nothing hidden);
  `docs==null` is reachable only when terminal/command lookup itself fails,
  i.e. for commands that cannot dispatch anyway. Consistent, bounded,
  documented in javadoc (`:79-82,595-599`).
- **(c) Patched invocations keep original `rawSegment`/`maskedSegment`:
  ACCEPTABLE — consistent with engine-02.** Byte-identical semantics to
  `ChangeArgsMetaFlagModule.apply` (`:160-168`): patched values are not
  source text, so they cannot appear in a segment rendering; the
  `maskedSegment` remains a faithful mask of what the user TYPED, and
  prompt-time patch values that are sensitive were already masked inside
  the `approval-answer` capture. No capture path re-renders a patched
  invocation's segment.
- **(d) `-y` typed AT the prompt is invalid: ACCEPTABLE — spec-literal.**
  §4.2's grammar enumerates `y/yes`, empty/`n/no/q`, `--change-args …`,
  "anything else → re-prompt". `-y` is a command-line meta flag, not an
  answer token; counting it toward `TERMINAL_APPROVAL_MAX_ATTEMPTS` is the
  literal reading. (UX note for docs-02: users may expect `-y` to work at
  the prompt — worth a docs line, not a code change.)

## Non-blocking observations

1. **Double emission per decision:** each approve/decline emits an audit
   `ProcessingResult` AND returns a second `ProcessingResult` — two log
   lines per decision, plus a `MESSAGE`-level "approval not required" line
   for EVERY bare segment in a chain (up to `TERMINAL_MAX_CHAIN_SEGMENTS`).
   Consistent with the construction-is-logging convention and arguably
   useful audit, but noisy; a `*WithoutOutput` variant on the audit calls
   would halve it. Not a defect.
2. **Bare/malformed tokens capture verbatim:** an answer like
   `--change-args hunter2` (missing flag) is captured in the
   `approval-answer` line unmasked — spec §4.4 scopes masking to "values of
   `sensitive=true` args inside `--change-args` patches", and a bare token
   binds to no arg. Same exposure class as the documented pre-existing
   `command-answer` verbatim gap and as any unrecognized answer text;
   user-initiated, bounded, spec-conformant.
3. **`APPROVAL_ACTIVE`/`setHistorySuppressed(true)` sit just before the
   `try`** (`:342-345`): safe today because `setHistorySuppressed` swallows
   its own exceptions, but moving both inside the `try` would make the
   invariant structural rather than incidental.
4. **Null-terminal degradation chain:** with an explicit-ctor
   `answerInput` but `terminal==null`, `TerminalMetaFlagContext` logs a
   WARNING per prompt and `ChangeArgs` falls back to literal-name patching
   (engine-02's approved semantics — undeclared names accepted when specs
   are unresolvable). Unreachable in production once loop-01 wires the real
   facade; the all-null production ctor is fail-safe (DECLINE) regardless.
5. `maskSensitiveValuesInAnswer` masks the token AFTER a sensitive flag
   unconditionally — `--value --other x` masks `--other` (over-masking,
   safe direction, mirrors parser convention).

## Verification evidence

- Reviewer-produced: `javac` clean compile of the new file against
  `target/classes` + full dependency cp → exit 0.
- Reviewer-produced: grep — no `System.in`/`Scanner`/`System.out` in file.
- Implementer's hermetic smoke (28/28 PASS, `/tmp/eng03test/Smoke.java`)
  inspected claims against code paths; every claimed behavior maps to
  verified code (seam null-safety, suppression true→false, masking in echo
  AND capture, chain SKIPPED alignment, `isApprovalActive` lifecycle).
  Consolidated `mvn` gate deferred to engine-05/test-05 per R7/C3-B2 —
  appropriate; acceptance is inspection-based.

## Re-review required

No — APPROVED as-is. Non-blocking observations may inform docs-02
(`-y`-at-prompt expectation, tail/pair grammar notes) and loop-01 wiring
(seam contracts are already javadoc-pinned).
