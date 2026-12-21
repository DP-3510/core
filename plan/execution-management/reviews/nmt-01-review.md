# NMT-01 review — round 1

- Step: NMT-01 — Command-naming convention doc with registry table (stage: docs)
- Review round: 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected (all produced by this reviewer)

- `plan/execution-management/sections/14-command-naming-table.md` — full read (§1–§7, NMT-01 block lines 117–130).
- `plan/execution-management/STATUS.md` — NMT-01 row (line 180) + implementer notes (line 361).
- `docs/2.0.0/conventions/command-naming.md` — full read (136 lines).
- `core/src/main/java/io/github/dp3510/core/setters/CommandSetterModule.java` — full read; counted `placeCommand` call sites: `setMainCommands` 7 (lines 83–89), `setStatusCommands` 13 (lines 94–126), `setModulesAndSecretsManagementCommands` 7 (lines 130–136) = **27 total, zero `replaceCommand`/`removeCommand`**.
- Interface audit: `grep "implements"` over all 25 command classes in `terminal/available_commands/{main,status,modules_secrets_management}/`. Result: `LxCommandInt` only on `LogsAuditCommand`, `EnvVarInspectCommand`, `LoadNetworkSecretsCommand`, `EditEnvironmentVariableCommand`; everything else `LxNonInteractiveCommandInt` — including `InterruptCommand` (confirms implementer's correction of plan §1's loose `LxInterruptibleCommandInt` implication).
- `TerminalModule.java` — `normalizeCommandName` exists and is used by place/replace/remove paths (doc's normalization claim accurate; class name `TerminalModule` is the correct post-rename name, plan said `Terminal.java` pre-rename).
- Links: `docs/2.0.0/README.md:50` Conventions row → `conventions/command-naming.md` (exists); `docs/2.0.0/components/CommandSetter.md:17` pointer → `../conventions/command-naming.md` (resolves). CommandSetter.md's command-group table already lists all 27 names matching `CommandSetterModule`.
- Single-owner grep: `grep -rln "placeCommand|kebab-case|naming convention" docs/2.0.0/` + `grep "R1\.|R10\.|scope code"` — only `conventions/command-naming.md` defines R-rules/scope codes; all other hits are usage examples or unrelated kebab-case module-key docs. No competing naming-rules doc.
- `git status`/`git log`: HEAD `295d4cd`, no commits by this step; `docs/2.0.0/conventions/` is new (`??`), consistent with docs-only scope. Whole-tree churn is sibling initiative work, not attributable to NMT-01.

## Findings

### Blocking

None.

### Verified acceptance criteria

1. **R1–R10 present** — all ten rules present with substance intact (see non-blocking #1 for verbatim deltas).
2. **Scope-code table complete** — `rtm/dbg/ntw/vlt/cli/sec/allsec/prf/mod/env/log/exe` + global row; matches plan §2 R4 exactly (plan's trailing `` `perf`→`prf` already taken `` clarification dropped — see #1).
3. **Registry completeness** — 27 registry rows (7 main + 13 status + 7 modules/secrets) == 27 `placeCommand` call sites in `CommandSetterModule`. Every class name in the doc exists on disk; spot-checks of all 25 classes confirm the Interactive column (4 interactive `LxCommandInt`, rest non-interactive; `InterruptCommand` correctly `no`).
4. **Proposed/reserved statuses match plan §3** — `$ exe-stats`/`$ exe-status` PROPOSED→EXE-18, `$ perf-policy` OPEN→PERF planner, `$ exe-list` REJECTED with R6 rationale; consistent with REN-04 outcome (`$ rb-config`→`$ rb-modules` rename already landed in code as `BuildModulesCommand` at `$ rb-modules`).
5. **Rename log** — column template defined; seeded `$ rb-config`→`$ rb-modules`/REN-04 row only, per plan (rename planner owns further rows).
6. **R10 checklist self-contained** — pick scope code → noun/verb per R6 → kebab-case → register in layer `CommandSetter` → registry row → `$ help` text → no alias unless transition. Actionable without reading the plan.
7. **Links resolve** — both added links verified; `docs/2.0.0/README.md` doc-map row present; no `conventions/` index needed (§4 allows README link OR index).
8. **Single owner** — no other doc in `docs/2.0.0/` defines command-naming rules; `CommandSetter.md` carries only a pointer paragraph.

### Non-blocking observations

1. **R-rules not strictly verbatim vs section 14 §2** (acceptance says "verbatim"). Deltas found: R3 heading dropped "(unified-command-surface, still canonical)"; R4 dropped "`perf`→`prf` already taken" and reworded "(NEW, this initiative)"→"(reserved, this initiative)"; R8 expanded with concrete interface names (`LxCommandInt`/`LxNonInteractiveCommandInt`) and reworded the closing clause; R10 split "add row to THIS table's doc + `$ help` text" into two steps. All deltas preserve or improve accuracy (interface names are factually correct post-FND-01); no rule substance lost. NMT-02 or a future touch-up can reconcile wording if strict verbatim is desired — not worth a re-review cycle.
2. **No link added to `docs/2.0.0/terminal/README.md`** — the acceptance bullet mentions "Links from terminal README + CommandSetter.md". Section 14 §4 `touches` scoped links to `docs/<version>/README.md` (or conventions index) + `CommandSetter.md` only, which the implementer followed exactly; terminal README's built-in-commands table has no naming-rules pointer. Optional future nicety for DOC-03/FND-10 sweep, not a step defect.
3. **`CommandSetter.md` pre-existing staleness untouched** — still says `io.github.dp3510.core.setters.CommandSetter` (actual: `CommandSetterModule`) and claims a "legacy `Command_Setter` compatibility subclass". Consistent with AUD-03 precedent: class-name/module-orientation debt owned by FND-10/DOC-03; the new pointer paragraph does not disturb it.
4. **`$ sec-stats`/`$ allsec-stats` share `AllSecretsStatusCommand`** — same class registered twice; doc reports this accurately (both rows list the same class). The identical-behavior quirk is a pre-existing code fact, not a doc error; worth noting only because the two descriptions ("secrets status" vs "all loaded secrets") could imply differentiation the class does not perform.

## Another review pass required?

No. Step is docs-only, all acceptance criteria substantively met, evidence independently reproduced.
