# ModuleBuilderController

`core.builders.ModuleBuilderController` — orchestrates the builders. Each method runs a builder,
checks its `ProcessingResult` and stores the module in `ModuleManager` only on success.

| Method | Builds |
|--------|--------|
| `builBasicConfigModules()` | `DebuggingConfigurations`, `MainConfigurations` (Phase 1) |
| `buildBasicTools()` | `ObjectMapper`, `Scanner(System.in)` (Phase 1) |
| `buildAdditionalConfigModules()` | `VaultConfigurations`, `NetworkConfigurations`, `ClientsConfigurations` (Phase 2) |
| `buildHttpClients()` | the three `HttpClient`s (Phase 2, run again after secrets load) |

A failed builder leaves the previous value in place — on a cold start that is the no-arg
default with `ARE_SET = false`.
