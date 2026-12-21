# Review — FND-02b (round 1)

- Step: FND-02b — ModuleManagerModule registry core
- Stage: implementation review, round 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `plan/execution-management/sections/01-foundation-module-orientation.md` §1.1–1.6, FND-02b step block (lines 218–240), PLAN.md §5 line 40.
- `STATUS.md` FND-02b row + implementer deviation/evidence notes (line 186).
- New files: `core/core/ModuleManagerModule.java`, `core/core/ModuleManager.java` (facade), `core/core/BuilderRegistry.java`, `core/core/ModuleFactoryRegistry.java`, `interfaces/LxModuleRegistryInt.java` (unchanged from FND-01), `interfaces/LxModuleFactoryInt.java`, `core/core/ModuleManagerModuleTest.java`.
- Renames: `CoreBootstrap`→`CoreBootstrapModule`, `CoreStarter`→`CoreStarterModule`, `CoreBootstrapProgressController`→`CoreBootstrapProgressModule` (all `git mv` staged renames); `CoreRuntimeStatus`/`CoreVersion` keep names.
- Old baseline: `git show HEAD:core/src/main/java/io/github/dp3510/core/main/ModuleManager.java` (522 lines) diffed method-by-method against the new facade.
- Reviewer-run verification: `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 598, Failures: 0, Errors: 0, Skipped: 0** (~21s), jacoco 156 classes, `-Xlint:all -Werror` active (core/pom.xml:139-140).
- Reviewer greps: `addAdditionalModules|replaceAdditionalModules|removeAdditionalModules` over `core/src` → 0 hits; `\bCoreBootstrap\b|\bCoreStarter\b|\bCoreBootstrapProgressController\b` over `core/src` → 0 hits.

## Findings

### Acceptance criteria — all satisfied

1. **Build green** — independently re-ran; 598 tests pass, matching the implementer's claim.
2. **Plural deprecated APIs removed** — `addAdditionalModules`/`replaceAdditionalModules`/`removeAdditionalModules` have zero hits in `core/src`; §1.5 removal sanctioned.
3. **Fixed-root reserved keys reject mutation** — verified in guard code, not just claims: `ModuleManagerModule.FIXED_ROOT_KEYS` = `{module-registry, terminal, terminal-progress-controller, network-request-sender}` (lines 21–31); keyed `addModule` (257), `replaceModule` (278), `removeModule` (318) each call `isFixedRootKey` and return `false` with `LogStatus.WARNING`. Typed `replaceModule`/`removeModule`/`storeModule` reject `ModuleManagerModule.class` via `isFixedRootType` (83, 162, 201, 374). `ModuleManagerModuleTest.testFixedRootKeysRejectKeyedMutation` exercises all 4 keys × add/replace/remove through BOTH facade and `LxModuleRegistryInt`.
4. **Self-registration + `getModuleRegistry()`** — constructor seeds the same 8 typed modules as the old static block (Environment, MainModule, DebuggingModule, FileLoggingModule, PerformanceModule, CoreLifecycleStatus, SecretManager, HttpClientModules — names updated for the parallel REN rename, same set) then puts `ModuleManagerModule.class`→this and `"module-registry"`→this (lines 46–59). `testRegistrySelfRegistersAndFacadeReturnsIt` asserts typed+keyed fetch, `assertSame` singleton across calls.

### API-compat check (old ModuleManager vs facade)

Every previously-public static method is reachable: environment getters/setters, all 8 module getters/setters (renamed per REN scope — `getMainModule` etc., sanctioned), lifecycle, app version, full typed registry surface, `requireAdditionalModule`, all keyed additional-module methods (`existAdditionalModules`, `getAdditionalModulesKeySet`, `getAdditionalModules`, singular add/replace/remove), secret manager, ObjectMapper/Scanner, 3 HttpClient accessors, terminal progress controller + `initTerminalProgressController`, performance monitor + `initPerformanceMonitor`, `fetchTerminal`/`getTerminal`/`setTerminal`/`initTerminal`/`initTerminal(daemon)`. The ONLY dropped methods are the three deprecated plurals (sanctioned by §1.5) and renamed config accessors (REN scope). `storeModule` semantics preserved (null→remove, unconditional put, now also blocks registry self-type — stricter, intended). Keyed `addModule` additionally rejects empty keys — stricter validation, acceptable.

### Thread safety

`private static volatile ModuleManagerModule REGISTRY` + DCL under `ModuleManager.class` (lines 26–41) — same monitor already used by `setEnvironment`, `initTerminal*`, `initPerformanceMonitor`, `initTerminalProgressController`. Constructor runs entirely under the lock before volatile publication; `final` class prevents `this`-escape subclassing. Sound.

### Deviations — assessed, all acceptable

- **`LxModuleFactoryInt` addition**: not in FND-01's output list, but §1.3 mandates a ModuleFactoryRegistry "mapping module key → factory producing the module instance"; a value type was required and the catalog explicitly allows additions. Justified, flagged by implementer.
- **`LxModuleRegistryInt` needed no change** — verified: it already declares the full typed+keyed surface (add/replace/get/remove/exist/keys/requireModule for both map kinds). `requireModule(String,Class)` and `storeModule` live only on the concrete module — acceptable since the facade holds the concrete type internally.
- **Registries placed in `core.core`**: PLAN.md:40 mentions `builders/env/modules/` as the registry home, but the step's normative `touches` = `core/core/**` and §1.3 describes them as part of registry core owned by ModuleManagerModule. Placement is defensible; a later move (FND-03/FND-09a) remains possible. Non-blocking — planner should confirm or schedule the move.
- **`final` on ModuleManagerModule**: justified — `core/pom.xml` compiles with `-Xlint:all -Werror`; self-registration in the constructor would trigger the this-escape warning without `final`.
- **`processing()` void overload removal** on CoreStarterModule: explicitly listed in §1.5 deprecated-removal set; `BackwardCompatibilityTest` updated accordingly. Sanctioned.
- **BuilderRegistry/ModuleFactoryRegistry empty**: correct — FND-03 populates per plan; both expose full add/replace/remove/get/exist/keys/require APIs now.
- **`HttpClientModules` relocation**: was `private static` nested in old ModuleManager; now package-private static nested in ModuleManagerModule with getters/setters (needed since facade is a separate class). Volatile fields preserved.

### Non-blocking observations

- `getModuleRegistry()` returns `LxModuleRegistryInt`, which does NOT expose `storeModule`, `requireModule(String,Class)`, `getBuilderRegistry`, `getModuleFactoryRegistry`, or `isFixedRootKey`/key constants. Upper layers needing those must cast or FND-03 must extend the interface/facade. Acceptable for this step; FND-03 should wire accessors.
- Fixed-root keys `terminal`, `terminal-progress-controller`, `network-request-sender` are reserved but not yet populated — per plan (FND-04a/FND-05/NET-01 own registration). Keyed `getModule("terminal")` currently returns null; expected.
- `docs/2.0.0/components/ModuleManager.md` + `docs/2.0.0/integration/modules.md` still document the removed plural APIs — implementer correctly deferred to DOC scope; tracked.
- `expl/**` still imports `io.github.dp3510.core.main.*` / old class names — FND-11 scope, correct.
- Working tree contains many parallel-step changes (REN renames, FND-01 interfaces, terminal/setters edits); FND-02b's footprint (`core/core/**`, new test, registry/facade, 3 renames + test mirrors) is disjoint and consistent. No commits made; HEAD unchanged at 295d4cd.

## Re-review required?

No. All acceptance criteria verified with independently produced evidence.
