# Core framework internals

Subsystem pages for the **core framework layer** (`io.github.dp3510.core`) — the
boot/runtime machinery every consumer of `io.github.dp-3510:core` runs on:
module registry, the universal registry and log event pipeline, bootstrap and
lifecycle, secrets management, network egress, HTTP clients,
variables/module builders, and the output/progress conventions.

These are **gap-fill pages**: they consolidate the cross-cutting behavior that
the per-component pages under [README.md](README.md) (module, bootstrap,
network, secrets, execution, performance, logging and terminal sub-areas) and
[api/components/](../api/components/) describe one class at a time, and
they cover the areas that had no dedicated
feature page (secrets management above all — see
`plan/external-audit/research/docs-inventory.md` §2, a local planning artifact
not shipped with the repo). They do not replace the component pages; each page
links its sources. For the system-level view — package layout, the verified
bootstrap/execution/shutdown diagrams, and the perf plane — see
[architecture/README.md](../architecture/README.md).

| Page | Covers |
|------|--------|
| [secrets-management.md](secrets-management.md) | `LxSecretStoreInt` store, var→Vault secret loading order, `char[]` lifecycle, secret terminal commands — runnable walkthrough: [secrets-management.example.md](secrets-management.example.md) |
| [secret-lifecycle.md](secret-lifecycle.md) | Central JVM-erasure-limits doc: per-area secret representation (`char[]`/handles/`String` residuals), wipe guarantees, redaction cross-refs |
| [module-registry.md](module-registry.md) | `ModuleManager` facade, typed/keyed registries, fixed-root contract, builder/factory registries — runnable walkthrough: [module-registry/examples/custom-locked-store.md](module-registry/examples/custom-locked-store.md) |
| [bootstrap-and-lifecycle.md](bootstrap-and-lifecycle.md) | `CoreBootstrapModule`/`CoreStarterModule` boot sequence, lifecycle states, shutdown |
| [network-request-sender.md](network-request-sender.md) | `LxNetworkClientInt` fixed root, retry/stage-classified sender, response-body cap and reader |
| [http-clients.md](http-clients.md) | `DEFAULT`/`CUSTOM`/`TRUST_EVERY_ONE` clients, `CLIENTS_MODULE` knobs, fallback order |
| [variables-and-module-builders.md](variables-and-module-builders.md) | `LxVariablesInt`, `builders/variables/modules/*` pattern, `LxConfigurableInt` module POJOs |
| [output-and-progress-conventions.md](output-and-progress-conventions.md) | `Output` formatting/redaction, `ProcessingResult` factories, progress-session mechanics |
| [universal-registry.md](universal-registry.md) | `LxRegistryInt`/`LxRegistryManagerInt` contracts, `RegistryModule` stores, bootstrap UNLOCK/LOCK phases, root-protection modes + `LxTokenInt` root-mutation tokens, log event pipeline (`LogEvent` + `LogEventCategory` -> intercept -> process -> route), store migration map |
| [module-security.md](module-security.md) | `LxModuleSecInt` security contract, `LxSecurityPolicyInt` policies, `LxTokenManagerInt` token lifecycle (issue → validate → consume/revoke), `char[]` secret model, protection modes, user opt-in guide |
| [module-dependency-graphs.md](module-dependency-graphs.md) | Module dependency graphs (mermaid): bootstrap wiring order, `ModuleManager` lazy-init chains, execution/perf engine composition, secrets+network egress, terminal/command re-entry — every edge verified against source |

## Component references

Per-class pages migrated from `docs/2.0.0/components/` (copy semantics — the
frozen originals are untouched; the public utility surface lives under
[api/components/](../api/components/) instead):

| Area | Index | Covers |
|------|-------|--------|
| [modules/README.md](modules/README.md) | registry + builders | `ModuleManager`, the twelve `modules/` config POJOs, `ModuleBuilderControllerModule` |
| [bootstrap/README.md](bootstrap/README.md) | boot/lifecycle | `CoreBootstrapModule`, `CoreStarterModule`, lifecycle/runtime status snapshots, lifecycle + shutdown controllers, `VariablesModule`, `DataLoadControllerModule` |
| [network/README.md](network/README.md) | egress + TLS | `HttpClients`, `NetworkRequestSenderModule`, `NetworkRequestStage`, `SslSetterModule` (also the feature deep-dive index above) |
| [execution/README.md](execution/README.md) | engine modules | `Execution*Module` set, `ExecutionStrategies`, `CycleControllerModule`, `AppActivityControllerModule` (also the feature deep-dive index above) |
| [performance/README.md](performance/README.md) | perf plane | `PerformanceMonitorModule` (also the feature deep-dive index above) |
| [logging/README.md](logging/README.md) | file/task logging | `FileLogging`, `TaskLogging` topic pages (also the feature deep-dive index above) |
| [terminal/README.md](terminal/README.md) | `$` CLI internals | `TerminalProgress`, `TerminalInputStreamModule`, `CommandSetterModule`, `ConsoleControllerModule` (also the feature deep-dive index above) |
| core root | secrets + debugging | [SecretManagerModule.md](SecretManagerModule.md), [VaultServerAdapterModule.md](VaultServerAdapterModule.md), [CallerUtil.md](CallerUtil.md), [ExceptionDiagnostics.md](ExceptionDiagnostics.md), [LogOutputModule.md](LogOutputModule.md) |

## Feature deep-dives

Migrated from `docs/2.0.0/` (copy semantics — the frozen originals are untouched;
per-page claims were re-verified against current `dev` source during migration):

| Area | Index | Covers |
|------|-------|--------|
| [execution/README.md](execution/README.md) | workload/task/cycle engine | consumer contracts, two-plane configuration, data/batch/execution strategies, lifecycle + cooperative cancellation, observability, runnable-shaped examples |
| [performance/README.md](performance/README.md) | `modules/perf` perf plane | perf-module architecture, all 35 `PERF_*` vars, memory pressure machine, GC control, adaptive policy, metrics/persistence, workload profiles, examples |
| [network/README.md](network/README.md) | `tools/network` egress | `LxNetworkClientInt` sender, retry/stage-classified error model, body budgets, client configuration surface |
| [logging/README.md](logging/README.md) | file + per-task logging | `FILE_LOGGING_*` surface, two-level session tree, `tasks/` per-task logs, `$ log-sessions`/`$ log-audit` audit pair |
| [terminal/README.md](terminal/README.md) | interactive `$` CLI | console stream, command registry + routing, all built-in commands, progress output, custom commands |

The gap-fill pages above remain the cross-cutting owners (registry, bootstrap,
secrets, network sender, HTTP clients, builders, output/progress); the deep-dives
and component references link back to them where surfaces overlap. The
`docs/2.0.0/` migration is complete for the areas this index covers — remaining
frozen-tree pointers (if any) are tracked by
[MIGRATION_MAP.md](../MIGRATION_MAP.md).

All pages follow [DOCUMENTATION_STANDARDS.md](../DOCUMENTATION_STANDARDS.md)
and [templates/subsystem-page.md](../templates/subsystem-page.md); every
config default cited is verified against `modules/*Module.java` and
`builders/variables/*` / `builders/clients/`.

---

**Last verified:** 2.0.0 — 2026-12-30
