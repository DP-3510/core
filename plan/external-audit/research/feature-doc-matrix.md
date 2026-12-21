# Feature → documentation traceability matrix (doc-05)

- Step: `doc-05` (docs ecosystem program P4 — "feature→documentation traceability")
- Date: 2026-12-16
- Tree: `dev` branch of `DP-3510/core`, post doc-01..doc-04a + fix-01..fix-13 + ki-01..ki-14
- Inputs: `research/feature-inventory.md` (mat-02 stable IDs), `research/feature-test-matrix.md` (mat-04), `research/docs-inventory.md` (doc-01), the live `docs/` tree (207 frozen `docs/2.0.0/` pages + 27 top-level pages), `docs/README.md` transition status.
- Method: every mat-02 inventory group was mapped to the doc page(s) that describe it. Doc coverage is page-level, not per-type — the docs tree documents contracts in grouped pages (`docs/api/interfaces/<group>.md` covers a whole `interfaces/` subpackage; `docs/2.0.0/components/` covers modules one page each). Status is a coverage verdict, not a quality score; factual accuracy of the cited pages was verified by doc-01/ir-02a/ir-02b and the doc-03/doc-04 review cycles, not re-audited here.

## Status legend

| Status | Meaning |
| --- | --- |
| `documented` | Dedicated current-line page(s) cover the contract/feature: top-level `docs/{api,core,reference}/` gap-fill pages and/or `docs/2.0.0/` subsystem + component pages (the current primary doc surface per `docs/README.md`). Public API additionally carries `/** */` Javadoc (doc-03c, D29). |
| `partial` | Coverage exists but is thin or scattered — passing mentions inside broader pages, per-variable pages without a feature narrative, or a frozen-snapshot page awaiting migration into a planned top-level area. Feeds the doc-06/doc-07 backlog — not silent debt. |
| `gap` | No meaningful doc coverage. Each gap row names the owning doc-* step. |

Doc-page paths are repo-relative. `2.0.0/…` = `docs/2.0.0/…` (frozen snapshot, still the primary surface until the doc-03..doc-06 migration lands).

---

## 1. Consumer-facing contracts — `interfaces/` (78 files, 12 rows)

Every interface has Javadoc (doc-03c) and a description + usage-example section in its group page (doc-03b); deeper feature docs live in `2.0.0/execution/`, `2.0.0/performance/`, `2.0.0/usage/`, `2.0.0/integration/interfaces.md`.

| IDs | Public types | Doc page(s) | Status |
| --- | --- | --- | --- |
| IFC-CMD-01..04 | `interfaces/commands/` (4) | `api/interfaces/commands.md`, `2.0.0/conventions/command-naming.md`, `2.0.0/terminal/README.md`, `2.0.0/usage/terminal.md` | documented |
| IFC-CFG-01..10 | `interfaces/configuration/` (10) | `api/interfaces/configuration.md`, `2.0.0/execution/configuration.md`, `2.0.0/components/Modules.md`, `reference/configuration/README.md` (111 env knobs) | documented |
| IFC-ENV-01..04 | `interfaces/environment/` (4) | `api/interfaces/environment.md`, `core/environment-and-module-builders.md`, `core/secrets-management.md` (`LxSecretStoreInt`, `LxRemoteSecretsSourceInt`), `2.0.0/usage/configuration.md` | documented |
| IFC-EXE-01..20 | `interfaces/execution/` (20) | `api/interfaces/execution.md`, `2.0.0/execution/` (README, contracts, configuration, batch-and-data-strategies, multi-task-and-cancellation, observability, 4 examples), `2.0.0/usage/execution-quickstart.md` | documented |
| IFC-LFC-01..09 | `interfaces/lifecycle/` (9 incl. `Processing`) | `api/interfaces/lifecycle.md`, `core/bootstrap-and-lifecycle.md`, `2.0.0/components/{CoreBootstrapModule,CoreStarterModule,LifecycleControllerModule,CoreRuntimeStatus,CoreLifecycleStatus}.md`, `2.0.0/architecture/README.md` | documented |
| IFC-LOG-01..06 | `interfaces/logging/` (6) | `api/interfaces/logging.md`, `2.0.0/logging/` (4 pages), `2.0.0/components/{LogOutputModule,FileLogging,TaskLogging}.md`, `2.0.0/usage/logging-and-diagnostics.md` | documented |
| IFC-MOD-01..04 | `interfaces/modules/` (4) | `api/interfaces/modules.md`, `api/interfaces/registry.md` (registry types), `core/module-registry.md`, `2.0.0/components/{ModuleManager,ModuleBuilderControllerModule,Modules}.md`, `2.0.0/architecture/module-orientation.md` | documented |
| IFC-NET-01 | `interfaces/network/` (1) | `api/interfaces/network.md`, `core/network-request-sender.md`, `core/http-clients.md`, `2.0.0/network/`, `2.0.0/components/{NetworkRequestSenderModule,NetworkRequestStage,HttpClients}.md` | documented |
| IFC-PRF-01..09 | `interfaces/performance/` (9) | `api/interfaces/performance.md`, `2.0.0/performance/` (perf-module, configuration, memory-management, gc-control, adaptive-policy, metrics-and-persistence, workload-profiles, 2 examples), `2.0.0/usage/performance-tuning.md` | documented |
| IFC-PRG-01..04 | `interfaces/progress/` (4) | `api/interfaces/progress.md`, `core/output-and-progress-conventions.md`, `2.0.0/components/TerminalProgress.md`, `2.0.0/usage/progress-and-messages.md` | documented |
| IFC-TRM-01..07 | `interfaces/terminal/` (7) | `api/interfaces/terminal.md`, `2.0.0/terminal/README.md`, `2.0.0/usage/terminal.md`, `2.0.0/components/{TerminalProgress,TerminalInputStreamModule,ConsoleControllerModule,CommandSetterModule}.md` | documented |

## 2. Engine-internal SPI — `execution/spi/` (11 interfaces, 1 row)

| IDs | Public types | Doc page(s) | Status |
| --- | --- | --- | --- |
| SPI-01..11 | `execution/spi/` (11 `*Int` + package-info) | `api/spi/execution-spi.md` (all 11 contracts), `2.0.0/execution/` engine pages, Javadoc on every SPI file | documented |

## 3. Core facade, bootstrap & registry — key public classes (KEY-01..11)

| IDs | Public types | Doc page(s) | Status |
| --- | --- | --- | --- |
| KEY-01 | `ModuleManager` | `2.0.0/components/ModuleManager.md` (~89 accessors), `core/module-registry.md`, `2.0.0/architecture/module-orientation.md` | documented |
| KEY-02 | `ModuleManagerModule` | `core/module-registry.md` (fixed-root contract, D7 guards), `2.0.0/architecture/module-orientation.md` | documented |
| KEY-03 | `BuilderRegistry` | `core/module-registry.md`, `core/environment-and-module-builders.md` | documented |
| KEY-04 | `ModuleFactoryRegistry` | `core/module-registry.md`, `2.0.0/integration/modules.md` | documented |
| KEY-05 | `CoreBootstrapModule` | `2.0.0/components/CoreBootstrapModule.md`, `core/bootstrap-and-lifecycle.md`, `2.0.0/architecture/README.md` (boot phases) | documented |
| KEY-06 | `CoreBootstrapProgressModule` | `2.0.0/components/CoreBootstrapModule.md`, `core/bootstrap-and-lifecycle.md`, `2.0.0/usage/progress-and-messages.md` | documented |
| KEY-07 | `CoreStarterModule` | `2.0.0/components/CoreStarterModule.md`, `core/bootstrap-and-lifecycle.md`, `2.0.0/integration/lx-layers.md` | documented |
| KEY-08 | `CoreRuntimeStatus` | `2.0.0/components/CoreRuntimeStatus.md`, `2.0.0/usage/logging-and-diagnostics.md` (`$ runtime-status`) | documented |
| KEY-09 | `CoreVersion` | `2.0.0/components/CoreRuntimeStatus.md`, `2.0.0/README.md` | documented |
| KEY-10 | `ProcessingResult<T>` | `2.0.0/components/ProcessingResult.md`, `core/output-and-progress-conventions.md`, `2.0.0/conventions/result-statuses.md` | documented |
| KEY-11 | `LogOutputModule` | `2.0.0/components/LogOutputModule.md`, `core/output-and-progress-conventions.md`, `2.0.0/logging/` | documented |

## 4. Module implementations — `*Module` classes (86, grouped per mat-02 §4)

| IDs | Classes | Doc page(s) | Status |
| --- | --- | --- | --- |
| MOD-CORE-01..04 | `core/` bootstrap + registry (4) | `core/{bootstrap-and-lifecycle,module-registry}.md`, `2.0.0/components/{CoreBootstrapModule,CoreStarterModule,CoreRuntimeStatus,CoreLifecycleStatus}.md` | documented |
| MOD-BLD-01 | `builders/ModuleBuilderControllerModule` | `2.0.0/components/ModuleBuilderControllerModule.md`, `core/environment-and-module-builders.md`, `2.0.0/integration/modules.md` | documented |
| MOD-EXE-01..18 | `execution/` engine (18) | `2.0.0/execution/` (6 feature pages + 4 examples), `2.0.0/components/` engine family (ExecutionManagerModule, ExecutionSchedulerModule, ExecutionWorkerPoolModule, ExecutionCancellationTokenModule, ExecutionMetricsRegistryModule, ExecutionProfileResolverModule, ExecutionStrategies, CycleControllerModule, DataLoadControllerModule, AppActivityControllerModule, LifecycleControllerModule), `api/interfaces/execution.md`, `arguments/execution/` (12 vars) | documented |
| MOD-LFC-01 | `lifecycle/ShutdownControllerModule` | `2.0.0/components/ShutdownControllerModule.md`, `core/bootstrap-and-lifecycle.md` (ordered steps, per-step isolation) | documented |
| MOD-LDR-01..04 | `loaders/` (4) | `core/secrets-management.md` (env→Vault load order), `2.0.0/components/DataLoadControllerModule.md`, `2.0.0/network/` | documented |
| MOD-CFG-01..09 | `modules/` config POJOs (9) | `reference/configuration/README.md` (all env knobs w/ real defaults), `2.0.0/arguments/` (102 var pages), `2.0.0/components/Modules.md`, `core/environment-and-module-builders.md` | documented |
| MOD-PRF-01..10 | `modules/perf/` perf engines (10) | `2.0.0/performance/` (perf-module, configuration, memory-management, gc-control, adaptive-policy, metrics-and-persistence, workload-profiles), `2.0.0/components/PerformanceMonitorModule.md`, `arguments/perf-module/` (35 vars) | documented |
| MOD-PRC-01 | `processing/ProcessingControllerModule` | `api/interfaces/lifecycle.md` (`LxProcessingInt`/`Processing` contract), `2.0.0/integration/{interfaces,lx-layers}.md`, `2.0.0/architecture/README.md` — passing coverage only, no dedicated component page | partial |
| MOD-SEC-01 | `secrets/SecretManagerModule` | `core/secrets-management.md` (store contract, char[] lifecycle, rotation zeroing), `2.0.0/components/SecretManagerModule.md`, `arguments/secrets/`, `$ sec-stats`/`$ allsec-stats` in `2.0.0/conventions/command-naming.md` | documented |
| MOD-SET-01 | `setters/CommandSetterModule` | `2.0.0/components/CommandSetterModule.md`, `2.0.0/conventions/command-naming.md`, `2.0.0/terminal/README.md` | documented |
| MOD-SET-02 | `setters/SslSetterModule` | `2.0.0/components/SslSetterModule.md`, `2.0.0/integration/` (Spring SSL seam), `core/http-clients.md` | documented |
| MOD-TRM-01..02 | `terminal/` core (2) | `2.0.0/terminal/README.md`, `2.0.0/usage/terminal.md`, `2.0.0/components/{TerminalInputStreamModule,TerminalProgress}.md`, `api/interfaces/terminal.md` | documented |
| MOD-TTL-01..06 | `terminal/tools/` (6) | `2.0.0/terminal/README.md`, `2.0.0/usage/terminal.md`, `2.0.0/components/{ConsoleControllerModule,TerminalInputStreamModule}.md` (2 of 6 have component pages; rest covered by terminal feature pages) | documented |
| MOD-TOOL-01..02 | `tools/` env + Vault adapter (2) | `2.0.0/components/{EnvironmentModule,VaultServerAdapterModule}.md`, `core/environment-and-module-builders.md`, `core/secrets-management.md` | documented |
| MOD-DBG-01..06 | `tools/debugging/` (6) | `2.0.0/logging/` (4 pages), `2.0.0/components/{LogOutputModule,FileLogging,TaskLogging}.md`, `2.0.0/usage/logging-and-diagnostics.md`, `arguments/file-logging/` (14 vars) | documented |
| MOD-AUD-01..04 | `tools/debugging/audit/` (4) | `2.0.0/logging/audit.md`, `2.0.0/usage/logging-and-diagnostics.md`, `api/interfaces/logging.md` (`$ log-audit` chain) | documented |
| MOD-NET-01..02 | `tools/network/` (2) | `core/network-request-sender.md` (retry/stage taxonomy, 1 GiB body cap, stall guard), `core/http-clients.md`, `2.0.0/network/`, `2.0.0/components/{NetworkRequestSenderModule,NetworkRequestStage}.md`, `arguments/{network,clients}/` | documented |
| MOD-PERF-01..02 | `tools/performance/` (2) | `2.0.0/components/PerformanceMonitorModule.md`, `2.0.0/performance/`, `2.0.0/usage/performance-tuning.md` | documented |
| MOD-PRG-01..11 | `tools/progress/` (11) | `2.0.0/components/TerminalProgress.md`, `2.0.0/usage/progress-and-messages.md`, `core/output-and-progress-conventions.md`, `api/interfaces/progress.md`, `api/interfaces/terminal.md` (renderer contracts) | documented |

## 5. Env builders (BLD-01..13)

| IDs | Classes | Doc page(s) | Status |
| --- | --- | --- | --- |
| BLD-01 | `ModuleBuilderControllerModule` | `core/environment-and-module-builders.md`, `2.0.0/components/ModuleBuilderControllerModule.md`, `2.0.0/integration/modules.md` | documented |
| BLD-02..10 | `builders/env/modules/*ModuleBuilder` (9) | `core/environment-and-module-builders.md` (immutable-POJO `build()` pattern, `Parse.toX` + `getSuccess()`), `reference/configuration/README.md` (per-var defaults + parsed-in), `2.0.0/usage/configuration.md` | documented |
| BLD-11..13 | `builders/clients/*HttpClientBuilder` (3) | `core/http-clients.md` (DEFAULT/CUSTOM/TRUST_EVERY_ONE + fallback order), `2.0.0/components/HttpClients.md`, `arguments/clients/` | documented |

## 6. Terminal commands (28)

| Group | Classes | Doc page(s) | Status |
| --- | --- | --- | --- |
| `main/` (7) | `$ start/$ stop/$ terminate/$ interrupt/$ clear/$ help/$ gc` | `2.0.0/conventions/command-naming.md` (full registry table), `2.0.0/terminal/README.md`, `2.0.0/usage/terminal.md`, `api/interfaces/commands.md` | documented |
| `modules_secrets_management/` (7) | `$ rb-modules`, env edit/inspect/list, secret load/remove, tools rebuild | same + `core/secrets-management.md`, `2.0.0/usage/configuration.md` (runtime env section) | documented |
| `status/` (14) | `$ *-status`, `$ *-stats`, `$ log-audit`, `$ log-sessions`, `$ allsec-stats` | same + `2.0.0/logging/audit.md`, `2.0.0/usage/logging-and-diagnostics.md`, `2.0.0/performance/metrics-and-persistence.md` | documented |

## 7. Model / data-carrier types (44, grouped)

| Group | Types | Doc page(s) | Status |
| --- | --- | --- | --- |
| `execution/models/` (27) | run/task/cycle/outcome/metrics carriers | Covered contextually inside `2.0.0/execution/` contract + observability pages and `api/interfaces/execution.md` context objects; no dedicated model reference | partial |
| `modules/perf/models/` (17) | perf sample/snapshot/directive carriers | Covered contextually inside `2.0.0/performance/` feature pages; no dedicated model reference | partial |

## 8. Cross-cutting documentation deliverables (roadmap-B coverage areas)

| Deliverable | Doc coverage | Owning step | Status |
| --- | --- | --- | --- |
| Feature→doc traceability matrix | this artifact | doc-05 | documented |
| JavaDoc on public API (D29) | `/** */` on all 84 `interfaces/` files + 12 `execution/spi/` files + key public classes (doc-03c, 96 files) | doc-03c | documented |
| Per-interface pages w/ examples | grouped contract pages cover all 89 interfaces with per-interface description + usage example (doc-03b) | doc-03b | documented |
| Consolidated configuration reference | `reference/configuration/README.md` — all 111 env vars, real defaults, 1:1 source-verified (doc-04a) | doc-04a | documented |
| Module dependency graphs (mermaid) | `docs/core/module-dependency-graphs.md` — 6 verified mermaid graphs + edge-verification table (doc-03d) | doc-03d | documented |
| Mermaid diagram suite (architecture/lifecycle/execution/memory/module/network/ops) | 1 template placeholder block only; suite deferred | doc-04b (DEFERRED until UR wave B) | gap |
| `architecture/` top-level area | `2.0.0/architecture/` (2 pages) exists; top-level dir planned, receives migrated pages | doc-03+/migration (D24-b) | partial |
| `core/` top-level area | `core/` — 9 gap-fill pages + index (doc-03a + doc-03d dep-graphs + ur-19 registry page) | doc-03a/doc-03d | documented |
| `api/` top-level area | `api/` — index + 12 interface group pages + SPI page (doc-03b) | doc-03b | documented |
| `guides/` top-level area | `2.0.0/{usage,integration,getting-started,migration}.md` cover the content; top-level dir planned | doc-03+/migration | partial |
| `operations/` top-level area | `2.0.0/{known-issues,platform-support,terminal,usage/terminal}.md` cover the content; top-level dir planned | doc-03+/migration | partial |
| `testing/` top-level area | no testing docs exist (suite layout/conventions undocumented) | doc-03+/doc-06 (D24-b) | gap |
| `reference/` top-level area | `reference/configuration/` landed (doc-04a); `reference/conventions/` planned — `2.0.0/conventions/` (3 pages) is the current surface | doc-03+/migration | partial |
| `development/` onboarding (clone→build→test→contribute) | none — `CONTRIBUTING.md`/`STYLE_GUIDE.md`/`ci.yml` are the raw material | doc-06 | gap |
| Docs versioning + stale-page discipline | `Last verified` footer convention defined in `DOCUMENTATION_STANDARDS.md`; per-page markers + stale list owned by maintenance process | doc-06 (note) + doc-07 (process, EPIC) | partial |
| Automated markdown/link/mermaid validation + blocking doc CI | `tools/docs/check-docs.sh` (markdownlint-cli2 + check-links.py + check-mermaid.mjs) as required `docs` job in `.github/workflows/ci.yml` | doc-05 | documented |

---

## Coverage summary

| Status | Rows |
| --- | --- |
| documented | 55 |
| partial | 8 |
| gap | 3 |

(66 matrix rows total: 11 interface groups + 1 SPI + 11 KEY + 19 module groups + 3 builder rows + 3 command rows + 2 model rows + 16 cross-cutting deliverables — counted per table row above.)

## Gap backlog (feeds doc-06 / doc-07 / deferred doc-03d+doc-04b)

1. ~~**Module dependency graphs**~~ — DONE (doc-03d, `docs/core/module-dependency-graphs.md`, 6 verified mermaid graphs).
2. **Mermaid diagram suite** (doc-04b, DEFERRED same reason; doc-05's mermaid CI check is already wired and will validate blocks as they land).
3. **`development/` onboarding page** (doc-06 — clone→`mvn -B -ntp -f core/pom.xml clean verify`→dev-branch rule→style pointers).
4. **`testing/` documentation area** (no owner yet beyond the D24-b migration; candidate for doc-06 or a doc-07 decomposition item).
5. **Model-type reference** (27 execution + 17 perf carriers documented only contextually — optional consolidated reference if consumers ask; not a roadmap-B deliverable).
6. **Per-page freshness markers + stale-page list** (doc-06 note + doc-07 maintenance process).
7. **`reference/conventions/` migration** (doc-03+/migration — `2.0.0/conventions/` is current surface).

## Notes for reviewers

- The `docs/2.0.0/` tree is a **frozen snapshot** per doc-02 copy semantics; rows citing it remain `documented` because it is the current primary doc surface until the top-level migration completes (`docs/README.md` transition status). When doc-03..doc-06 move pages, this matrix's page paths should be re-pointed — the IDs are stable.
- mat-04 (feature→test) coverage is orthogonal: e.g. `IFC-EXE-04`/`IFC-EXE-10` have zero tests but are `documented`; `MOD-PRC-01` is `partial` on docs while `covered` on tests. The two matrices answer different questions and are not expected to agree row-for-row.
- doc-05's blocking CI validates links/markdown/mermaid mechanically; it does not re-verify factual claims — that remains the doc-* review cycles' job (DOCUMENTATION_STANDARDS.md "no invented behavior").
