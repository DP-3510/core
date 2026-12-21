# Review — REN-02 (round 1)

- Step: REN-02 — ModuleManager accessors + builder/controller renames (`get/setXConfigurations`→`get/setXModule` ×14, `builders/env/configurations/`→`modules/`, `XConfigurationsBuilder`→`XModuleBuilder` ×7, `build*ConfigModules`→`build*Modules`, `buildLxConfigurationModules`→`buildLxModules`)
- Stage: implementation
- Review round: 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `git status` / `git diff`: HEAD unchanged at `295d4cd`, no commits. 67 modified + 16 `RM` renames (`builders/env/configurations/`→`builders/env/modules/` in main and test trees, 7 `XConfigurationsBuilder`→`XModuleBuilder`). Untracked `orch/` is builder-mailbox state, not part of the diff.
- `ModuleManager.java` diff: static `TYPED_MODULES` seed block, all 7 getters and all 7 setters renamed to `get/setXModule`; log strings reworded `*_CONFIGURATIONS`→`*_MODULE`; section comment `// Configs`→`// Modules`. Zero `Configurations` tokens remain in the file.
- `builders/env/modules/` contains exactly the 7 expected `XModuleBuilder` classes (main) and the 2 test files moved via git mv; `builders/env/configurations/` no longer exists in main or test.
- Reviewer-run greps across `core/src` (main+test):
  - `get/set/fetch*Configurations`, `ConfigurationsBuilder`, `env.configurations`, `buildBasicConfigModules`, `buildAdditionalConfigModules`, `builBasicConfigModules`, `buildLxConfigurationModules` → **zero** hits in main; only residual hit is the test class name `PerformanceConfigurationsBuilderTest` (REN-06 scope).
  - `Configurations` in `core/src/main/java` → only `configurations_secrets_managment/BuildConfigurationsModulesCommand.java` (class name + package decls) and its registration line in `CommandSetter.java` (`$ rb-config`) — all REN-04-owned, unchanged per boundary.
  - `CONFIGURATIONS` in main → zero outside the REN-04 package.
- REN-04 boundary verified: `BuildConfigurationsModulesCommand` keeps class name, package, and `"Configuration modules rebuild"` user-facing strings; its diff only updates accessor/builder calls and local variable names. `$ rb-config` registration and `configurations_secrets_managment` package untouched.
- REN-03 boundary verified: env var literals unchanged — `DEBUGGING_MODULE` builders still parse `INFO_OUT_PUT`, `TOGGLE_TIME_HOURS`; `MainModuleBuilder` still parses `CORE_AUTO_START`, `APP_NAME`, `IS_APP_ACTIVE`; `PerformanceModuleBuilder` still parses `PERF_STATS_LOG_*`; `NetworkModuleBuilder` still parses `APP_PORT`. All old names preserved for REN-03.
- REN-05 boundary: `core/pom.xml` untouched (no version diff in `git status`).
- `LxModuleBuilderControllerInt.buildLxConfigurationModules`→`buildLxModules` renamed; interface has no implementers — verified via `git grep` on HEAD that this was already the case pre-step (pre-existing dead interface, not a regression).
- `ModuleBuilderController` kept API: `buildBasicModulesWithResult()`, `buildBasicModules(Environment)`, `buildAdditionalModulesWithResult()`, `buildAdditionalModules(Environment)`; log/error strings reworded "configuration modules"→"modules". `CoreStarter` call sites updated to the `ProcessingResult`-returning overloads.
- Reviewer-run build: `mvn -B -ntp -f core/pom.xml clean test-compile` → **BUILD SUCCESS** (134 main + 84 test sources from clean, 5.7s). Plan acceptance says `clean verify`; consistent with REN-01 precedent the compile gate is the step's verification, full `verify` is REN-06/REN-08's.

## Deviation assessment — deleted deprecated stubs (implementer note 1)

The implementer deleted 4 `ModuleBuilderController` methods instead of renaming them: `builBasicConfigModules()` (void), `builBasicConfigModules(Environment)` (ProcessingResult), `buildBasicConfigModules()` (void), `buildAdditionalConfigModules()` (void).

- (a) All 4 carried `@Deprecated(since = "1.4.5", forRemoval = true)` — confirmed in the diff. They were scheduled-for-removal compatibility shims.
- (b) No live callers broke: repo-wide grep finds zero references to any old name; `CoreStarter` uses the kept `ProcessingResult` overloads; `BuildConfigurationsModulesCommand` uses `*WithResult()` variants.
- (c) `BackwardCompatibilityTest` updates are minimal and correct: removed assertions for the 4 deleted methods, renamed assertions for the kept API (`buildBasicModules(Environment)`, `buildBasicModulesWithResult`, etc.), import updated to `DebuggingModuleBuilder`.
- Judgment: **acceptable**. The user's mandate is explicit — req. 24 "No backward compatibility anywhere in this refactor" and `forRemoval = true` deprecation. Keeping renamed void-returning shims would preserve exactly the compatibility surface the user ordered removed. The implementer's "name collision" rationale is slightly overstated (overloads on different signatures would not strictly collide), but the outcome is correct regardless of rationale. No revert needed.

## Findings

None blocking.

## Non-blocking observations

1. Implementer deviation note says the renamed setter is `setModulesAndSecretsManagmentCommands`; the actual name in `CommandSetter.java` is `setModuleAndSecretsManagmentCommands` (singular "Module"). Cosmetic note inaccuracy only; the code name is consistent.
2. Test tree retains `Configurations`-named locals/helpers (`fetchConfigurations`, `configurations` vars, `*ConfigurationsTest` class names, `disabledConfigurations`) — explicitly REN-06 scope per plan §6 and implementer note (4); compile is green.
3. `BackwardCompatibilityTest` still asserts legacy void signatures for untouched methods (`buildBasicTools`, `buildHttpClients`, `DataLoadController.loadEnvSecrets`) — correct, those were not in REN-02 scope.
4. `orch/` untracked at repo root — builder mailbox state, not committed; no action.

## Follow-up

No further review pass required for REN-02. REN-03 (env var literals) and REN-04 (command/package rename) may proceed; REN-06 owns the residual test-tree `*Configurations*` identifiers.
