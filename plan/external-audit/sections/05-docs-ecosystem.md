# 05 — Documentation ecosystem program (roadmap B: "Documentation Engineering and Developer Experience")

Source: user-merged roadmap document B (2026-12-15). Requirements: comprehensive docs hierarchy (architecture/, core/, api/, guides/, operations/, testing/, reference/, development/), docs README index + reading order, per-subsystem docs on a standard template, Mermaid diagrams (architecture/lifecycle/execution/memory/module/network/ops), JavaDoc sync for public API, configuration reference with real defaults, feature→documentation traceability, automated markdown/link/Mermaid validation + doc CI stage, onboarding path, versioning discipline. Rules: Markdown canonical, no invented behavior, verify against source, don't mass-produce superficial files, phased P0 audit → P6 maintenance.

## CRITICAL overlap map (verified against sibling initiatives — do NOT duplicate)

`plan/execution-management/` is APPROVED-EXECUTING and owns the **entire `docs/2.0.0/` rewrite**:

| Roadmap-B deliverable | Coverage | Owner |
|---|---|---|
| docs/2.0.0 tree, README index, migration from 1.5.0 | `docs/2.0.0/{architecture,arguments,components,conventions,execution,integration,logging,network,performance,terminal,usage}` scaffold + port | execution-management `sections/16-docs.md` steps DOC-01..DOC-10 |
| Execution framework consumer docs + examples | execution/, performance/, logging/ pages | execution-management DOC-04..07 (sections 04–11 outputs) |
| perf-module + memory/GC + adaptive docs | performance/ pages | execution-management sections 07–09 doc steps |
| Log-session restructure + task logging + audit commands docs | logging/ + commands docs | execution-management sections 10–12 doc steps |
| Progress-vs-MESSAGE convention, command-naming table | conventions/ + usage/ pages | execution-management CNV-01/NMT-01 (sections 13–14) |
| SDK-side docs | SDK repo docs | execution-management SDK-08 (section 15) |
| Release/verification docs | — | execution-management section 17 |
| Progress-bar nesting docs | TerminalProgress.md | nested-progress-bars CORE-08 (DONE) |
| Audit-driven behavior-change docs | docs/2.0.0 updates for fix-* changes | **this initiative's fix-12** (already scoped) |

**Genuinely NEW work for this program** (not owned elsewhere): the *extended* hierarchy beyond `docs/2.0.0/` (api/, guides/, operations/, testing/, reference/, development/), JavaDoc-sync discipline for the 83+11 public interfaces (owned by doc-03), Mermaid diagram set, configuration reference consolidating real defaults, feature→doc traceability (consumes mat-02/mat-04), doc-validation CI stage, onboarding path, and the P6 maintenance process. doc-* steps below are scoped to exactly that — they reference execution-management outputs as inputs, never re-author their pages.

**Sequencing constraint:** doc-* content steps that touch `docs/2.0.0/` must run AFTER execution-management's DOC-* steps land (or coordinate file ownership explicitly) — the docs tree is being rewritten concurrently on branch `2.0.0-beta-01`; this initiative publishes on `dev`. Dependency recorded per step.

---

### Step doc-01 — Documentation inventory & gap audit (P0)
- id: doc-01
- stage: expl
- title: Audit the current docs ecosystem and produce the gap inventory
- goal: A verified inventory of what docs exist (docs/2.0.0 current state + execution-management's in-flight DOC-* outputs + README/CONTRIBUTING/CHANGELOG/RELEASING/SECURITY at repo root), mapped against the roadmap-B required coverage areas.
- depends_on: []
- touches: [plan/external-audit/research/docs-inventory.md (new artifact)]
- inputs: [docs/2.0.0/** tree, plan/execution-management/sections/16-docs.md + sections 07–15 doc steps, repo-root md files, mat-02 feature inventory (when available — may run with placeholder and be refined)]
- outputs: [docs-inventory.md — per-subsystem coverage status: documented-by-execution-management / documented-elsewhere / gap / stale]
- acceptance:
  - Every docs/2.0.0 subdirectory and every major subsystem (execution, perf, memory/GC, network, secrets, terminal, module registry, bootstrap/lifecycle, progress, logging) has an explicit coverage verdict with owner reference.
  - No doc content is authored in this step — audit only.
- size: one research artifact
- backward-compat impact: none.

### Step doc-02 — Information architecture decision + doc template (P1) — D24 RESOLVED (b): full top-level split
- id: doc-02
- stage: docs
- title: Decide the extended docs hierarchy and fix the per-subsystem template
- goal: Resolve how roadmap-B's extended hierarchy (api/, guides/, operations/, testing/, reference/, development/) coexists with `docs/2.0.0/` (versioned subtree vs top-level split), and define the standard template every subsystem page follows (purpose, config knobs with real defaults, usage examples, diagrams, related links, last-verified version).
- depends_on: [doc-01, mat-02] — D24 RESOLVED 2026-16: option (b) full top-level docs/{architecture,core,api,guides,operations,testing,reference,development}/ + docs/2.0.0 migration in scope
- touches: [plan/external-audit/sections/05-docs-ecosystem.md (record outcome), docs/README.md + docs/DOCUMENTATION_STANDARDS.md + template (new), migration map for docs/2.0.0 content]
- inputs: [doc-01 inventory, mat-02 feature inventory, execution-management section 16 proposed structure]
- outputs: [recorded IA decision + template spec; docs index skeleton if D24 approves structure]
- acceptance:
  - D24 RESOLVED (b) 2026-12-16 — doc-02 now designs the concrete top-level tree, the docs/2.0.0 migration map (which pages move where, what stays versioned), and the per-subsystem template; record outcome in this section file and PLAN.md §13.
  - Template includes mandatory fields: real config defaults (verified against `modules/*Module.java` + `builders/env/*`), ProcessingResult/error-behavior notes where relevant, link to source package.
- size: one decision record + template spec
- backward-compat impact: **decision-gated** — docs restructuring is content-only (no API impact) but affects every downstream doc step; wrong IA chosen now = rework.
- **Outcome (doc-02, 2026-12-16) — IMPLEMENTED:** D24 option (b) confirmed and concretized.
  Artifacts: `docs/README.md` (top-level index skeleton + reading order + per-dir
  status), `docs/DOCUMENTATION_STANDARDS.md` (hard rules: no invented behavior,
  real config defaults verified against `modules/*Module.java`+`builders/env/*`,
  ProcessingResult/LogStatus semantics where relevant, source-package links,
  Mermaid-only diagrams, `Last verified` footer, versioning rules),
  `docs/templates/subsystem-page.md` (mandatory-field template),
  `docs/MIGRATION_MAP.md` (per-directory + per-`components/`-page move map
  `docs/2.0.0/` → new tree; `docs/2.0.0/` stays as the frozen 2.0.0 snapshot,
  top-level dirs hold current-line docs — doc-06 must codify this). Resolved the
  doc-01 IA notes: `terminal/` splits feature→`core/terminal/` vs usage→`guides/`;
  `arguments/` → `reference/configuration/` (per-var pages retained + doc-04
  consolidated index); `conventions/` → `reference/conventions/`;
  `components/` split api-vs-core decided at doc-03 contract audit. No `docs/2.0.0/`
  files moved in this step — migration is doc-03+.
  **r1 fix-cycle (review CHANGES-NEEDED → resolved):** resolved the
  move-vs-freeze contradiction — the single rule is now **copy semantics**:
  doc-03..doc-06 copy pages into the top-level tree while `docs/2.0.0/`
  remains the untouched frozen 2.0.0-line snapshot; at the next release cut
  the top-level tree becomes the snapshot source and stale copies are
  reconciled (codified in `MIGRATION_MAP.md` rules + versioning note and
  `DOCUMENTATION_STANDARDS.md` §Versioning). Also fixed: `components/README.md`
  accounted for in the split detail (absorbed by new `api/`+`core/` index
  pages, doc-03); uniform group-index convention stated for
  `reference/configuration/variables/<group>/` (every group dir gets a README,
  doc-04 backfills the 8 groups lacking source READMEs); planned-directory
  links in `docs/README.md` marked with a `known-violation until doc-03` HTML
  comment for doc-05's link-check to exclude; `STYLE_GUIDE.md` linked
  consistently with `../` like `CONTRIBUTING.md`.

### Step doc-03 — Per-subsystem docs gap-fill (P2) — decompose at gate, partial EPIC
- id: doc-03
- stage: docs
- title: Fill documentation gaps NOT owned by execution-management
- goal: Write missing subsystem pages on the doc-02 template for areas execution-management does not cover: secrets management, module registry/fixed-root contract, core bootstrap/lifecycle, tools/network sender+body-reader (post-fix-05 cap), HTTP clients (default/custom/trust-everyone), environment/config builder pattern, Output/terminal-progress conventions beyond what CNV-01 owns. Also owns **JavaDoc RETROFIT for the public API surface** (D29 RESOLVED 2026-12-16 — user wants IDE-hover docs): add real `/** */` Javadoc to all `interfaces/Lx*Int` (78) + `execution/spi/*Int` (11) + key public classes, describing actual contracts (purpose/params/return/pre-post-conditions/thread-safety/side-effects/@since) verified against implementations. PLUS user-expanded scope: per-interface documentation pages with descriptions + usage/exploitation examples, and module dependency graphs across all modules (mermaid, verified against real wiring).
- depends_on: [doc-02, fix-12 (behavior-change docs must land first so gap-fill pages state final behavior), execution-management DOC-* completion for the pages it owns]
- touches: [docs paths per doc-02 IA, core/src/main/java/io/github/dp3510/core/{interfaces,execution/spi,core,modules}/** (Javadoc additions — comment-only, no signature changes), STYLE_GUIDE.md (amend no-Javadoc rule for public API)]
- inputs: [doc-01 gap list, mat-02 inventory, fix-12 doc updates]
- outputs: [new/updated subsystem pages per gap list]
- acceptance:
  - Every page follows the doc-02 template; every config default cited is verified against source (no invented values — roadmap hard rule).
  - Javadoc-retrofit sub-item (D29): every public interface in `interfaces/` + `execution/spi/` + key public classes carries `/** */` Javadoc verified against the real contract; un-verifiable contracts are listed as gaps, not guessed. Per-interface doc pages include description + usage example; module dependency graphs are mermaid-verified against ModuleManager wiring.
  - Zero duplication of execution-management-owned pages — gap-fill only; overlap discovered during writing is escalated, not resolved by editing their pages.
  - `git diff --check` clean; markdown renders.
- size: EPIC-lite — one page-group per subsystem; sub-split at gate if the gap list exceeds ~8 pages
- backward-compat impact: none (docs only).

### Step doc-04 — Mermaid diagram set + configuration reference (P3)
- id: doc-04
- stage: docs
- title: Author the Mermaid diagram suite and the consolidated configuration reference
- goal: Diagrams for architecture/lifecycle/execution/memory/module/network/ops embedded in the relevant pages; one configuration reference page listing every env-config knob with its REAL default (harvested from `modules/*Module.java` defaults + `builders/env/*` fallbacks).
- depends_on: [doc-02, doc-03 (pages to embed into), mat-02]
- touches: [docs pages per D24 IA + configuration reference page]
- inputs: [research/* lifecycle/state-machine reconstructions (execution-admission-dispatch claim C state table, registry-lifecycle-shutdown claim Q), modules/*Module.java defaults, builders/env/**]
- outputs: [mermaid blocks in docs, config-reference page]
- acceptance:
  - Every diagram is verified against current source (state tables, module wiring from `builders/ModuleBuilderControllerModule.java:145-188`); no speculative diagrams.
  - Config reference covers at minimum: ExecutionModule, PerformanceTuningModule, network/client modules, file-logging, terminal — each knob with default + env name; cross-checked programmatically where feasible (a small script or manual table diff is acceptable, recorded in step notes).
  - Mermaid syntax validated (see doc-05 tooling).
- size: one doc wave
- backward-compat impact: none.

### Step doc-05 — Feature→doc traceability + doc-validation CI (P4) — D25 RESOLVED (b): BLOCKING
- id: doc-05
- stage: implementation
- title: Wire feature→documentation traceability and automated doc validation
- goal: (a) feature→doc matrix complementing mat-04's feature→test matrix; (b) automated markdown/link/Mermaid validation in CI (new doc stage or extended verify job — tooling choice gated on D25).
- depends_on: [mat-04, doc-03, doc-04] — D25 RESOLVED 2026-16: BLOCKING doc CI (markdownlint + link-check + mermaid validation must pass or CI fails; doc-05 must clean existing violations BEFORE enabling the blocking job)
- touches: [.github/workflows/ci.yml (new step/job — build change, gated), docs/** (link fixes only), plan/external-audit/research/feature-doc-matrix.md]
- inputs: [mat-04 matrix, doc-01 inventory, markdown-link-check/mermaid-cli or equivalent tooling per D25]
- outputs: [feature-doc-matrix.md, CI doc-validation step]
- acceptance:
  - D25 RESOLVED (b) 2026-12-16 — BLOCKING from introduction: markdownlint + internal-link validation + mermaid syntax check as a required CI job; the step first brings the existing tree to green, then enables the gate.
  - CI change is minimal and additive; `mvn -B -ntp -f core/pom.xml clean verify` unaffected.
  - Broken internal doc links and invalid Mermaid blocks fail (or warn, per D25) the doc check.
- size: one CI concern + matrix artifact
- backward-compat impact: **CI/build change — gated on D25**; docs content unaffected.
- **Outcome (doc-05, 2026-12-16) — IMPLEMENTED:** D25 option (b) landed as a
  required `docs` job in `.github/workflows/ci.yml` (checkout → setup-node 22 →
  `npm ci --prefix tools/docs` → `bash tools/docs/check-docs.sh`). Tooling:
  `tools/docs/` holds `check-docs.sh` (orchestrator), `list-md-files.sh`
  (committable-md file set = tracked + untracked-not-ignored, `orch/` excluded),
  `check-links.py` (inline + reference links, file/dir resolution, GitHub-slug
  anchor checks, HTML-comment/fenced-code aware; the six `docs/README.md`
  planned-directory links are `KNOWN-VIOLATION`-excluded per the doc-02
  contract), `check-mermaid.mjs` (```mermaid blocks → `mmdc` render),
  `package.json`/`package-lock.json` pinning `markdownlint-cli2@0.24.2` +
  `@mermaid-js/mermaid-cli@12.2.0`, `puppeteer-config.json`, `README.md`.
  Lint config is self-contained `.markdownlint-cli2.jsonc` (a sibling
  `.markdownlint.json` was verified to silently bypass `overrides`): globally
  relaxed rules are house-style conflicts (MD013/MD014/MD024-siblings/MD033
  limited/MD038/MD041/MD060 — MD060 alone flagged ~1300 established tables);
  per-area overrides cover the frozen `docs/2.0.0/` snapshot, the doc-03a
  `http-clients.md` list-style mix, and `docs/templates/` placeholders.
  Pre-gate cleanup: one real broken link fixed (`docs/core/README.md` linked
  into gitignored `plan/` → inline code); `.gitignore` gained `node_modules/`.
  Traceability artifact: `plan/external-audit/research/feature-doc-matrix.md`
  (66 rows: 54 documented / 8 partial / 4 gap; gaps = doc-03d/doc-04b deferred
  deliverables + doc-06 onboarding + testing/ area). Verified locally:
  `bash tools/docs/check-docs.sh` green on 248 files; negative tests confirm
  broken links and invalid mermaid blocks fail; `npm ci` clean.

### Step doc-06 — Onboarding path + versioning discipline (P5)
- id: doc-06
- stage: docs
- title: Write the onboarding guide and codify docs versioning rules
- goal: A `docs/.../development/` (or D24-equivalent) onboarding page: clone→build→test→first-contribution path using the REAL commands (`mvn -B -ntp -f core/pom.xml clean verify`, dev-branch rule, DP-3510 style pointers); plus a short versioning discipline note (docs live under the version-named tree per execution-management Req 8 — `docs/2.0.0/`; how pages are marked stale).
- depends_on: [doc-02, doc-03, doc-04] (doc-04 serialized — both steps author new pages inside the same undecided D24 docs tree)
- touches: [docs onboarding page + versioning note]
- inputs: [AGENTS.md repo rules, ci.yml commands, CONTRIBUTING.md, RELEASING.md]
- outputs: [onboarding page, versioning note]
- acceptance:
  - Every command in the onboarding page is copy-paste verified against the repo (executed or cross-checked with ci.yml).
  - Versioning note states the `docs/<version>/` convention and who owns stale-page removal.
- size: one doc page pair
- backward-compat impact: none.

### Step doc-07 — Docs maintenance process — EPIC (P6, decompose at gate)
- id: doc-07
- stage: docs
- title: EPIC — docs maintenance cadence, review ownership, freshness checks
- goal: Roadmap-B P6 exit criteria: documented maintenance process (who reviews doc PRs, freshness markers per page, quarterly audit cadence), integrated with the doc-validation CI from doc-05 and the guarantees registry from mat-12.
- depends_on: [doc-05, mat-12]
- touches: [docs maintenance page, possibly CONTRIBUTING.md pointer]
- inputs: [doc-05 CI check, mat-12 guarantees registry]
- outputs: [maintenance process doc]
- acceptance:
  - Phase gate decomposes if the process needs tooling (e.g., freshness lint); minimum deliverable is the documented process + links.
- size: EPIC — decompose at phase gate
- backward-compat impact: none.
