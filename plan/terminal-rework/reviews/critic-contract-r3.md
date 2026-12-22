# Critic verdict r3 (final) — terminal-rework

- Lens: CONTRACT IMPLEMENTABILITY + VERIFICATION REALISM (round 3, final)
- Plan version reviewed: PLAN.md + all `sections/*.md` + `STATUS.md` as of 2026-12-22 (post r2 N1-N3 revision + C1r2/C2r2/C3r2/C4r2 rulings)
- Prior verdict: `reviews/critic-contract-r2.md` (CHANGES — N1 explicit-false mandate, N2 awaitCommandCompletion retention, N3 inert `--change-args`/docs)
- Verdict: **CHANGES** — all three r2 findings are resolved or adequately addressed, but the revision pass surfaced one new HIGH spec defect (approval-answer verbatim capture leaks `--change-args` sensitive values) plus two lower-severity gaps.

## Prior-findings re-verification

| Prior finding | Status | Evidence |
|---|---|---|
| N1 `fetchInteractiveInput()` explicit-false mandate | RESOLVED | Rewrite rule now MANDATORY explicit override (builtin-commands.md:115-122); §3 table row says "`false` — EXPLICIT override REQUIRED" (:152); acceptance criteria added to cmd-01 (:260), cmd-02 (:274), cmd-03 (:289 `true`/`false` split), cmd-04 (:307), cmd-05 (:320 — asserts `false` for all incl. `term-stats`); config-01 acceptance mandates `fetchInteractiveInput(){return false;}` on `TerminalStatsCommand` (terminal-loop.md:374). Full coverage of the 25 non-interactive commands + term-stats. |
| N2 `awaitCommandCompletion` retention | RESOLVED | Lifecycle fully pinned in contract §1.7 (command-contract.md:338-356): completed entries RETAINED until awaited or cap-evicted (completion never evicts); eviction oldest-inserted-first; single-awaiter per invocationId; `"programmatic"`/untracked ids return false immediately; outcome map same cap+retention rule. Mirrored in engine §5 (:231-243) and pinned as engine-05 test coverage (:439). No remaining ambiguity. |
| N3 `--change-args` zero-arg inert + `help <cmd>` approval docs | MOSTLY RESOLVED — residual F3 | docs-02 acceptance now requires documenting all three edges (verification-publication-docs.md:172-174: zero-arg inert, `help <cmd>` approval, undeclared-arg reject). However the note landed in docs-02 (migration.md) rather than loop-06's user-facing pages, and the engine spec itself still lacks the one-line inertness statement (see F3). |

## New findings (severity-ordered)

### F1 — HIGH (BLOCKING): `"approval-answer"` verbatim capture leaks sensitive arg values supplied via `--change-args`

- Plan location: `sections/command-line-engine.md` §4.1 (:144-146) and §4.4 (:170-183); `sections/terminal-loop.md` §1.4 capture table (:160) and masking-hook note (:164-179).
- Evidence: the spec asserts twice that approval answers "contain no arg values by grammar" (engine :145, terminal-loop :160) — **this is false**. The `--change-args` grammar (Q3, engine-open-questions.md:85-88) accepts `--arg value` / `--arg=value` / `-a v` pairs, so a valid approval answer like `--change-args --value s3cr3t` carries a raw secret value. §4.4 then mandates capturing ALL approval answers **verbatim** as `"approval-answer"` (:173-174) and claims the leak is covered because "sensitive=true ArgSpec values are masked upstream in `maskedSegment`/`maskedLine` before capture" (:182-183) — but `maskedSegment`/`maskedLine` apply ONLY to `"command"`-kind capture of the parsed chain (terminal-loop :159, :168-172). `"approval-answer"` lines bypass that path entirely. Verified against source: `TerminalSessionCaptureControllerModule.sanitizeCapturedText` (:666-682) strips only ANSI/C0 sequences — no value masking — and `recordUserInput` writes `[user-input:<kind>]` verbatim (:325-347). Concrete leak: `env-edit myvar` → approval prompt → user answers `--change-args --value hunter2` → `hunter2` persisted to the session capture file. This contradicts protocol §3 (secrets never in logs) and the plan's own R2 masking mandate, which explicitly covers "`--change-args` echoes" — the echo is masked, the captured answer is not.
- Note: the pre-existing `"command-answer"` verbatim gap (interactive prompts) is documented as an accepted pre-existing limitation; this is a NEW path introduced by this rework and cannot inherit that disposition silently.
- Correction required (planner picks one, recommend (a)):
  (a) specify that `"approval-answer"` capture masks values of args whose `TerminalCommandArgSpec.sensitive==true` — e.g. the approval controller captures a normalized/masked rendering of the answer (patch tokens with sensitive values replaced by the mask token), not the raw typed line; add an engine-05 test asserting a `--change-args` sensitive value is absent from the captured `"approval-answer"`;
  (b) or explicitly reclassify it as an accepted gap in terminal-loop §1.4/§1.5 and engine §4 with the same "documented pre-existing-style gap" treatment — but (a) is strongly preferred since the masking machinery already exists.
  Also fix the false "no arg values by grammar" claims at engine :145 and terminal-loop :160 either way.

### F2 — MEDIUM: `setHistorySuppressed` driving duty is assigned to engine-03 only in terminal-loop §1.5 — absent from the engine spec and engine-03's own step

- Plan location: `sections/terminal-loop.md` §1.5 (:197-209) assigns "the approval controller (engine-03) drives (b) through the same setter"; `sections/command-line-engine.md` §4 (:111-188) contains NO mention of `setHistorySuppressed`; engine-03's goal/acceptance (command-line-engine.md:390-397) likewise omits it.
- Evidence: ruling 6 / editor-04 (line-editor.md:457-461) makes editor-04 the SOLE owner of the `setHistorySuppressed`/`setInteractiveInputActiveSupplier` mechanism AND the `TerminalModule.start()` wiring; the approval controller must CALL `setHistorySuppressed(true/false)` around each prompt or `y`/`n`/`--change-args …` replies enter command history — the exact pollution the dual-suppression contract exists to prevent. engine-03's `depends_on` ([engine-01, engine-02, contract-01, config-01], :391) has no edge to editor-04, the step that creates the API it must call. Compile ordering is saved incidentally by engine-05's `depends_on: […, editor-04]` (:432), but engine-03's implementer working from its own section has no instruction to add the calls, and engine-05's stated dep justification references "engine-05's suppression tests" that do not appear in engine-05's coverage list (:439).
- Correction required: add the suppression contract to engine §4 (approval controller sets `setHistorySuppressed(true)` before prompting and clears it after each answer/decline) and to engine-03's goal + acceptance ("approval answers are not recorded in history while the prompt is active"); either add `editor-04` to engine-03's `depends_on` or state explicitly that the call site is inspection-gated until engine-05; align engine-05's dep rationale or add the suppression assertions to its coverage list.

### F3 — LOW: r2-N3 docs notes landed in docs-02 only; loop-06 user pages and the engine spec still lack them

- Plan location: `sections/verification-publication-docs.md` docs-02 acceptance (:172-174); `sections/terminal-loop.md` loop-06 required notes (:400); `sections/command-line-engine.md` §3 (:104-106) / §4 (:113-124).
- Evidence: the r2-N3 correction asked for the zero-arg `--change-args` inertness + `help <cmd>` approval surprise to be documented for USERS. docs-02 covers migration.md, but loop-06 owns `docs/2.0.0/usage/terminal.md` + `docs/operations/terminal.md` — the pages a terminal user actually reads — and its required-content notes (a)-(e) mention supplied-args approval generically without calling out `help <cmd>` prompting or the inert flag. The engine spec still never states that `--change-args` with zero supplied args silently does nothing (it sets `forceEditableApproval` at :105-106 but no approval ever triggers).
- Correction required: add the two UX notes to loop-06's required content (or explicitly assign them to docs-02 only with a one-line rationale), and add one sentence to engine §3/§4 stating `--change-args` on an invocation with no supplied args is a no-op.

### F4 — LOW (non-blocking observation): positional args cannot express `-`-leading values

- Plan location: `sections/command-line-engine.md` §2 rules 4-5 (:69-77).
- Evidence: bare tokens fill positionals, but any token starting with `-` is parsed as a flag and rejected if undeclared; there is no `--` end-of-flags separator in the grammar. `env-edit myvar -foo` (an env value beginning with `-`) is unexpressible arg-driven; the interactive prompt fallback covers it, so impact is minor.
- Correction suggested (not required): document the limitation in env-edit's docs notes, or reserve `--` as a future separator. No plan change needed to proceed.

## Spot-checks of revised acceptance criteria vs real code (both feasible)

1. **config-01 `TerminalStatsCommand` + `fetchInteractiveInput(){return false;}`** — verified the mirrored-module pattern exists: `ProgressModule.java` has `public final` knob fields, `ARE_SET`, and the two-ctor shape the acceptance cites (:30-63 region). `TerminalStatsCommand` as a new `LxCommandInt` in `available_commands/status/` + one `placeCommand` line in `CommandSetterModule` is implementable in one step; cmd-05's 29-registration assertion matches the existing 28-call registration block. Feasible.
2. **`awaitCommandCompletion` + `maskedLine()` contract surface** — verified `TerminalCommandControllerModule` already keys the interactive slot under `COMMAND_LOCK` (`hasActiveInputCommand` :48-52 region, scanner install ~:122-123, `executeCommand` finally-block :241-268 is the natural per-dispatch completion/outcome-capture point). Adding a bounded `invocationId→entry` map beside it is mechanical; no existing `TerminalCommandChain`/`maskedLine` symbols collide (grep of `core/src/main` clean). `getRegisteredKeys()` exists at `RegistryModule.java:1035` for `fetchCommandNames()`. `recordTerminalSessionInput(input, kind)` accepts free-form kinds (`FileLoggingControllerModule.java:54-67` → `recordUserInput:325-347`). All contract claims check out.

## Supplied-args approval edge cases (checked, spec is sound)

- `cmd --bogus-flag`: `--bogus-flag` is not a registered meta flag → survives meta extraction → fails arg-spec validation → parse REJECT **before** approval (engine §2 rules 4-5, "REJECT before approval"). No approval-bypass path. `cmd arg --help` → SHOW_HELP, never approval. Correct ordering.
- Interactive-guard-before-parse (C1r2-N1): step 1 guard precedes parse; interactive answers route to `writeCommandInput` + existing `"command-answer"` capture regardless of parseability — verified consistent with `processTerminalInput` rework sketch (terminal-loop :239-252). Residual documented edge: an interactive answer ending in `\` is swallowed by step-0 continuation accumulation and later delivered joined/mangled, captured under `"command"` kind — explicitly accepted in §1.4 (:107-109); non-blocking.

## Open questions / unverified assumptions

- Whether the planner prefers fix (a) or (b) for F1 — recommend (a); either resolves the defect but (b) leaves a new secret-leak path.
- engine-05→editor-04 dep is justified (approval suppression wiring + compile ordering) though its stated rationale references tests not enumerated in engine-05's coverage — folded into F2.

## Recommendation

Round 3 is the final critique round per the pipeline cap. F1 is a blocking spec defect (new secret-leak path contradicting the plan's own R2 masking mandate and protocol §3); F2 is a real contract-coverage gap that would likely ship approval answers into history; F3/F4 are minor. Per protocol, escalate to the user/orchestrator with this verdict rather than silently approving — the corrections are small and localized (engine §4 + terminal-loop §1.4/§1.5 capture rows + engine-03 step text + loop-06/docs notes).
