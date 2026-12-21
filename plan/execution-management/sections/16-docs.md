# Section 16 — Documentation overhaul: docs/1.5.0 → docs/2.0.0

- Initiative: execution-management
- Scope: `/home/main/Projects/Repositories/own/sdks/core/docs/` (core repo only; SDK docs covered by SDK-08 in `15-sdk-integration.md`)
- Status: DRAFT (planning)

## 1. Requirements encoded

- Req 8/15: keep only actual docs; directory name = core version → `docs/2.0.0/` (delete `docs/1.5.0/` once content is migrated/rewritten).
- Addendum 2: docs mandatory — every feature explained in crystal-clear detail, many usage examples.
- Req 5 (perf-module): ALL configurable values enumerated.
- Req 16/19: perf-module config model — app-level env/module config + per-workload runtime config.
- Req 18: command-naming convention TABLE inside the repo.
- Req 13: MESSAGE→progress convention documented.
- Req 10–12: network adapter own dir, typed exceptions, detailed errors — documented.
- Execution framework (EXE-01..EXE-17, sections 04–06): workload/task/subtask/cycle contracts, config resolution, batch/multi-task/data strategies, cancellation via IS_APP_ACTIVE — all need consumer-facing docs with examples.
- Logging restructure (LOG-01..LOG-07 + AUD-01..AUD-03, sections 10–12): new log tree, `tasks/` per-task logs, per-task perf file, two audit commands — documented.

## 2. Existing docs/1.5.0 layout (the convention to mirror)

```text
docs/1.5.0/
├── README.md                  # docs index
├── getting-started.md
├── migration.md               # version-to-version migration guide
├── known-issues.md
├── platform-support.md
├── architecture/README.md
├── arguments/<group>/<ENV_VAR>.md   # one file per env var, grouped by module
├── components/<Class>.md            # one file per public component
├── integration/{README,lx-layers,modules,interfaces,docker-java-21}.md
├── terminal/README.md
└── usage/{README,configuration,logging-and-diagnostics,output-and-modules,terminal}.md
```

Doc style observed: per-component markdown, per-env-var one-pagers, grouped argument dirs named after modules (`main`, `debugging`, `file-logging`, `network`, `vault`, `secrets`, `performance`, `clients`). The 2.0.0 tree keeps this shape and adds feature areas.

## 3. Proposed docs/2.0.0 structure

```text
docs/2.0.0/
├── README.md                     # index of the whole tree (rewrite)
├── getting-started.md            # updated for 2.0.0 bootstrap + module orientation
├── migration.md                  # NEW primary artifact: 1.5.x → 2.0.0 breaking-change guide
│                                 #   (rename table, removed APIs, env var renames, command renames)
├── known-issues.md               # refreshed
├── platform-support.md           # refreshed
├── conventions/
│   ├── README.md
│   ├── module-orientation.md     # role interfaces, Module suffix, registers, fixed root,
│   │                             #   how a consumer builds/replaces modules
│   └── coding-style-pointer.md   # link to STYLE_GUIDE.md (no duplication)
│   # NOTE (critic round 1): the command-naming convention TABLE is NOT here — it is owned
│   # by NMT-01 at docs/2.0.0/conventions/command-naming.md (sections/14); the progress-vs-MESSAGE
│   # convention page is owned by CNV-01 at docs/2.0.0/usage/progress-and-messages.md
│   # (sections/13). DOC-03 references both; it does not duplicate them.
├── architecture/README.md        # updated: new `core` root dir, registers, layer diagram
├── execution/                    # NEW — execution management framework
│   ├── README.md                 # concepts: workload → task → subtask → cycle
│   ├── contracts.md              # Lx*Int role contracts a consumer implements
│   ├── configuration.md          # hierarchical config resolution
│   │                             #   (task > workload > app/module > global defaults),
│   │                             #   env/module sources, per-workload runtime config
│   ├── batch-and-data-strategies.md
│   ├── multi-task-and-cancellation.md  # IS_APP_ACTIVE semantics, cooperative cancel,
│   │                                   #   drain/quiesce behavior
│   ├── observability.md          # per-task progress bars, per-task logs,
│   │                             #   per-task perf-consumption file, metrics surfaces
│   └── examples/
│       ├── minimal-workload.md
│       ├── batched-workload.md
│       ├── multi-task-workload.md
│       └── cancelling-workload.md
├── performance/                  # NEW — perf-module (distinct from tools/performance monitor)
│   ├── README.md                 # policies, memory management, GC monitoring,
│   │                             #   adaptive optimization overview
│   ├── configuration.md          # EVERY configurable value enumerated:
│   │                             #   app-level env/module keys + per-workload runtime keys,
│   │                             #   types, defaults, valid ranges
│   ├── cpu-and-threads.md
│   ├── memory-and-gc.md
│   └── examples/                 # env config example + per-workload override example
├── logging/                      # NEW section documenting the new tree (or fold into usage/)
│   ├── README.md                 # directory layout: run-app-session / date-session-
│   │                             #   2026.12.15-01 / in-progress name / per-type files /
│   │                             #   tasks/ / terminal log
│   ├── file-logging.md           # FileLoggingModule env vars (renamed FILE_LOGGING_*)
│   ├── per-task-logs.md          # tasks/ dir contract: naming, rotation, retention
│   └── audit.md                  # the TWO audit commands: list-then-audit workflow,
│                                 #   what the list shows (root auditable session dirs only)
├── network/                      # NEW — or extend arguments/network + components
│   ├── README.md                 # HttpRequestSenderModule own dir, typed exceptions
│   │                             #   (connect timeout, read timeout, SSL/TLS, DNS,
│   │                             #   protocol, interruption), detailed ProcessingResult errors
│   └── error-model.md            # stage/cause taxonomy consumers should expect
├── arguments/<group>/<ENV_VAR>.md  # regenerated for renamed env vars:
│                                 #   main/ (MODULE_* names TBD), modules/, debugging/,
│                                 #   file-logging/, network/, vault/, secrets/,
│                                 #   performance/ (perf-module keys), execution/ (EXE_* keys)
├── components/<Class>Module.md     # one file per public component, renamed classes
├── integration/{README,lx-layers,modules,interfaces,docker-java-21}.md  # updated
├── terminal/README.md              # updated command list + naming convention link
└── usage/{README,configuration,logging-and-diagnostics,output-and-modules,terminal,
          execution-quickstart,performance-tuning}.md
```

Naming note: component files follow final class names (`XModule.md`); if a class keeps a non-Module name (interfaces, enums, `ProcessingResult`), file keeps that name. Env-var file names = final env var names (all renamed per req 6 — the arguments tree is regenerated, not copied).

## 4. Content requirements per doc area

### 4.1 `migration.md` (highest-risk doc — breaking release)
- Rename table: every renamed package/class/env-var/command with old→new.
- Removed APIs list (no backward compat).
- Step-by-step consumer migration checklist.
- Explicit "no backward compatibility" statement per req 24.

### 4.2 `execution/` (gated on EXE-14 integration validation)
- Contracts: exact interface names/signatures from built code.
- Config resolution: the precedence chain and HOW to supply each level (env vars, module config objects, per-workload runtime overrides) — must match implemented resolver exactly.
- Batch/multi-task/data strategies: each strategy's contract + when to use.
- Cancellation: IS_APP_ACTIVE polling semantics, what a workload MUST do to cancel cooperatively, what core guarantees.
- Examples: 4 runnable-shaped examples (define workload → configure → submit → cancel → read stats), each complete enough to paste into a consumer `L2AppStarter`.

### 4.3 `performance/` (feature pages gated on PERF-11; scaffolding/index = DOC-05)
- Enumerate EVERY configurable: name, env var or runtime key, type, default, allowed values/range, scope (app vs workload). No "etc." — the user demanded all values.
- Distinguish perf-module (policies/config) from `tools/performance` PerformanceMonitor (VM stats display) — cross-link, don't conflate.

### 4.4 `logging/` + audit (gated on LOG-07 + AUD-03)
- Exact directory tree with a real annotated example (`root/run-app-session/date-session-2026.12.15-01/…` incl. in-progress name while running).
- Per-task file naming/rotation contract.
- Audit two-command workflow with example session listing output.

### 4.5 Command-naming convention (req 18) — OWNED BY NMT-01
Canonical doc: `docs/2.0.0/conventions/command-naming.md` (sections/14). DOC-03/08 only link and cross-check it.

### 4.6 Progress-vs-MESSAGE convention (req 13) — OWNED BY CNV-01
Canonical doc: `docs/2.0.0/usage/progress-and-messages.md` (sections/13). DOC-03/08 only link and cross-check it.

### 4.7 `network/` (depends on NET-01..NET-04)
- Own dir location, sender contract, typed exception taxonomy, how `ProcessingResult` errors identify failure stage — with an example error payload.

### 4.8 `components/`, `arguments/`, `usage/`, `integration/`, `terminal/`, `getting-started.md`, `known-issues.md`, `platform-support.md`, `architecture/README.md`
- Regenerated/updated for renamed classes, new root dir, registers, new commands (execution-stats, audit pair, perf stats), new env vars. Only actual docs kept — stale version trees removed.

## 5. Step decomposition

### Step DOC-01 — Create docs/2.0.0 skeleton and migrate surviving docs
- id: DOC-01
- stage: docs
- title: Scaffold docs/2.0.0 and port still-valid 1.5.0 content
- goal: `docs/2.0.0/` exists with README index, `conventions/`, `execution/`, `performance/`, `logging/`, `network/` dirs; still-valid pages (platform-support, integration/docker, terminal basics) copied and marked for update; `docs/1.5.0/` still present until DOC-10.
- depends_on: [REN-07] — REN-07 performs the `docs/1.5.0`→`docs/2.0.0` git mv onto the same path this step scaffolds into; DOC-01 must run AFTER it so the ported tree lands inside the renamed dir, not a parallel one (critic sizing B2)
- touches: [`docs/2.0.0/**` (new dirs + ported pages only; REN-07 owns the git mv itself)]
- inputs: [docs/1.5.0 tree, this section]
- outputs: [skeleton + ported pages]
- acceptance: directory tree matches §3; every file has a TODO-free or explicitly-marked-draft status noted in STATUS.md.
- size: one docs tree scaffold

### Step DOC-02 — Migration guide 1.5.x → 2.0.0
- id: DOC-02
- stage: docs
- title: Write migration.md rename/breaking-change guide
- goal: Complete old→new tables for packages, classes, env vars, commands; removed-API list; consumer checklist.
- depends_on: [REN-08, FND-10, NMT-01] — rename + module-orientation verification and the final command-name table must be DONE so old→new mappings are accurate
- touches: [`docs/2.0.0/migration.md`]
- inputs: [final renamed codebase, §3 inventory approach]
- outputs: [migration.md]
- acceptance: every renamed symbol in the codebase appears in the table (verified by grep cross-check); examples for env var and command renames.
- size: one document

### Step DOC-03 — Module-orientation + conventions docs
- id: DOC-03
- stage: docs
- title: Write module-orientation conventions docs and cross-link sibling-owned convention pages
- goal: `module-orientation.md` (role interfaces, Module suffix, registers, fixed root, how consumers compose), `coding-style-pointer.md`, `conventions/README.md` index, `architecture/README.md` update. The command-naming table is owned by **NMT-01** (`docs/2.0.0/conventions/command-naming.md`, sections/14) and the progress-vs-MESSAGE page by **CNV-01** (`docs/2.0.0/usage/progress-and-messages.md`, sections/13) — DOC-03 links to both from the conventions index and verifies they exist; it does NOT author them (critic sizing B5).
- depends_on: [FND-10, NMT-01, CNV-01]
- touches: [`docs/2.0.0/conventions/**`, `docs/2.0.0/architecture/README.md`]
- inputs: [final interfaces/registers/root layout]
- outputs: [4 convention docs + architecture update]
- acceptance: command-naming page (NMT-01) covers every built-in `$` command in final code and is linked; progress convention page (CNV-01) names the exact API entry points and is linked.
- size: one doc group

### Step DOC-04 — Execution framework docs + examples
- id: DOC-04
- stage: docs
- title: Write execution/ documentation with consumer examples
- goal: All files under `execution/` per §4.2 — contracts, config resolution, strategies, cancellation, observability, 4 examples.
- depends_on: [EXE-14] — execution integration validation must pass so docs describe verified behavior
- touches: [`docs/2.0.0/execution/**`, `docs/2.0.0/usage/execution-quickstart.md`]
- inputs: [final execution API surface]
- outputs: [execution doc set]
- acceptance: examples compile-shape-check against real signatures (implementer verifies against source, not memory); every public execution contract has a doc entry; configurable values enumerated like perf.
- size: one feature doc set — if too large for one session, split DOC-04a (concepts+contracts+config) / DOC-04b (strategies+cancellation+examples) at execution time.

### Step DOC-05 — perf-module docs
- id: DOC-05
- stage: docs
- title: Scaffold performance/ doc area and index (feature pages owned by PERF-11)
- goal: Create `docs/2.0.0/performance/` scaffolding + README index + `usage/performance-tuning.md` + `arguments/performance/` env-var pages enumerating every configurable. **Ownership split (critic sizing B6): PERF-11 owns the `docs/2.0.0/performance/**` FEATURE pages** (cpu-and-threads, memory-and-gc, configuration detail, examples per sections/07–09); DOC-05 owns scaffolding/index/arguments enumeration only and links to PERF-11's pages.
- depends_on: [PERF-11, REN-07] — PERF-11 must produce the feature pages DOC-05 indexes; REN-07 owns the docs/2.0.0 dir existence
- touches: [`docs/2.0.0/performance/README.md` (index only), `docs/2.0.0/usage/performance-tuning.md`, `docs/2.0.0/arguments/performance/**`]
- inputs: [final perf-module config surface]
- outputs: [perf doc set + env-var pages]
- acceptance: zero undocumented perf config keys (cross-checked against PERF-01..PERF-10 module config fields); `performance/` feature pages present via PERF-11 and linked from the index.
- size: one feature doc set

### Step DOC-06 — Logging tree + audit commands docs
- id: DOC-06
- stage: docs
- title: Document new log tree, per-task logs, audit command pair
- goal: `logging/` doc set per §4.4; updated `usage/logging-and-diagnostics.md`; `arguments/file-logging/` regenerated for renamed env vars.
- depends_on: [LOG-07, AUD-03] — sibling-owned task-logging and audit docs must exist so DOC-06's logging/ set cross-links final content
- touches: [`docs/2.0.0/logging/**`, `docs/2.0.0/usage/logging-and-diagnostics.md`, `docs/2.0.0/arguments/file-logging/**`]
- inputs: [final FileLoggingModule + audit command implementation]
- outputs: [logging doc set]
- acceptance: documented tree matches implemented paths exactly (spot-check against FileLoggingModule constants); both audit commands documented with example session list.
- size: one doc set

### Step DOC-07 — Network adapter docs
- id: DOC-07
- stage: docs
- title: Document tools/network adapter, typed exceptions, error model
- goal: `network/` doc set per §4.7; updated `components/HttpRequestSender*.md` (renamed), `arguments/network/**` regenerated.
- depends_on: [NET-03] — NET-03 lands detailed errors + progress wiring + initial docs; NET-04 verification may still be running
- touches: [`docs/2.0.0/network/**`, `docs/2.0.0/components/**`, `docs/2.0.0/arguments/network/**`]
- NOTE: NET-03 already produces `docs/2.0.0/components/NetworkRequestSender.md`; DOC-07 owns the `network/` narrative set and reconciles/extends component + arguments pages — verify no duplication.
- inputs: [final network adapter implementation]
- outputs: [network doc set]
- acceptance: exception taxonomy in docs == exception types actually caught; example error payload matches ProcessingResult format.
- size: one doc set

### Step DOC-08 — Regenerate arguments/, components/, integration/, terminal/, usage/ for renamed surface
- id: DOC-08
- stage: docs
- title: Sweep all remaining doc areas for renamed symbols
- goal: Every `arguments/**` env-var page matches final env names; every `components/**` page matches final class names (Module suffix); `integration/interfaces.md` + `lx-layers.md` + `modules.md` reflect role contracts/registers; `terminal/README.md` lists final commands; `getting-started.md`, `known-issues.md`, `platform-support.md`, top `README.md` updated.
- depends_on: [DOC-02, DOC-03, DOC-04, DOC-05, DOC-06, DOC-07] — the sweep runs only after every feature doc set exists so it reconciles against final content (critic sizing B2)
- touches: [`docs/2.0.0/arguments/**`, `components/**`, `integration/**`, `terminal/**`, `usage/**`, root .md files`]
- inputs: [final codebase, prior DOC outputs]
- outputs: [fully consistent 2.0.0 tree]
- acceptance: grep for old names (`Configurations`, old env vars, old command names, `tools.other.HttpRequestSender`, `core.configs`) across docs/2.0.0 returns zero hits outside migration.md's old→new table; every `docs/2.0.0/**/*.md` file is reachable from `docs/2.0.0/README.md` index.
- size: one sweep across remaining docs

### Step DOC-09 — Remove docs/1.5.0 and fix repo-wide references
- id: DOC-09
- stage: docs
- title: Delete stale docs tree and update references
- goal: `docs/1.5.0/` removed; README.md, RELEASING.md, STYLE_GUIDE.md, plan trees, and any code comments referencing `docs/1.5.0` updated to `docs/2.0.0`.
- depends_on: [DOC-08]
- touches: [`docs/1.5.0/**` (delete), `README.md`, `RELEASING.md`, `STYLE_GUIDE.md`, `plan/**` references]
- inputs: [DOC-08 complete tree]
- outputs: [single docs version tree]
- acceptance: `find docs -maxdepth 1 -type d` shows only `2.0.0`; repo-wide grep for `docs/1.5.0` outside git history returns zero.
- size: one cleanup concern

### Step DOC-10 — Docs verification pass
- id: DOC-10
- stage: docs
- title: Link and consistency check of docs/2.0.0
- goal: All internal markdown links resolve; index README lists every file; no orphan pages; env-var pages match builders' `Parse.toX` calls.
- depends_on: [DOC-09]
- touches: [`docs/2.0.0/**` (fixes only)]
- inputs: [DOC-09 tree]
- outputs: [verified docs]
- acceptance: scripted link check (e.g. `find docs/2.0.0 -name '*.md'` + relative-link resolution) passes; spot-check 5 env-var pages against builder code.
- size: one review pass

## 6. Sequencing

DOC-01 runs AFTER REN-07 (which owns the docs/1.5.0→2.0.0 git mv). DOC-02 gates on REN-08+FND-10+NMT-01; DOC-03 on FND-10+NMT-01+CNV-01; DOC-04 on EXE-14; DOC-05 on PERF-11; DOC-06 on LOG-07+AUD-03; DOC-07 on NET-03. DOC-08 sweeps after DOC-02..07; DOC-09/10 close. Docs steps do not block `mvn verify` (docs aren't compiled) but SHOULD land before the docs commit in publication (see §17 plan).

## 7. Open questions

- **OQ-DOC-1**: Whether `logging/` stays a top-level dir or folds into `usage/` — proposed top-level for visibility; confirm at review.
- **OQ-DOC-2**: javadoc/JAR docs (`mvn javadoc`) consistency — out of scope unless release profile requires; flag to orchestrator.
- **OQ-DOC-3**: Whether SDK docs get the same treatment depth — deferred to SDK-08.
