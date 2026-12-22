# Critic verdict — COMPLETENESS lens (round 3, final)

- Initiative: `terminal-rework`
- Plan version reviewed: PLAN.md + all `sections/*.md` + `STATUS.md` as of 2026-12-22, post round-3 planner revision (STATUS: IN_REVIEW)
- Prior verdicts: `reviews/critic-completeness.md` (CHANGES), `reviews/critic-completeness-r2.md` (CHANGES — 2 MEDIUM + 2 LOW)
- Lens: does the plan fully cover the confirmed spec — every r2 finding resolved, every spec item steppable, security/concurrency invariants pinned?

## Verdict: **CHANGES**

All four round-2 findings are verified resolved in substance. One new MEDIUM spec hole found in the approval-answer capture path (a secret can reach the session file verbatim via `--change-args`), plus two LOW stale-wording items. Corrections are small and localized; no restructuring needed.

## Re-verification of round-2 findings

| Round-2 finding | Resolution | Evidence |
|---|---|---|
| F1 stale "declared args" wording contradicts R1 | RESOLVED — all three spots now say SUPPLIED NON-META args | `builtin-commands.md` §0 line ~27 ("SUPPLIED NON-META ARGS ONLY"), §3 lines ~154-162 ("approval gates on SUPPLIED NON-META args only — zero supplied args ⇒ no approval, regardless of declared specs"), §8 Q-cmd-1 line ~325. Consistent with `command-line-engine.md` §4 lines 113-124, `terminal-loop.md` §1.4 step 4 lines 133-138, loop-01 acceptance "approval-on-supplied-args-only", loop-06 REQUIRED note (a), docs-02 acceptance note. |
| F2 chain-level masked capture artifact undefined | RESOLVED — `TerminalCommandChain.maskedLine()` defined at contract level and threaded through every consumer | `command-contract.md` §1.4 lines ~214-220 (full logical line re-rendered from every segment's `maskedSegment` joined by gate tokens); contract-01 goal (line ~435); engine-01 acceptance line ~368 ("`maskedLine()` re-renders ALL segments' `maskedSegment`s"); engine-05 acceptance line ~439 ("secret in a LATER segment must not appear in the full masked line"); loop-01 acceptance line ~390 ("masked `chain.maskedLine()` capture … incl. secret in a LATER chain segment"); `terminal-loop.md` §1.4 capture table line ~159 + masking-hook paragraph lines ~164-179. |
| F3 outcome-map bound/eviction unpinned | RESOLVED — both maps share the pinned lifecycle | `command-contract.md` §1.7 lines ~353-356 ("dispatch-OUTCOME map … SAME cap + retention/eviction rule … retained until consumed by the chain executor or cap-evicted"); `command-line-engine.md` §6 lines ~289-294 (both invocationId→Thread and invocationId→ProcessingResult maps bounded by `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES`); engine-04b acceptance line ~423 ("BOTH dispatch maps bounded + retention lifecycle"); contract-02 acceptance line ~458. |
| F4 stale "(open question Q4)" tag in engine §4.4 | RESOLVED — tag removed, now "RESOLVED via ruling R2" | `command-line-engine.md` §4.4 lines ~180-183. BUT the same stale reference survives in PLAN.md — see Finding 2 (LOW). |

## New-gap scan (this round)

- **28 built-ins + adapter + config command**: cmd-01..05 cover all 28 (inventory table verified 28 `placeCommand` calls); `TerminalStatsCommand` (`$ term-stats`, 29th) owned by config-01 with cmd-05 verification; `TerminalProgressCommandAdapter` migration owned by engine-04b incl. its test rewrite. Complete.
- **9 knobs consumed**: `HISTORY_MAX_SIZE`→editor-04, `COMPLETION_MAX_ROWS`/`MAX_CANDIDATES`→editor-02, `ESCAPE_SEQUENCE_TIMEOUT_MS`→editor-05, `MAX_CHAIN_SEGMENTS`/`MAX_SEGMENT_TOKENS`→engine-01, `APPROVAL_MAX_ATTEMPTS`→engine-03, `CHAIN_SEGMENT_TIMEOUT_MS`+`COMMAND_TRACKER_MAX_ENTRIES`→engine-04a/04b. Authoritative 9-knob table in terminal-loop §5; term-stats prints all. Complete.
- **Security invariants**: supplied-args trigger (R1), `sensitive` ArgSpec masking in approval echo/`--change-args` echoes/`maskedSegment`/`maskedLine` capture (R2), immutable invocation snapshot, lock-ordering (approval on terminal thread, never inside `COMMAND_LOCK`), conservative interactive guard BEFORE parse (C1r2-N1). One residual hole — Finding 1.
- **Concurrency**: shared blink clock (single volatile phase, snapshot iteration, bounded subscriber map, unsubscribe-on-final — prog-01); invocationId-keyed bounded thread+outcome maps with pinned retention lifecycle (contract §1.7); concurrent chains permitted with interactive-slot rejection documented; single-awaiter; `"programmatic"` non-blocking. Complete.
- **Simple-mode / keep-alive / non-TTY**: loop-level trailing-`\` accumulation (loop §1.2/§1.4 step 0, engine §2.2b, editor §2.6), simple-mode documented gaps, lifecycle invariants checklist (loop §6), keep-alive `isNormalTerminalSessionEstablished` gate preserved. Complete.
- **Step coverage**: every spec item has a step + acceptance; PLAN step count 33 matches actual (contract-01/02/04, config-01, engine-01..05, loop-01/06, editor-02..06, cmd-01..05, prog-01..03, test-01..05, docs-01/02, pub-01). Dep cycle fixed (no cmd-05→loop-01 edge). Docs coverage rule covers every grep hit.

## Findings (ordered by severity)

### Finding 1 — MEDIUM: `approval-answer` capture is verbatim and CAN carry sensitive `--change-args` patch values — the plan's "no arg values by grammar" claim is incorrect

- **Location**: `sections/command-line-engine.md` §4.1 line ~145 ("Approval answers (`approval-answer`) contain no arg values by grammar (`y`/`n`/`--change-args --arg ***`-style patches echo masked)"), §4.4 lines ~172-179 ("ALL approval answers are captured as `"approval-answer"` **verbatim** … audit completeness beats kind purity"); `sections/terminal-loop.md` §1.4 capture-kind table line ~160 ("grammar contains no raw arg values; `--change-args` patches echo masked").
- **Evidence**: `--change-args` accepts `--arg value` / `--arg=value` / `-a value` pairs that patch the invocation's arg map (engine §4.2, lines ~153-160). Those pairs are typed BY THE USER at the approval prompt and ARE raw arg values — e.g. `env-edit API_KEY` (supplied arg → approval required) → user answers `--change-args --value s3cret…` → the answer line containing the secret is captured **verbatim** as `[user-input:approval-answer]` via the injected capture callback. `maskedSegment`/`maskedLine()` mask only the command-kind `"command"` capture (loop §1.4); they do not cover `approval-answer`. The R2 masking scope (`engine-open-questions.md` lines ~13-19: "approval echo, `--change-args` echoes, `maskedSegment`, and command-kind session capture") does not list approval-answer capture either. Protocol §3 invariant: secrets must never appear in logs/audit — no exception for user-typed input. The plan's justification ("grammar contains no raw arg values") is factually wrong for the `--change-args` grammar it defines two paragraphs earlier. Note the asymmetry: the pre-existing verbatim `command-answer` capture IS documented as an accepted gap (loop §1.4 table row 3, engine §7); this NEW kind is instead claimed safe — an undocumented security hole, not an accepted edge.
- **Correction required** (small): pin the masking rule for `approval-answer` capture — e.g. the approval controller renders/captures a masked form of `--change-args` answers where values for `sensitive=true` args are replaced by the mask token (the controller already holds the arg specs), OR explicitly document verbatim `approval-answer` capture of patch values as an accepted edge alongside the `command-answer` gap (user decision — it is a protocol §3 trade-off, so prefer masking). Add a test row: engine-05 or loop-01 acceptance — "sensitive value supplied via `--change-args` patch is absent from captured `approval-answer`" (or, if accepted-edge, a docs note in loop-06/docs-02). Fix the incorrect "grammar contains no raw arg values" phrasing in both files.

### Finding 2 — LOW: stale "open question Q4" still listed in PLAN.md

- **Location**: `PLAN.md` Open questions, line ~122 ("Whether session-capture sanitizer masks arg VALUES for sensitive args (Q4)").
- **Evidence**: Q4 was RESOLVED via ruling R2 (`engine-open-questions.md` lines ~13-19; `command-line-engine.md` §4.4 now says "RESOLVED via ruling R2"). PLAN.md still presents it as open — same class of stale-tag defect as r2-F4, one file over.
- **Correction required**: remove the Q4 bullet from PLAN.md Open questions (or mark it resolved→R2).

### Finding 3 — LOW: `"command"` capture kind described as "verbatim" in engine §6 — loose wording vs the maskedLine authority

- **Location**: `sections/command-line-engine.md` §6 line ~302 (`Session capture kinds: "command" (chain lines, verbatim), …`).
- **Evidence**: the authoritative capture table (`terminal-loop.md` §1.4 line ~159) and masking-hook paragraph correctly specify `chain.maskedLine()` (masked) for command-kind lines. The engine §6 parenthetical "verbatim" contradicts that on a literal read — an implementer reading only the engine section could capture the raw line. (Simple-mode continuation fragments ARE verbatim per §1.4 — that edge is documented — but the joined command line is masked.)
- **Correction required**: change "(chain lines, verbatim)" to "(chain lines — masked via `maskedLine()`; simple-mode continuation fragments verbatim per terminal-loop §1.4)" or equivalent one-line alignment.

## Open questions / unverified assumptions

- A-prog-1, Q3, Q8, Q9, Q-editor residuals remain correctly parked as veto points — not re-litigated.
- Verified plan-internal consistency across all 8 section files + STATUS.md this round; spot-checked repo claims carried over from prior rounds (capture kinds, `sanitizeCapturedText` ANSI-only scope, scanner seam) remain consistent with the cited file:line evidence.
- Finding 1's "accepted edge vs mask" disposition is a user-level protocol §3 call — flagged for the approval gate either way.

## Verdict rationale

Round-2 is genuinely closed: the supplied-args wording is uniform across all four files that mention it, `maskedLine()` is defined at contract level and consumed by parser/executor/capture/tests, both dispatch maps share the pinned bounded-retention lifecycle, and the stale Q4 tag is gone from the engine section. The completeness checklist (28 built-ins + adapter + config command, 9 knobs, security masking, blink/chain concurrency, simple-mode/keep-alive/non-TTY, docs coverage) is otherwise fully covered with named step owners and acceptance criteria. Finding 1 is a real, precisely-locatable spec hole in a NEW capture kind — small fix, but it touches a protocol §3 security invariant the plan elsewhere treats as blocking, so it cannot be waved through as non-blocking. Another focused critique round IS required after planner revision (Finding 1 only; Findings 2-3 are trivial wording fixes that can ride along).
