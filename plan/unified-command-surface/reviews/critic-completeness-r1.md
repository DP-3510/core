# Critic verdict — unified-command-surface — completeness / contract-implementability / step-sizing / verification-realism (r1)

Lens: COMPLETENESS + CONTRACT IMPLEMENTABILITY + STEP SIZING + VERIFICATION REALISM.
Reviewed: `sections/naming-spec.md`, `sections/execution-plan.md`, `sections/rename-manifest.md`,
`research/{apps-commands,core-sdk-commands,rename-impact}.md`, against format contract
`plan-format.md` and sibling example `plan/terminal-session-logging/sections/steps-core.md`.
Date: 2026-… (session date). Plan state: PLANNING, pre-approval.

## Verdict: CHANGES_REQUESTED

The plan is fundamentally sound — research is well-evidenced, build commands are real,
dependency structure is workable, and the rename coverage is nearly complete. However there
is one factual error that will send an implementer hunting for a nonexistent file, three
impl steps whose manifest-fixed outcome is "no changes", and several smaller precision
defects that should be corrected before the approval gate.

---

## Findings (ordered by severity)

### F1 — BLOCKING-ish: phantom file attributed to feature-engine; `app-fe-rename` goal is factually wrong

- **Location:** `sections/naming-spec.md` §3.6 lockstep note (line ~187) and
  `sections/execution-plan.md` step `app-fe-rename` goal (lines ~279-301), which repeats
  "`RunRandomEntriesSimulationCommand.java:89,101` telling users to run `[$ reload-remote-configs]`".
  Same misattribution appears in `research/apps-commands.md` §2.3 (feature-engine row).
- **Evidence:** `RunRandomEntriesSimulationCommand.java` does NOT exist anywhere under
  `apps/feature-engine` (`find` returns nothing; `grep -rn 'reload-remote-configs'
  apps/feature-engine --include='*.java'` → zero hits). The file exists only in
  quant-research-engine:
  `apps/quant-research-engine/quant-research-engine/src/main/java/io/github/dp3510/quant_research_engine/additional_modules/commands/processing/RunRandomEntriesSimulationCommand.java:89`
  (verified: `"Remote configurations were not loaded, use [$ reload-remote-configs] ..."`).
  QRE legitimately uses the plural today; its embedded messages are already covered by
  `app-qre-rename` touches (`commands/**`).
- **Consequence:** naming-spec §3.6 declares ALL feature-engine names "unchanged" and the
  validator unchanged — so `app-fe-rename` has zero real edits, yet its goal instructs the
  implementer to fix a file that does not exist in that repo. An implementer will either
  stall searching or invent a change.
- **Required correction:** (a) remove/correct the FE embedded-message claim in
  naming-spec §3.6 (the QRE message fix is already correctly scoped to `app-qre-rename`);
  (b) rewrite `app-fe-rename` as an explicit conformance-verification step (grep
  setter↔`L2StartupValidator`↔test name equality; expected zero-diff) or drop it and fold
  FE into `final-verify-all`; (c) annotate the same misattribution in
  `research/apps-commands.md` §2.3 so the evidence base stays honest.

### F2 — Three impl steps contradict the already-decided manifest ("unchanged" dispositions)

- **Location:** `app-mdc-rename`, `app-rmdc-rename`, `app-fe-rename` in execution-plan §1.
- **Evidence:** `sections/rename-manifest.md` designates `naming-spec.md` §3 as THE
  manifest, and §3.4/§3.5/§3.6 mark every MDC, RMDC, and FE name "unchanged" (MDC and RMDC
  already use singular canonical spellings; FE likewise). The steps' goals still say
  "Rename MDC/RMDC/FE commands … manifest fixes `reload-remote-config` spelling" — but the
  manifest already fixed it and these repos already comply.
- **Consequence:** steps that are predetermined no-ops (wasted assignments) or, worse,
  invite scope creep if an implementer "finds" names to rename. `app-rmdc-rename`
  additionally embeds the REST-endpoint decision, but naming-spec §5/OQ-2 already resolved
  "no RMDC terminal names change → no endpoint rename forced"; the remaining question is
  future policy, i.e. a decision gate, not an impl step.
- **Required correction:** re-scope these three steps as verify-only/conformance steps
  with acceptance = "grep shows canonical names already present; zero file changes" — or
  drop them and extend `final-verify-all` to cover these repos. Convert the RMDC
  REST-coupling item into a decision-gate step alongside `app-bdc-decision` et al.

### F3 — Conditional `depends_on` edges are resolvable now; several are unnecessary

- **Location:** execution-plan `app-infra-plane-rename` (`depends_on: [core-cmd-rename-impl,
  sdk-rename-impl]  # only if manifest touches names infra-plane replaces/references`),
  `app-mdc-rename`/`app-rmdc-rename`/`app-fe-rename`/`app-qre-rename` (`depends_on: []  #
  plus core/sdk deps only if …`), and `sdk-rename-impl` (`depends_on: [core-cmd-rename-impl]`).
- **Evidence:** naming-spec §4.5 freezes `$ help` and `$ all-stats` ("This spec renames
  NEITHER"). Every app's `replaceCommand("$ help")`/`("$ all-stats")` target is therefore
  unchanged, so NO app→core/sdk dependency exists under the current manifest; the
  conditional deps can be resolved to concrete values today. Likewise the SDK's
  `replaceCommand` targets are frozen names, so `sdk-rename-impl` does not need to wait on
  `core-cmd-rename-impl` for correctness (its L1 renames are independent) — the dep only
  reduces Wave-2 parallelism.
- **Required correction:** replace conditional depends_on with concrete ids (mostly `[]`,
  or `[core-cmd-rename-impl]` only where genuinely needed) so the orchestrator can
  schedule waves deterministically. If the user later approves removing `$ help`/
  `$ all-stats` aliases, THAT is when lockstep deps apply — the plan already covers this
  in §2.3 R1.

### F4 — `core-cmd-rename-docs` acceptance grep omits CHANGELOG.md which is in touches

- **Location:** execution-plan `core-cmd-rename-docs` (touches include `CHANGELOG.md`;
  acceptance is `grep -rn '\$ <old-name>' docs/ README.md` → zero hits).
- **Required correction:** add an explicit CHANGELOG criterion, e.g. "CHANGELOG.md
  historical release entries may retain old names as dated records; verify each entry is
  historical and add/adjust the current-unreleased entry if one exists" — matching the
  goal text which already says "verify per file".

### F5 — Minor spec/plan internal inconsistencies

- `naming-spec.md` §3.1 summary claims "22 canonical names"; counting unique canonical
  names in the §3.1 table yields 20 (dedup `$ secrets-stats` and `$ edit-env-var`, each
  appearing in two rows). The table itself is complete and authoritative — fix the tally
  or show the counting rule.
- Execution-plan gating note (lines ~7-13) says the rename manifest is "NOT yet decided …
  to be authored at approval", while `rename-manifest.md` already declares `naming-spec.md`
  §3 as the binding manifest. What actually awaits approval is ratification of the spec's
  dispositions + OQ-1..OQ-6 — reword so implementers don't think a second manifest
  authoring step is pending.

### F6 — Informational (not blocking)

- `PLAN.md` is still a 5-line `STATUS: INTAKE` stub without the 14 contract-required
  sections; presumably assembled at the approval gate. Ensure the merged PLAN.md exists
  before user approval.
- `ctl-rename-tests` touches use `...` package wildcards; verified target files exist
  (`core_test` package: `Command_SetterTest.java`, `L1CommandSetterTest.java`,
  `TerminalTest.java`, `TerminalProcessingTest.java`, `TerminalInputStreamTest.java`,
  `CoreStarterTest.java`) — acceptable per the plan's "implementer locates via grep" note.

---

## What was verified as correct (justification for the parts that pass)

- **Rename coverage:** every disposition in naming-spec §3 maps to a step: core 28 names →
  `core-cmd-rename-impl`/`-tests`/`-docs`; SDK 5 registrations → `sdk-rename-impl`/`-docs`;
  infra-plane `saved-*`→`list-*` + `saved-cofngis` removal → `app-infra-plane-rename`;
  QRE plural→singular + `qre-modules-stats`→`modules-stats` + alias demotion →
  `app-qre-rename`/`-docs`; BDC/hyperliquid/plan-only repos → decision gates. No rename in
  the spec lacks a covering step (the problem is the reverse — F2).
- **Terminal mechanics claims verified:** `placeCommand` = `putIfAbsent`,
  `replaceCommand` = `Map.replace` (silent no-op on missing key) at
  `core/.../terminal/Terminal.java:~102-116`; core `CommandSetter.java:24-74` registers
  exactly the 28 names listed; `HelpCommand.java:19-52` lists every alias (so
  canonical-only help is a real edit); `EditEnvironmentVariableCommand.java:102` embeds
  `"Use [$ rebuild-conf]"`; infra-plane `L1CommandSetter.java:26-48` verified incl.
  `$ saved-cofngis` typo alias at :32; FE `L2StartupValidator` `REQUIRED_COMMANDS` at
  ~:40-48 verified (singular names); FE setter triplication verified
  (`L2_COMMAND_KEYS` :52, `placedCommands` map :205-226, `placeCommand` calls :228-237);
  QRE `L2CommandSetter` has 40 `placeCommand` lines and `L2HelpCommand` 39 `[$` literals —
  matching research counts; RMDC `InfrastructureController.java:43-99` REST mirror
  verified.
- **Build/verify commands all real:** core `mvn -B -ntp -f core/pom.xml clean verify`
  (README:99); core-test-layer `mvn -B -ntp -f core-test-layer/pom.xml clean verify`
  (README:10); SDK `cd infra-plane-integration-sdk && mvn clean verify` (README:95);
  every app `mvn -B -ntp -f <module>/pom.xml clean verify` (README:10 each);
  QRE dev-test classpath command matches `apps/quant-research-engine/AGENTS.md` verbatim.
  Repo layouts (`<repo>/<same-name>/pom.xml`) verified for all 10 repos.
- **Step sizing:** largest steps are mechanical — `app-qre-rename` changes only ~5 of ~40
  registered names; `app-qre-docs` (~150 refs) is large but purely mechanical doc edits;
  `core-cmd-rename-impl` spans ~4 files. All implementable in one focused session.
  Atomicity rule (setter+help+validator+tests together) is correctly enforced for FE and
  stated for all app steps.
- **Touches disjointness:** impl vs tests vs docs steps per repo touch disjoint domains;
  `plan/**` correctly excluded everywhere; QRE `notes/`+`docs/`+`presets/` confined to the
  docs step.
- **Open questions are genuinely user-level:** manifest ratification, alias-vs-remove
  policy, BDC migration, hyperliquid dead command, plan-only repo docs, RMDC REST policy,
  branch names, per-repo publication — all require user decisions, none are planner
  resolvable.
- **depends_on graph** (apart from F3): core impl → core tests → core docs;
  core+sdk impl → ctl tests; each docs step → its impl; final-verify → all. Sound.

## Unverified assumptions / notes

- I did not run any builds (read-only critique); command correctness was verified against
  READMEs/AGENTS.md, not execution.
- Whether `mvn test -Dtest='...'` surefire filtering works for the listed core test classes
  is assumed standard; classes verified to exist.
- `app-qre-docs` "~150 non-plan refs" count is from research grep; implementer should
  re-grep rather than trust the number.

## Required after revision

Another critic round (r2) focused on F1/F2 corrections is recommended — the fixes are
localized (naming-spec §3.6 note, three step re-scopes, depends_on concretization) and
should be quick to re-verify.
