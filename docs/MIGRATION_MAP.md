# docs/2.0.0 Migration Map

Transitional artifact (doc-02 / D24). Maps every `docs/2.0.0/` area to its target
location in the top-level purpose-based tree. Executed by doc-03..doc-06; this
file is retained as the migration status record; it is deleted at the release
cut when the `docs/<version>/` snapshot is produced and remaining inbound
links are repointed (versioning.md, §17 publication scope).

**Rules for the migration** (see [DOCUMENTATION_STANDARDS.md](DOCUMENTATION_STANDARDS.md)):

- Pages are **copied** into the new top-level tree during doc-03..doc-06 —
  `docs/2.0.0/` stays the untouched frozen snapshot of the 2.0.0 line for the
  whole transition. (Move semantics would strip pages out of the frozen
  snapshot and break its internal links; copying keeps both trees valid.)
- Each copied page gets a `Last verified` footer and is checked against the
  doc-02 template; pages that already satisfy it keep their content. The
  top-level copy is the one that evolves; the `docs/2.0.0/` original is not
  edited.
- At the next release cut the top-level tree becomes the snapshot source for
  that line and stale `docs/2.0.0/` copies are reconciled/archived then —
  doc-06 codifies this convention. `docs/2.0.0/` is **not deleted** by this
  migration.

## Directory map

| Source (`docs/2.0.0/`) | Target | Notes | Status |
|---|---|---|---|
| `architecture/` (README, module-orientation) | `architecture/` | Verbatim copy + `Last verified` footer; mermaid diagrams added by doc-04 | migrated (doc-04b) |
| `arguments/` (102 var pages + group READMEs) | `reference/configuration/` | Per-var pages retained under `reference/configuration/variables/`; doc-04 adds the consolidated configuration reference index. Group-index convention (uniform): every variable-group directory under `variables/<group>/` carries a group README — doc-04 backfills the 8 groups whose source coverage is only the master `arguments/README.md` table | migrated (doc-08c): 112 per-var pages + `variables/README.md` (master index copy) under `reference/configuration/variables/<group>/`; all 10 group READMEs present (8 backfilled from the master table, `execution/` + `perf-module/` copied); env-var names diffed 1:1 vs `builders/env`+`loaders/env` literals (112=112) |
| `components/` (42 pages) | split — see below | Public-contract pages → `api/components/`; framework-internal modules → `core/` | migrated (doc-08c): 41 pages placed per split table below (`components/README.md` index absorbed, not ported); borderline api-vs-core calls recorded in the detail table |
| `conventions/` (README, command-naming, coding-style-pointer, result-statuses) | `reference/conventions/` | Canonical-owner rule preserved | migrated (doc-08c): 4 pages copied verbatim-ish + footers; canonical-owner rules preserved |
| `execution/` (README + 9 pages + examples/) | `core/execution/` | Feature deep-dive; quickstart stays consumer-facing in `guides/` | migrated (doc-08b) |
| `integration/` (README, lx-layers, modules, interfaces, docker-java-21) | `guides/integration/` | `interfaces.md` contract catalog also feeds `api/` | migrated (doc-08a) |
| `logging/` (README, file-logging, per-task-logs, audit) | `core/logging/` | | migrated (doc-08b) |
| `network/` (README, error-model) | `core/network/` | | migrated (doc-08b) |
| `performance/` (README + 8 pages + examples/) | `core/performance/` | | migrated (doc-08b) |
| `terminal/` (README) | `core/terminal/` | Thin single page — consolidation candidate resolved here (doc-01 IA note 2): terminal *feature* docs → `core/terminal/`, terminal *usage* (`usage/terminal.md`) → `operations/terminal.md` (doc-08a) | migrated (doc-08b) |
| `usage/` (README + 7 pages) | `guides/` | Task-oriented pages keep names (`configuration.md`, `terminal.md`, `execution-quickstart.md`, …) | migrated (doc-08a): 7 pages → `guides/` (+ `usage/README.md` absorbed into the authored `guides/README.md` index); `terminal.md` → `operations/terminal.md` per doc-08a scope |
| root `getting-started.md` | `guides/getting-started.md` | | migrated (doc-08a) |
| root `migration.md` | `guides/migration.md` | Version-migration content stays versioned — see note below | migrated (doc-08a) |
| root `known-issues.md` | `operations/known-issues.md` | | migrated (doc-08a) |
| root `platform-support.md` | `operations/platform-support.md` | | migrated (doc-08a) |
| root `README.md` | superseded by `docs/README.md` | Doc map ported into the top-level index; version/boot-contracts content moves to `guides/` + `reference/` as applicable | superseded (doc-08d): doc map ported into `docs/README.md`; `docs/2.0.0/README.md` stays frozen as the 2.0.0 snapshot's own index |

## `components/` split detail

| Pages | Target | Rationale |
|---|---|---|
| `ModuleManager`, `Modules`, `ModuleBuilderControllerModule` | `core/modules/` | Framework internals, not consumer API |
| `CoreBootstrapModule`, `CoreStarterModule`, `CoreRuntimeStatus`, `CoreLifecycleStatus`, `LifecycleControllerModule`, `ShutdownControllerModule`, `EnvironmentModule` | `core/bootstrap/` | Boot/lifecycle surface |
| `SecretManagerModule`, `VaultServerAdapterModule`, `SslSetterModule`, `HttpClients`, `NetworkRequestSenderModule`, `NetworkRequestStage` | `core/` (network/secrets sub-area per doc-03 layout) | Infrastructure features |
| `Execution*Module`, `ExecutionStrategies`, `CycleControllerModule`, `DataLoadControllerModule`, `AppActivityControllerModule`, `PerformanceMonitorModule` | `core/` (execution/performance sub-area) | Feature modules — cross-linked from `core/execution/`, `core/performance/` |
| `Output`, `ProcessingResult`, `Parse`, `Sensitive`, `ExceptionDiagnostics`, `CallerUtil`, `FileLogging`, `TaskLogging`, `LogOutputModule`, `TerminalProgress`, `TerminalInputStreamModule`, `CommandSetterModule`, `ConsoleControllerModule` | `api/` or `core/` per doc-03 contract audit | Public utility/tooling surface — final split decided when `api/` pages are authored (doc-03) against the real `interfaces/` contracts |

`components/README.md` is the directory index for the 42 component pages — it
is **not ported as a page**; its doc-map role is absorbed by the new `api/`
and `core/` index pages authored by doc-03 against the contract audit.

### doc-08c decided targets (all 41 content pages; README index not ported)

| Page | Landed at | Note |
|---|---|---|
| `ModuleManager.md`, `Modules.md`, `ModuleBuilderControllerModule.md` | `core/modules/` | as mapped |
| `CoreBootstrapModule.md`, `CoreStarterModule.md`, `CoreRuntimeStatus.md`, `CoreLifecycleStatus.md`, `LifecycleControllerModule.md`, `ShutdownControllerModule.md`, `EnvironmentModule.md` | `core/bootstrap/` | as mapped |
| `DataLoadControllerModule.md` | `core/bootstrap/` | borderline call: map row grouped it with execution/performance, but it orchestrates bootstrap Phase-2 env/secret loading (`LxDataLoadControllerInt`) — boot machinery, placed with `EnvironmentModule` |
| `SecretManagerModule.md`, `VaultServerAdapterModule.md` | `core/` root (`SecretManagerModule.md`, `VaultServerAdapterModule.md`) | secrets sub-area is a flat page (`secrets-management.md`), not a directory — class pages sit beside it |
| `SslSetterModule.md`, `HttpClients.md`, `NetworkRequestSenderModule.md`, `NetworkRequestStage.md` | `core/network/` | as mapped (network sub-area) |
| `ExecutionManagerModule.md`, `ExecutionMetricsRegistryModule.md`, `ExecutionCancellationTokenModule.md`, `ExecutionModule.md`, `ExecutionProfileResolverModule.md`, `ExecutionSchedulerModule.md`, `ExecutionWorkerPoolModule.md`, `ExecutionStrategies.md`, `CycleControllerModule.md`, `AppActivityControllerModule.md` | `core/execution/` | as mapped (execution sub-area) |
| `PerformanceMonitorModule.md` | `core/performance/` | as mapped (performance sub-area) |
| `FileLogging.md`, `TaskLogging.md` | `core/logging/` | borderline call: topic pages, not contracts — placed with the logging deep-dive they feed (`file-logging.md`, `per-task-logs.md`) |
| `TerminalProgress.md`, `TerminalInputStreamModule.md`, `CommandSetterModule.md`, `ConsoleControllerModule.md` | `core/terminal/` | borderline call: terminal-internal rendering/command-registration machinery — the consumer contract is `LxProgress*Int`/`LxCommand*Int` in `api/interfaces/` |
| `CallerUtil.md`, `ExceptionDiagnostics.md`, `LogOutputModule.md` | `core/` root | borderline call: `tools.debugging` internals — `LogOutputModule`'s sink contract is exercised by tests/embedders but the page documents pipeline internals, not a consumer interface |
| `ProcessingResult.md`, `Parse.md`, `Output.md`, `Sensitive.md` | `api/components/` (new) | borderline call: concrete public utility classes consumers call directly (`ProcessingResult` factories, `Parse.toX`, `Output` printing, `@Sensitive` on consumer config) — public utility surface per the map's api/components target |
| `components/README.md` | not ported | index absorbed by `api/README.md` + `core/README.md` per map note |

## New areas with no `docs/2.0.0/` source

| Target | Content owner |
|---|---|
| `api/` per-interface pages + Javadoc retrofit | doc-03 (D29) |
| `testing/` | doc-03+ (new content, mat-* test artifacts as source) |
| `development/` onboarding | doc-06 |
| `operations/` runbook depth | doc-03+ as gaps surface |
| Mermaid diagram set, consolidated config reference | doc-04 |
| feature→doc traceability, doc CI | doc-05 |
| docs maintenance process | doc-07 |

## Versioning note

`docs/2.0.0/` is **not deleted** by this migration — it remains the frozen
snapshot for the 2.0.0 release line while pages are copied into the top-level
tree. At the next release cut the top-level tree becomes the living
documentation source for that line, stale `docs/2.0.0/` copies are reconciled,
and `docs/2.0.0/` stays as the point-in-time archive. doc-06 codifies this
convention in the versioning note.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
