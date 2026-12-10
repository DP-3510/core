# ModuleBuilderController

`io.github.dp3510.core.builders.ModuleBuilderController` — orchestrates the builders. Each result-returning method runs
a builder, checks its `ProcessingResult`, and stores the module in `ModuleManager` only on success.

| Method | Builds |
|--------|--------|
| `buildBasicConfigModules()` | legacy `void` compatibility method for `DebuggingConfigurations`, `FileLoggingConfigurations`, and `MainConfigurations` (Phase 1) |
| `buildBasicConfigModules(Environment)` | result-returning overload for the same Phase 1 configurations |
| `buildBasicConfigModulesWithResult()` | result-returning runtime-environment form for the same Phase 1 configurations |
| `buildBasicTools()` | legacy `void` compatibility method for basic tools |
| `buildBasicToolsWithResult()` | result-returning basic-tools build |
| `buildAdditionalConfigModules()` | legacy `void` compatibility method for Phase 2 configurations |
| `buildAdditionalConfigModules(Environment)` | result-returning overload for Phase 2 configurations |
| `buildAdditionalConfigModulesWithResult()` | result-returning runtime-environment form for Phase 2 configurations |
| `buildDefaultHttpClient()` | result-returning default secure `HttpClient` build, or clears it when disabled |
| `buildTrustEveryOneHttpClient()` | result-returning optional insecure fallback `HttpClient` build, or clears it when disabled |
| `buildHttpClients()` | legacy `void` compatibility method for all configured clients |
| `buildHttpClientsWithResult()` | result-returning build for all configured clients |

The legacy misspelled `builBasicConfigModules()` method remains available and delegates to the same
implementation. The corrected `buildBasicConfigModules` spelling is preferred in new code.

A failed builder leaves the previous configuration value in place — on a cold start that is the no-arg
default with `ARE_SET = false`. HTTP client rebuilds intentionally clear disabled clients so stale
instances are not reused.
