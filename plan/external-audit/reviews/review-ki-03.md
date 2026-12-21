# Review — ki-03 (seeded-module bootstrap null-safety, D8)

- step: ki-03 · stage: implementation · review round 1 · 2026-12-16
- verdict: **APPROVED** (source-level review; reviewer lacked exec — focused tests re-run by orchestrator, see below)

## Evidence inspected (reviewer-produced, source-level)

`CoreStarterModule.java` (full), `CoreStarterSeededModulesTest.java` (full), `ModuleManagerModule.java` (`seedDefaults:495-512`, `removeModule:185`, `storeModule:416`, `resetForTests:466`), `ModuleManager.java` (`getEnvironment:100`, `setEnvironment:104`, `setCoreLifecycleStatus:243-248`, `getSecretManager:344`, `getCustom/Default/TrustEveryOneHttpClient:408-428`, `initAppActivity:550`, `initNetworkClient:381`, `initTerminalProgressController:485`), `ModuleBuilderControllerModule.java` (`BASIC_MODULE_KEYS:52-59`, `ADDITIONAL_MODULE_KEYS:61-65`, `storeModule` put-semantics:461), `DataLoadControllerModule.java`, `NetworkSecretsEnvLoaderModule.java`, `VaultSecretsEnvLoaderModule.java`, `NetworkSecretsLoaderModule.java`, `CustomHttpClientBuilder.java:42`, `AppActivityControllerModule.java` (`isAppActive` null-safe :107-109, `changeAppActivity` null-guard :237-240), `CoreBootstrapModule.java`, `EnvironmentModule.of:43`, `STATUS.md` ki-03 row + evidence entry.

## Key findings

1. **(a) Spec compliance — PASS.** `validateSeededModules` runs first in `processing()` (`CoreStarterModule.java:79`) and returns `ProcessingResult.error(LogStatus.ERROR, "...seeded module [LxEnvironmentInt] is not registered.")` at `:58` — names the module, no NPE. Every remaining seeded-module dereference is guarded: `FileLoggingModule` `:111-115`, `MainModule` `:135-139`, `LxSecretStoreInt` (SSL-gated) `:164-171`, `networkModule` null-check `:164`, `clientsModule` null-check `:206`, `secretManager != null` short-circuit `:211`. No unconditional seeded-module deref remains; `initAppActivity`/`initNetworkClient`/`initTerminalProgressController` are all null-safe or self-healing.
2. **(b) Inventory claim — CONFIRMED independently.** `seedDefaults` seeds 9 typed modules + self. Only `LxEnvironmentInt` is unconditionally required and never rebuilt (consumed by `buildBasicModules(env)` at `:93`; explicit ctor arg re-registers via `setEnvironment` `:88`). `LxSecretStoreInt` is required only under `NetworkModule.SSL_ENABLED` — all three consumers gate on SSL (`NetworkSecretsEnvLoaderModule:38`, `VaultSecretsEnvLoaderModule:53`, `NetworkSecretsLoaderModule:140`), and the bootstrap check precedes `loadEnvSecrets`/`loadRemoteSecrets`. All other seeded modules are rebuilt by `buildBasicModules`/`buildAdditionalModules` via `storeModule` put (`ModuleManagerModule:427`), `CoreLifecycleStatus` is recreated by `setCoreLifecycleStatus` (`ModuleManager.java:247`), `HttpClientModules` accessors are null-safe, registry/terminal/progress/network-sender are fixed-root protected.
3. **(c) Named errors in secret-loader paths — CONFIRMED:** `NetworkSecretsEnvLoaderModule:43`, `VaultSecretsEnvLoaderModule:33`, `NetworkSecretsLoaderModule:149`, `CustomHttpClientBuilder:42` (WARNING — intentional soft-fail, its result is ignored at `CoreStarterModule:215`).
4. **(d) Tests prove the contract:** named `LxEnvironmentInt` error + `LogStatus.ERROR` (`:64-74`); explicit-env recovery (`:76-88`); SSL-on missing secret store → named error (`:90-103`); SSL-off (`:105-115`) and basic-bootstrap (`:117-127`) allowed; optional-removal loop over all 7 remaining seeded types (`:129-156`).
5. **(f) `CoreLifecycleState.FAILED` consistency — PASS.** The new missing-environment path records FAILED at `:57`, matching every other bootstrap failure path (`:100,112,136,154,168,...`).

## Non-blocking observations

- **Cross-step dependency:** the test uses `ModuleManager.resetForTests()` (`ModuleManager.java:93` → `ModuleManagerModule.resetForTests:466`), which is sibling **ki-05**'s in-flight work. If ki-05 is rejected, this test won't compile.
- Residual race: `NetworkSecretsLoaderModule.putSecrets:120,128` re-fetches `getSecretManager()` and derefs without a null check — reachable only after the `:148` check; a concurrent mid-execute removal could still produce a generic EXCEPTION. Outside D8's bootstrap-removal scope.
- `CoreStarterModule:120-121` calls `bootstrapProgressModule.advance()` before `completeFailed()` on the file-logging-start failure — pre-existing quirk, untouched by this step.

## Orchestrator-produced verification

(reviewer lacked exec; focused tests re-run by orchestrator — see STATUS.md evidence log)
