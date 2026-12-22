# Critic verdict — COMPLETENESS lens (round 2)

- Initiative: `terminal-rework`
- Plan version reviewed: PLAN.md + all `sections/*.md` + `STATUS.md` as of 2026-12-22, post-orchestrator-rulings R1–R9 revision (STATUS: IN_REVIEW)
- Prior verdict: `reviews/critic-completeness.md` (CHANGES — 3 MEDIUM + 2 LOW)
- Lens: does the revised plan fully cover the confirmed spec, with each ruling pinned to acceptance criteria and test coverage?

## Verdict: **CHANGES**

All four round-1 MEDIUM findings are resolved in substance — but the revision introduced one new spec hole (chain-level masked capture) and left stale contradicting wording on the R1 trigger rule. Two further LOW items. No restructuring needed; corrections are small and localized.

## Re-verification of round-1 findings

| Round-1 finding | Resolution | Evidence |
|---|---|---|
| F1 approval-trigger ambiguity (supplied vs declared) | RESOLVED as R1 — trigger = ≥1 SUPPLIED non-meta arg; bare arg-bearing invocation skips approval; `help <cmd>` supplied args DO trigger; docs note assigned to loop-06 | `command-line-engine.md` §4 lines 113-124; `terminal-loop.md` §1.4 step 3 + §8 loop-01 goal; `engine-open-questions.md` R1 entry; loop-01 acceptance "approval-on-supplied-args-only"; loop-06 REQUIRED content note (a); engine-05 test row "approval-on-supplied-args". BUT see new Finding 1 — stale "declared args" wording survives in planner-B sections. |
| F2 secret sanitization not pinned | RESOLVED as R2 — promoted to acceptance + tests: `ArgSpec.sensitive` masking in approval echo, `--change-args` echoes, `maskedSegment`, command-kind session capture; masking hook pinned to `TerminalModule` capture call site (loop-01), NOT `sanitizeCapturedText` (verified it strips ANSI/C0 only); `env-edit value` marked sensitive via contract-04 + cmd-04 | `command-contract.md` §1.4 (`sensitive`, `maskedSegment`), contract-04; `command-line-engine.md` §4.1 + engine-03 acceptance; `terminal-loop.md` §1.4 masking-hook paragraph + capture-kind table; `engine-05` acceptance line "sensitive-arg masking … assert secret value absent"; `builtin-commands.md` cmd-04 acceptance; verification §2.3 "Approval" row. Residual stale "open question Q4" wording — Finding 4 (LOW). |
| F3 `awaitCommandCompletion` underspecified for concurrent chains | RESOLVED as R3 — invocationId-keyed (unique per dispatch, NOT command name), bounded map invocationId→Thread with eviction-on-completion, `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES`=64, `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS`=300000, timeout/evicted/missing → `&&`-failure; concurrent chains explicitly permitted with interactive-slot rejection documented | `command-contract.md` §1.7 full method spec + javadoc contract; `command-line-engine.md` §5 pseudocode + §8 knob table; `terminal-loop.md` §5 knob table; engine-04a/04b goals; engine-05 acceptance "concurrent chains … duplicate command names don't collide … timeout→`&&`-failure". Minor residual: outcome-map bound — Finding 3 (LOW). |
| F4 `$`-alias broadening | unchanged, still flagged at gate (Q2-adjacent / PLAN open questions) | `command-contract.md` §1.1; PLAN.md Open questions Q2. Acceptable as veto-point documentation. |
| F5 `help <cmd>` approval UX | covered by R1 docs note (loop-06 REQUIRED content (a) documents bare-vs-arg approval) | `terminal-loop.md` loop-06 goal. OK. |

## New-gap scan (engine-04a/04b split, 9 knobs, contract-03 merge)

- **engine-04a/04b split**: coverage intact — 04a owns chain executor (awaitCommandCompletion consumer), 04b owns controller rework + `TerminalProgressCommandAdapter` migration (R6) + outcome capture; dependency edge 04b→04a present; no orphaned compile-break (adapter test rewrite correctly assigned to 04b, removed from test-02 stay-green list per earlier ruling). OK.
- **config-01's 9 knobs**: all consumed — `HISTORY_MAX_SIZE`→editor-04, `COMPLETION_MAX_ROWS`/`MAX_CANDIDATES`→editor-02, `ESCAPE_SEQUENCE_TIMEOUT_MS`→editor-05, `MAX_CHAIN_SEGMENTS`/`MAX_SEGMENT_TOKENS`→engine-01, `APPROVAL_MAX_ATTEMPTS`→engine-03, `CHAIN_SEGMENT_TIMEOUT_MS`+`COMMAND_TRACKER_MAX_ENTRIES`→engine-04b (lazy `ModuleManager.getModule` pattern consistently specified). `term-stats` prints all 9 + existing `TERMINAL_PROGRESS_*`. OK.
- **contract-03 merge → test-01**: normalization tests preserved — test-01 title covers `$`-alias equivalence, kebab/reserved-name enforcement, `fetchCommandNames` snapshot; depends_on correctly includes loop-01 (normalization impl) + contract-04; `TerminalModuleTest` rewrite single-owned by loop-01. OK.

## Findings (ordered by severity)

### Finding 1 — MEDIUM: stale "declared args" wording contradicts R1 in three planner-B locations

- **Location**: `sections/builtin-commands.md` §0 line ~27 ("Approval gates on DECLARED ARGS ONLY"), §3 lines ~145-151 ("a command WITH ≥1 supplied arg requires `-y`/approval … RESOLVED … approval gates on declared args only"), §8 Q-cmd-1 line ~310 ("approval gates on declared args only"); contrast correct wording in `engine-open-questions.md` R1 entry and `command-line-engine.md` §4.
- **Evidence**: R1's pinned rule is SUPPLIED non-meta args. Read literally, "declared args" would make bare `help`/`env-var` require approval (they declare optional args) — the exact ambiguity round 1 flagged. The §3 body sentence says "supplied arg" correctly, but the RESOLVED notes in §0/§3/Q-cmd-1 say "declared args only," so the section is self-contradictory. Approval gating itself is engine-side (engine-03, correctly specified), so no wrong code is implied — but cmd-* implementers and docs authors read this section, and loop-06's docs note could inherit the wrong phrasing.
- **Correction required**: align all three spots to "approval gates on SUPPLIED non-meta args (a bare invocation of an arg-bearing command needs none; interactive prompting is itself consent)" — same wording as engine §4 / loop-01.

### Finding 2 — MEDIUM: chain-level masked capture artifact is undefined — secret values in later chain segments can leak into `"command"` capture

- **Location**: `sections/command-contract.md` §1.4 (`maskedSegment` is a per-`TerminalCommandInvocation` field — "raw segment with sensitive arg VALUES replaced"); `sections/terminal-loop.md` §1.4 capture-kind table says command-kind lines capture "`invocation.maskedSegment()`" / "the chain's `maskedSegment` rendering"; `sections/command-line-engine.md` §4.1.
- **Evidence**: a chain line (`env-edit NAME secret && env-var OTHER`) is ONE submitted line containing N segment invocations, each with its own `maskedSegment`. `TerminalCommandChain` (§1.4) is defined as ordered segments + `ChainGate` — it has NO chain-level masked rendering field/method. The capture spec references "the chain's maskedSegment rendering" without defining where it comes from. If the implementer captures only the first segment's `maskedSegment`, or joins raw segments, sensitive values in non-first segments reach the session file — a protocol §3 violation the plan elsewhere explicitly guards against (Q12-adjacent fragment leak was at least documented as an accepted edge; this one is undocumented).
- **Correction required**: define the chain-level masked artifact — e.g. add `String maskedLine()` (or equivalent) to `TerminalCommandChain` that re-renders the full logical line with every segment's sensitive args masked and `&&`/`&&*` operators preserved; pin it in contract-01/contract-02 outputs, loop-01 capture acceptance ("sensitive value from ANY chain segment absent from captured line"), and an engine-05 or loop-01 test row.

### Finding 3 — LOW: dispatch-outcome map bound/eviction not pinned alongside the bounded thread map

- **Location**: `sections/command-line-engine.md` §5 ("executeCommand stores last outcome keyed by invocation") and §6 ("dispatch-outcome map keyed by invocationId"); `sections/command-contract.md` §1.7 bounds only the invocationId→Thread map.
- **Evidence**: `awaitCommandCompletion` returns `boolean` (completed?), so the `ProcessingResult<Boolean>` outcome the `&&` gate needs lives in a second per-invocation map. Its bound, eviction policy, and cleanup on chain end are unspecified — an unbounded or never-evicted outcome map would violate the plan's own "bounded everything" rule (§9 line 339-340).
- **Correction required**: state that the outcome map shares the bounded-map lifecycle (same cap/eviction as the thread map, entries removed when the chain executor consumes the outcome or on eviction), one line in §5/§6 and engine-04b acceptance.

### Finding 4 — LOW: stale "open question Q4" reference after R2 resolution

- **Location**: `sections/command-line-engine.md` §4.4 line ~182 ("verify redaction covers arg values, not just names (open question Q4)") vs `engine-open-questions.md` which records Q4 as RESOLVED→R2.
- **Correction required**: drop the "(open question Q4)" tag; the verification is now an engine-05 acceptance criterion, already listed.

## Open questions / unverified assumptions

- A-prog-1, Q3, Q8, Q9, Q-editor residuals remain correctly parked as veto points — not re-litigated.
- I verified plan-internal consistency only; no new repo claims needed checking this round (all file:line cites in the revised sections match the round-1 spot-checks).

## Verdict rationale

Round-1 MEDIUMs are genuinely resolved with acceptance criteria and named test owners — R1/R2/R3/R4 are each traceable from contract declaration → step acceptance → test row. The two new MEDIUMs are small, precise spec tightenings (wording alignment + one missing DTO-level artifact for masked chain capture), not redesigns. Another critique round IS required after planner revision, focused on Findings 1-2.
