# FND-03 review — BuilderRegistry/ModuleFactoryRegistry population

- Step: FND-03 (implementation, section 01 §3)
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

- `interfaces/LxModuleRegistryInt.java` — added `getBuilderRegistry()`, `getModuleFactoryRegistry()`, `storeModule(Class<T>,T)`, `requireModule(String,Class<T>)` (lines 71–85). Signatures sane; `storeModule`/`requireModule(key,type)` mirror the existing typed/keyed pairs.
- `core/core/ModuleManagerModule.java` — sole implementor of `LxModuleRegistryInt` (grep: only implementor in `core/src`); already implements all four additions (lines 66–67, 421–437, 439–462). No other implementors to break.
- `core/core/ModuleManager.java` — new facade statics `getBuilderRegistry()`/`getModuleFactoryRegistry()` (lines ~33–39) delegate to `registry()`; private `storeModule` facade delegates to `registry().storeModule`.
- `core/core/BuilderRegistry.java` / `ModuleFactoryRegistry.java` (FND-02b files, unchanged by this step) — add/replace/remove/get/exist/keys + typed `requireBuilder`/`requireFactory`; ConcurrentHashMap-backed.
- `builders/ModuleBuilderController.java` — full read (672 lines) and semantic diff vs `git show HEAD:...ModuleBuilderController.java` (284 lines, old names pre-REN).
- `core/src/test/java/io/github/dp3510/core/builders/ModuleBuilderControllerTest.java` — new, 4 tests, full read.
- `core/src/test/java/io/github/dp3510/core/core/ModuleManagerModuleTest.java` — `isEmpty()` assertions replaced by same-instance stability asserts (lines 69–79).
- `plan/execution-management/sections/01-foundation-module-orientation.md` §1.3, §3 FND-03 block; `sections/02-rename-versioning.md` lines 29–31, 200–202 (method renames are REN scope).
- Build: `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 604, Failures: 0, Errors: 0, Skipped: 0** (~22s), reviewer-run independently.
- Greps: `buildBasicConfigModules|buildAdditionalConfigModules|builBasicConfigModules` over `core/src` → 0 hits; callers (`CoreStarterModule`, `BuildModulesCommand`, `RebuildToolsCommand`, tests) all on new names.

## Findings

### Blocking

None.

### Verified acceptance criteria

1. **No commits; scope** — working tree only; FND-03 files are `interfaces/LxModuleRegistryInt.java`, `core/core/ModuleManager.java` (facades), `builders/ModuleBuilderController.java`, new `ModuleBuilderControllerTest.java`, `ModuleManagerModuleTest.java`, STATUS.md. `setters/CommandSetter.java` and `Rebuild*Command.java` carry only sibling-step (REN/FND-04b) modifications — commands already delegate to the controller (`$ rb-modules` → `BuildModulesCommand` → `buildBasicModulesWithResult`/`buildAdditionalModulesWithResult`; `$ rb-tools` → `RebuildToolsCommand`), so no FND-03 change was needed there. Correct per step touches and FND-04b ownership.
2. **Interface additions** — all four signatures implemented by the sole implementor; compiles green.
3. **Controller rewrite (riskiest)** — build order preserved: basic = debugging → file-logging → main → performance; additional = vault → network → clients (ordered `List.of` key lists + ordered entry creation). Continue-on-failure aggregation preserved (`allModulesWereBuilt`/`allBuildersWereRegistered` flags, per-module `continue`). All public entry points kept: `buildBasicModules[WithResult]`, `buildAdditionalModules[WithResult]`, `buildBasicToolsWithResult`, `buildHttpClientsWithResult`, `buildDefault/Custom/TrustEveryOneHttpClient`; deprecated `buil*`/`buildBasicTools`/`buildHttpClients` void overloads kept. Method renames `buildBasicConfigModules*`→`buildBasicModules*` are REN-02/03 scope (section 02 lines 29–31, 200–202), not FND-03 scope creep. HTTP-client flow (`buildHttpClient` → enabled-check → `placeHttpClient`) is byte-equivalent in logic to HEAD.
4. **Registry genuinely used** — `buildRegisteredModules` fetches each builder back via `BuilderRegistry.getBuilder(key)` and calls `build()`; HTTP clients via `tryToBuildHttpClient` → `ensureHttpClientBuildersRegistered` + `getBuilder(key)` → `build()`. Foreign-replacement preservation: `upsertRegisteredBuilder`/`registerModuleFactory` replace only when `existing.getClass() == entry.getClass()`; a foreign `replaceBuilder`/`replaceFactory` of a different class is preserved and then actually invoked on rebuild — proven by `testRebuildUsesBuilderFromRegistry` (`replaceBuilder`→fake→rebuild→`assertSame(markerModule, ModuleManager.getPerformanceModule())`).
5. **DefaultModuleInstanceFactory** — nested private class; `getDeclaredConstructor().newInstance()` produces a fresh default `XModule` per `create()` call; registered per module key (same kebab keys as builders: `debugging-module`…`clients-module`); no factories for HTTP clients (build products, not config modules) — consistent.
6. **storeModule placement** — `placeModuleByType` → `getModuleRegistry().storeModule(module.getClass(), module)` stores under the runtime concrete class, identical to the old typed setters (`setDebuggingModule` etc. → same `storeModule(XModule.class, …)`). All 7 module types covered by the 7 entries; no module dropped (per-key builder+factory registration asserted for all 7 in tests). Per-module "was set" log preserved as `The module [key] was set.`
7. **Tests meaningful** — 4 tests cover builder+factory discoverability (`requireBuilder`/`requireFactory` + factory `create()` type check), end-to-end registry-driven rebuild with `assertSame` foreign-builder proof, and fake-builder add/get/keys/require/remove. `isEmpty()` removal justified: registries are shared static state legitimately populated by any build; order-dependent assertion was invalid. Population coverage moved to the new test.
8. **`$ rb-tools`/`buildBasicToolsWithResult`** — unchanged; ObjectMapper/Scanner/TerminalProgressController are tools, not `LxBuildableInt` module builders. HTTP-client half of `$ rb-tools` IS registry-driven. Partial coverage is inherent to the design (factories/builders are for modules); flagged by implementer, accepted.
9. **Build** — reviewer-run `clean verify` green, 604 tests.

## Non-blocking observations

- `ModuleManagerModule.java:420` comment still says "ADDITIONAL REGISTRY API (not part of LxModuleRegistryInt)" — now inaccurate since FND-03 added `storeModule`/`requireModule(key,type)` to the interface. Cosmetic stale comment; suggest fixing in a later touch of that file (FND-09a/FND-10 docs pass).
- `buildRegisteredModules` treats builder success with null `getData()` as failure (old code would have called the typed setter with null → `storeModule` removes the entry and still logged success). Stricter but unreachable in practice — all 7 builders return non-null module data on success.
- New registration phase adds an early-abort path (`registerModuleBuilders` failure → error before any build) that did not exist at HEAD; it can only fail on registry-level errors, so behavior on the happy path is unchanged.
- Foreign builder/factory preservation means an upper-layer `replaceBuilder` permanently shadows the built-in entry across rebuilds until manually removed — intended per step design and test, but worth noting for FND-09a docs.
- `LxModuleBuilderControllerInt` (`buildLxModules()`/`buildLxTools()` void) is still unimplemented by `ModuleBuilderController` — FND-09a owns that orientation; pre-existing from FND-01, not this step's gap.

## Follow-up

No further review pass required for FND-03. Downstream steps depending on it (PERF-03, EXE-17, FND-09a) may proceed.
