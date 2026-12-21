# Review — ur-03 (registry bootstrap phase wiring)

**Verdict: APPROVED** (r2; r1 CHANGES-NEEDED blocking key-protection -> fix -> r2 code-verified + orchestrator doc fixes)

## r1 BLOCKING -> resolution verified r2
"registry-manager" now REGISTRY_MANAGER_KEY in FIXED_ROOT_KEYS; stored via keyed storeFixedRootModule (composition-root bypass, same trust model as terminal/network-request-sender); consumer add/replace/remove rejected WARNING; foreign pre-registration rejected before adoption; test proves protection (non-vacuous). getRegistryManager reads canonical constant; resetForTests clears (not re-seeded) -> null until next open.
Advisories resolved: T-0002 comment (storeFixedRootModule success path no logging), completeBootstrap comment.

## Orchestrator doc fixes (r2 required)
- docs/2.0.0/architecture/module-orientation.md: "exactly four" -> five fixed-root keys + registry-manager row.
- docs/core/module-registry.md: reserved-key table + keyed-overload note updated.

## Verified OK (r1/r2)
Open after seedDefaults before module builds (failure->FAILED+completeFailed+ERROR); close on both success exits non-fatal idempotent; phase exactly-once; facade instanceof-safe; tests non-vacuous; style compliant.
Deferred: ur-04 owns initial LOCK; post-COMPLETED fixed-root stores still via ModuleManagerModule internals (ur-05+).
