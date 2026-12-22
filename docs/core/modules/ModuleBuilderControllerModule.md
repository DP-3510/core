# ModuleBuilderControllerModule

`io.github.dp3510.core.builders.ModuleBuilderControllerModule` — orchestrates the builders. Each
result-returning method runs a builder, checks its `ProcessingResult`, and stores the module in
`ModuleManager` only on success. It implements `LxModuleBuilderControllerInt`.

| Method | Builds |
|--------|--------|
| `buildLxModules()` | Phase 1 basic modules, then Phase 2 additional modules |
| `buildBasicModulesWithResult()` / `buildBasicModules(LxEnvironmentInt)` | `DebuggingModule`, `FileLoggingModule`, `MainModule`, `PerformanceModule`, `PerformanceTuningModule`, `ExecutionModule`, `RootProtectionModule`, `SecurityModule`, `ProgressModule`, `TerminalConfigurationsModule` (since `2.0.0-beta-01` — the nine `TERMINAL_*` editor/engine knobs) |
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

**Default-preset fallback (since 2.0.0-beta-01):** when `CORE_DEFAULT_PRESET_FALLBACK=true`, a
failed `build()` inside either core module group does not fail the group — the controller calls
the builder's `LxBuildableInt.buildDefaultPreset()` and places the factory-default module instead.
The original failure keeps its `ERROR` logs and the fallback logs a `WARNING` naming the module
key; a preset that is unavailable or also fails leaves the group failure unchanged. The flag is
parsed once per group call and applies to **every** module in both groups with no exclusions —
including `main-module`, whose empty-environment preset has `CORE_AUTO_START=false` and therefore
skips the full bootstrap. Only the twelve env builders support presets (they rebuild against an
empty environment); builders without an override — the HTTP client builders — inherit the
interface default and simply keep the original failure. See
[../reference/configuration/variables/modules/CORE_DEFAULT_PRESET_FALLBACK.md](../../reference/configuration/variables/modules/CORE_DEFAULT_PRESET_FALLBACK.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
