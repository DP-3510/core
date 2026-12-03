# ModuleBuilderController

`io.github.dp3510.core.builders.ModuleBuilderController` — orchestrates the builders. Each method runs a builder,
checks its `ProcessingResult`, and stores the module in `ModuleManager` only on success.

| Method | Builds |
|--------|--------|
| `buildBasicConfigModules()` | `DebuggingConfigurations`, `MainConfigurations` (Phase 1) |
| `buildBasicTools()` | `ObjectMapper`; creates `Scanner(System.in)` only if no scanner is already installed (Phase 1) |
| `buildAdditionalConfigModules()` | `VaultConfigurations`, `NetworkConfigurations`, `ClientsConfigurations` (Phase 2) |
| `buildDefaultHttpClient()` | the default secure `HttpClient`, or clears it when disabled |
| `buildTrustEveryOneHttpClient()` | the optional insecure fallback `HttpClient`, or clears it when disabled |
| `buildHttpClients()` | all configured `HttpClient`s; disabled clients are cleared from the registry |

All methods return `ProcessingResult<Boolean>`. A failed builder leaves the previous configuration
value in place — on a cold start that is the no-arg default with `ARE_SET = false`. HTTP client
rebuilds intentionally clear disabled clients so stale instances are not reused.
