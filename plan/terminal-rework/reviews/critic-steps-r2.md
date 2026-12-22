# Critic verdict (round 2) — STEP SIZING + DEPENDENCY CORRECTNESS

- Lens: step sizing + dependency correctness (format contract `plan-format.md` step schema; sizing rule: fresh-context agent, one focused session, one module boundary / class group / concern; `depends_on` acyclic, no dangling ids, `touches` disjoint within a wave).
- Plan reviewed: `plan/terminal-rework/` revised after critic-r1 (`reviews/critic-steps.md`) + orchestrator rulings R1–R9 / C2/C3 — PLAN.md, all `sections/*.md` step schemas, STATUS.md step table, as of 2026-12-22.
- Verdict: **CHANGES**

Round-1 status: 4 of 5 blocking findings are resolved (adapter→engine-04b ✓; inspection-based acceptance + consolidated mvn gates ✓ in mechanism; editor serialization chain editor-02→03→04→05 ✓; contract-03 merged into test-01 ✓; test-03 dep cmd-02→cmd-04 ✓). However the revision introduced a **dependency cycle**, left **three compile-breaking test files owned by no step**, and added **three new missing dependency edges**. Details below.

## Step inventory re-extracted (33 steps)

contract-01, contract-02, contract-04 (03 deleted-note only), config-01, engine-01, engine-02, engine-03, engine-04a, engine-04b, engine-05, loop-01, loop-06, editor-02..06, cmd-01..05, prog-01..03, test-01..05, docs-01, docs-02, pub-01. PLAN.md "33 steps" now matches. No `depends_on` references a deleted id (contract-03, loop-02..05, editor-01) — verified by grep across all sections.

## Findings (severity order)

### BLOCKING

**B1 — Dependency CYCLE: loop-01 → cmd-05 → cmd-01 → loop-01**
- Locations: `sections/terminal-loop.md:366` (loop-01 `depends_on: [engine-04b, contract-02, contract-04, config-01, cmd-05]`); `sections/builtin-commands.md:242` (cmd-01 `depends_on: […, engine-02, loop-01]`); `sections/builtin-commands.md:301` (cmd-05 `depends_on: [cmd-01..04, config-01]`).
- Evidence: cmd-05 needs cmd-01; cmd-01 needs loop-01 (HelpCommand registry-driven help consumes `fetchCommandNames()` impl + `CommandDocsFormatterModule`); loop-01 needs cmd-05 only so its `mvn compile`/`mvn test -Dtest=TerminalModuleTest` acceptance can pass (all 28 built-ins must be on the new contract before src/main compiles). Genuine circular requirement — the graph as written can never be scheduled.
- Correction (planner's choice, must be explicit): recommended — drop `cmd-05` from loop-01's `depends_on` and convert loop-01's mvn acceptance to INSPECTION-based like every other pre-gate step (ruling R7's "consolidated gates at engine-05/loop-01/test-05" then effectively becomes engine-05 + test-05; loop-01's `TerminalModuleTest` rewrite still lands here, executed at test-05). Alternative: move `fetchCommandNames()` impl + HelpCommand rewrite ordering so cmd-01 doesn't need loop-01 — more invasive, not recommended. Whichever is chosen, the cycle must be broken in `depends_on`, not worked around in prose.

**B2 — Three compile-breaking test files are owned by NO step**
- Location: `sections/verification-publication-docs.md:35-37` lists them under "must be rewritten"; no step's `touches` claims them.
- Evidence (verified in repo): `core/src/test/java/io/github/dp3510/core/core/RegistryBootstrapModuleTest.java:155,186`, `core/src/test/java/io/github/dp3510/core/lifecycle/TerminalKeepAliveModuleTest.java:98`, `core/src/test/java/io/github/dp3510/core/tools/debugging/RuntimeDegradedModeIntegrationTest.java:327` — anonymous `new LxCommandInt() { void processing() }` impls that break TEST-compilation once contract-01 lands. `mvn test`/`clean verify` compiles ALL of src/test regardless of `-Dtest` filters, so engine-05's and test-05's gates fail until these are rewritten. Step touches audit: test-01 (TerminalModuleTest + new file), test-02 (editor tests), test-03 (reload test), test-04 (`available_commands/**` + CommandSetterModuleTest), engine-05 (engine tests + controller test), prog-03 (`tools/progress/*`) — none covers these three files.
- Correction: assign each file to a step (critic-ecosystem suggested test-01 for the registry/lifecycle pair and engine-05 or a test-05 sweep for the debugging one — any assignment works if it lands before the first mvn gate), add to that step's `touches`, and wire `depends_on` so the rewrite precedes engine-05.

**B3 — prog-03 `touches` glob misses must-update test files → test-05 `clean verify` will fail on stale assertions**
- Location: `sections/progress-bar-fix.md:237` — `touches: [core/src/test/java/io/github/dp3510/core/tools/progress/*]`.
- Evidence: §2.1 of verification-publication-docs.md lists `ProgressModuleBuilderTest` + `ProgressModuleWiringTest` as needing default-value assertion updates (80→240, 120→360). Verified paths: `core/src/test/java/io/github/dp3510/core/builders/env/modules/ProgressModuleBuilderTest.java`, `core/src/test/java/io/github/dp3510/core/tools/progress/ProgressModuleWiringTest.java` (covered by glob), `core/src/test/java/io/github/dp3510/core/CoreStarterModuleProgressTest.java`, `core/src/test/java/io/github/dp3510/core/TerminalProgressModuleWiringTest.java` (both OUTSIDE the glob). prog-03's goal says "width-math tests updated for new defaults" but the touches domain doesn't reach the builders/core-root test files; these are runtime assertion failures, not compile breaks, so they surface only at test-05.
- Correction: replace the glob with an explicit file list covering every progress/defaults-affected test (§2.1 rows), or add the missing paths to `touches`.

**B4 — Missing edge: config-01 creates `TerminalStatsCommand` (an `LxCommandInt`) with `depends_on: []`**
- Location: `sections/terminal-loop.md:352` (`depends_on: []`, rationale "no contract types consumed"), `:351/:353` (creates `terminal/available_commands/status/TerminalStatsCommand.java` + `placeCommand` registration).
- Evidence: a `$ term-stats` command MUST implement `LxCommandInt`, whose signature contract-01 changes (`processing(TerminalCommandInvocation)→ProcessingResult<Boolean>`, deleted markers). config-01 is dep-free and may be scheduled in wave 0 parallel to contract-01; an implementer writing it then produces a class on the dead contract, and NO later step owns `TerminalStatsCommand.java` (cmd-02 explicitly excludes it; cmd-05 touches only `CommandSetterModule.java` + its test). First mvn gate discovers an unowned compile break.
- Correction: `config-01 depends_on` += `contract-01` (minimum; contract-02 not strictly required). Update the R9 rationale — "no contract types consumed" is incorrect for the command class.

**B5 — Missing edge: engine-05's consolidated mvn gate can run before editor-04 lands, but engine-03's code calls `setHistorySuppressed` (created by editor-04)**
- Location: `sections/line-editor.md:461` + `sections/terminal-loop.md:189` — "the approval controller (engine-03) only CALLS `setHistorySuppressed`"; that setter is created by editor-04. `sections/command-line-engine.md:420` — engine-05 `depends_on: [engine-04b, cmd-05]`.
- Evidence: no dep path from engine-05 to editor-04 (engine-05→cmd-05→cmd-01→loop-01→engine-04b; the editor chain hangs off loop-01 via editor-02 but nothing pulls editor-04 forward). If engine-03's `TerminalApprovalControllerModule` references `TerminalInputStreamModule.setHistorySuppressed(boolean)` before editor-04 lands, src/main does not compile and engine-05's `mvn test` acceptance is unsatisfiable. (Adding editor-04 to engine-03's deps would create a cycle — editor-02 deps loop-01 deps engine-04b deps engine-04a deps engine-03 — so the edge belongs on engine-05, or the suppression call should be an injected seam.)
- Correction: `engine-05 depends_on` += `editor-04` (transitively pulls editor-02/03 and loop-01 — consistent with its role as first real gate), OR redesign engine-03 to take a suppression callback wired by loop-01/editor-04. Planner must pick one and state it.

**B6 — Docs steps can run before the editor chain they document lands**
- Locations: `sections/verification-publication-docs.md:139` (docs-01 `depends_on: [editor-06, cmd-05, prog-03, config-01, engine-05, loop-06]` — editor-04/editor-05 are NOT ancestors of editor-06, which deps only `[editor-03, loop-01]`); `sections/terminal-loop.md:382` (loop-06 `depends_on: [loop-01, engine-05, cmd-05]` — its goal documents "history/completion usage", i.e. editor-02..05 features).
- Evidence: protocol rule — a doc describing unlanded behavior is a defect. Both steps' content covers editor features (completion rows, history suppression, escape robustness, continuation) yet neither depends on editor-04/editor-05 (or test-02, which deps all of editor-02..05).
- Correction: add `editor-05` (or `test-02`) to docs-01 and loop-06 `depends_on`.

**B7 — `docs/operations/examples/terminal-session.md` is now unowned**
- Location: `sections/verification-publication-docs.md:141` parenthetical: "REMOVED from scope — owned by planner-A loop-06 per orchestrator ruling". But `sections/terminal-loop.md:383` loop-06 `touches: [docs/2.0.0/usage/terminal.md, docs/operations/terminal.md]` — the example file is in NEITHER touches list.
- Evidence: the file documents session capture; this initiative adds `"approval-answer"` kind + masked `maskedSegment` capture — it likely needs updating, and as written no step will touch it.
- Correction: add the file to loop-06's `touches` (and goal/inputs), or restore it to docs-01. One owner, explicit.

**B8 — test-03 `touches` overlap with cmd-05/test-04 on `CommandSetterModuleTest.java`, no ordering edge**
- Location: `sections/verification-publication-docs.md:100-101` — test-03 `depends_on: [config-01, cmd-04]`, `touches: […/CommandSetterModuleTest.java reload-path extension OR a focused reload test file…]`.
- Evidence: cmd-05 (`builtin-commands.md:302`) and test-04 (`verification-publication-docs.md:113`) both own/rewrite `CommandSetterModuleTest.java`. test-03 becomes unblocked right after cmd-04 — the same wave cmd-05 can run (needs cmd-01..03 which don't depend on test-03) → same-wave conflict if the "OR" branch picks the extension option.
- Correction: pin `touches` to a NEW focused reload test file (delete the OR), or add `cmd-05` (and test-04 if extension retained) to test-03 `depends_on`.

### NON-BLOCKING (fix before approval)

**N1 — engine-04b `touches` omits its own test rewrite.** §2.1 assigns `TerminalProgressCommandAdapterTest` rewrite to engine-04b "there", but engine-04b touches lists only main files; also §2.1 has a path typo (`tools/progress/TerminalProgressCommandAdapterTest.java` — actual: `core/src/test/java/io/github/dp3510/core/terminal/tools/TerminalProgressCommandAdapterTest.java`). Add the test file to engine-04b touches/outputs and fix the path. No same-wave conflict exists (prog-03's glob is `tools/progress/` test dir — different tree), so this is metadata correctness, not a scheduling bug.

**N2 — `TerminalModuleTest.java` dual ownership.** loop-01's acceptance requires it "rewritten+green"; test-01 also touches it. Serialized (test-01 deps loop-01) so no wave conflict, but clarify: loop-01 rewrites the baseline contract-level cases, test-01 extends with normalization/`fetchCommandNames` cases.

**N3 — engine-05 gate robustness vs prog tests.** `mvn test` test-compiles everything; if prog-03 hasn't landed and progress tests reference blink internals deleted by prog-01, engine-05 fails compile. prog-01 deletes appear to be private methods (low risk), but consider adding `prog-03` to engine-05 deps or noting test-05 as the authoritative full gate.

**N4 — editor-02 remains at the upper size bound** (1 interface + 3 DTOs + provider module + TAB branch + `completionRowsDrawn` geometry surgery). Now acceptable: acceptance explicitly requires `fetchFooterBlockDrawn()` coverage and ordering — keep, but the implementer prompt must pin the §2.3 invariant (metrics → progress → completion → input) verbatim.

**N5 — Cosmetic:** pub-01 `stage: docs` vs PLAN.md table "publication"; test-05 `depends_on` ends with informal "all implementation steps" — enumerate or accept as catch-all; STATUS.md step table still uses grouped rows (format contract wants one row per step before dispatch).

## What is now sound (verified this round)

- All round-1 blocking items otherwise resolved: adapter+its test owned by engine-04b (R6); `awaitCommandCompletion` fully specified in contract §1.7 and owned by contract-02 (Q1 closed); engine-04 split into 04a (executor) / 04b (controller+adapter) — each one module boundary, fresh-context-able; loop-01 no longer wires editor seams (editor-04 sole owner, R8); editor-02→03→04→05 serialization chain present in `depends_on` (line-editor.md:446,462,476); contract-03 deleted with zero dangling references; test-03 dep corrected to cmd-04; docs-gate/test-05 cycle broken (docs-01/02 no longer dep test-05; test-05 deps docs-01/02 and runs `check-docs.sh`).
- Inspection-based acceptance is consistently applied to every pre-gate step (contract-01/02/04, config-01, engine-01..04b, cmd-01..05, editor-02..05, prog-01..03, test-01..04); consolidated mvn gates remain at engine-05, loop-01, test-05 — loop-01's gate is the one invalidated by B1.
- prog-01/prog-02 `depends_on: []` verified disjoint (`tools/progress/TerminalProgressModule`+new clock vs `TerminalProgressLineBuilderModule`+`ProgressModule`+`ProgressModuleBuilder` — no file overlap; different files in `builders/env/modules/` vs config-01's `ModuleBuilderControllerModule.java`).
- cmd-01..05 package partitioning still disjoint; cmd-05→config-01 edge covers the `CommandSetterModule.java`/`TerminalStatsCommand` ordering.
- Remaining `touches` overlaps all have ordering edges EXCEPT the ones flagged in B6/B7/B8.

## Recommended wave ordering (after corrections; ≤4 parallel per STATUS.md directive)

```
W0:  contract-01, prog-01, prog-02
W1:  contract-02, config-01 (after B4 fix: deps contract-01)
W2:  contract-04, engine-01, prog-03
W3:  engine-02, cmd-02, cmd-03
W4:  engine-03, cmd-04
W5:  engine-04a
W6:  engine-04b
W7:  loop-01            (inspection acceptance after B1 fix)
W8:  cmd-01, editor-02, test-01, test-03
W9:  cmd-05, editor-03
W10: editor-04, test-04, (B2 test-file steps land here or earlier per assignment)
W11: editor-05, engine-05 (after B5 fix: deps += editor-04), loop-06 (after B6 fix)
W12: editor-06, test-02, docs-01 (after B6/B7 fixes)
W13: docs-02
W14: test-05           (clean verify + check-docs.sh)
W15: pub-01            (single push to main-dev, pre-approved)
```

Critical path ≈ contract-01→contract-02→engine-01→engine-03→engine-04a→engine-04b→loop-01→cmd-01→cmd-05→engine-05→loop-06→docs-01→docs-02→test-05→pub-01. prog-*, editor-*, and test-authoring steps run as parallel lanes.

## Open questions / unverified assumptions

- B1 fix choice (inspection-ify loop-01 vs restructure fetchCommandNames/HelpCommand ordering) is a planner decision; either resolves the cycle.
- B5 fix choice (engine-05 dep vs injected suppression seam) affects engine-03's class shape — planner decides.
- Whether progress tests compile against post-prog-01 internals (N3) — private-method deletions suggest yes, but unverified line-by-line.
