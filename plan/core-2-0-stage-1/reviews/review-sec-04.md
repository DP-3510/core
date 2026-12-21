# Review — SEC-04 (implementation)

- Step: SEC-04 — Core surface: seed `LxTokenManagerInt`, `ModuleManager.getTokenManager()`
- Stage: implementation
- Review round: 1
- Date: 2026-12-17

## Verdict: APPROVED

## Evidence inspected

1. `git diff core/src/main/java/io/github/dp3510/core/core/ModuleManagerModule.java` — full diff reviewed.
2. `git diff core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` — full diff reviewed.
3. `core/src/test/java/io/github/dp3510/core/TokenManagerWiringTest.java` — new file, read in full (133 lines, 5 tests).
4. `core/src/main/java/io/github/dp3510/core/security/TokenManagerModule.java` — lazy-registration path inspected: `ensureRegistryStoreRegistered()` (line 1009-1011) delegates to `ModuleManager.registerConsumerRegistryStore(this.TOKEN_STORE)`; `TOKEN_STORE` is a `new RegistryModule("core-token-registry", false)` (line 70, non-root).
5. `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java:125-146` — `registerConsumerRegistryStore` is a real no-op when the registry manager is absent, already registered, or the store is root; synchronized on the store (ur-07 machinery, pre-existing).
6. Plan section: `plan/core-2-0-stage-1/sections/02-security-token-infra.md` §SEC-04 (acceptance: `mvn test -Dtest='ModuleManagerRuntimeTest,TokenManagerWiringTest,RegistryBootstrapModuleTest'` green).

## Verification commands run by this reviewer

- `cd core && mvn -q -DskipTests compile` — BUILD SUCCESS, exit 0 (own evidence).
- `cd core && mvn test -Dtest='ModuleManagerRuntimeTest,TokenManagerWiringTest,RegistryBootstrapModuleTest' -Dtest.excluded.groups=` — **Tests run: 28, Failures: 0, Errors: 0, Skipped: 0**; per-class: TokenManagerWiringTest 5/5, ModuleManagerRuntimeTest 11/11, RegistryBootstrapModuleTest 12/12 (own evidence). No `mvn clean` used.

## Findings

### Blocking

None.

### Verified against acceptance criteria

- **Seed inside atomic applySeedBatch**: `ModuleManagerModule.java:752` adds `seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, LxTokenManagerInt.class, new TokenManagerModule())` immediately after the `LxSecretStoreInt` seed (line 747), inside `seedDefaults()`; the batch is committed in one `this.MODULE_STORE.applySeedBatch(seedBatch)` at line 761. The same seed block is shared by the constructor and the test-scoped `resetForTests()`, so seeded state is consistent across both paths.
- **Typed-replace semantics / replaceability (Q-2/Q-4)**: the seed uses `addTypedReplace` — a regular typed module, not a fixed root. The class-header comment (lines ~62-68) and the inline seed comment (lines 748-751) document the Q-2/Q-4 decision. `TokenManagerWiringTest.testTokenManagerReplaceableThroughStandardModuleReplacement` proves `ModuleManager.replaceModule(LxTokenManagerInt.class, replacement)` returns true, `getTokenManager()` returns the replacement, `removeModule` clears it, and re-adding the seeded instance restores it — genuinely replaceable through the standard path; nothing hardcodes `TokenManagerModule` at the wiring level.
- **Accessor pattern consistent**: `ModuleManager.getTokenManager()` (ModuleManager.java:451-453) is placed directly after `getSecretManager()` (line 444-446) and delegates to `getModule(LxTokenManagerInt.class)` exactly like its neighbors — null only when the consumer removed the entry; documented accordingly.
- **TOKEN_STORE lazy registration is real**: `TokenManagerModule.ensureRegistryStoreRegistered()` calls `ModuleManager.registerConsumerRegistryStore(TOKEN_STORE)` at every token-operation entry point (issue/validate/revoke/sweep paths — lines 159, 202, 247, 323, 358, 400, 443, 473, 505). `registerConsumerRegistryStore` no-ops cleanly when no registry manager is installed. Tests cover registration during `IN_PROGRESS`, after `COMPLETED`, and standalone no-op.
- **SEC-07 machinery undisturbed**: the SEC-07 `SecurityContractView`/`checkPermission`/`getSecurityContract` additions in the same files belong to step SEC-07 (already reviewed, review-sec-07.md) and do not intersect the seed or accessor. The `LxTokenManagerInt` typed seed is not a fixed-root type and is not gated by `checkPermission` — consistent with the "module add/replace/remove stay token-free" contract.

## Non-blocking observations

- The implementation touched only the two planned production files plus one new test file — no scope creep detected in the SEC-04 hunks. The dirty working tree contains many other steps' changes (SEC-02/03/07, CORE-3 event emission); reviewed in isolation per assignment.
- `TokenManagerWiringTest` calls `ModuleManager.resetForTests()` both via `@AfterEach` and at the start of each test — harmless belt-and-suspenders, consistent with neighboring test style.
- Implementer's claim of "30 regression green" was not independently re-run (outside the step's acceptance command); the acceptance trio was run directly and is green.

## Follow-up

No further review pass required for SEC-04.
