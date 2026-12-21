# FND-09a review — builders/ + modules/ config POJOs orientation

- Step: FND-09a (stage: implementation, review round 1)
- Date: 2026-12-15
- Reviewer: reviewer subagent (independent verification)
- Verdict: **APPROVED**

## Evidence inspected

- `plan/execution-management/sections/01-foundation-module-orientation.md` §Step FND-09a (lines 440–460), §1.5 deprecation rule.
- `plan/execution-management/STATUS.md` FND-09a row + implementer notes (line 229).
- `git status`/`git log`: no commits; all changes uncommitted (staged `git mv`/`git rm` renames + worktree edits per wave convention). Latest commit `295d4cd` predates the wave.
- Full read of `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderControllerModule.java` (524 lines).
- Pairwise `diff` of every renamed builder vs its `HEAD` counterpart (`builders/env/configurations/*ConfigurationsBuilder.java` → `builders/env/modules/*ModuleBuilder.java`, 7 files) and `configs/*Configurations.java` → `modules/*Module.java` (spot-checked MainModule in full, `implements LxConfigurableInt` + import confirmed on all 7 via grep).
- `interfaces/LxModuleBuilderControllerInt.java` (redesigned), `LxBuildableInt.java`, `LxConfigurableInt.java` (used as-is from FND-01).
- All 3 HTTP-client builders read in full; `DefaultHttpClientBuilder` diffed vs `HEAD` (logic identical modulo rename).
- `ModuleBuilderControllerModuleTest.java` (165 lines) read in full.
- `BackwardCompatibilityTest.java` diff vs HEAD.
- Call-site greps: `buildLxModules|buildLxTools|buildBasicModules|buildAdditionalModules|buildBasicTools|buildHttpClients|tryToBuild|processingWithResult|.processing(` across `core/src`.
- Reviewer-run verification: `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 603, Failures: 0, Errors: 0, Skipped: 0** (~22s), jacoco 156 classes. Independently produced, post-convergence (FND-04b/FND-08 in-flight turbulence had already settled).

## Findings

### Acceptance criteria

1. **`mvn clean verify` green** — reviewer re-ran: BUILD SUCCESS, 603/603 tests. PASS.
2. **All seven config modules buildable via `LxBuildableInt` through BuilderRegistry** — `ModuleBuilderControllerModule.createModuleBuildEntries` (lines 224–238) registers the REAL builders (`new DebuggingModuleBuilder(environment)` … `new ClientsModuleBuilder(environment)`); `buildRegisteredModules` (lines 300–337) fetches each back via `BuilderRegistry.getBuilder(key)` and invokes `builder.build()`. `ModuleBuilderControllerModuleTest.testBasicModulesBuildRegistersBuildersAndFactories`/`testAdditionalModulesBuildRegistersBuildersAndFactories` assert registration + factory + type for all 7 keys; `testRebuildUsesBuilderFromRegistry` proves rebuild goes through the registry (foreign `FakeModuleBuilder` replacement is preserved and its `build()` result is placed). PASS.
3. **`ARE_SET` semantics preserved** — all 7 POJOs keep `public final boolean ARE_SET` with `false` in no-arg ctor / `true` in full ctor (grep-verified all 7); POJO diffs vs HEAD are rename+`implements` only. PASS.

### Step-specific claims verified

- **`ModuleBuilderController`→`ModuleBuilderControllerModule implements LxModuleBuilderControllerInt`** — confirmed (lines 11, 23). FND-03's private `LxBuildableInt` wrapper entries (`ModuleBuildEntry` hierarchy + `HttpClientBuildEntry`) are gone: `ModuleBuildEntry` is now a concrete key+moduleType+builder holder (lines 473–494); `ensureHttpClientBuildersRegistered` (lines 364–373) upserts the real `Default/Custom/TrustEveryOneHttpClientBuilder` instances. PASS.
- **Registry semantics preserved vs FND-03** — `upsertRegisteredBuilder` (240–268): same-class → `replaceBuilder` (own entries refresh with current env), foreign class → preserved (`return true`); `registerModuleFactory` (270–298) identical rule with `DefaultModuleInstanceFactory`; placement via `storeModule(module.getClass(), module)` (353–361); build order lists unchanged (`BASIC_MODULE_KEYS` debugging→file-logging→main→performance; `ADDITIONAL_MODULE_KEYS` vault→network→clients); continue-on-failure aggregation and all public keys/messages unchanged. PASS.
- **`LxModuleBuilderControllerInt` redesign** — `buildLxModules()` = basic+additional pass, `buildLxTools()` = basic tools + HTTP clients pass, both `ProcessingResult<Boolean>` with try/catch per style (lines 52–131). HEAD's interface methods (`buildLxConfigurationModules`/`buildLxTools`, void) had **zero callers repo-wide** — redesign is safe. Core bootstrap (`CoreStarterModule` lines 66/69/103/166) and both rebuild commands use the concrete phased methods (`buildBasicModules(WithResult)`, `buildAdditionalModules(WithResult)`, `buildBasicToolsWithResult`, `buildHttpClientsWithResult`) — phased API preserved for ordered bootstrap. PASS.
- **Builders on `LxBuildableInt`** — all 7 env builders `implements LxBuildableInt<XModule>` with `@Override public ProcessingResult<XModule> build()`; all 3 HTTP-client builders `implements LxBuildableInt<HttpClient>` with `build()`. Pairwise diffs vs HEAD confirm env parsing, validation gates, messages, and ARE_SET logic unchanged (only renames + entry-method rename + static-facade removal). PASS.
- **Old entry names gone** — grep `core/src`: zero `processingWithResult`, zero public `tryToBuild`/`processing`/`processing()` on builders, zero `buildBasicTools()`/`buildHttpClients()` void overloads, zero `ConfigurationsBuilder`/`ModuleBuilderController` (un-suffixed) references in main sources. Deprecated void overloads removed per §1.5 no-BC mandate; `BackwardCompatibilityTest` assertions updated consistently (legacy builder/controller assertions dropped, phased `*WithResult` signatures asserted on `ModuleBuilderControllerModule`). PASS.
- **Scope** — FND-09a files: `builders/**`, `modules/**`, `interfaces/LxModuleBuilderControllerInt.java`, mechanical repoints (`CoreStarterModule`, `BuildModulesCommand`, `RebuildToolsCommand` import/ctor only — flagged by implementer, compile-required), test mirrors/repoints, `BackwardCompatibilityTest`, STATUS.md. Other modified files in `git status` belong to in-flight FND-04b/FND-08/FND-05/FND-06a/FND-07/FND-09b steps — not attributable to this step. PASS.

## Non-blocking observations

1. Private `tryToBuild()` helpers remain inside the 7 env builders — private internals, not entry points; public surface is clean. Acceptable.
2. `buildLxModules()`/`buildLxTools()` composites have no production callers and no dedicated tests; they delegate to the phased methods that are exercised. Sane semantics; worth a smoke assertion in a later pass if desired.
3. `docs/2.0.0/components/ModuleBuilderController.md` + `integration/modules.md` still reference the old name/`buildLxConfigurationModules` — docs sweep is FND-10/DOC scope.
4. `DefaultHttpClientBuilder.build()` retains its internal `BUILD_DEFAULT_HTTP_CLIENT` guard returning an error result — redundant with the controller's pre-check but identical to HEAD semantics (defensive, unchanged).

## Recommendation

Approved as-is. No re-review required. Downstream steps (FND-08b, PERF-01, EXE-15/16, NET-01) may proceed; wave-gate verification at FND-10/NET-04 still required per pipeline.
