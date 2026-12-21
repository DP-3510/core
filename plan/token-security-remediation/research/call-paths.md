# token-security-remediation — call-paths / blast-radius census

(Full researcher report persisted verbatim-in-substance; source: subagent 7e26bb5f, 2026-12-17.)

## Fix locations

- (a) Immutable scope snapshot: `security/TokenManagerModule.java:528-643` (`issueTokenLocked`) — scope stored by reference into `TokenRecordModule` (:586-595) and `TokenModule` handle (:614-624).
- (b) SPI callbacks under `TOKEN_LOCK`: `type.validateScope` :543, `getMaxActiveTokens` :57/:557, `getSecretLengthChars` :573, `getDefaultTtlMicros` :580, `authorizeUse` :789, `isSingleUse` :826, plus `scope.permits` :777, `scope.getTargetSecurityId` :671/:713 — all inside `synchronized(TOKEN_LOCK)`.

## Census highlights

- `TokenScopeModule` is ALREADY immutable (defensive copy + unmodifiableSet). Exposure = foreign `LxTokenScopeInt` impls only. Snapshot = `new TokenScopeModule(scope.getTargetSecurityId(), scope.getPermittedOperations())` reused for record+handle.
- **Zero production callers pass mutable/custom scopes** — only `RegistryBootstrapModule.issueRootUnlockToken` (:390-395, built-in immutable). Fix (a) is behavior-neutral, no call-site changes.
- Revocation identity strings: only tests supply them; `TokenAuthorizationPolicyModule` validates with `target.getSecurityId()` (no principal). SEC-002 = docs-only as decided.
- `LxTokenTypeInt` impls: `RegistryUnlockTokenTypeModule` (production) + 6 test doubles. `getMaxActiveTokens` internally calls `ModuleManager.getModule(RootProtectionModule.class)` — cross-module read under TOKEN_LOCK.
- Existing pattern to copy: `type.getTypeId()` read OUTSIDE lock in `registerTokenType` :95.
- Hard design point: `authorizeUse` runs after scope gate inside `validateTokenLocked`; moving it pre-lock changes fail-closed ordering and consume must still linearize — real design decision for planning.
- `jcstress/TokenManagerStressTest.RevokeVersusValidate` linearization must hold.

## Flags

1. `RegistryModule.java:1075-1077` — `scope.permits(...)` under registry `MUTATION_LOCK` (same anti-pattern, outside security/ — audit-record note).
2. No signature changes required — all interfaces stay source-compatible.
3. Docs surface: `module-security.md` :60-75,:152-168,:188-201; `interfaces/security.md` :96-240; `guarantees-registry.md` :132-141; `universal-registry.md` :41-42; `known-issues.md` :249-290; CHANGELOG.
4. Tests: new mutable-foreign-scope test needed; candidates TokenManagerModuleTest/TokenSecureStorageTest/TokenManagerConcurrencyTest.
