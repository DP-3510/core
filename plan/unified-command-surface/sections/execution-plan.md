# Section — Execution plan: step decomposition, cross-repo orchestration, risk register, verification

Scope: decompose `unified-command-surface` into minimal executable steps across ~9 repos,
define cross-repo orchestration and publication, maintain a risk register, and fix the
verification strategy. No code changes in this document.

**Revision r2 (critic r1 fixes applied):**
- F1/F2: `app-mdc-rename`, `app-rmdc-rename`, `app-fe-rename` re-scoped as VERIFY-ONLY
  conformance steps — `sections/rename-manifest.md` → `naming-spec.md` §3.4/§3.5/§3.6
  mark every MDC, RMDC, and FE name "unchanged"; those repos already comply, so no
  rename work exists there. The phantom `RunRandomEntriesSimulationCommand.java`
  attribution is removed from FE and lives solely in `app-qre-rename` (the file is in
  quant-research-engine). RMDC REST-endpoint coupling is now an explicit policy
  decision note (naming-spec OQ-2), not implied work.
- F3: all conditional `depends_on` resolved to concrete ids — `$ help`/`$ all-stats`
  are frozen by naming-spec §4.5, so NO app→core/sdk dependency exists.
- F4: `core-cmd-rename-docs` acceptance now includes an explicit CHANGELOG.md criterion.
- F5: gating text corrected — the manifest EXISTS (`rename-manifest.md` binds
  `naming-spec.md` §3); approval = ratifying dispositions + OQ-1..OQ-6.
- F6: PLAN.md assembly flagged as pending orchestrator task (§2.5).
- F5-path: infra-plane help command path corrected to `command/main/` (singular).

**Gating (approval gate before ANY impl step runs):**
`sections/rename-manifest.md` exists and declares `sections/naming-spec.md` §3
"Complete rename mapping" as the binding manifest. What awaits user approval is
RATIFICATION of that spec's per-name dispositions plus open questions OQ-1..OQ-6
(`naming-spec.md` §6). Every impl step below lists `sections/rename-manifest.md` /
`sections/naming-spec.md` as an input; if the user amends dispositions at the gate,
the manifest/naming-spec must be updated FIRST and steps re-checked before execution.

**Alias policy (already decided in naming-spec §4 — restated for implementers):**
renamed canonical names keep the old name as a HIDDEN alias (extra `placeCommand`
to the same instance, absent from help). Hard removals are ONLY: core `run-stats`,
core `src-stats`, infra-plane `saved-cofngis`. QRE's documented aliases
(`research-candidates`, `validate-candidate`, `inspect-positions`) move from
help-documented to hidden. `$ help` and `$ all-stats` are FROZEN — never renamed.

Paths below are relative to each repo root. All repos use the same-named Maven
submodule layout (`<repo>/<repo>/pom.xml`); verify commands are per-repo in §4.1.

---

## 1. Step decomposition

Atomicity rule (applies inside every repo with real edits): a rename is ATOMIC
across `setter + help command + startup validator/guard lists (if any) + tests
asserting names + name-embedded messages` — never split setter from help/validator,
because `replaceCommand`/`putIfAbsent` ordering and validator checks make partial
states silently wrong or startup-fatal.

### Stage CORE — sdks/core (`/home/main/Projects/Repositories/own/sdks/core`)

Real renames per naming-spec §3.1: `rebuild-conf`→`rebuild-config`,
`add-modules-stats`→`modules-stats`, `load-ntw-secrets`→`load-network-secrets`,
`all-secrets-stats`→`secrets-stats` (canonical swap), `edit-env`→`edit-env-var`
(canonical swap), abbreviation aliases (`stats`, `dbg-stats`, `ntw-stats`,
`vlt-stats`, `clnts-stats`, `clnt-stats`) demoted to hidden, removals `run-stats`,
`src-stats`. 30 `placeCommand` registrations in `CommandSetter.java:24-74`.

### Step core-cmd-rename-impl — Core CommandSetter + HelpCommand + embedded names
- id: core-cmd-rename-impl
- stage: implementation
- title: Apply core renames in CommandSetter, HelpCommand, embedded strings
- goal: Every disposition in naming-spec §3.1 is implemented: new canonical
  `placeCommand` primaries, hidden aliases for renamed names, hard removals of
  `run-stats`/`src-stats`, abbreviation aliases kept-but-hidden, and
  `HelpCommand`'s `LinkedHashMap` listing canonical names only.
- depends_on: []  # gated externally on approval-gate ratification of naming-spec §3 + OQ-1..OQ-6
- touches: [core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java,
  core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/HelpCommand.java,
  core/src/main/java/io/github/dp3510/core/terminal/available_commands/configurations_secrets_managment/EditEnvironmentVariableCommand.java,
  any other core command class embedding a renamed name in a message]
- inputs: [sections/rename-manifest.md, sections/naming-spec.md §3.1, §4,
  research/core-sdk-commands.md §2.1, §6, research/rename-impact.md §2.1, §2.3]
- outputs: [modified files listed in touches]
- acceptance:
  - `CommandSetter.java` implements all 30 dispositions: canonical primaries,
    hidden aliases (`placeCommand("$ <old>", <same instance>)`), removals.
  - `HelpCommand.java` contains no `[$ <old-name>]` key for any renamed/removed/
    demoted name; canonical names all present.
  - `EditEnvironmentVariableCommand.java:102` prompt reads `[$ rebuild-config]`
    (or manifest spelling), not `[$ rebuild-conf]`.
  - `InterruptCommand` constructor wiring (`new InterruptCommand(terminal)`)
    preserved.
  - `cd core && mvn -q compile` passes.
- size: one concern (core command surface) across ~3-5 files
- ATOMIC-WITHIN-REPO: lands with `core-cmd-rename-tests` before downstream
  verification; do NOT publish core separately mid-sequence (§2.4).

### Step core-cmd-rename-tests — Core unit tests asserting command names
- id: core-cmd-rename-tests
- stage: tests
- title: Update core tests pinning command-name strings
- goal: `TerminalTest`, `TerminalCommandControllerTest`, `OutputTest`,
  `TerminalSessionCaptureControllerTest`, `FileLoggingIntegrationTest` reflect the
  new registrations (new names present, removed names absent or alias-asserted).
- depends_on: [core-cmd-rename-impl]
- touches: [core/src/test/java/io/github/dp3510/core/terminal/TerminalTest.java,
  core/src/test/java/io/github/dp3510/core/terminal/TerminalCommandControllerTest.java,
  core/src/test/java/io/github/dp3510/core/tools/OutputTest.java,
  core/src/test/java/io/github/dp3510/core/tools/debugging/TerminalSessionCaptureControllerTest.java,
  core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingIntegrationTest.java]
- inputs: [research/rename-impact.md §2.2, sections/naming-spec.md §3.1, prior step output]
- outputs: [updated test files]
- acceptance:
  - `cd core && mvn test -Dtest='TerminalTest,TerminalCommandControllerTest,OutputTest,TerminalSessionCaptureControllerTest,FileLoggingIntegrationTest'` passes.
  - Tests assert canonical names; removed names (`run-stats`, `src-stats`) have no
    presence assertions.
- size: one test class group

### Step core-cmd-rename-docs — Core docs/README/CHANGELOG command tables
- id: core-cmd-rename-docs
- stage: docs
- title: Update core docs/1.5.0, README.md, CHANGELOG.md for renamed commands
- goal: Current docs show canonical names; help examples use new spellings.
- depends_on: [core-cmd-rename-tests]
- touches: [docs/1.5.0/terminal/README.md, docs/1.5.0/components/CommandSetter.md,
  docs/1.5.0/getting-started.md, docs/1.5.0/components/FileLogging.md,
  docs/1.5.0/arguments/README.md, docs/1.5.0/arguments/file-logging/*.md,
  docs/1.5.0/architecture/README.md, docs/1.5.0/components/ModuleManager.md,
  docs/1.5.0/components/Environment.md, docs/1.5.0/usage/configuration.md,
  docs/1.5.0/usage/terminal.md, README.md, CHANGELOG.md]
  (`expl/` verified clean — only `$ interrupt`, unchanged; no edits needed)
- inputs: [research/core-sdk-commands.md §6, sections/naming-spec.md §3.1, prior step outputs]
- outputs: [edited doc files]
- acceptance:
  - `grep -rn '\$ <old-name>' docs/ README.md` returns zero hits for every renamed/removed name.
  - CHANGELOG.md: historical release entries MAY retain old names as dated records;
    each retained occurrence is verified to describe a past release, and the
    current/unreleased entry (if one exists) uses canonical names.
- size: one docs concern across ~13 files

### Stage TEST-LAYER — sdks/core-test-layer (`/home/main/Projects/Repositories/own/sdks/core-test-layer`)

### Step ctl-rename-tests — core-test-layer name assertions
- id: ctl-rename-tests
- stage: tests
- title: Update Command_SetterTest, L1CommandSetterTest, Terminal*Test name arrays
- goal: All hardcoded name arrays/assertions match the renamed core + L1 surface.
  NOTE: `Command_SetterTest.java:38-64` currently OMITS `$ interrupt`,
  `$ runtime-stats`, `$ run-stats`, `$ edit-env`, `$ edit-env-var` — while editing,
  update the array to the post-rename registered set per naming-spec §3.1/§3.2
  (this fixes the coverage gap as a side effect; `run-stats` is REMOVED so it must
  NOT be added).
- depends_on: [core-cmd-rename-impl, sdk-rename-impl]
- touches: [core-test-layer/src/test/java/**/Command_SetterTest.java,
  core-test-layer/src/test/java/**/L1CommandSetterTest.java,
  core-test-layer/src/test/java/**/TerminalTest.java,
  core-test-layer/src/test/java/**/TerminalProcessingTest.java,
  core-test-layer/src/test/java/**/TerminalInputStreamTest.java,
  core-test-layer/src/test/java/**/CoreStarterTest.java]
  (package is `core_test`; implementer locates exact paths via grep — files verified to exist)
- inputs: [research/rename-impact.md §2.2, sections/naming-spec.md §3.1-3.2,
  core + sdk step outputs]
- outputs: [updated test files]
- acceptance:
  - `mvn -B -ntp -f core-test-layer/pom.xml clean verify` passes from repo root
    (requires `mvn install` of renamed core + sdk snapshots first — §2.2 ordering).
- size: one test-repo concern

### Stage SDK — sdks/infra-plane-integration-sdk (`/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk`)

Real renames per naming-spec §3.2: `load-infr-secrets`→`load-infrastructure-secrets`
(old→hidden alias), `infr-stats`→hidden alias. `$ help`/`$ all-stats` replaces are
FROZEN names — untouched.

### Step sdk-rename-impl — L1CommandSetter + L1HelpCommand + embedded names
- id: sdk-rename-impl
- stage: implementation
- title: Apply L1 renames and hidden-alias demotion
- goal: `L1CommandSetter` registers `$ load-infrastructure-secrets` as canonical with
  `$ load-infr-secrets` as hidden alias; `$ infr-stats` becomes hidden alias of
  `$ infrastructure-stats`; `L1HelpCommand` lists canonical names only.
- depends_on: []  # replaceCommand targets ($ help, $ all-stats) are frozen — no core dependency; runs parallel with core-cmd-rename-impl
- touches: [infra-plane-integration-sdk/src/main/java/**/setters/L1CommandSetter.java,
  infra-plane-integration-sdk/src/main/java/**/commands/main/L1HelpCommand.java,
  infra-plane-integration-sdk/src/main/java/**/commands/**/LoadInfrastructureSecretsCommand.java (if it embeds names),
  infra-plane-integration-sdk test files asserting names]
- inputs: [sections/rename-manifest.md, sections/naming-spec.md §3.2, §4,
  research/core-sdk-commands.md §2.2, §6, research/rename-impact.md §2.3]
- outputs: [modified setter/help/test files]
- acceptance:
  - `cd infra-plane-integration-sdk && mvn clean verify` passes (README build
    command; warnings-as-errors is ON).
  - `replaceCommand` first args remain `"$ help"`/`"$ all-stats"` — unchanged and
    still present in core (frozen names).
- size: one concern (L1 command surface)

### Step sdk-rename-docs — SDK docs/README/CHANGELOG
- id: sdk-rename-docs
- stage: docs
- title: Update SDK docs/1.5.0, README.md, CHANGELOG.md
- goal: SDK docs list canonical L1 names (`$ load-infrastructure-secrets`,
  `$ infrastructure-stats`; `infr-stats`/`load-infr-secrets` not shown as canonical).
- depends_on: [sdk-rename-impl]
- touches: [docs/1.5.0/components/L1CommandSetter.md, docs/1.5.0/terminal/README.md,
  docs/1.5.0/getting-started.md, docs/1.5.0/components/L1DataLoadController.md,
  docs/1.5.0/integration/interfaces.md, README.md, CHANGELOG.md]
- inputs: [research/core-sdk-commands.md §6, sections/naming-spec.md §3.2]
- outputs: [edited doc files]
- acceptance:
  - `grep -rn '\$ <old-name>' docs/ README.md` zero hits for renamed L1 names;
    CHANGELOG historical entries verified per the core-docs criterion.
- size: one docs concern

### Stage APPS — real-edit repos + verify-only repos

#### Real edits: infra-plane (L1 app) and quant-research-engine (L2)

### Step app-infra-plane-rename — infra-plane L1 command surface
- id: app-infra-plane-rename
- stage: implementation
- title: Rename saved-*→list-*, remove saved-cofngis typo alias
- goal: Per naming-spec §3.3: `$ saved-services/-configs/-reports/-tokens/-entities`
  become `$ list-services/-configs/-reports/-tokens/-entities` canonical with old
  names as hidden aliases; `$ saved-cofngis` is HARD REMOVED (no alias); the five
  `reload-*` and five `purge-*` commands are unchanged. infra-plane registers at L1
  (`setters/L1CommandSetter.java:26-48`) and replaces `$ help` (frozen — untouched).
- depends_on: []  # app-local names; replaceCommand("$ help") target is frozen
- touches: [infra-plane/src/main/java/**/setters/L1CommandSetter.java,
  infra-plane/src/main/java/**/additional_modules/command/main/L1HelpCommand.java,
  infra-plane command classes embedding renamed names,
  infra-plane tests asserting names]
- inputs: [sections/rename-manifest.md, sections/naming-spec.md §3.3, §4,
  research/apps-commands.md §3.3, §6]
- outputs: [modified files]
- acceptance:
  - `mvn -B -ntp -f infra-plane/pom.xml clean verify` passes from repo root.
  - `grep -rn 'saved-cofngis' infra-plane/src/` → zero hits.
  - `L1HelpCommand` lists `[$ list-*]` canonical keys; `saved-*` absent from help.
- size: one repo concern; ATOMIC within repo (setter+help+tests together)

### Step app-infra-plane-docs — infra-plane docs
- id: app-infra-plane-docs
- stage: docs
- title: Update infra-plane docs/ for renamed commands
- goal: `docs/` pages + README referencing `saved-*` show `list-*` canonical names.
  `plan/core-alignment/**` is HISTORICAL — do not edit.
- depends_on: [app-infra-plane-rename]
- touches: [docs/**, README.md, CHANGELOG.md — only files containing renamed names]
- inputs: [research/rename-impact.md §2.3, sections/naming-spec.md §3.3]
- outputs: [edited doc files]
- acceptance:
  - `grep -rn 'saved-services\|saved-configs\|saved-reports\|saved-tokens\|saved-entities' docs/ README.md` → zero hits (hidden aliases still respond at runtime but are not documented as canonical).
  - CHANGELOG.md: historical release entries MAY retain old names as dated records; current/unreleased entry (if any) uses canonical names.
- size: one docs pass

### Step app-qre-rename — quant-research-engine L2 surface
- id: app-qre-rename
- stage: implementation
- title: Apply QRE renames: plural→singular remote-config/report, qre-modules-stats→modules-stats, alias demotion
- goal: Per naming-spec §3.7: `$ reload-remote-configs`→`$ reload-remote-config`,
  `$ remote-configs-stats`→`$ remote-config-stats`, `$ reload-remote-reports`→
  `$ reload-remote-report`, `$ remote-reports-stats`→`$ remote-report-stats`,
  `$ qre-modules-stats`→`$ modules-stats` — all old names become hidden aliases.
  `$ research-candidates`, `$ validate-candidate`, `$ inspect-positions` move from
  help-documented to hidden aliases. `L2HelpCommand` (39 literals) shows canonical
  only; `L2CommandSetter` (40 literals) registers canonical + hidden aliases.
  Embedded name strings updated: `NextGenCommandSupport.java:388` AND
  `RunRandomEntriesSimulationCommand.java:89,101`
  (`apps/quant-research-engine/quant-research-engine/src/main/java/io/github/dp3510/quant_research_engine/additional_modules/commands/processing/RunRandomEntriesSimulationCommand.java`
  — QRE repo, NOT feature-engine; it currently tells users to run the plural
  `[$ reload-remote-configs]`/`[$ reload-remote-reports]` which become aliases).
  Any other command class embedding plural names likewise.
- depends_on: []  # app-local names; replaceCommand("$ help") target frozen
- touches: [quant-research-engine/src/main/java/**/setters/L2CommandSetter.java,
  quant-research-engine/src/main/java/**/commands/main/L2HelpCommand.java,
  quant-research-engine/src/main/java/**/commands/** (embedded name strings incl.
  NextGenCommandSupport.java, RunRandomEntriesSimulationCommand.java),
  quant-research-engine/src/test/**]
- inputs: [sections/rename-manifest.md, sections/naming-spec.md §3.7, §4,
  research/rename-impact.md §2.3, research/apps-commands.md §3.3, §5]
- outputs: [modified files]
- acceptance:
  - `cd quant-research-engine/quant-research-engine && mvn -q clean compile` passes,
    then `mvn -B -ntp -f quant-research-engine/pom.xml clean verify` from repo root.
  - `grep -rn 'remote-configs\|remote-reports\|qre-modules-stats' quant-research-engine/src/main/java/` → zero hits outside `placeCommand` hidden-alias lines (each hit manually verified as an alias registration).
  - `L2HelpCommand` contains no `[$ reload-remote-configs]`/`[$ remote-configs-stats]`/`[$ qre-modules-stats]` keys.
- size: one repo concern; ATOMIC within repo

### Step app-qre-docs — quant-research-engine notes/docs/presets
- id: app-qre-docs
- stage: docs
- title: Update QRE notes/, docs/, presets/ for renamed commands
- goal: Current operational docs show canonical singular names. Files (from research
  §2.3): `notes/next-gen-qre/04-delivery/10-operational-instructions.md` (~42 refs),
  `notes/docs/05-usage/01-commands.md` (~28),
  `notes/next-gen-qre/03-upper-layers/05-terminal-commands.md` (~22),
  `notes/docs/05-usage/02-workflows.md` (~17), `presets/README.md` (~17),
  `notes/docs/07-troubleshooting.md` (~5), docs/, README. `plan/**` and dated
  historical `notes/` records are NOT rewritten (naming-spec §5) — implementer
  re-greps rather than trusting the counts.
- depends_on: [app-qre-rename]
- touches: [notes/docs/**, notes/next-gen-qre/04-delivery/10-operational-instructions.md,
  notes/next-gen-qre/03-upper-layers/05-terminal-commands.md, presets/**,
  docs/**, README.md, CHANGELOG.md — files containing renamed names only]
- inputs: [research/rename-impact.md §2.3, sections/naming-spec.md §3.7, §5]
- outputs: [edited doc files]
- acceptance:
  - `grep -rn 'reload-remote-configs\|remote-configs-stats\|reload-remote-reports\|remote-reports-stats\|qre-modules-stats' notes/ docs/ presets/ README.md` → zero hits in current operational docs (historical/dated entries verified per-file, not blanket-edited).
  - CHANGELOG.md: same historical-entry criterion as core-cmd-rename-docs.
- size: one docs concern (large but mechanical)

#### Verify-only: market-data-collector, runtime-market-data-collector, feature-engine

These three repos have ZERO renames per naming-spec §3.4/§3.5/§3.6 ("already
canonical"). Their steps are conformance verification only — expected outcome is
zero file changes; any discovered deviation is escalated, not silently fixed.

### Step app-mdc-verify — market-data-collector conformance check
- id: app-mdc-verify
- stage: tests
- title: VERIFY-ONLY — confirm MDC names already canonical, no edits
- goal: Prove `$ load-binance-{spot,usdm,coinm}-market-data`, `$ validate-integrity`,
  `$ reload-remote-config`, `$ remote-config-stats`, `$ reload-remote-report`,
  `$ remote-report-stats`, `$ help` registrations and help text already match
  naming-spec §3.4; docs consistent.
- depends_on: []
- touches: []  # verification only — NO file changes expected
- inputs: [sections/rename-manifest.md, sections/naming-spec.md §3.4,
  research/apps-commands.md §3.3]
- outputs: [verification note in STATUS.md; escalation if deviations found]
- acceptance:
  - `grep -n 'placeCommand\|replaceCommand' market-data-collector/src/main/java/**/L2CommandSetter.java` shows only §3.4 names.
  - `grep -rn 'remote-configs\|remote-reports' market-data-collector/src/ docs/` → zero hits.
  - `mvn -B -ntp -f market-data-collector/pom.xml clean verify` passes (no changes made).
- size: one verification pass

### Step app-rmdc-verify — runtime-market-data-collector conformance check
- id: app-rmdc-verify
- stage: tests
- title: VERIFY-ONLY — confirm RMDC names already canonical, no edits
- goal: Prove all 13 RMDC registrations (`runtime-*`, `collection-*`, `force-catch-up`,
  `apply-remote-config`, `flush-remote-report`, remote-config/report singular set,
  `$ help`) match naming-spec §3.5; docs consistent.
  REST coupling is a POLICY question only (naming-spec OQ-2, see `policy-gates`):
  no RMDC terminal names change → no endpoint rename is forced; `InfrastructureController`
  is NOT touched by this step.
- depends_on: []
- touches: []  # verification only — NO file changes expected
- inputs: [sections/rename-manifest.md, sections/naming-spec.md §3.5, §5 (OQ-2),
  research/rename-impact.md §2.5]
- outputs: [verification note in STATUS.md; escalation if deviations found]
- acceptance:
  - `grep -n 'placeCommand\|replaceCommand' runtime-market-data-collector/src/main/java/**/L2CommandSetter.java` shows only §3.5 names.
  - `grep -rn 'remote-configs\|remote-reports' runtime-market-data-collector/src/ docs/` → zero hits.
  - `mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify` passes.
- size: one verification pass

### Step app-fe-verify — feature-engine conformance check
- id: app-fe-verify
- stage: tests
- title: VERIFY-ONLY — confirm FE names already canonical incl. validator consistency
- goal: Prove FE's 10 registered names (`parse-binance-market-data`,
  `delete-parsed-features`, `strategies-stats`, `startup-stats`, `parallelism-stats`,
  remote-config/report singular set, `$ help`) match naming-spec §3.6 AND that the
  triplicated name lists stay consistent: `L2CommandSetter` (placedCommands map,
  placeCommand calls, `L2_COMMAND_KEYS` array) ↔ `L2StartupValidator`
  `REQUIRED_COMMANDS` (~:41-48) ↔ `L2StartupValidatorTest`/`TerminalRuntimeTest`
  expectations. FE embedded `[$ ...]` messages reference only unchanged names
  (`startup-stats`, `strategies-stats`, `reload-remote-config` singular) — the
  plural-name message fix belongs to QRE (`app-qre-rename`), NOT this repo.
- depends_on: []
- touches: []  # verification only — NO file changes expected
- inputs: [sections/rename-manifest.md, sections/naming-spec.md §3.6,
  research/rename-impact.md §2.2-2.3, research/apps-commands.md §3.3]
- outputs: [verification note in STATUS.md; escalation if deviations found]
- acceptance:
  - Name-set equality check: extract names from `L2CommandSetter`,
    `L2StartupValidator`, and the two test files; all three sets identical.
  - `grep -rn 'reload-remote-configs\|remote-configs-stats\|remote-reports-stats\|reload-remote-reports' feature-engine/src/` → zero hits.
  - `mvn -B -ntp -f feature-engine/pom.xml clean verify` passes.
- size: one verification pass

### Stage DECISIONS / GATES

The manifest already dispositions BDC (excluded, §3.8), hyperliquid (out of scope,
§3.10), console-controller (§3.9), and plan-only repos (§3.10: conform at
implementation time, no plan-doc rewrite now). What remains is recording user
ratification of the spec's open questions — including the RMDC REST-endpoint policy.

### Step policy-gates — Record user ratification of naming-spec OQ-1..OQ-6
- id: policy-gates
- stage: expl
- title: Approval-gate record: OQ dispositions incl. RMDC REST coupling policy
- goal: Before impl steps run, the user ratifies naming-spec §3 dispositions and
  answers OQ-1..OQ-6 (`naming-spec.md` §6). This step's deliverable is the recorded
  outcome in STATUS.md — specifically:
  - OQ-1: bare `$ stats` hidden alias kept or removed.
  - OQ-2: RMDC REST endpoint↔command-name coupling POLICY for future renames
    (no endpoint change now — explicit decision note, not implied work).
  - OQ-3: BDC exclusion confirmed (migration is a separate task).
  - OQ-4: `force-catch-up` kept as-is.
  - OQ-5: hard removals (`run-stats`, `src-stats`, `saved-cofngis`) confirmed.
  - OQ-6: per-repo publication approvals.
- depends_on: []  # runs at the approval gate, parallel with nothing else
- touches: [STATUS.md decision record]  # no code/doc files
- inputs: [sections/naming-spec.md §6, sections/rename-manifest.md]
- outputs: [ratified dispositions recorded in STATUS.md; naming-spec OQ answers updated if user overrides]
- acceptance:
  - STATUS.md contains an entry per OQ-1..OQ-6 with the user's answer.
  - Any answer that changes a §3 disposition triggers a naming-spec update BEFORE
    impl steps start.
- size: one gate record

### Stage VERIFY — cross-repo sweep

### Step final-verify-all — Cross-repo verification sweep
- id: final-verify-all
- stage: tests
- title: Run per-repo verify + ecosystem grep sweep
- goal: Every touched repo builds green; zero stale canonical-name violations remain
  outside historical `plan/`/dated-docs artifacts; verify-only repos confirmed
  zero-diff.
- depends_on: [core-cmd-rename-docs, sdk-rename-docs, ctl-rename-tests,
  app-infra-plane-docs, app-qre-docs, app-mdc-verify, app-rmdc-verify,
  app-fe-verify, policy-gates]
- touches: []  # verification only
- inputs: [sections/rename-manifest.md, sections/naming-spec.md, all prior outputs]
- outputs: [verification evidence appended to STATUS.md]
- acceptance: see §4 — all commands pass.
- size: one verification pass

---

## 2. Cross-repo orchestration

### 2.1 Plan-tree location and per-repo STATUS tracking

- The plan tree lives ONLY in the host repo:
  `/home/main/Projects/Repositories/own/sdks/core/plan/unified-command-surface/`.
  Do NOT create `plan/` trees in other repos — that would fork durable state
  (format contract: "never fork into competing plan documents").
- `STATUS.md` step table gains a `repo` column (values: `sdks/core`,
  `sdks/core-test-layer`, `sdks/infra-plane-integration-sdk`, `apps/infra-plane`,
  `apps/market-data-collector`, `apps/runtime-market-data-collector`,
  `apps/feature-engine`, `apps/quant-research-engine`, `cross-repo`).
- Each repo's implementer updates the SHARED `STATUS.md` (append step-state rows +
  verification evidence) at start/end of assignment — agents must be told the
  absolute path since their cwd is the target repo.
- Per-repo deviations: append to the shared deviation log with the repo named.

### 2.2 Build/verify commands per repo (from each repo's README/AGENTS.md)

| Repo | Verify command (from repo root) |
|---|---|
| sdks/core | `mvn -B -ntp -f core/pom.xml clean verify` (README:99); quick: `cd core && mvn test` |
| sdks/core-test-layer | `mvn -B -ntp -f core-test-layer/pom.xml clean verify` (README:10) |
| sdks/infra-plane-integration-sdk | `cd infra-plane-integration-sdk && mvn clean verify` (README ~:95; warnings-as-errors ON) |
| apps/infra-plane | `mvn -B -ntp -f infra-plane/pom.xml clean verify` (README:10) |
| apps/market-data-collector | `mvn -B -ntp -f market-data-collector/pom.xml clean verify` (README:10) |
| apps/runtime-market-data-collector | `mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify` (README:10) |
| apps/feature-engine | `mvn -B -ntp -f feature-engine/pom.xml clean verify` (README:10) |
| apps/quant-research-engine | `mvn -B -ntp -f quant-research-engine/pom.xml clean verify` (README:10); dev tests per AGENTS.md: `cd quant-research-engine/quant-research-engine && mvn -q clean compile && mvn -q dependency:build-classpath -Dmdep.outputFile=/tmp/qre-cp.txt && java -cp "target/classes:$(cat /tmp/qre-cp.txt)" io.github.dp3510.quant_research_engine.dev_tests.RunAllDevTests` |
| apps/binance-data-collector | NO changes this initiative (naming-spec §3.8/OQ-3) |

Downstream builds need `mvn install` of upstream snapshots first:
`core → core-test-layer/sdk → apps`. Command names are RUNTIME STRINGS (no
compile-time coupling), so app repos compile against any snapshot; ordering only
matters for which snapshot's TESTS/validators expect which names.

### 2.3 Ordering constraints and release train

- **Wave 0 (gate):** `policy-gates` — user ratifies naming-spec §3 + OQ-1..OQ-6.
  No impl before this.
- **Wave 1 (fully parallel):** `core-cmd-rename-impl`, `sdk-rename-impl`,
  `app-infra-plane-rename`, `app-qre-rename`, `app-mdc-verify`, `app-rmdc-verify`,
  `app-fe-verify`. All depends_on are `[]` — the frozen `$ help`/`$ all-stats`
  names mean NO app→core/sdk lockstep exists under the ratified manifest.
- **Wave 2:** `core-cmd-rename-tests` (after core impl), `sdk-rename-docs` (after
  sdk impl), `ctl-rename-tests` (after BOTH core and sdk impl — needs their
  `mvn install`ed snapshots), `app-infra-plane-docs`, `app-qre-docs`.
- **Wave 3:** `core-cmd-rename-docs` (after core tests), `final-verify-all`.

**Lockstep note (dormant hazard):** naming-spec §4.5 freezes `$ help`/`$ all-stats`,
so `replaceCommand` silent-no-op (risk R1) cannot trigger under the current
manifest. IF the user at the gate approves renaming either frozen name, the
same-train release rule revives: core + SDK + infra-plane + every L2 app must ship
updated `replaceCommand` targets in the SAME aligned snapshot train
(`1.5.1-beta-0X-SNAPSHOT` line); partial release = silently no-op overrides and
resurrected core help. This contingency is recorded, not planned as a step.

**Version bumps:** renames do NOT require version bumps for correctness (runtime
strings). Follow each repo's normal release cadence; if the aligned snapshot train
bumps for another reason, renames ride along. Core
`MainConfigurations.CORE_VERSION`/pom bump only if the train bumps — not required
by this initiative alone.

### 2.4 Publication plan (per repo — each is a separate user decision)

House rule: purpose branch per repo, NEVER `main`, commit split by concern,
push/merge only on explicit user request.

- **Branch:** recommend `impr/unified-command-surface` in EACH touched repo
  (initiative type `impr`); orchestrator confirms once with the user, then applies
  uniformly.
- **Commit split per repo** (ordered):
  1. `impl-<repo>-commands` — the atomic impl step (setter+help+validator+messages+
     tests that must move together).
  2. `tests-<repo>-commands` — separable test-only updates (core, sdk,
     core-test-layer); folded into commit 1 where atomicity demands.
  3. `docs-<repo>-commands` — docs/notes/README/CHANGELOG.
- **Repos with real changes:** sdks/core, sdks/infra-plane-integration-sdk,
  sdks/core-test-layer, apps/infra-plane, apps/quant-research-engine.
- **Verify-only repos get NO branch/commits:** market-data-collector,
  runtime-market-data-collector, feature-engine (zero-diff expected; their only
  artifact is the STATUS.md verification note).
- **Excluded entirely:** binance-data-collector (legacy API, §3.8),
  hyperliquid-order-execution (dead command, §3.10), console-controller (own
  shell), orch, network-controller, order-execution-clients-messenger-tlg,
  runtime-decision-engine, runtime-exchanges-order-messenger,
  runtime-feature-engine (plan-only — conform at implementation time per §3.10),
  other/*, docker-images.
- **Push points:** `git push origin <branch>` per repo only after that repo's
  commits pass review AND `mvn verify` is green. Merge to `main`/release ONLY on
  explicit user request per repo — the user decides each repo independently
  (OQ-6).
- **Plan-tree commit:** `sdks/core` `plan/unified-command-surface/**` artifacts may
  be committed to sdks/core `dev` as a docs/planning commit separate from code —
  user decides.

### 2.5 Pending orchestrator task — PLAN.md assembly

`PLAN.md` is still a 5-line `STATUS: INTAKE` stub. Before the approval gate it must
be assembled with all 14 contract-required sections (plan-format.md), integrating
`naming-spec.md`, `rename-manifest.md`, `execution-plan.md`, and the three research
files. This is an ORCHESTRATOR task, not a planner step — flagged here so it is not
lost (critic F6).

---

## 3. Risk register

| # | Risk | Evidence | Mitigation in plan |
|---|---|---|---|
| R1 | `replaceCommand` silent no-op: `Map.replace` does nothing if key absent. Dormant under current manifest (`$ help`/`$ all-stats` frozen, §4.5); revives only if user un-freezes them at the gate. | `Terminal.java:115`; naming-spec §4.5 | Contingency documented in §2.3; `policy-gates` records the decision; if unfrozen, same-train release rule applies. |
| R2 | `placeCommand` = `putIfAbsent`: first registration wins; alias must be registered in same setter AFTER canonical; adding new name without removing old primary leaves old name winning. | `Terminal.java:107`; naming-spec §4.1 | Manifest specifies primary vs alias per name; impl acceptance greps registration lines; aliases added in same setter as primary. |
| R3 | FE `L2StartupValidator` `REQUIRED_COMMANDS` (~:41-48) + `L2CommandSetter` triplicated lists — partial edit = startup failure or drift. FE has NO renames this task, but the triplication remains a latent hazard for FUTURE renames. | naming-spec §3.6, §5; research/rename-impact.md §2.2-2.3 | `app-fe-verify` checks setter↔validator↔test name-set equality NOW (zero-diff baseline); future renames inherit the atomicity rule. |
| R4 | RMDC REST endpoints mirror command names (`InfrastructureController.java:43-99`) with permission strings embedding paths. No RMDC names change → no endpoint rename forced; coupling POLICY for future renames is OQ-2. | research/rename-impact.md §2.5; naming-spec §3.5, §5 | Explicit decision note in `policy-gates` (OQ-2); `app-rmdc-verify` does NOT touch the controller. |
| R5 | Name strings embedded in messages telling users which command to run. Real cases this task: core `EditEnvironmentVariableCommand.java:102` (`[$ rebuild-conf]`→`rebuild-config`), QRE `NextGenCommandSupport.java:388` + `RunRandomEntriesSimulationCommand.java:89,101` (plural→singular). | research/core-sdk-commands.md §6; research/rename-impact.md §2.3; naming-spec §3.1, §3.7 | Covered in `core-cmd-rename-impl` and `app-qre-rename` touches/acceptance; FE phantom-file misattribution corrected (file is in QRE). |
| R6 | BDC legacy API (`all-status`, no `$`, deprecated `Command_Int`) — "rename" would be an API migration; excluded per naming-spec §3.8. | naming-spec §3.8, §5; research/apps-commands.md §3.3 | No BDC step exists; `policy-gates` records OQ-3 confirmation. |
| R7 | Semantic collisions resolved by spec: `runtime-stats` (core snapshot) vs `runtime-status` (RMDC live) — kept distinct via §1.3 suffix rule; `src-stats`/`run-stats`/`saved-cofngis` hard-removed as misleading. | naming-spec §1.3, §2, §3.1, §3.3 | Dispositions already in manifest; impl steps implement them literally. |
| R8 | QRE plural→singular is the largest single-repo rename (~5 names + aliases demotion + ~150 doc refs). Wrong spelling left anywhere = inconsistent operator surface. | naming-spec §3.7; research/rename-impact.md §2.4 | `app-qre-rename` + `app-qre-docs` enforce singular; grep acceptance covers src/, notes/, docs/, presets/. |
| R9 | Core test-coverage gap: `Command_SetterTest` name array omits 5 registered names — a rename could pass tests while a name is unregistered. | research/core-sdk-commands.md §8; research/rename-impact.md §2.2 | `ctl-rename-tests` updates the array to the full post-rename registered set (naming-spec §3.1/§3.2); `run-stats` correctly excluded (removed). |
| R10 | Docs in `plan/**` are historical records — blanket edits would rewrite history. | naming-spec §5; research/rename-impact.md §3 | All docs steps scope touches to `docs/`, `notes/docs/`, `notes/next-gen-qre/` current docs, `presets/`, `README`, `CHANGELOG`; `plan/**` excluded everywhere; dated notes verified per-file. |
| R11 | Orchestrator/ops muscle memory typing old `$` commands — hidden aliases mitigate for renamed names; hard-removed names (`run-stats`, `src-stats`, `saved-cofngis`) will hard-fail with "does not exist" WARNING. | research/rename-impact.md §4 | Accepted per naming-spec §4.3 (misleading names deliberately not aliased); release notes should mention removals (docs steps). |
| R12 | Multi-repo STATUS contention: parallel agents editing shared `STATUS.md` could conflict. | §2.1 | Orchestrator serializes STATUS updates or assigns one integration agent per wave; step rows are append-friendly. |
| R13 | Verify-only steps could mask a real deviation if the implementer "fixes" names instead of escalating — scope creep into already-canonical repos. | critic r1 F2 | `app-mdc-verify`/`app-rmdc-verify`/`app-fe-verify` have `touches: []` and acceptance = zero-diff + escalation path; any needed edit becomes a new step after review. |

---

## 4. Verification strategy

### 4.1 Per-repo build/test (exact commands — see §2.2 table)

Run `clean verify` per touched repo AFTER `mvn install` of any upstream snapshot it
depends on. Targeted tests during impl:

- sdks/core: `cd core && mvn test -Dtest='TerminalTest,TerminalCommandControllerTest,OutputTest,TerminalSessionCaptureControllerTest,FileLoggingIntegrationTest,CoreVersionTest'`
- sdks/core-test-layer: `mvn -B -ntp -f core-test-layer/pom.xml clean verify`
- sdks/infra-plane-integration-sdk: `cd infra-plane-integration-sdk && mvn clean verify` (warnings-as-errors)
- apps/infra-plane: `mvn -B -ntp -f infra-plane/pom.xml clean verify`
- apps/quant-research-engine: verify + dev-test runners per AGENTS.md (`RunAllDevTests`, `RunPrototypeDevTests`)
- verify-only repos: same `clean verify` commands, expected zero-diff.

### 4.2 Grep-based acceptance (run from each repo root after impl+docs)

For every renamed `<old>` → `<new>` in naming-spec §3:

```bash
# no stale OLD name outside historical plan//dated-docs artifacts
grep -rn '\$ <old-name>' --include='*.java' --include='*.md' . | grep -v '/plan/'
# expect: zero hits, OR only intentional hidden-alias placeCommand lines —
#         review each hit manually

# QRE singular enforcement (if applicable)
grep -rn 'remote-configs\|remote-reports\|qre-modules-stats' src/ notes/ docs/ presets/

# infra-plane typo alias fully gone
grep -rn 'saved-cofngis' .

# core: every replaceCommand target still resolvable (frozen names only today)
grep -rn 'replaceCommand' /home/main/Projects/Repositories/own/sdks/*/src/main /home/main/Projects/Repositories/own/apps/*/src/main
```

### 4.3 Help-output smoke checks

- Unit-level: help-command tests where they exist (e.g. FE `TerminalRuntimeTest`
  asserts help contents — verify-only repo, must already pass) cover help text.
- Runtime-level (manual, recommended for core + one L2 app): start the app, run
  `$ help`, confirm canonical names render and no `[$ <old-name>]` appears; type an
  old renamed name and confirm the hidden alias still works; type a hard-removed
  name (`run-stats`, `src-stats`, `saved-cofngis`) and confirm the expected
  "does not exist" WARNING. Manual checklist recorded in STATUS.md verification
  log — no automated interactive-terminal harness exists in these repos.

### 4.4 Final sweep (`final-verify-all`)

1. All per-repo `clean verify` green (commands above).
2. Ecosystem grep: zero stale `$ <old-name>` hits outside `plan/**`, dated docs,
   and intentional alias registrations.
3. Verify-only repos: `git status` clean (zero-diff confirmed).
4. Evidence appended to `STATUS.md` verification log (command, date, result).

---

## 5. Open questions carried to approval gate

All are naming-spec §6 OQ-1..OQ-6, ratified via `policy-gates`:

1. **OQ-1** — bare `$ stats` alias: keep hidden (spec default) or remove.
2. **OQ-2** — RMDC REST endpoint↔command-name coupling policy for FUTURE renames
   (no endpoint change now).
3. **OQ-3** — BDC exclusion confirmed (legacy API migration is a separate task).
4. **OQ-4** — `force-catch-up` kept as-is.
5. **OQ-5** — hard removals `run-stats`/`src-stats`/`saved-cofngis` confirmed.
6. **OQ-6** — per-repo publication approvals + branch name
   (`impr/unified-command-surface` proposed).

Plus the orchestrator-side pending item: **PLAN.md assembly** (14 contract sections)
before the approval gate (§2.5).
