# Review: sec-mgr-1 — eliminate foreign `LxRegistryInt` SPI under `REGISTRIES_LOCK`

- **Step:** sec-mgr-1 (AUD-SEC-003 residual)
- **Stage:** implementation review, round 1
- **Date:** 2026-12-18
- **Reviewer:** independent reviewer agent (did not write the code)
- **Verdict:** **CHANGES_REQUESTED**

## Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/registry/RegistryManagerModule.java` (uncommitted on `dev`)
- Full read of the post-change `RegistryManagerModule.java` (671 lines)
- New test `core/src/test/java/io/github/dp3510/core/registry/RegistryManagerForeignSpiTest.java` (545 lines, 8 tests)
- `RegistryModule.java` declarations (`:80` non-final class; `:149-155`, `:431` non-final SPI methods)
- `plan/audit-remediation-c/research/verify-audsec-003.md` RESIDUAL-RISK section
- Commands run by reviewer:
  - `mvn -B -ntp -f core/pom.xml -q compile` → **BUILD SUCCESS** (clean)
  - `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryManagerForeignSpiTest,RegistryManagerModuleTest,RegistryConcurrencyTest,RegistryBootstrapModuleTest,RegistryBootstrapProtectionModeTest,RegistryModuleTest,RegistryReadAuthorizationTest' -DfailIfNoTests=false` → **Tests run: 36, Failures: 0, Errors: 0** — note: `RegistryConcurrencyTest` is `@Tag("concurrency")` and excluded by the default `test.excluded.groups`; `RegistryBootstrapModuleTest`/`RegistryBootstrapProtectionModeTest` do not exist in the repo.
  - `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryConcurrencyTest,RegistryProtectionTest,RootProtectionModeLatchTest,RootProtectionTokenTest,RegistryMutateUnlockedTokenApplicabilityTest,RegistryModuleSecurityTest,RegistryTokenAuthorizationTest,RegistryOperationEventTest' -Dtest.excluded.groups='' -DfailIfNoTests=false` → **Tests run: 65, Failures: 0, Errors: 0** (includes all 8 `RegistryConcurrencyTest` concurrency tests)
  - **Total reviewer-run: 101 tests, 0 failures.**

## Enumeration of `synchronized (REGISTRIES_LOCK)` blocks (post-change)

| Line | Block body | Foreign `LxRegistryInt` calls inside? |
|------|-----------|----------------------------------------|
| :100 | `applyRegisterRegistry` (:392-437) | No — pure map/field ops on sampled `registryIsRoot` |
| :130 | map get + `instanceof` dispatch + `applyUnregisterRegistryModule` (:443-468) | **YES for subclasses — see Finding 1**; for exact `RegistryModule`: `isRoot()` (:457, field read) and `lockIfUnlocked()` (:458, own MUTATION_LOCK leaf) — documented manager→registry ordering |
| :159 | `applyUnregisterRegistryForeign` (:476-512) | No — identity re-check + map remove only |
| :179, :198, :215, :231, :251, :266, :304, :333 | getters / `completeBootstrap` / `applySelectProtectionMode` | No — map/field reads only |

`findRootRegistry()` is deleted; `getRootRegistry()` (:226-239) returns the cached `ROOT_REGISTRY`. `getRegistryId()`/`isRoot()` on register (:88, :96) and `isRoot()`/`getLockState()` on foreign unregister (:154-157) all run **outside** the monitor. Indirect helpers called under lock (`applyRegisterRegistry`, `applyUnregisterRegistryModule`, `applyUnregisterRegistryForeign`, `applySelectProtectionMode`, `clearRegisteredRoot`, `DeferredResult.*`) invoke no foreign SPI for exact-type handles.

## Findings

### 1. BLOCKING — `RegistryModule` subclass bypasses the foreign-SPI quarantine

`RegistryManagerModule.java:136` dispatches on `registry instanceof RegistryModule`. `RegistryModule` is a **non-final public class** (`RegistryModule.java:80`) whose SPI methods `isRoot()` (:152), `getLockState()` (:155), `getRegistryId()` (:149) and `lockIfUnlocked()` (:431) are **public and non-final**. Any caller can register:

```java
class Evil extends RegistryModule {
    @Override public boolean isRoot() { /* block forever, or acquire foreign locks */ }
    @Override public boolean lockIfUnlocked() { /* same */ }
}
```

`registerRegistry` accepts it (it is an `LxRegistryInt`), and `unregisterRegistry` then routes it into `applyUnregisterRegistryModule`, which invokes the **overridden foreign code inside `synchronized (REGISTRIES_LOCK)`** at `RegistryManagerModule.java:457-458` (`registry.isRoot()`, `registry.lockIfUnlocked()`). A blocking override parks every manager operation — registration, unregistration, enumeration, bootstrap completion, protection-mode selection — which is precisely the AUD-SEC-003 residual this step claims to eliminate. The class comment (:27-34) asserts foreign SPI "is NEVER invoked under REGISTRIES_LOCK", which is falsified for this path.

**Requested change (implementer's choice):** route the atomic path by exact type — e.g. `registry.getClass() == RegistryModule.class` (BC-safe; subclasses fall through to the already-correct two-phase foreign path) — or make the relevant `RegistryModule` SPI methods `final` (check japicmp/BC impact first; `final` on the class may be a BC break for any downstream subclassers in this public repo). Add a regression test registering a blocking `RegistryModule` subclass.

### Non-blocking observations

- **O-1.** `testBlockingForeignIsRootDoesNotParkManagerOperations` would *hang* rather than fail cleanly on the pre-change code (the parked `isRoot()` holds `REGISTRIES_LOCK`, so `manager.getRegistryIds()` at test :47 blocks forever; no `@Timeout` is declared). It does detect the defect, but a `@Timeout` or a bounded `assertTimeoutPreemptively` would make the regression signal cleaner. Not blocking.
- **O-2.** The two-phase foreign unregister introduces one new rejection — `"...changed while its unregistration was evaluated."` (:491, WARNING) — for the unregister+register-swap race that was previously impossible to observe (old code fetched and removed under one hold). This is strictly safer (prevents removing a swapped-in handle) and is documented in the code comments; no action needed beyond noting the behavior delta.
- **O-3.** Semantic parity verified: rejection order/messages/LogStatus preserved for register (SECURITY reserved-id → WARNING duplicate → WARNING root-after-COMPLETED → WARNING second-root), unregister (ERROR unknown → WARNING locked-root → success), enumeration, bootstrap, and protection-mode paths. `RegistryModule` unregister keeps the atomic `lockIfUnlocked` UNLOCKED-consume (:458). `ROOT_REGISTRY`/`ROOT_REGISTRY_ID` are set only in `applyRegisterRegistry` (:431-434) and cleared only via `clearRegisteredRoot` (:517-524) on both unregister paths; `REGISTRIES` has no other mutators, so no stale-cache path exists. The IN_PROGRESS root-unregister window is preserved (phase re-read at the second hold :502 linearizes the decision at removal time).
- **O-4.** Foreign `isRoot()`/`getLockState()` exceptions now surface as `LogStatus.EXCEPTION` with the registry left registered — identical observable behavior to the old in-lock throw (test `testForeignIsRootExceptionReturnsErrorAndReleasesLock` / `testForeignGetLockStateExceptionReturnsErrorAndReleasesLock` confirm).
- **O-5.** Style conforms: no lambdas/streams/`var` in new code, `ProcessingResult` discipline kept (all `ProcessingResult` construction still post-lock via `DeferredResult`), parameter-per-line formatting, section comments. The header comment rewrite (:22-34) accurately describes the new contract *except* for the Finding-1 gap.

## Residual risks

- Foreign-implementation UNLOCKED-check/removal TOCTOU is explicitly acknowledged in code comments (:150-153, :495-500) and matches the pre-existing window (foreign lock transitions never synchronized on `REGISTRIES_LOCK` anyway). Acceptable.
- `isRoot()` contractual stability is now load-bearing for both the register gate and the `ROOT_REGISTRY` cache; a registry whose `isRoot()` mutates post-registration would desynchronize the cache. This was already assumed by the single-root rule; worth a one-line note in `LxRegistryInt` javadoc if not already present.

## Recommendation

Return to implementer for Finding 1 (exact-type dispatch or final SPI + regression test), then re-review. All other criteria — semantics, cache lifecycle, test coverage, style, BC — are satisfied; the fix is small and localized to `unregisterRegistry`'s dispatch plus one test.
