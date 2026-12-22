# Critic verdict — STEP SIZING + DEPENDENCY CORRECTNESS

- Lens: step sizing + dependency correctness (format contract `plan-format.md` step schema; sizing rule: fresh-context agent, one focused session, one module boundary / class group / concern).
- Plan reviewed: `plan/terminal-rework/` as of 2026-12-22 (PLAN.md STATUS: IN_REVIEW; sections: command-contract, command-line-engine, terminal-loop, line-editor, builtin-commands, progress-bar-fix, verification-publication-docs, engine-open-questions; STATUS.md step table).
- Verdict: **CHANGES**

All 33 step ids referenced in `depends_on` fields were extracted and cross-checked: every referenced id exists, there are no forward references, and the graph is acyclic. The claimed spine (contract → config → engine → loop → {editor, cmd, prog} → {test, docs} → pub) is broadly consistent — but see findings: several real dependency edges are MISSING (not wrong-direction), several `touches` domains overlap between steps that have no ordering edge, one production file that breaks compilation is owned by NO step, and the per-step `mvn compile`/`test` acceptance gates are unsatisfiable at the points where the steps are scheduled.

## Findings (severity order)

### BLOCKING

**B1 — Unowned compile-break file: `TerminalProgressCommandAdapter`**
- Location: `terminal/tools/TerminalProgressCommandAdapter.java` (implements `LxInterruptibleCommandInt`, confirmed `core/src/main/java/.../terminal/tools/TerminalProgressCommandAdapter.java`; research/core-terminal-inventory.md:87).
- Evidence: contract-01 deletes `LxInterruptibleCommandInt` and folds `interrupt()` into `LxCommandInt`. builtin-commands.md §2 explicitly notes "only `TerminalProgressCommandAdapter` does, outside this set" — acknowledged but assigned to NO step. No step's `touches` lists it. verification-publication-docs.md §2.2 additionally lists `TerminalProgressCommandAdapterTest` under "must stay green WITHOUT semantic changes" — it cannot even compile after contract-01.
- Correction: assign the adapter migration (`processing(TerminalCommandInvocation)`, `interrupt()` override, `fetchCommandDocs()`) to a step — engine-04 (controller/dispatch concern) is the natural owner — add it to that step's `touches`, and move `TerminalProgressCommandAdapterTest` from the §2.2 no-change list into the rewrite inventory.

**B2 — Per-step `mvn compile`/`test` acceptance gates are unsatisfiable in the scheduled order**
- Location: acceptance blocks of config-01, engine-01..04, loop-01, contract-03, contract-04 (all require `mvn -f core/pom.xml compile` clean or `test` green).
- Evidence: contract-01 deletes both marker interfaces and changes `LxCommandInt.processing` signature. Verified breakage surface: all 28 built-ins (`available_commands/**`, 25 files reference the old interfaces), `TerminalCommandControllerModule` (instanceof checks), `TerminalProgressCommandAdapter` (B1), `LxTerminalInt`/`LxCommandControllerInt` callers. The module cannot compile until cmd-01..05 + engine-04 + loop-01 ALL land — yet config-01/engine-*/loop-01 are scheduled (and depended-on) long before cmd-*. contract-01's own acceptance even predicts this ("compile fails ONLY in files that implement the old contract").
- Correction (planner's choice, must be explicit): either (a) resequence contract-01 as additive-first — land the NEW contract alongside the old, migrate consumers, delete markers in a final flip step — so the tree stays compilable throughout; or (b) keep the big-bang flip but annotate every pre-cmd-* step's acceptance as inspection-based (files present, signatures correct) with ALL `mvn` gates deferred to test-05/engine-05, and state this exception explicitly. As written, no implementer can pass acceptance.

**B3 — Missing dependency edge: loop-01 wires editor seams that only editor-04 creates**
- Location: terminal-loop.md loop-01 goal ("`start()` wires … `setInteractiveInputActiveSupplier`/`setHistorySuppressed` seams for the editor") vs line-editor.md §2.5/editor-04 (those setters are created there).
- Evidence: loop-01 `depends_on: [engine-04, contract-02, contract-04, config-01]` — no editor dep. If loop-01 lands first it calls methods that do not exist (compile break, compounding B2); editor-04's touches also claim "supplier wiring in `TerminalModule.start()`" — double ownership of the same wiring.
- Correction: pick ONE owner. Recommended: editor-04 owns ALL editor-side wiring in `TerminalModule.start()` (it already claims the supplier wiring); remove the seam-wiring clause from loop-01's goal/touches. Alternative: loop-01 `depends_on` += editor-04 — but that inverts the declared spine and serializes the critical path further; not recommended.

**B4 — `touches` overlaps with no ordering edge (same-wave conflicts)**
- (a) `TerminalInputStreamModule.java` is touched by editor-02, editor-03, editor-04, editor-05. Only edge present: editor-04→editor-03. editor-05 (`depends_on: [config-01]`) can run concurrently with editor-03/04 — guaranteed merge conflict on the same file. editor-03's own note admits "same file → sequence after editor-02 … OR combine; keep separate steps, implementer rebases" but encodes NO dependency. Correction: linearize — editor-05 `depends_on` += editor-04 (editor-02 already lands late via loop-01; optionally also add editor-05 to editor-02's deps for a total order).
- (b) `TerminalModule.fetchCommandNames()` implementation is claimed by BOTH contract-04 (touches `terminal/TerminalModule.java`, note says "implement AFTER loop-01 or fold the method into loop-01's diff") and loop-01 (goal + §4). contract-04 `depends_on: [contract-01, contract-02]` lacks loop-01 → same-wave conflict + ambiguous ownership. Correction: single owner — recommend loop-01 implements it (it already hosts the normalization rework it depends on); contract-04 drops `TerminalModule.java` from touches and keeps only interface+DTO amendments.
- (c) `contract-03` and `test-01` are duplicate deliverables: both rewrite `TerminalModuleTest` normalization cases with identical touches and no dep between them (contract-03 itself says "this step and test-01 are ONE deliverable — orchestrator may merge"). Correction: merge into one step or delete contract-03 and let test-01 own it; also resolve the THIRD claimant — loop-01's acceptance requires "`TerminalModuleTest` rewritten+green", implying loop-01 rewrites the same file too. Clarify: loop-01 acceptance should be compile/routing-level; the test file belongs to test-01.
- (d) `docs/operations/examples/terminal-session.md` is touched by BOTH loop-06 and docs-01; no dependency edge between them → same-wave conflict. Correction: assign to one owner (recommend loop-06 — it's a usage example; drop from docs-01 touches).
- (e) test-02 touches "new `TerminalConfigurationsModuleBuilderTest`" which is test-03's stated deliverable (config builder/wiring tests); no dep between test-02 and test-03. Correction: remove the builder test from test-02's touches; test-03 owns it.

**B5 — Wrong/mis-pointed dependency: test-03**
- Location: verification-publication-docs.md test-03 `depends_on: [config-01, cmd-02]`.
- Evidence: the reload path under test is `$ rb-modules` → `BuildModulesCommand`, which is rewritten in **cmd-04** (modules_secrets_management package), not cmd-02 (status package). test-03's own inputs cite `BuildModulesCommand.java` and it extends `BuildModulesCommandTest` — a file rewritten under cmd-04's scope. cmd-02 dep appears to be a leftover from before the cmd renumbering.
- Correction: `depends_on: [config-01, cmd-04]` (cmd-02 dep can be dropped; `term-stats` is config-01's own output).

### NON-BLOCKING (should fix before approval)

**N1 — engine-04 is oversized AND contains an unresolved contract decision**
- It bundles: new `TerminalChainExecutorModule` + full `TerminalCommandControllerModule` rework (new `startCommand` signature, unconditional `interrupt()`, `fetchInteractiveInput()` classification, bounded invocation→Thread map, per-dispatch outcome capture) + a NEW public method `awaitCommandCompletion` on `LxCommandControllerInt`. That method is still OPEN question Q1 (engine-open-questions.md) — signature, default-vs-abstract, timeout semantics undecided — and contract-02, the step that owns that interface, does not specify it. That is design invention inside an implementation step, and it edits a file (`LxCommandControllerInt.java`) owned by contract-02.
- Correction: resolve Q1 during planning; move the `awaitCommandCompletion` declaration into contract-02's spec (or a new contract-05 step); consider splitting engine-04 into engine-04a (controller rework + contract addition) and engine-04b (chain executor). At minimum the step is at the upper size bound — two module boundaries, not one.

**N2 — editor-02 is at/over the size bound**
- 1 new interface + 3 new DTOs + `TerminalCompletionProviderModule` + TAB branch in `processKey` + `completionRowsDrawn` geometry surgery through `appendEraseSequenceUnsafe`/`appendRedrawSequenceUnsafe`/`hasDrawnFooterRowUnsafe` — the most delicate code in the repo (research §4 footer-geometry risk). One focused session is possible but tight; the geometry half is independently testable.
- Correction (recommended, not mandatory): split editor-02 into editor-02a (seam + DTOs + provider module, no editor diff) and editor-02b (TAB handling + candidate rows). If kept whole, the implementer prompt must pin the §2.3 ordering invariant (metrics → progress → completion → input) as an acceptance criterion — it currently is not in the acceptance list.

**N3 — Minor schema/metadata defects**
- PLAN.md §Step decomposition says "28 steps"; actual extracted count is 33 (contract×4, config×1, engine×5, loop×2, editor×5, cmd×5, prog×3, test×5, docs×2, pub×1). Fix the count.
- pub-01 `stage: docs` — "publication" is not in the stage enum (`implementation|tests|docs|expl`); the parenthetical acknowledges it. Acceptable, but PLAN.md's stage column says "publication" — pick one convention.
- test-05 acceptance requires `check-docs.sh` green "run AFTER docs-01/02", but docs-01 `depends_on: [test-05]` — circular ordering contradiction. Move the post-docs gate check to docs-02/pub-01 acceptance, or reword test-05's bullet to "docs gate green at time of run (pre-docs state)".
- loop-06 `depends_on: [loop-01, engine-05, cmd-05]` lacks test-05 — inconsistent with docs-01's "code frozen" gating. Add test-05 (or accept and document that loop-06 may precede full verification).
- test-02 lacks a loop-01 dep although provider integration behavior ("TAB lists all registered command names") needs the `fetchCommandNames()` impl; scope tests to a fake provider or add the dep.
- config-01 `depends_on` includes contract-04 — no evident need (config module/stats command don't consume `docs.group`/`argSpec.sensitive`/`fetchCommandNames`); harmless serialization, droppable.
- engine-02 `depends_on: [contract-02, engine-01]` — meta-flag impls + docs formatter don't consume the parser; engine-01 edge likely unnecessary (verify or drop to shorten the critical path).
- STATUS.md step table uses grouped rows (`editor-02..06`, `cmd-01..05`, etc.) — format contract requires one row per step; tolerable during planning but should be expanded before implementation dispatch.

## What is sound (justification for the parts that pass)

- Dependency direction is otherwise correct: no cycles, no forward references; every cross-section id resolves.
- prog-01/prog-02 `depends_on: []` is legitimate — disjoint `touches` (`tools/progress/**` + `modules/ProgressModule` + `builders/env/modules/ProgressModuleBuilder`) verified against config-01's file set (different files in same dirs — no overlap).
- cmd-01..04 package partitioning is genuinely disjoint at file level (main/ 7, status-stats 12, status-log 2, mgmt 7 = 28 ✓ matches inventory; `TerminalStatsCommand` correctly excluded from cmd-02).
- contract-01..04, config-01, engine-01/02/03, editor-03/04/05, prog-*, docs-*, pub-01 are each one module boundary / class group / concern with concrete spec sections and observable acceptance criteria — sizing is acceptable once B2/B4 are fixed.
- Acceptance criteria are mostly exact (`mvn` commands verified against `core/pom.xml`/CI in verification-publication-docs.md §1, file-level inspection criteria, per-command behavioral checks).

## Recommended wave ordering (after corrections)

```
W0: contract-01, prog-01, prog-02            (disjoint; ≤4 agents OK)
W1: contract-02
W2: contract-04 (DTOs/ifaces only), config-01
W3: engine-01, editor-03                      (engine chain ∥ editor chain)
W4: engine-02, editor-04, cmd-03
W5: engine-03, cmd-02, cmd-04
W6: engine-04a/04b (split), [adapter migration folded in]
W7: engine-05, loop-01
W8: editor-02a, editor-05, contract/test-01 (merged), test-01
W9: editor-02b, cmd-01, editor-06, test-02, test-03, prog-03, loop-06
W10: cmd-05, test-04
W11: test-05
W12: docs-01
W13: docs-02
W14: pub-01 (single push to main-dev, pre-approved)
```

Critical path ≈ contract→config→engine(4)→loop-01→cmd-01→cmd-05→test-04→test-05→docs-01→docs-02→pub-01. prog-* and editor-* run as a parallel lane off config-01/loop-01.

## Open questions / unverified assumptions

- Whether the planner intends the "big-bang compile" reading of B2 (all code steps land, then gates run) vs additive-first sequencing — must be decided before approval; it changes every step's acceptance text.
- Q1 (`awaitCommandCompletion` contract shape) remains genuinely open — engine-04 cannot be implemented until resolved.
- A-prog-1 (width-budget tripling) is flagged for veto by its own section; outside this lens but noted.
