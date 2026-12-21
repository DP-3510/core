# doc-01 — Documentation ecosystem inventory & gap audit (P0)

- Step: `doc-01` (external-audit, sections/05-docs-ecosystem.md)
- Date: 2026-12-16
- Target: `docs/2.0.0/**` on branch `dev` @ working tree (post interfaces-reorg ir-01 + ir-02a/ir-02b actuality audits + all execution-management DOC-01..DOC-10 APPROVED)
- Scope: GAP/inventory audit only — what exists, what is missing, IA problems, orphaned/stale pages. NOT another actuality pass (ir-02a/ir-02b just verified factual correctness of every in-scope page).
- Method: full `docs/2.0.0` tree enumeration (197 markdown files), repo-root markdown inventory, `plan/execution-management` STATUS cross-check for in-flight/landed DOC-* ownership, scripted relative-link reachability check from `docs/2.0.0/README.md`, env-var↔argument-page diff against `builders/` parse calls, Javadoc-presence scan over `interfaces/` + `execution/spi/`, ci.yml doc-stage check.

## 0. Sequencing constraint (recorded per step header)

`plan/external-audit` is APPROVED-EXECUTING in parallel with `plan/execution-management`,
which owns the `docs/2.0.0/` rewrite on branch `2.0.0-beta-01`. Per sections/05 header:
doc-* content steps that touch `docs/2.0.0/` must run AFTER execution-management's DOC-*
steps land or coordinate file ownership explicitly. **Status at audit time: all
doc-01..doc-07 execution-management doc steps (DOC-01..DOC-10) plus PERF-11, CNV-01/02,
NMT-01/02, LOG-07, AUD-03 are IMPLEMENTED+APPROVED** — the rewrite has landed on `dev`,
so the sequencing constraint is satisfied for content steps that follow doc-02's D24
decision. doc-01 itself is analysis-only (artifact under `plan/`) and unaffected.

`mat-02` (feature/component inventory) completed during this audit —
`research/feature-inventory.md` is IMPLEMENTED (pending review) and is cited where relevant;
`mat-04` (feature→test matrix) is still PENDING (grouped row mat-03..mat-08). This audit's
coverage verdicts are per-subsystem/per-directory (the step's acceptance granularity); the
per-feature feature→doc matrix is deferred to doc-05 which consumes mat-02/mat-04.

## 1. What exists — inventory

### 1.1 `docs/2.0.0/` tree (197 markdown files)

| Directory | Files | Content |
|---|---|---|
| `architecture/` | 2 | README (package layout, boot phases, ModuleManager facade, fixed roots, env API, sink model, secrets, terminal, lifecycle states) + `module-orientation.md` (role-interface catalog, 91 public contracts, fixed-root guards) |
| `arguments/` | 105 | Index README + 102 per-env-var pages + group pages; groups: `main`, `debugging`, `file-logging`, `performance`, `perf-module` (35 `PERF_*`), `execution` (12 `EXECUTION_MODULE_*`), `network`, `clients` (10), `vault` (4), `secrets` (4); dir READMEs only in `perf-module/` and `execution/` |
| `components/` | 43 (42 + README) | One page per public component: bootstrap (`CoreBootstrapModule`, `CoreStarterModule`, `CoreRuntimeStatus`, `CoreLifecycleStatus`), module system (`ModuleManager`, `Modules`, `ModuleBuilderControllerModule`), execution engine (`Execution*Module` family, `ExecutionStrategies`, `CycleControllerModule`, `DataLoadControllerModule`, `AppActivityControllerModule`), perf (`PerformanceMonitorModule`), network (`HttpClients`, `NetworkRequestSenderModule`, `NetworkRequestStage`, `SslSetterModule`, `VaultServerAdapterModule`), secrets/logging/terminal/output (`SecretManagerModule`, `FileLogging`, `TaskLogging`, `LogOutputModule`, `TerminalProgress`, `TerminalInputStreamModule`, `Output`, `ProcessingResult`, `Parse`, `Sensitive`, `CallerUtil`, `ExceptionDiagnostics`, `ConsoleControllerModule`, `CommandSetterModule`, `EnvironmentModule`, `LifecycleControllerModule`, `ShutdownControllerModule`) |
| `conventions/` | 3 | README + `module-orientation` pointer + `coding-style-pointer.md` + `command-naming.md` (NMT-01: full `$` command registry table) |
| `execution/` | 10 | README + contracts + configuration + batch-and-data-strategies + multi-task-and-cancellation + observability + 4 runnable-shaped examples |
| `integration/` | 5 | README + `lx-layers` + `modules` + `interfaces` + `docker-java-21` |
| `logging/` | 4 | README + `file-logging` + `per-task-logs` + `audit` |
| `network/` | 2 | README + `error-model` |
| `performance/` | 10 | README index + `perf-module` + `configuration` + `memory-management` + `gc-control` + `adaptive-policy` + `metrics-and-persistence` + `workload-profiles` + 2 examples |
| `terminal/` | 1 | README (command registry, input routing, progress grammar, `Throwable` hardening) |
| `usage/` | 8 | README + `configuration` + `terminal` + `logging-and-diagnostics` + `output-and-modules` + `performance-tuning` + `execution-quickstart` + `progress-and-messages` (CNV-01) |
| root level | 5 | `README.md` (index + doc map + boot contracts), `getting-started.md`, `migration.md`, `known-issues.md`, `platform-support.md` |

### 1.2 Repo-root markdown

`README.md`, `CONTRIBUTING.md`, `CHANGELOG.md`, `RELEASING.md`, `SECURITY.md`,
`CODE_OF_CONDUCT.md`, `STYLE_GUIDE.md` — all present and verified current by ir-02a.
`AGENTS.md` exists in the working tree but is **untracked** (`??` in `git status`) —
repo workflow rules file, not yet committed; flagged for the publication step, not a
docs gap per se.

### 1.3 Supporting doc surfaces outside `docs/2.0.0/`

- `expl/` — 4 markdown files (`README.md` canonical layout, `docker/java-21-template-expectations.md`,
  `vault/vault-expectations.md`, `downstream/integration-expectations.md`) + `consumer-maven/`
  example project + env examples under `expl/environment/`. Verified by ir-02a.
- `docker/java-21/` — template tree referenced by `integration/docker-java-21.md`.
- `plan/**` — initiative plans (not user docs).

## 2. Per-subsystem coverage verdicts (acceptance requirement)

Verdicts: **documented-by-execution-management** = page authored/owned by an
execution-management step; **documented-elsewhere** = covered by a non-EM artifact;
**gap** = required coverage absent or owned by a pending doc-* step; **stale** =
factually outdated (none found — see §4).

| Subsystem | Verdict | Coverage / owner reference |
|---|---|---|
| Execution engine (workload/task/cycle, strategies, cancellation, observability) | documented-by-execution-management | `execution/` (DOC-04, depends EXE-14) + `usage/execution-quickstart.md` + `arguments/execution/` (12 vars) + `components/Execution*Module.md` family; verified ir-02b |
| perf-module (policies, 35 `PERF_*` vars) | documented-by-execution-management | `performance/` feature pages (PERF-11) + index/arguments (DOC-05); `arguments/perf-module/` 35 var pages + README; verified ir-02b |
| Memory management / GC control / adaptive policy | documented-by-execution-management | `performance/{memory-management,gc-control,adaptive-policy}.md` (PERF-11, sections 07–09); fix-05/fix-06/fix-07 behaviors verified landed in docs |
| Network egress (sender, TLS/mTLS, error model, body cap) | documented-by-execution-management | `network/` (DOC-07, NET-03 component page) + `arguments/{network,clients}/` + `components/{HttpClients,NetworkRequestSenderModule,NetworkRequestStage,SslSetterModule}.md`; `HTTP_RESPONSE_MAX_BODY_BYTES` documented (fix-05, ir-02b fix #7) |
| Secrets management | **gap (partial)** | Only contract-level coverage: `components/SecretManagerModule.md`, `arguments/secrets/` (4 vars), `usage/configuration.md` TLS/mTLS section, `expl/vault/vault-expectations.md`. No dedicated secrets feature page: env→Vault fallback order is scattered, secret-rotation zeroing semantics (fix-04), `use`/`useAndClear` lifecycle, and the `$ sec-stats`/`$ allsec-stats` description ambiguity (ir-02b open question #1) are not consolidated. → doc-03 candidate |
| Terminal (commands, input, progress host) | documented-by-execution-management + conventions | `terminal/README.md` (DOC-08 sweep), `conventions/command-naming.md` (NMT-01), `usage/terminal.md`, `components/{TerminalProgress,TerminalInputStreamModule,CommandSetterModule,ConsoleControllerModule}.md`; fix-08 `Throwable` hardening verified documented |
| Module registry / ModuleManager / fixed roots | documented-by-execution-management | `components/ModuleManager.md` (~89 accessors), `architecture/module-orientation.md` (91 contracts, fixed-root guards post-fix-11), `integration/{modules,lx-layers}.md` (DOC-03/DOC-08, FND-10) |
| Bootstrap / lifecycle / shutdown | documented-by-execution-management | `components/{CoreBootstrapModule,CoreStarterModule,LifecycleControllerModule,ShutdownControllerModule,CoreRuntimeStatus,CoreLifecycleStatus}.md`, `architecture/README.md` (14-step `core-bootstrap`), `getting-started.md`; fix-10 per-step shutdown isolation documented via fix-12 |
| Progress bars / MESSAGE convention | documented-by-execution-management + nested-progress-bars | `components/TerminalProgress.md`, `usage/progress-and-messages.md` (CNV-01), nested-session semantics (CORE-08, DONE) |
| Logging (file tree, per-task logs, audit commands, LogOutputModule) | documented-by-execution-management | `logging/` 4 files (DOC-06, LOG-07/AUD-03), `components/{FileLogging,TaskLogging,LogOutputModule}.md`, `arguments/file-logging/` (14 vars), `usage/logging-and-diagnostics.md` |
| Environment / configuration builders | documented-by-execution-management | `components/EnvironmentModule.md`, `usage/configuration.md`, `arguments/README.md` runtime-environment section (`$ env`/`$ env-var`/`$ env-edit`) |
| Output / diagnostics (`Output`, `ProcessingResult`, `Parse`, `Sensitive`) | documented-by-execution-management | `components/{Output,ProcessingResult,Parse,Sensitive,ExceptionDiagnostics,CallerUtil}.md`, `usage/output-and-modules.md` |
| Consumer integration (Lx layers, Docker, Spring SSL) | documented-by-execution-management | `integration/` 5 files (DOC-08), `expl/` consumer-maven + expectations (FND-11) |

### Per-directory verdicts (docs/2.0.0 subdirectories)

All 11 directories + 5 root pages: **documented** (post-DOC-10 verified tree). No directory
is wholly a gap; `terminal/` is thin (single README) but its surface is covered across
`usage/`, `conventions/`, and `components/` — see IA notes §5.

## 3. Roadmap-B required coverage areas → status

| Roadmap-B requirement | Status | Owner / gap reference |
|---|---|---|
| Extended hierarchy `architecture/ core/ api/ guides/ operations/ testing/ reference/ development/` | **gap — IA undecided** | Actual tree uses `arguments/components/conventions/execution/integration/logging/network/performance/terminal/usage`; no `api/`, `guides/`, `operations/`, `testing/`, `reference/`, `development/`, `core/` equivalents. Gated on **D24** (doc-02) |
| docs README index | **present** | `docs/2.0.0/README.md` doc map covers all 11 sections + 5 root pages (DOC-01/03/08) |
| Reading order | **gap (minor)** | Index exists; no explicit "start here → next" path anywhere (checked README + getting-started). Fold into doc-02 template/IA or doc-06 onboarding |
| Per-subsystem docs on a standard template | **gap** | No template exists; pages follow emergent per-owner conventions. doc-02 owns template (purpose, config knobs w/ real defaults, examples, diagrams, links, last-verified version) |
| Mermaid diagrams (architecture/lifecycle/execution/memory/module/network/ops) | **gap** | Zero `mermaid` blocks in `docs/` (grep-verified). doc-04 owns; sources identified in step inputs (research/* reconstructions, `ModuleBuilderControllerModule.java:145-188`) |
| JavaDoc sync for public API | **gap + style conflict** | **0 of 90** public contract files (`interfaces/` 78 + `execution/spi/` 11 + package-info) contain `/** */` Javadoc — contracts carry `//` line comments only, consistent with DP-3510 style rule "Don't use: Javadoc". doc-03's JavaDoc-sync sub-item must reconcile: either audit `//` contract comments for accuracy (comment-only edits, same spirit) or escalate the Javadoc-vs-style-rule conflict as a decision. Recorded as open question OQ-1 |
| Configuration reference with real defaults | **partial** | Per-var pages (102) + `arguments/README.md` master tables + `components/Modules.md` cover every parsed env var (verified: 98 env names in `builders/env/` + 5 loader/client vars = full coverage; only false positive `PKCS12` keystore-type default). Missing: ONE consolidated reference page. doc-04 owns |
| Feature→documentation traceability | **gap — blocked on mat-04** | No feature→doc matrix exists; mat-02 feature inventory is available (`research/feature-inventory.md`, IMPLEMENTED pending review) but mat-04 (feature→test matrix) is PENDING. doc-05 owns; this audit's §2 matrix + mat-02 IDs are the placeholder substrate |
| Automated markdown/link/Mermaid validation + doc CI stage | **gap** | `.github/workflows/ci.yml` has no doc/markdown/mermaid step (grep-verified). doc-05 owns; gated on D25 (tooling + blocking-vs-advisory) |
| Onboarding path | **partial** | `getting-started.md` (consumer quickstart) + `integration/` + `expl/consumer-maven` exist; no `development/`-equivalent page with clone→build→test→first-contribution commands. doc-06 owns (D24-dependent location) |
| Versioning discipline / stale-page marking | **partial** | `docs/<version>/` tree convention is in force (`docs/2.0.0/` = current line; `docs/1.5.0/` removed by DOC-09); no per-page freshness marker or stale-page removal convention. doc-06 owns the note; doc-07 owns cadence |

## 4. Stale-content & orphan findings

- **Stale:** none found. ir-02a + ir-02b (just completed) fixed every factual discrepancy
  they found (12 + 8 documented fixes). CHANGELOG.md spot-re-verified: the stale names
  flagged for handoff in ir-02a (`CoreBootstrapProgressController`, "13-unit",
  `$ log-audit` non-interactive claim) are already corrected — line ~171 reads
  `CoreBootstrapProgressModule` 14-unit, and `$ log-audit` is correctly described as
  interactive `LxCommandInt` (matches `LogsAuditCommand.java:41 implements LxCommandInt`).
- **Orphaned pages:** none. Scripted BFS over relative markdown links from
  `docs/2.0.0/README.md` (directory links resolved to `<dir>/README.md`): **197/197 files
  reachable, 0 orphans** (835 link targets traversed; the only out-of-tree targets are
  `../../RELEASING.md` etc.). Consistent with DOC-08/DOC-10 acceptance (their scripted
  check reported 196 files/830 targets, 0 broken; the tree now counts 197 files after
  later doc fixes — both checks agree on zero broken links and zero orphans).
- **Broken links:** none known post-DOC-10; ir-02a fixed 3 residual relative-link issues
  in `expl/`.

## 5. Information-architecture observations (input to doc-02 / D24)

1. **Naming mismatch vs roadmap-B:** roadmap asks for `api/ guides/ operations/ testing/
   reference/ development/`; the landed tree uses different but reasonable equivalents
   (`integration/`≈guides, `usage/`≈guides, `conventions/`≈reference). Whether to rename,
   add missing areas, or accept the current IA is exactly the D24 decision — no action here.
2. **`terminal/` thinness:** single README while `usage/terminal.md` and
   `conventions/command-naming.md` cover adjacent surface. Not an error (DOC-08 verified),
   but a consolidation candidate under D24.
3. **arguments/ index inconsistency:** only `perf-module/` and `execution/` have dir-level
   READMEs; the other 8 groups are indexed solely from the master `arguments/README.md`
   tables. DOC-05 review already flagged this as a convention anomaly for the DOC-08 sweep;
   decide uniform convention under D24/doc-02.
4. **`expl/` + `docker/` are outside the docs index** — they are repo-level examples, not
   `docs/2.0.0/` pages; acceptable, but the onboarding page (doc-06) should reference them.
5. **Secrets is the weakest-covered subsystem** (§2) — the only major subsystem without a
   dedicated feature page. Strongest doc-03 gap-fill candidate alongside any D24-mandated
   new areas.
6. **AGENTS.md untracked** — present in worktree (`??`), repo-rule file; ensure it is
   committed by whichever publication step owns root files (not a doc-01 concern, flagged
   for orchestrator visibility).

## 6. Gap inventory summary (counts by category)

| Category | Count | Items |
|---|---|---|
| Missing content — roadmap-B deliverables absent | 8 | extended-hierarchy dirs (D24), per-subsystem template, Mermaid set, consolidated config reference, feature→doc matrix, doc-validation CI, onboarding/development page, versioning/stale-page convention |
| Missing content — subsystem coverage | 1 major | secrets-management feature page (partial coverage only) |
| IA problems | 3 | roadmap-B vs landed naming/structure (D24-gated), `terminal/` thinness/overlap, `arguments/` dir-README inconsistency |
| Orphaned pages | 0 | verified by scripted reachability |
| Stale pages | 0 | post-ir-02a/ir-02b verified-current |
| Tooling gaps | 2 | no markdown/link/Mermaid CI check, no freshness markers |
| Contract-doc gaps | 1 | 90 public interfaces have `//` comments but zero `/** */` Javadoc — audit-vs-style-rule decision needed (OQ-1) |

## 7. Open questions / handoffs

- **OQ-1 (→ doc-03 / possibly user decision):** DP-3510 style rule forbids Javadoc, yet
  roadmap-B requires "JavaDoc sync for public API". Interpretation needed: audit the
  existing `//` contract comments on all 90 `interfaces/`+`spi/` files for accuracy
  (comment-only edits allowed by doc-03 touches) vs literal Javadoc authoring (conflicts
  with style). Recommend the former; escalate if literal Javadoc is intended.
- **OQ-2 (→ doc-02/D24):** does the extended hierarchy add `api/ guides/ operations/
  testing/ reference/ development/` as new top-level dirs inside `docs/2.0.0/`, rename
  existing dirs, or map roadmap names onto existing ones?
- **OQ-3 (→ orchestrator):** `AGENTS.md` is untracked in the worktree; publication steps
  should confirm it is intentionally committed (it encodes repo workflow rules).
- **OQ-4 (→ doc-05/D25):** doc-validation CI tooling choice (markdown-link-check vs
  lychee vs prettier-check; mermaid-cli vs mermaid.ink) and advisory-vs-blocking at
  introduction.
- **Handoff to doc-03:** secrets feature page is the top gap-fill candidate; also any
  D24-mandated areas. JavaDoc-sync sub-item scope per OQ-1.
- **Handoff to doc-04:** Mermaid targets = architecture/lifecycle/execution/memory/
  module/network/ops; config reference consolidates `arguments/` (102 vars) +
  `components/Modules.md` + `builders/env/*` defaults — all verified present as source
  data, none invented.
- **Handoff to doc-05:** feature→doc matrix inputs now partially available — mat-02
  (`research/feature-inventory.md`) landed during this audit; mat-04 still PENDING.
  §2 subsystem matrix + mat-02 stable IDs (IFC-*/SPI-*/MOD-*/CMD-*/MDL-*) are the substrate.
- **Handoff to doc-06:** onboarding page must cover clone→`mvn -B -ntp -f core/pom.xml
  clean verify`→dev-branch rule→DP-3510 style pointers; versioning note codifies
  `docs/<version>/` + stale-page marking.
- **Handoff to doc-07:** maintenance cadence should reference doc-05 CI check + mat-12
  guarantees registry (mat-12 PENDING).

## 8. Verification evidence

- `find docs/2.0.0 -name '*.md' | wc -l` → 197; per-dir counts in §1.1.
- Env-var coverage: `grep -rhoE '"[A-Z][A-Z0-9_]{3,}"' core/src/main/java/io/github/dp3510/core/builders/env/` → 98 distinct names; +5 parsed in `builders/clients/` + `loaders/env/secrets/` (`mTLS_ENABLED`, `KEY_STORE_PWD`, `TRUST_STORE_PWD`, `NTW_VAULT_SECRET_PATH`, `NTW_VAULT_SECRET_TOKEN`) = 103 real vars; `arguments/` has 102 var pages + READMEs — diff shows every parsed var has a page (`PKCS12` is a keystore-type default, not a var).
- Javadoc scan: `grep -rL '/\*\*' core/src/main/java/io/github/dp3510/core/interfaces/ core/src/main/java/io/github/dp3510/core/execution/spi/` → all 90 files lack `/** */`.
- Mermaid scan: `grep -rln mermaid docs/` → 0 hits.
- CI scan: `grep -in 'doc\|markdown\|mermaid' .github/workflows/ci.yml` → 0 hits.
- Orphan check: scripted BFS from `docs/2.0.0/README.md` → 197/197 reachable, 0 orphans.
- Execution-management STATUS: DOC-01..DOC-10, PERF-11, CNV-01/02, NMT-01/02, LOG-07, AUD-03 all IMPLEMENTED+APPROVED.
- `git status`: only untracked `AGENTS.md`, `orch/`; `plan/` gitignored per repo convention — no commits made.
