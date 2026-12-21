# Verification — FINAL-SEC-001 / FINAL-SEC-002 (agent 4441f0b5)

## SEC-001 scope validation TOCTOU — CONFIRMED
prepareIssuancePlan (TokenManagerModule.java:585-636):
1. :601 type.validateScope(scope) on FOREIGN LxTokenScopeInt
2. :623-626 new TokenScopeModule(scope.getTargetSecurityId(), scope.getPermittedOperations()) — getters re-read independently
Shifting impl validates X, stores Y. Post-issuance foreign scope is dead — TOCTOU confined to issuance decision.
FIX: build TokenScopeModule snapshot FIRST → null/empty check (keep BEFORE SPI for "scope-rejected" detail + fail-closed) → type.validateScope(scopeSnapshot) — TokenScopeModule implements LxTokenScopeInt (TokenScopeModule.java:19), type-correct. getMaxActiveTokens order unchanged. Holder recheck unaffected.

## SEC-002 foreign callbacks under MUTATION_LOCK — CONFIRMED, narrower than report
Only mutateUnlocked→applyUnlockedBatch path: isUnlockTokenApplicable at RegistryModule.java:890 (ROOT) & :895 (non-root) INSIDE synchronized(MUTATION_LOCK):354. requestUnlock(:293) already checks PRE-lock.
Scope object: core-issued handles carry immutable TokenScopeModule (zero user code); foreign LxTokenInt impls run arbitrary code in monitor. Exceptions fail-closed (:1079-1081).
Already documented known-issue (known-issues.md:281-292, module-security.md:153-159,224-229).
No version/generation counter in RegistryModule — BUT applicability check is pure fn of (operation, token, REGISTRY_ID); ROOT/REGISTRY_ID are final → NO epoch needed. FIX: hoist isUnlockTokenApplicable pre-lock in mutateUnlocked (mirror requestUnlock), pass result/snapshot into applyUnlockedBatch; keep in-lock checks only for null-token seed path.
Security policy checkPermission already runs outside MUTATION_LOCK (:289/:348) — no SPI there.
