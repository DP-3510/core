# ModuleBuilderControllerModule

`io.github.dp3510.core.builders.ModuleBuilderControllerModule` — orchestrates the builders. Each
result-returning method runs a builder, checks its `ProcessingResult`, and stores the module in
`ModuleManager` only on success. It implements `LxModuleBuilderControllerInt`.

| Method | Builds |
|--------|--------|
| `buildLxModules()` | Phase 1 basic modules, then Phase 2 additional modules |
| `buildBasicModulesWithResult()` / `buildBasicModules(LxEnvironmentInt)` | `DebuggingModule`, `FileLoggingModule`, `MainModule`, `PerformanceModule`, `PerformanceTuningModule`, `ExecutionModule` |
| `buildAdditionalModulesWithResult()` / `buildAdditionalModules(LxEnvironmentInt)` | `VaultModule`, `NetworkModule`, `ClientsModule` |
| `assemblePerfModuleWithResult()` | `PerformanceConstraintsModule` plus perf engine assembly, run after all config modules are built |
| `buildLxTools()` | Basic tools, then all configured HTTP clients |
| `buildBasicToolsWithResult()` | `ObjectMapper`, `Scanner`, and the terminal progress controller (`ModuleManager.initTerminalProgressController()`) |
| `buildDefaultHttpClient()` / `buildCustomHttpClient()` / `buildTrustEveryOneHttpClient()` | One `HttpClient` kind, or clears it when disabled |
| `buildHttpClientsWithResult()` | All configured HTTP clients driven by `ClientsModule` flags |

The deprecated `void` builder entry points were removed in `2.0.0`; every public build method returns
`ProcessingResult<Boolean>` (see [migration](../../guides/migration.md) appendix A.5).

A failed builder leaves the previous configuration value in place — on a cold start that is the no-arg
default with `ARE_SET = false`. HTTP client rebuilds intentionally clear disabled clients so stale
instances are not reused.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
