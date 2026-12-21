# Review — ki-05 (test-scoped registry reset hook, D14)

- step: ki-05 · stage: implementation · review round 1 · 2026-12-16
- verdict: **CHANGES-REQUESTED** (reviewer lacked exec/write — verdict recorded by orchestrator; focused tests re-run separately)

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/core/ModuleManagerModule.java` — `seedDefaults()` at lines 495–512; `resetForTests()` at lines 459–489; constructor calls `seedDefaults()` at line 50.
- `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` — facade `resetForTests()` at lines 88–97 (delegates to registry, resets `APP_VERSION = "not-set"`).
- `core/src/test/java/.../core/core/ModuleManagerModuleTest.java` — proving test `testResetForTestsRestoresPostSeedState` at lines 140–181.
- `core/src/test/java/io/github/dp3510/core/ModuleManagerRuntimeTest.java` — `@AfterEach cleanModules()` at lines 22–27 migrated to `ModuleManager.resetForTests()`.
- `CoreStarterSeededModulesTest` (sibling ki-03) consumes the hook at lines 28, 33, 154 — consistent.
- `CHANGELOG.md` lines 73–76 — `### Added` entry, correctly framed as test-support, not a production API. No docs page added.
- `BuilderRegistry`/`ModuleFactoryRegistry` — `getBuilderKeys`/`removeBuilder` and `getFactoryKeys`/`removeFactory` public removal APIs exist and match the drain loops.

## What passes

- (a) `seedDefaults()` is the single shared seed block — constructor (line 50) and `resetForTests()` (line 482) both call it; no duplication. Seed content matches the assessment inventory exactly. Reset drains builder+factory registries via public APIs and restores `APP_VERSION` — full post-seed state.
- (b) `void` return on `resetForTests()` — acceptable; clearly test-scoped, wrapped in try/catch with `ProcessingResult.error(EXCEPTION)` on the module variant.
- (d) Production paths unchanged — constructor seeds identically; `resetForTests` is never called from production code (grep: only tests + facade).
- Documented as test-support in the comment block at ModuleManagerModule.java:459–465 and ModuleManager.java:88–92; explicitly excluded from `LxModuleRegistryInt` and docs.
- No ki-07 shutdown-guard content interleaved — SHUTTING_DOWN/TERMINATED changes live in `lifecycle/` only.
- (e) mostly covered: pollution → reset → reseeded instance (`assertNotSame` :173), foreign keyed entry gone (:177), builder key gone (:178), version reset (:179), same registry instance retained (:165–167).

## Blocking finding

| # | Location | Finding | Required fix |
|---|---|---|---|
| F1 | `ModuleManagerModuleTest.java:180` (`assertNull(getModule(LxProgressControllerInt.class))`) | The "fixed-root gone" assertion is order-dependent / potentially vacuous — the test never installs a fixed root before resetting, so `assertNull` passes trivially if no earlier test ran `initTerminalProgressController()`. Criterion (e) requires the proving test to actually cover fixed-root clearance. Related gap: the factory-registry drain path (`MODULE_FACTORY_REGISTRY` loop at ModuleManagerModule.java:478–480) is completely untested — no factory is ever added. | Inside `testResetForTestsRestoresPostSeedState`, before the reset: (1) install a fixed root, e.g. `ModuleManager.initTerminalProgressController()`, and `assertNotNull(ModuleManager.getModule(LxProgressControllerInt.class))` pre-reset (then keep the post-reset `assertNull`); (2) add a `ki05-reset-test-factory` to `getModuleFactoryRegistry()` and `assertFalse(...existFactory(...))` post-reset. ~6 added lines, no production changes. |

## Non-blocking observations

1. `ModuleManager.resetForTests()` (ModuleManager.java:93–97) is not wrapped in try/catch per the house "every method body wrapped" rule — trivially safe (two statements), and void-return is spec-accepted; optional to wrap for consistency.
2. `docs/2.0.0/known-issues.md:154` still states "There is no test reset hook; tests isolate state by manual save/restore." — now factually stale since D14 is closed. Out of this step's declared touch files; routed to ki-08/docs pass.
3. `ModuleManagerRuntimeTest.java` lives at `src/test/java/io/github/dp3510/core/` (not `.../core/core/`); correctly migrated.

## Verification

Reviewer lacked exec. Orchestrator must run: `mvn -B -ntp -f core/pom.xml test -Dtest='ModuleManagerModuleTest,ModuleManagerRuntimeTest,CoreStarterSeededModulesTest'` from repo root.

## Next action

F1 returned to ki-05 implementer (test-only fix); re-review after assertions are deterministic. Fix confined to `ModuleManagerModuleTest.java` — no production re-review needed beyond re-running the three test classes.
