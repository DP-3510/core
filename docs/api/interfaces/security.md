# Security contracts — module protection and tokens

**Source:** `io.github.dp3510.core.interfaces.security`
**Audience:** consumers — module authors opting into protection, token issuers/validators
**Built-in implementations:** `core.security.TokenManagerModule` (`LxTokenManagerInt`),
`core.security.TokenModule` (`LxTokenInt`), `core.security.TokenScopeModule`
(`LxTokenScopeInt`), `core.security.TokenSecretModule` (`LxTokenSecretInt`),
`core.security.RegistryUnlockTokenTypeModule` (`LxTokenTypeInt`),
`core.security.OpenSecurityPolicyModule` / `TokenAuthorizationPolicyModule` /
`RootRegistrySecurityPolicyModule` (`LxSecurityPolicyInt`) — see
`docs/core/module-security.md` for the subsystem view and
`docs/core/universal-registry.md` for the root-protection flow.

> This package landed with the core-2.0 stage-1 security wave (AUD-002). Three
> enums carry the state machines; seven interfaces split the contract into the
> protected-object surface (`LxModuleSecInt`), the pluggable decision SPI
> (`LxSecurityPolicyInt`), the issued credential (`LxTokenInt`), the centralized
> token store (`LxTokenManagerInt`), and the three token support contracts
> (`LxTokenScopeInt`, `LxTokenSecretInt`, `LxTokenTypeInt`).

## Enums

| Type | Values | Meaning |
|------|--------|---------|
| `ModuleProtectionState` | `UNPROTECTED`, `LOCKED`, `UNLOCKED` | Protection state of an `LxModuleSecInt` object; `UNPROTECTED` is the default — protection is strictly opt-in |
| `SecurityOperationKind` | `READ`, `WRITE`, `LOCK`, `UNLOCK`, `PROTECT`, `UNPROTECT` | The common operations a policy can gate; also the permitted-operation vocabulary of `LxTokenScopeInt` |
| `SecurityTokenState` | `ACTIVE`, `REVOKED`, `EXPIRED` | Token lifecycle tri-state; single-use consumption is a `REVOKED` transition with a distinguishing audit detail, not a fourth state |

## `LxModuleSecInt` — the universal security contract

Implemented BY the protected object (registry, module registry, user module);
never tied to any specific storage contract.

```java
public interface LxModuleSecInt {
    public String getSecurityId();                          // targetSecurityId of scopes/validation
    public ModuleProtectionState getProtectionState();
    public LxSecurityPolicyInt getSecurityPolicy();        // null => UNPROTECTED semantics

    // transitions — linearized under the object's single monitor;
    // requesting the already-active state is an idempotent success
    public ProcessingResult<ModuleProtectionState> requestLock();
    public ProcessingResult<ModuleProtectionState> requestUnlock(Object authorization);
    public ProcessingResult<ModuleProtectionState> requestProtect(Object authorization);
    public ProcessingResult<ModuleProtectionState> requestUnprotect(Object authorization);

    // THE pre-execution gate — an error result means the op MUST NOT execute
    public ProcessingResult<Boolean> checkPermission(
        SecurityOperationKind operation,
        Object authorization
    );
}
```

Three orthogonal concepts stay separate: the **protection state**
(`ModuleProtectionState`), the **LOCK/UNLOCK capability** (the transitions),
and the **security policy** (`LxSecurityPolicyInt`) the object delegates
decisions to. `authorization` is any credential type the policy understands —
`LxTokenInt` for token policies, `null` for open policies; the contract never
names token types.

`RegistryModule` and `ModuleManagerModule` expose this surface through
`getSecurityContract()` — a private delegating view, because the frozen
`LxRegistryInt`/`LxModuleRegistryInt` `requestLock()` signatures clash on the
`ProcessingResult` generic. `ModuleManager.getModuleRegistrySecurity()` is the
facade accessor.

## `LxSecurityPolicyInt` — pluggable decision SPI

```java
public interface LxSecurityPolicyInt {
    public String getPolicyId();
    public ProcessingResult<Boolean> authorize(
        SecurityOperationKind operation,
        LxModuleSecInt target,
        Object authorization
    );
}
```

Decides whether a presented credential may perform an operation on a target.
Built-ins: `OpenSecurityPolicyModule` (`"open"` — permits everything, the
behavior-neutral default), `TokenAuthorizationPolicyModule` (`"token-
authorization"` — delegates `LxTokenInt` credentials to
`LxTokenManagerInt.validateToken`, fails closed), and
`RootRegistrySecurityPolicyModule` (`"root-registry-security"` — the
production root policy: token credentials get the full validation pipeline, a
`null` credential is permitted only for `LOCK`, non-token credentials are
denied).

## `LxTokenManagerInt` — centralized token store

```java
public interface LxTokenManagerInt {
    // TOKEN TYPES
    public ProcessingResult<Boolean> registerTokenType(LxTokenTypeInt type);
    public ProcessingResult<LxTokenTypeInt> requireTokenType(String typeId);

    // ISSUANCE — two-phase: user SPI runs lock-free in a fixed order
    // (scope-snapshot getters → validateScope on the snapshot →
    // getMaxActiveTokens), then the record insert is atomic under
    // the token lock; failed issuance leaves no partial token
    public ProcessingResult<LxTokenInt> issueToken(
        String tokenTypeId, String owner, LxTokenScopeInt scope
    );

    // REVOCATION — ACTIVE -> REVOKED + record-secret wipe inside the token lock;
    // revoker must equal the owner or be a registered privileged revoker
    public ProcessingResult<Boolean> revokeToken(String tokenId, String revoker);
    public ProcessingResult<Boolean> revokeTokensForTarget(
        String targetSecurityId, String revoker
    );

    // VALIDATION — two-phase: a lock-free preview runs record lookup, scope
    // permits, type authorizeUse and the constant-time secret match with NO
    // monitor held; the TOKEN_LOCK commit re-verifies record identity +
    // VERSION epoch + ACTIVE state ("state-changed" on an epoch mismatch,
    // "not-active" on the ACTIVE/lazy-expiry rechecks), then lazy expiry ->
    // verdicts in order -> single-use consume
    public ProcessingResult<Boolean> validateToken(
        LxTokenInt token, SecurityOperationKind operation, String targetSecurityId
    );

    // STATE & MAINTENANCE — lazy expiry transitions under the token lock
    public ProcessingResult<SecurityTokenState> getTokenState(String tokenId);
    public int getActiveTokenCount(String tokenTypeId);
    public Set<String> getTokenIds(SecurityTokenState state);
    public ProcessingResult<Integer> sweepExpiredTokens();
}
```

All lifecycle transitions linearize under the implementation's single token
lock: revocation blocks NEW authorizations after the linearization point but
never yanks in-flight work. No user-defined SPI executes inside that lock —
issuance callbacks run in a lock-free phase and every `validateToken` user
callback (`authorizeUse`, `getSecret()`/`useSecret`, scope `permits` on the
stored snapshot) runs in the lock-free preview; atomicity is carried by the
record `VERSION` epoch recheck at commit, so a blocking callback stalls only
its own call. Expiration is lazy — due records transition to
`EXPIRED` with secret wipe on the next locked pass. Audit events
(`TOKEN_ISSUED`/`TOKEN_TYPE_REGISTERED`/`TOKEN_VALIDATED`/
`TOKEN_VALIDATION_DENIED`/`TOKEN_REVOKED`/`TOKEN_EXPIRED`/`TOKEN_CONSUMED`)
emit post-lock and never carry secret material. Reach it through
`ModuleManager.getTokenManager()`; the seeded `TokenManagerModule` is a
replaceable typed module.

**Privileged surface (impl-only, FINAL-SEC-003 Model A).** The composition-root
channel is deliberately absent from this interface: `registerPrivilegedRevoker`,
`registerPrivilegedTokenType` and `issuePrivilegedToken` exist only on the
concrete `TokenManagerModule` — reachable solely by casting to it inside the
trusted JVM (`RegistryBootstrapModule.issueRootUnlockToken` is the authorized
production caller for privileged token operations and the designated site for
privileged-revoker registration). `owner`/`revoker` strings are trusted claims
recorded and compared verbatim — never independently authenticated.

## `LxTokenInt` — the issued capability handle

```java
public interface LxTokenInt {
    public String getTokenId();                 // public id — NEVER the secret
    public String getTokenTypeId();
    public String getOwner();
    public SecurityTokenState getState();       // live-ish read; authoritative check is in validateToken
    public long getIssuedAtMicros();
    public Long getExpiresAtMicros();           // null = no expiry
    public LxTokenScopeInt getScope();
    public LxTokenSecretInt getSecret();        // proof material, char[] copies only
}
```

A snapshot handle minted only by the token manager. `getState()` is a live-ish
read via the manager's state-source seam; the authoritative state check always
happens inside `validateToken`, which consults the stored record — never the
handle's snapshot fields.

## `LxTokenScopeInt` — per-token operation binding

```java
public interface LxTokenScopeInt {
    public String getTargetSecurityId();                       // the ONE bound target
    public Set<SecurityOperationKind> getPermittedOperations();
    public boolean permits(SecurityOperationKind operation, String targetSecurityId);
}
```

`permits` requires BOTH the bound `targetSecurityId` and a permitted operation.
Built-in: `TokenScopeModule` (defensive unmodifiable copy of the operation
set). At issuance the manager normalizes any `LxTokenScopeInt` into ONE shared
immutable `TokenScopeModule` snapshot bound to both the record and the handle
— a null/empty normalized target or operation set rejects issuance with
`"scope-rejected"`, and mutating a foreign scope object afterwards cannot
alter the token's privileges.

## `LxTokenSecretInt` — controlled secret access

```java
public interface LxTokenSecretInt {
    public void useSecret(LxTokenSecretInt.TokenSecretAction action);
    public void clear();
    public boolean isCleared();

    public interface TokenSecretAction {
        public void execute(char[] secret);   // private copy, zeroed after return/throw — MUST NOT be retained
    }
}
```

The secret is exposed ONLY as a private `char[]` copy inside `useSecret`; the
copy is zeroed in `finally` and the action must not retain it. `clear()` is the
idempotent terminal wipe, linearized on the secret's own monitor against
concurrent `useSecret` calls. No `String` is ever created for the secret.
JVM limitation (documented): `char[]` discipline cannot defeat `String`
intermediates, heap dumps, or reflection.

## `LxSecretHandleInt` — secret material container (c-07)

```java
public interface LxSecretHandleInt {
    public String getSecretId();
    public ProcessingResult<Boolean> copyTo(char[] target);   // caller owns + wipes target
    public int length();
    public ProcessingResult<Boolean> destroy();               // idempotent
    public boolean isDestroyed();
}
```

The dedicated container for secret material that must be held across a scope
longer than one callback — e.g. Vault coordinates crossing the `String`-based
`HttpRequest` boundary (`VaultServerAdapterModule` opens handles via
`LxSecretStoreInt.openHandle`). The handle never aliases the stored array:
construction takes a defensive copy, `copyTo` writes into a caller-owned
target the caller must wipe, and `destroy()` is idempotent. Produced by the
`LxSecretStoreInt.openHandle(key)` default (`SecretHandleModule` is the
built-in implementation). See
[core/secret-lifecycle.md](../../core/secret-lifecycle.md) for the per-area
wipe guarantees and JVM-inherent `String` residuals.

## `LxTokenTypeInt` — extensible type SPI

```java
public interface LxTokenTypeInt {
    public String getTypeId();
    public int getMaxActiveTokens();          // <= 0 = unlimited
    public int getSecretLengthChars();        // <= 0 = manager default (32)
    public Long getDefaultTtlMicros();        // null = no expiry by default
    public boolean isSingleUse();
    public default boolean isPubliclyIssuable() { return true; }   // FSR-03
    public ProcessingResult<Boolean> validateScope(LxTokenScopeInt scope);          // issuance-time
    public ProcessingResult<Boolean> authorizeUse(                                  // usage-time
        LxTokenInt token, SecurityOperationKind operation, String targetSecurityId
    );
}
```

User-defined token types are first-class: register through
`LxTokenManagerInt.registerTokenType` and issue through the same
`issueToken` — limits, TTL, single-use, scope validation, revocation, audit and
`char[]` sanitization are inherited uniformly. The cheap policy scalars
(`getSecretLengthChars`, `getDefaultTtlMicros`, `isSingleUse`,
`isPubliclyIssuable`) are bound once at registration — a type returning
different values per call sees the registration-time values;
`getMaxActiveTokens` is read per issuance call. `validateScope`/`authorizeUse`
are invoked OUTSIDE the token manager's internal lock; `authorizeUse`'s
verdict is honored only if the record's identity, state and `VERSION` epoch
are unchanged at the commit point.

**Issuance channels (FSR-03 / SEC-004).** `registerTokenType` rejects the
reserved type ids (`"registry-unlock"` and any future privileged id) with
`"reserved-type-id"`; the composition root binds them through the impl-only
`TokenManagerModule.registerPrivilegedTokenType` instead. `issueToken`
rejects any type whose bound `isPubliclyIssuable()` is `false` with
`"type-not-issuable"` — checked in the lock-free issuance plan against the
registration-time bound scalar, before any further user SPI runs. A type
bound through `registerPrivilegedTokenType` additionally stamps every minted
`TokenModule` handle as privileged-capable (`isPrivilegedTypeToken()`), the
capability the ROOT registry's UNLOCK/WRITE gate requires — a publicly
registered type can never produce a handle that unlocks `core-root`,
regardless of its `isPubliclyIssuable`/scope claims.
Built-in: `RegistryUnlockTokenTypeModule` (`"registry-unlock"` —
`isPubliclyIssuable() == false`, scope restricted to `{UNLOCK, WRITE}` on one
registry id, no TTL, not single-use, cap from
`ROOT_PROTECTION_MAX_ACTIVE_TOKENS` default `8`).

**Usage** — issuing and presenting a token (compile-shaped against the real
signatures; elides unrelated boilerplate). The public `issueToken` path can
issue only types whose bound `isPubliclyIssuable()` is `true` — the built-in
`"registry-unlock"` credential is NOT issuable here (it fails with
`"type-not-issuable"`); root-unlock tokens come exclusively from
`RegistryBootstrapModule.issueRootUnlockToken()`:

```java
LxTokenManagerInt tokens = ModuleManager.getTokenManager();

Set<SecurityOperationKind> ops = new LinkedHashSet<>();
ops.add(SecurityOperationKind.WRITE);
LxTokenScopeInt scope = new TokenScopeModule("my-security-id", ops);

ProcessingResult<LxTokenInt> issued =
    tokens.issueToken("my-token-type", "owner-principal", scope);
if (!issued.getSuccess())
    return ProcessingResult.error(issued.getLogStatus(), "Cannot issue the token.");

LxTokenInt token = issued.getData();
// validate directly:
//   tokens.validateToken(token, SecurityOperationKind.WRITE, "my-security-id");
```

---

**Last verified:** 2.0.0 — 2026-12-23
