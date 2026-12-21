# Review — step E6 (quant-research-engine command renames)

- Step: E6, stage impl, review round 1, date 2026-12-15
- Repo: `/home/main/Projects/Repositories/own/apps/quant-research-engine` (uncommitted working-tree diff vs HEAD)
- Spec: `sections/ecosystem-and-publication.md` quant-research-engine table (34 rows covering ~46 old names → 39 registrations after alias removal)
- Verdict: **APPROVED**

## Evidence inspected

1. `git diff` of `additional_modules/setters/L2CommandSetter.java` — full hunk read. All 39 `placeCommand` registrations use the new names; every old name and every alias (`reload-remote-configs`, `remote-configs-stats`, `reload-remote-reports`, `remote-reports-stats`, `qre-modules-stats`, `research-candidates`, `validate-candidate`, `inspect-positions`) is gone. New set matches the spec table row-for-row, including `qre-mod-stats` (core `mod-stats` collision avoided) and the two removed aliases.
2. `git diff` of `commands/main/L2HelpCommand.java` — all group rows renamed consistently (`g-stop`, `res-proc`, `ws-*` ×7 incl. `ws-list`, `rn-*`, `rec-valid-res`, `cln-cand-w`, `insp-*`, `ana-*`, `sim-*`, `cmp-sim`, `ver-audit`, `rl-rem-*`, `rem-*-stats`, `qre-mod-stats`); descriptions unchanged; no alias rows remain.
3. `getCommandName()` — 11 occurrences, all under `commands/analysis/`; the 5 overrides that exist (`SimulationBalanceChartCommand`→`sim-bal`, `SimulationDrawdownChartCommand`→`sim-dd`, `SimulationPositionsCommand`→`sim-pos`, `SimulationReportCommand`→`sim-rpt`, `SimulationResultsChartCommand`→`sim-res`) return the registered names; the rest inherit the abstract hook only for log text.
4. Repo-wide grep of `quant-research-engine/src` for all ~46 old names: **zero hits in the command surface**. Remaining hits are all on the deliberately-not-renamed list and verified unchanged: `TOOL_ID = "simulation-*"` constants, ModuleManager keys `analysis-tool-simulation-*`, module key `graceful-stop-controller`, doc id prefix `graceful-stop-report-<workspaceId>`, progress session names `workspace-list-load`/`workspace-inspect-load`, dev-test workspace ids, plan-doc references.
5. "Started processing [name]" log strings updated to new names in every touched command (spot-checked `ReloadRemoteConfigurationsCommand`, `ReloadRemoteReportsCommand`, `InspectSimulationCommand`, `RunValidationCommand`, `WorkspaceCreateCommand`, `CloneCandidateWeightsCommand`); cross-reference error messages updated (`NextGenCommandSupport` → `[$ rl-rem-cfg]`, `ResumeProcessingCommand` → `[$ ws-use]`).
6. Docs: `AGENTS.md`, `notes/docs/05-usage/01-commands.md`, `02-workflows.md`, `notes/next-gen-qre/03-upper-layers/05-terminal-commands.md`, `04-delivery/10-operational-instructions.md` and the rest of the `notes/` tree updated; residual old-looking strings are exempt (removed legacy `$ run-random-entries-simulation`, `#graceful-stop-and-resume` anchor, collection/key names, generic `$ analyze-<name>` template in `07-extending.md`). `expl/`, `presets/`, `plan/README.md` clean.
7. Name lengths: longest new name is `rn-mirror-sim`/`rem-cfg-stats`/`rem-rpt-stats`/`rec-valid-res`/`cln-cand-w` at 12–13 chars — all ≤24.
8. Build: reviewer ran `mvn -q clean compile` in `quant-research-engine/quant-research-engine` → exit 0, clean. No surefire tests exist; dev tests are manual per AGENTS.md (not run — consistent with prior E-step reviews).
9. Foreign-work separation: rename edits in `ValidationHandler`, `OptimizationHandler`, `WorkspaceRunService`, `WorkspaceService`, `GracefulStopController`, `IdealSearchHandler`, `GracefulStopDevHarness`, `GracefulStopResumeDriver` are comment/string-only. Pre-existing dirty state (slotIndex, `QRE_SIMULATION_BATCH_DRIVER`, new runner classes) left untouched by the rename — not faulted.

## Findings

Blocking: none.

Non-blocking observations:

1. **Hunk entanglement for E10 staging.** In `WorkspaceRunService.java` and `ValidationHandler.java` (the `QRE_SIMULATION_BATCH_DRIVER` comment block ~line 469) the rename text (`$ g-stop`, `$ rn-valid`, `res-proc`) appears inside hunks that are predominantly foreign feature work. Most other rename edits in dirty files are isolated single-line comment hunks (e.g. `GracefulStopDevHarness` @@ -922, `IdealSearchHandler` @@ -282). At publication (E10) these files need hunk-level staging (`git add -p`) so the rename commit does not sweep foreign work — flag for the E10 implementer, not a defect of this step.
2. `notes/next-gen-qre/03-upper-layers/05-terminal-commands.md` command list remains "indicative, not frozen" and still omits several registered commands (`ws-list`, `ws-archive`, `ws-reactivate`, `rn-rand-sim`, chart/position commands) — pre-existing partiality, unchanged in kind by the rename.
3. `AGENTS.md` mixes rename lines with a foreign "Memory-bounded processing policy" bullet addition in the same file — separate lines/hunks, stageable independently.

## Deliberately-not-renamed confirmation

TOOL_ID constants, `analysis-tool-*` ModuleManager keys, `graceful-stop-controller` module key, `graceful-stop-report-<id>` document ids, `graceful_stop_reports*` collection/config names, progress session names, class/method names: all verified still using old strings where applicable — correctly NOT renamed (they are not terminal command surface).

## Verification commands run (reviewer-produced)

- `git status --porcelain`, `git diff` on setter/help/commands/lifecycle/common files
- repo-wide grep loops for all old command names over `src/`, `notes/`, `expl/`, `presets/`, `AGENTS.md`
- `mvn -q clean compile` → BUILD SUCCESS (exit 0)

## Re-review required?

No. Step is approved as-is; the E10 publication step must handle hunk-level staging for the entangled files noted above.
