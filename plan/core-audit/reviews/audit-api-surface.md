# Audit — API Surface & Downstream Risk (core 2.0.0-beta-01-SNAPSHOT)

Lens: what could break or surprise the ~18 downstream consumers (L1 SDKs, L2 apps).
Scope: `core/src/main/java`, `core/pom.xml`, `core/japicmp-baseline.sh`, `.github/workflows/ci.yml`.

## Severity summary

| Severity | Count |
|---|---|
| HIGH | 3 |
| MEDIUM | 5 |
| LOW | 4 |

---

## HIGH

### H1 — japicmp baseline is self-referential and fully advisory; BC breaks land silently
- `core/pom.xml:325-330` — every `breakBuild*` flag is `false`; the report can never fail the build.
- `core/japicmp-baseline.sh:31` — baseline defaults to `HEAD~1` (previous commit, not the last published release). Per-commit deltas are tiny; cumulative drift since `1.5.x` is invisible.
- `core/japicmp-baseline.sh:38-50` — on ANY baseline failure the script copies the *current* jar as baseline → guaranteed-empty diff. `JAPICMP_BASELINE_REQUIRED` is never set in `.github/workflows/ci.yml:56` (`mvn clean verify` only).
- Consumer impact: any public signature change ships undetected into all 18 repos. For a 2.0.0 bump this is the single largest silent-break vector.

### H2 — ModuleManager static global state + concrete-class surface is the real consumer API, not the `*Int` interfaces
- `core/core/ModuleManager.java:67` — static volatile singleton registry; process-wide state means one consumer's `replaceModule` affects all.
- Concrete-typed getters couple consumers to implementation classes: `getMainModule()` → `MainModule` (l.325), `getClientsModule()` → `ClientsModule` (l.345), `getExecutionModule()` → `ExecutionModule` (l.357), `getTerminal()` → `TerminalModule` (l.1119). Config is exposed as `public final` fields named after env vars (`ClientsModule.java:31-86`, `ExecutionModule.java:21-39`) — these field names are de-facto API that japicmp does flag, but nothing else protects them.
- `getAdditionalModules(String)` returns raw `Object` requiring an unchecked cast (l.568); the documented pattern (protocol §6) is `(InfraPlaneAdapter) ModuleManager.getAdditionalModules("infra-plane-adapter")` — a `ClassCastException` trap. A safer typed `requireAdditionalModule(key, Class)` exists (l.550) but is not the documented path.
- One-way latches `OUT_OF_MEMORY_DETECTED` (l.199), `KEEP_ALIVE_TERMINAL_ENGAGED`/`NORMAL_TERMINAL_SESSION_ESTABLISHED` (l.228-229) can only be cleared via `resetForTests()` — consumers embedding core in long-running hosts (or running several apps in one JVM in tests) cannot reset production state.
- `ProcessingResult.success/error(...)` invoked purely for logging side-effects with discarded returns (l.148, 518, 559, 573, 582) — consumers copying the pattern will misuse the result type.

### H3 — `FILE_LOGGING_ENABLED=true` + unset `FILE_LOGGING_BASE_DIRECTORY` silently creates a `not-set/` directory in the process CWD
- Default is the literal string `"not-set"`: `FileLoggingModuleBuilder.java:122`.
- `FileLoggingControllerModule.java:112-113` — `Paths.get(module.FILE_LOGGING_BASE_DIRECTORY)` + `Files.createDirectories` with no `"not-set"` guard → a relative `not-set/` log tree in whatever directory the JVM was launched from. Docker images and services with read-only workdirs will get confusing failures or silent garbage dirs.

## MEDIUM

### M1 — Env knobs read outside configurations modules (§7/§11 violations)
- `MAIN_MODULE_NEVER_TERMINATE_MODE` — read ad-hoc at call time in `CoreStarterModule.java:161` (`isJvmLivenessFlagEnabled`) and `ShutdownControllerModule.java:204,272`; it is NOT parsed by `MainModuleBuilder.java:38-41` (which only reads `CORE_AUTO_START`, `APP_NAME`, `IS_APP_ACTIVE`, `FAILSAFE_MODE`). Consequence: the effective value never appears in any `*-stats` output; it is reloadable (call-time read) unlike the module-captured knobs — inconsistent semantics consumers can't discover.
- `CORE_DEFAULT_PRESET_FALLBACK` — raw `environment.parseBoolean` inside `ModuleBuilderControllerModule.java:433`, outside any per-role config builder.
- Secrets loaders read `KEY_STORE_PWD`, `TRUST_STORE_PWD` (`NetworkSecretsEnvLoaderModule.java:48,57`) and `NTW_VAULT_SECRET_PATH`, `NTW_VAULT_SECRET_TOKEN` (`VaultSecretsEnvLoaderModule.java:35-36`) — defensible (secrets aren't config), but they are *mandatory without defaults* when `SSL_ENABLED=true` / `VAULT_USE=true`; failure is a load error, not a clear "missing env var" message per variable.

### M2 — Stats-command coverage gaps (§7: "every knob + stats command")
- No status/stats command exists for: `ProgressModule` (8 knobs, `ProgressModuleBuilder.java:105-112`), `SecurityModule` (`SecurityModuleBuilder.java:60-61`), `RootProtectionModule` (`RootProtectionModuleBuilder.java:70-71`), `FileLoggingModule` (18 knobs, `FileLoggingModuleBuilder.java:121-138`).
- `TerminalStatsCommand` exists but is NOT invoked by `AllStatusCommand.java:27-39` — `all-stats` silently omits the terminal configuration section.

### M3 — Runtime reload path is partial and asymmetric
- `env-edit` tells users "Use [$ rb-modules] to rebuild" (`EditEnvironmentVariableCommand.java:127`), but config values are baked into immutable `public final` fields at build time; a rebuilt module produces a NEW object while existing holders keep stale references — e.g. `DataLoadControllerModule.java:18-19` and both secrets loaders cache `environment` in the ctor.
- `rb-tools` only rebuilds basic tools + HTTP clients (`RebuildToolsCommand.java:38-41`); terminal/execution/progress/perf knobs have no verified reload path. Consumers will assume env-edit → rebuild works for every knob; it doesn't.

### M4 — Jackson 3 / Spring Boot 4 hard-leak into consumer classpath
- `core/pom.xml:49,86-97,109-111` — `tools.jackson` BOM 3.3.1 and non-optional `tools.jackson.core:jackson-databind`; `ModuleManager.getObjectMapper()` (l.665) returns `tools.jackson.databind.ObjectMapper`, so every consumer is forced onto Jackson 3 (`tools.jackson` groupId), incompatible with Jackson 2 code. `spring-boot-starter-webmvc` is `optional` (l.104-105) but imports `spring-boot-dependencies` 4.2.0 — L2 apps on Boot 3.x get a transitive-version collision. This will be the most common bump-time surprise.

### M5 — `LxCommandInt.fetchInteractiveInput()` defaults to true
- `RebuildToolsCommand.java:15-17` comment: "the LxCommandInt default is true for backward compatibility." Any downstream command that forgets the override silently occupies the single interactive-input slot and may block on stdin — a trap for all 18 consumers writing terminal commands.
- `LxAppStarterInt.processing()` returns `void` (`LxAppStarterInt.java:22`) — inconsistent with the ProcessingResult discipline everywhere else; failures surface only via logs.

## LOW

### L1 — Registry collision silently swallowed
`ModuleManager.registerConsumerRegistryStore` (l.147-148): a different store occupying the same id only logs a SECURITY result; the caller's store is dropped with a `void` signature "kept for BC". Consumer believes registration succeeded.

### L2 — Dangerous deprecated accessor still public
`ModuleManager.getExecutionWorkerPool()` (l.930-937) is `@Deprecated` + "DANGEROUS USE" but remains callable; consumers can bypass workload validation and `shutdown` the shared pool.

### L3 — No released baseline tag exists
`japicmp-baseline.sh:5-6`: "No release or git tag exists yet for this project." Version is a `-SNAPSHOT`; `expl/consumer-maven/pom.xml:27` pins the SNAPSHOT. ~190 `@since` tags split between `1.5.0` and `2.0.0-beta`; several entire subsystems (registry, security tokens, progress, perf) are all `@since 2.0.0-beta` — i.e., large new surface with zero released soak time before 18 consumers adopt it.

### L4 — Env-var naming surface is global and unprefixed
Knobs like `SSL_ENABLED`, `TLS_VERSION`, `KEY_STORE_PATH`, `VAULT_USE`, `VAULT_PORT` (`NetworkModuleBuilder.java:74-109`, `VaultModuleBuilder.java:47-72`) have no `CORE_`/`DP3510_` prefix — a downstream app or deployment environment already exporting generic names like `VAULT_PORT` or `SSL_ENABLED` will silently reconfigure core.

## Recommendations (for the 18-repo bump)
1. Before the bump, pin `JAPICMP_BASELINE_REF` to the last released tag and set `JAPICMP_BASELINE_REQUIRED=1` in CI; flip `breakBuildOnBinaryIncompatibleModifications=true` at least for `main`.
2. Publish a consumer-compat note: Jackson 3 (`tools.jackson`), Boot 4, Java 21 are hard requirements.
3. Add the missing stats sections (progress, security, root-protection, file-logging) and include `terminal-stats` in `all-stats`; route `MAIN_MODULE_NEVER_TERMINATE_MODE` and `CORE_DEFAULT_PRESET_FALLBACK` through config modules.
4. Guard `FILE_LOGGING_BASE_DIRECTORY="not-set"` — fail with a clear error instead of creating `not-set/`.
5. Document which knobs are call-time reloadable vs build-time-frozen; fix `env-edit`/`rb-modules` messaging accordingly.
