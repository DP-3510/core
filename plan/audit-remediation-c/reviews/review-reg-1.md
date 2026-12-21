# Review — reg-1 (Registry identity & collision integrity, F27/F40/F39)

- Step: `reg-1`
- Stage: implementation review, round 1
- Date: 2026-12-18
- Reviewer: independent reviewer agent (did not implement)

## Verdict: APPROVED

## Evidence inspected

- `git diff` of the four claimed files plus both test files (working tree, branch `dev`).
- Full reads: `core/src/main/java/io/github/dp3510/core/registry/RegistryManagerModule.java` (all 561 lines), `core/src/main/java/io/github/dp3510/core/interfaces/registry/LxRegistryManagerInt.java`, `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java:80-200`, `core/src/main/java/io/github/dp3510/core/core/RegistryBootstrapModule.java:380-556`.
- Grep audit of every `registerRegistry` / `registerConsumerRegistryStore` / `ROOT_REGISTRY_ID` / `"core-root"` reference under `core/src` — confirmed `RegistryManagerModule` is the only `LxRegistryManagerInt` implementation and `applyRegisterRegistry` is the only mutation path into `REGISTRIES` (single `put` at line 361).
- Plan step reg-1 acceptance (PLAN.md:41-43) and research dispositions (research/verify-registry-security.md:26-47).
- Verification run (produced by this reviewer):
  `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryManagerModuleTest,ModuleManagerRuntimeTest,RegistryModuleTest,RootProtectionModeLatchTest' -DfailIfNoTests=false`
  → BUILD SUCCESS, Tests run: 39, Failures: 0, Errors: 0, Skipped: 0
  (RegistryManagerModuleTest 9, ModuleManagerRuntimeTest 12, RegistryModuleTest 11, RootProtectionModeLatchTest 7).

## Acceptance check

1. `core-root` can never be registered as non-root — SATISFIED. `applyRegisterRegistry` (RegistryManagerModule.java:338-341) rejects `ROOT_REGISTRY_ID.equals(registryId) && !registry.isRoot()` with `LogStatus.SECURITY` before the `containsKey`, root-phase, and single-root checks, so it binds in BOTH bootstrap phases. Verified both directions are decided and documented: the id⇒root direction is enforced; the root⇒reserved-id reverse is deliberately not enforced (comment at RegistryManagerModule.java:54-60; test asserts a root under `"dynamic-root"` still registers).
2. Id collision with a different instance logs SECURITY, not silent skip — SATISFIED on both surfaces: `ModuleManager.registerConsumerRegistryStore` (ModuleManager.java:139-150) emits `ProcessingResult.error(LogStatus.SECURITY, "...collision...")` when `existingStore != registryStore` while keeping the void signature (BC); `RegistryBootstrapModule.registerModuleRegistryStores` (RegistryBootstrapModule.java:506-516) returns a SECURITY `ProcessingResult.error` that fails bootstrap open.
3. Same-instance re-registration stays idempotent — SATISFIED in both paths (`existingStore == store` → `continue`/silent return; test asserts zero new SECURITY lines on re-register).
4. Legitimate dynamic L1/L2 registries unaffected — SATISFIED: only the literal `"core-root"` id is gated; all other ids and the root-flag rules are untouched.
5. T-0002 (no `ProcessingResult` inside locks) — SATISFIED: the new rejection uses `DeferredResult.reject` inside `REGISTRIES_LOCK`; the `ProcessingResult` is still constructed by `toOperationResult` after monitor release (RegistryManagerModule.java:79-83, 449-473).
6. DP-3510 style — SATISFIED: `//` section comments, single-statement `if` without braces on the next line, `LogStatus.SECURITY`, square-bracketed values, no Javadoc/streams/lambdas in the diff.

## Hole analysis (adversarial)

- **Other registration paths**: none found. `registerConsumerRegistryStore` (ModuleManager.java:125) is the only consumer facade and delegates to `registerRegistry`; `createWithRootRegistry` (RegistryManagerModule.java:306) registers a root-flagged registry and passes the new check. `storeFixedRootModule` operates on the module registry store, not the registry-of-registries.
- **Unregister+register swap of `core-root`**: closed for the impostor case. During IN_PROGRESS the root may be unregistered (pre-existing gate), but a subsequent non-root `"core-root"` is now rejected by the reserved check; after COMPLETED root removal requires `lockIfUnlocked()` and a new root registration is rejected outright, so no path lets a non-root instance hold `"core-root"`.
- **ROOT_REGISTRY_ID alias correctness**: `LxRegistryManagerInt.ROOT_REGISTRY_ID` is a compile-time constant (String literal), so `RegistryBootstrapModule.ROOT_REGISTRY_ID = LxRegistryManagerInt.ROOT_REGISTRY_ID` is itself a constant variable — inlined identically (`"core-root"`). Adding a field to an interface is binary compatible; existing references to `RegistryBootstrapModule.ROOT_REGISTRY_ID` keep working with the same value. No name clash: no other type in the repo declares `ROOT_REGISTRY_ID`.
- **Reserved-id check ordering**: placed before `containsKey`, so an impostor is always reported SECURITY rather than WARNING "already registered" — matches the claim.
- **`isRoot()` under `REGISTRIES_LOCK`**: safe — it is a trivial flag getter (RegistryModule.java:152) and the same call already ran under the lock at line 348 pre-change; lock ordering manager→registry unchanged.

## Findings

No blocking findings.

## Non-blocking observations

1. `ModuleManager.registerConsumerRegistryStore` check-then-act runs under `synchronized(registryStore)` — a per-instance monitor, so two DIFFERENT store instances racing on the same id can both pass the `getRegistry == null` check; the loser then gets the manager's WARNING "already registered" rejection (result discarded by the void facade), not the new SECURITY collision line. Sequential collisions — the audited F39 case — are covered. Acceptable; noted for completeness.
2. The new `ProcessingResult.error` in `registerConsumerRegistryStore` is constructed inside `synchronized(registryStore)`. This matches the pre-existing exposure (the `registerRegistry` call in the same block already constructs results there) and T-0002 concerns `REGISTRIES_LOCK`, not the store monitor — no new deadlock class introduced.
3. Manager-level unregister→register of a non-root id by a different instance remains possible (no tombstone retention); research/verify-registry-security.md:47 marks tombstones as an optional planner decision outside reg-1's stated acceptance.

## Re-review requirement

None — verdict is APPROVED; no fixes requested.
