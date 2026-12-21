# Docs coverage map — evergreen `docs/` vs `src/main` surface

- Researcher: 58ac6d1b (read-only; artifact persisted by orchestrator)
- Date: 2026-12-17

## 1. Evergreen docs inventory

| Tree | Pages | Covers |
|------|-------|--------|
| `docs/api/interfaces/` | 13 pages | All ~99 `interfaces/` types grouped by package — per-type sections with real signature blocks + behavioral prose |
| `docs/api/spi/` | 1 page | 11 engine-internal `execution/spi` contracts |
| `docs/api/components/` | 4 pages | `ProcessingResult`, `Parse`, `Output`, `Sensitive` |
| `docs/core/` (top) | ~12 pages | ModuleManager/module-registry, module-security, dependency graphs, env builders, bootstrap/lifecycle, output conventions, secrets, http-clients, network-request-sender, tool pages |
| `docs/core/bootstrap/` | 8 pages | CoreBootstrap/CoreStarter/RuntimeStatus/LifecycleStatus/DataLoad/Environment/LifecycleController/ShutdownController |
| `docs/core/execution/` | 11 module pages + 4 examples | Execution* modules, strategies, contracts, configuration, multi-task, observability |
| `docs/core/logging/` | 5 pages + 3 examples | FileLogging, TaskLogging, file-logging, per-task-logs, audit |
| `docs/core/modules/` | 3 pages | ModuleManager, Modules POJO index, ModuleBuilderControllerModule |
| `docs/core/network/` | 5 pages + 2 examples | HttpClients, sender, stage, SslSetter, error-model |
| `docs/core/performance/` | 8 pages + 2 examples | perf-module, monitor, adaptive, gc, memory, metrics, profiles, configuration |
| `docs/core/terminal/` | 5 pages | README + CommandSetter/ConsoleController/TerminalInputStream/TerminalProgress |
| `docs/architecture/` | 2 pages | package layout + module-orientation (mermaid) |
| `docs/reference/configuration/variables/` | ~130 pages | Per-variable pages, 11 groups — closest per-member precedent |
| `docs/reference/conventions/` | 3 pages | style pointer, command naming, result statuses |
| `docs/guides|operations|testing|development/` | ~30 pages | guides, ops, guarantees registry, onboarding |

## 2. Granularity actually used (sampled)

- `docs/api/interfaces/execution.md`, `progress.md` — per-*type* sections: full signature blocks + inline per-method comments + behavioral prose + usage snippets. Method-level semantics exist but no per-method pages/anchors.
- `docs/api/components/ProcessingResult.md` — per-class page by member category.
- `docs/core/execution/ExecutionManagerModule.md` — per-type page with `Public surface` method table — the per-type module-page standard.
- `docs/reference/configuration/variables/*/<VAR>.md` — per-*variable* page, fixed skeleton (Name/Type/Required/Default/Purpose/Example/Used-by table/Stored-in/Related) + footer. **The per-member granularity precedent to clone.**

## 3. Coverage matrix — package → doc → granularity → gap

| Source package | Doc page(s) | Granularity | Gap |
|---|---|---|---|
| `builders/` (16 builders + controller) | env-builders aggregate + 1 per-type | aggregate | No per-builder pages (env builders, 3 http-client builders) |
| `core/` (~10 types) | module-registry, universal-registry, bootstrap/*, ModuleManager | per-type for bootstrap/registry | `CoreVersion`, `CoreBootstrapProgressModule`, `RegistryBootstrapModule`, `ModuleManagerModule` — inside aggregates only |
| `execution/` (~25) | 10 per-module + strategies grouped | per-type for 10 | ParallelTaskScheduler, SequentialTaskScheduler, StrategySelector, TaskProcessorAdapter, TaskLogSupport, TaskRunExecutionSupport, contexts — no pages |
| `execution/models/` (~25) | inside contracts/observability | inline only | **No per-model pages** |
| `interfaces/` (99) | 13 grouped api pages | per-type in group pages | Full type coverage; not per-method |
| `lifecycle/` (4) | 2 per-type | per-type | `ShutdownHandler`, `CoreLifecycleState` — no pages |
| `loaders/` (4) | DataLoad page + secrets feature | per-type+feature | 3 loader modules — no dedicated pages |
| `modules/` (10 config POJOs) | Modules.md index + env-var pages | index+per-var | No per-config-module pages (Clients/Debugging/Main/Network/Performance/PerfTuning/RootProtection/Vault) |
| `modules/perf/` (~34) | performance feature pages only | feature-level | **No per-type pages: ~18 modules + ~16 models** |
| `registry/` (7) | universal-registry + module-registry | subsystem | No per-type pages (RegistryModule, ManagerModule, EntryModule, MutationBatch, OperationEvent*) |
| `secrets/` | SecretManagerModule.md | per-type | None |
| `security/` (12) | module-security.md | subsystem | **No per-type pages** (Token*/policy/event modules) |
| `terminal/` (~30 incl. 28 commands) | terminal/README + 4 helper pages; ops command table | subsystem+helpers | No TerminalModule/CommandController pages; commands only as table rows; tools/ helpers partial |
| `tools/` (Output/Parse/EnvironmentModule) | api component pages | per-type | None |
| `tools/adapters/` | VaultServerAdapterModule.md | per-type | None |
| `tools/debugging/` (~25) | LogOutput/CallerUtil/ExceptionDiagnostics/ProcessingResult + logging feature pages | mixed | **No per-type pages for sinks, pipeline (LogEvent/Generator/Processor/Router/Pipeline), TaskLogSession, TerminalSessionCapture, RuntimeDegradedMode, CoreOperationEvent*, audit/*** |
| `tools/network/` (5) | network pages | per-type for 2 | BufferedHttpResponse, BodyBudget, BodyReader — no pages |
| `tools/performance/` (3) | PerformanceMonitorModule.md | per-type for 1 | PerformanceMetrics, LineBuilder — no pages |
| `tools/progress/` (~15) | TerminalProgress.md + api/interfaces/progress.md | per-type for 1 | **No per-type pages for ~14 renderer/controller/runner internals** |
| `tools/security/` | Sensitive.md | per-type | None |

**~190 uncovered types**, concentrated: modules/perf (~34), execution/models (~25), tools/debugging (~20), tools/progress (~15), terminal commands (28), builders (16), security (12), registry (7), modules POJOs (8), loaders (3), stragglers.

## 4. House conventions (binding)

- **No invented behavior** — every claim verified against source; defaults cited to source class.
- **Subsystem page skeleton** (`templates/subsystem-page.md`): `**Source:**`/`**API surface:**`/`**Audience:**` header, `## Purpose`, `## Configuration` (or `N/A —`), `## Usage`, `## Behavior notes`, optional `## Diagrams`, `## Related`, footer.
- **Footer**: `**Last verified:** <version> — YYYY-MM-DD` last non-empty line; enforced by check-freshness.py (warn 180d, fail 365d; `docs/templates/` + `docs/<digit>*/` exempt).
- **Gate**: markdownlint → check-links → check-mermaid → check-freshness; CI-blocking.
- One canonical owner per fact; index pages link, never restate. Relative links only. No Javadoc duplication (api pages = narrative+examples; D29 Javadoc separate). Tables for enumerations; third person reference, second guides. American English.

## 5. Recommended target structure

1. Keep `docs/api/interfaces/*.md` as contract owners; add per-method detail inside existing type sections OR create `docs/reference/api/<pkg>/<Type>.md` pages cloning the env-var skeleton — planners decide (open question below).
2. Add per-type subsystem pages under `docs/core/<area>/` for the ~190 gaps, reusing `templates/subsystem-page.md`; new subdirs matching source packages (`docs/core/{progress,debugging,security,registry,loaders,builder-perf?}`).
3. Every new page: footer + index updates (`docs/README.md`, `docs/core/README.md`, `docs/api/README.md` counts) + check-docs.sh pass.
4. Ordering mirrors source layout; feature pages stay behavior owners, per-type pages link to them.

## 6. Open questions

- Per-method detail: subsections in existing contract pages vs new `docs/reference/api/` tree (env-var skeleton precedent supports latter; one-owner rule favors former).
- `terminal/tools/` helpers — internal-only, borderline page-worthy.
- Env-var page count ~130 vs "all 122" claim — recount needed (post-snapshot additions like HTTP_BODY_READER_POOL_SIZE).

## 7. Sources inspected

`docs/README.md`, `docs/DOCUMENTATION_STANDARDS.md`, `docs/templates/subsystem-page.md`, `docs/api/README.md`, `docs/api/interfaces/{execution,progress}.md`, `docs/api/components/ProcessingResult.md`, `docs/core/execution/ExecutionManagerModule.md`, env-var page sample, `tools/docs/*`, full `docs/**` + `core/src/main/java/**` listings.
