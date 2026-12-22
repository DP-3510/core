# Critic verdict (round 3, final) — STEP SIZING + DEPENDENCY CORRECTNESS

- Lens: step sizing + dependency correctness (format contract `plan-format.md` step schema; sizing rule: fresh-context agent, one focused session, one module boundary / class group / concern; `depends_on` acyclic, every id resolvable, `touches` disjoint within a wave).
- Plan reviewed: `plan/terminal-rework/` revised after critic-r2 (`reviews/critic-steps-r2.md`) + orchestrator/critic rulings R1–R9 / C2 / C3 — PLAN.md, all `sections/*.md` step schemas, STATUS.md step table, as of 2026-12-22.
- Verdict: **CHANGES**

Mechanical re-extraction: **33 steps** (`contract-01/02/04`, `config-01`, `engine-01..05` with `engine-04a/04b`, `loop-01/06`, `editor-02..06`, `cmd-01..05`, `prog-01..03`, `test-01..05`, `docs-01/02`, `pub-01`). After normalizing parenthetical annotations, every canonical `depends_on` id exists and the graph is **acyclic**. The r2 cycle `loop-01 → cmd-05 → cmd-01 → loop-01` is gone (`terminal-loop.md:383`, `builtin-commands.md:253,316`).

Round-2 status: 6 of 8 blocking items are resolved (cycle, config-01 edge, engine-05→editor-04, docs deps, terminal-session owner, test-03 overlap). Two remain partially unresolved and one new missing edge was found — details below.

## Findings (severity order)

### BLOCKING

**B1 — Missing edge: `engine-03` consumes `TerminalCommandArgSpec.sensitive`, which is created by `contract-04`, but does not depend on it**
- Locations: `sections/command-line-engine.md:390-391` (`engine-03` goal requires "`TerminalCommandArgSpec.sensitive` args per contract-04" and acceptance `:396` requires masking `sensitive=true` values); `sections/command-contract.md:470-483` (`contract-04` adds `TerminalCommandArgSpec.sensitive`).
- Evidence: `engine-03 depends_on: [engine-01, engine-02, contract-01, config-01]` — no `contract-04`. `engine-01`/`engine-02` do not depend on `contract-04` either, so there is no transitive path. `contract-04` is a hard input for the approval-rendering/masking behavior that is explicit in engine-03's goal and acceptance; without the edge the step can be scheduled before the field exists.
- Correction: `engine-03 depends_on` += `contract-04` (acyclic — `contract-04` depends only on `contract-01/02`).

**B2 — `engine-05`'s consolidated `mvn test` gate still has no ordering edge to `test-01`, which owns the three remaining anonymous-`LxCommandInt` compile-breakers**
- Locations: `sections/verification-publication-docs.md:77` (`test-01` touches += `RegistryBootstrapModuleTest.java`, `TerminalKeepAliveModuleTest.java`, `RuntimeDegradedModeIntegrationTest.java`); `sections/command-line-engine.md:432` (`engine-05 depends_on: [engine-04b, cmd-05, editor-04]`); `:437-438` (`mvn -f core/pom.xml test -Dtest=...` acceptance).
- Evidence: `mvn test` test-compiles ALL of `src/test`. The three files listed in `test-01` still contain old-contract anonymous impls (`core/src/test/java/io/github/dp3510/core/core/RegistryBootstrapModuleTest.java:155,186`, `.../lifecycle/TerminalKeepAliveModuleTest.java:98`, `.../tools/debugging/RuntimeDegradedModeIntegrationTest.java:327`). There is no dependency path from `engine-05` to `test-01` (`engine-05 → cmd-05 → cmd-01 → loop-01`; `test-01` only shares `loop-01`). If `engine-05` is scheduled as soon as its declared deps are DONE, test compilation fails on those three files.
- Correction: `engine-05 depends_on` += `test-01` (acyclic; `test-01` does not depend on `engine-05`). This completes the r2-B2 correction, which required ownership **and** ordering before the first mvn gate.

**B3 — `prog-03` still misses a stale-default assertion file: `ModulesIsCustomFlagTest.java`**
- Locations: `sections/progress-bar-fix.md:236-240` (`prog-03` touches/deps/acceptance); `sections/progress-bar-fix.md:64-68` (`prog-02` changes `TERMINAL_PROGRESS_DEFAULT_WIDTH` 80→240).
- Evidence: `core/src/test/java/io/github/dp3510/core/builders/env/modules/ModulesIsCustomFlagTest.java:370-380` asserts `assertEquals(80, result.getData().TERMINAL_PROGRESS_DEFAULT_WIDTH)` for `TERMINAL_PROGRESS_IS_CUSTOM=false`. That file is NOT in `prog-03`'s explicit touches (`tools/progress/*` + `ProgressModuleBuilderTest` + `TerminalProgressModuleWiringTest` + `CoreStarterModuleProgressTest`) and is outside the `tools/progress/*` glob. It is a runtime assertion failure, not a compile break, so it surfaces only at `test-05` `clean verify`.
- Correction: add `core/src/test/java/io/github/dp3510/core/builders/env/modules/ModulesIsCustomFlagTest.java` to `prog-03` `touches` and to its stale-default assertion checklist (80→240 / 120→360 where asserted).

### NON-BLOCKING (fix before approval/dispatch)

**N1 — `depends_on` fields contain non-canonical annotations.** Examples: `cmd-01` has `contract-04 (docs.group + argSpec.sensitive only …)` (`builtin-commands.md:253`), `test-01` has `loop-01 (planner-A normalization helper …)` (`verification-publication-docs.md:76`), and `test-05` ends with `all implementation steps` (`:124`). The first two are tolerable as annotations; the third is not a step id. It is also redundant: every implementation step is already an ancestor of `test-05` via `test-01..04 → docs-01/02 → engine-05/prog-03`. Replace `all implementation steps` with an explicit id list or delete the phrase; keep `depends_on` values as bare ids per the step schema.

**N2 — `engine-01` lists `terminal/invocation/*` under `touches` as "read-only use".** `command-line-engine.md:364`. That is an input, not a write domain, and the glob overlaps `contract-04`'s `TerminalCommandDocs.java`/`TerminalCommandArgSpec.java` writes when `contract-04` and `engine-01` share a wave. Move it to `inputs` (it is already implied by `inputs: [sections/command-line-engine.md §2-3, sections/command-contract.md §1.4-1.5]`) or drop it from `touches`.

**N3 — `TerminalModuleTest.java` ownership is still split.** `loop-01` acceptance requires the rewrite (`terminal-loop.md:390`) and `test-01` also touches the file (`verification-publication-docs.md:77`). The edge `test-01 → loop-01` prevents a wave conflict, but the plan should state explicitly: `loop-01` owns the routing/contract baseline rewrite; `test-01` extends with normalization/`fetchCommandNames` cases.

**N4 — STATUS.md step table still uses grouped rows** (`editor-02..06`, `cmd-01..05`, etc.). Format contract wants one row per step before dispatch; expand at dispatch time.

## What is now sound (verified this round)

- **Acyclicity:** full graph extracted and topologically sorted — 33/33 nodes reachable, no cycles, no dangling canonical ids.
- **Engine split:** `engine-04a` (chain executor, one class) and `engine-04b` (controller rework + `TerminalProgressCommandAdapter` migration + adapter-test rewrite) are each one module boundary / one concern; the adapter compile break is owned (`command-line-engine.md:400-425`).
- **Editor serialization:** `editor-02 → editor-03 → editor-04 → editor-05` is encoded in `depends_on` (`line-editor.md:429,446,462,476`); `editor-04` is sole owner of the suppression/supplier wiring; `loop-01` explicitly does not wire it (`terminal-loop.md:382`).
- **Docs ordering:** `loop-06` and `docs-01` both depend on `editor-04/05`; `docs-01` also depends on `editor-06`, `cmd-05`, `prog-03`, `config-01`, `engine-05`, `loop-06`; `docs-02` depends on `docs-01`; `test-05` depends on `docs-01/02` and runs `check-docs.sh` — the docs-gate cycle stays broken (`verification-publication-docs.md:124,139,158,166`).
- **Acceptance consistency:** implementation steps through `engine-04b`/`cmd-*`/`editor-*`/`prog-*`/`test-01..04` are inspection-based; consolidated mvn gates are `engine-05` (focused engine suite), `test-04`/`prog-03` deferred to `test-05`, and `test-05` (`clean verify` + docs gate). `loop-01` no longer has a `cmd-05` edge and is fully inspection-based.
- **Same-wave `touches`:** audited proposed parallel sets; no un-ordered file overlaps remain except the read-only `touches` metadata issue in N2.

## Recommended wave ordering (after B1–B3 corrections; ≤4 parallel per STATUS.md)

```
W0:  contract-01, prog-01, prog-02
W1:  contract-02, config-01, prog-03
W2:  contract-04, engine-01, engine-02, cmd-02
W3:  cmd-03, engine-03            (engine-03 now also after contract-04)
W4:  engine-04a, cmd-04
W5:  engine-04b, test-03
W6:  loop-01
W7:  cmd-01, editor-02, test-01
W8:  cmd-05, editor-03
W9:  editor-04, test-04, editor-06
W10: editor-05
W11: engine-05                    (run ALONE — it executes mvn test; do not share a wave with src/main or src/test mutating steps)
W12: loop-06, test-02
W13: docs-01
W14: docs-02
W15: test-05                     (clean verify + check-docs.sh)
W16: pub-01                      (single push to main-dev, pre-approved)
```

Critical path after corrections: `contract-01 → contract-02 → engine-01 → engine-03 → engine-04a → engine-04b → loop-01 → cmd-01 → cmd-05 → engine-05 → loop-06 → docs-01 → docs-02 → test-05 → pub-01`. `prog-*`, `editor-*`, `test-01/03/04`, and `cmd-02/03/04` run as parallel lanes.

## Open questions / unverified assumptions

- Whether the orchestrator wants `engine-05` to remain an early focused gate (recommended) or be folded entirely into `test-05`; the plan currently keeps it, so B2's `test-01` edge is required either way.
- `ModulesIsCustomFlagTest` may have sibling default assertions outside the searched patterns; B3 correction should include a final `grep -R "TERMINAL_PROGRESS_DEFAULT_WIDTH\|TERMINAL_PROGRESS_MAX_LINE_WIDTH" core/src/test` sweep inside `prog-03` acceptance.
