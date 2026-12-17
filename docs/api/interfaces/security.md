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

    // ISSUANCE — atomic under the token lock; failed issuance leaves no partial token
    public ProcessingResult<LxTokenInt> issueToken(
        String tokenTypeId, String owner, LxTokenScopeInt scope
    );

    // REVOCATION — ACTIVE -> REVOKED + record-secret wipe inside the token lock;
    // revoker must equal the owner or be a registered privileged revoker
    public ProcessingResult<Boolean> revokeToken(String tokenId, String revoker);
    public ProcessingResult<Boolean> revokeTokensForTarget(
        String targetSecurityId, String revoker
    );

    // VALIDATION — record exists -> ACTIVE/not-expired -> scope permits ->
    // type authorizeUse -> constant-time secret match -> single-use consume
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
never yanks in-flight work. Expiration is lazy — due records transition to
`EXPIRED` with secret wipe on the next locked pass. Audit events
(`TOKEN_ISSUED`/`TOKEN_TYPE_REGISTERED`/`TOKEN_VALIDATED`/
`TOKEN_VALIDATION_DENIED`/`TOKEN_REVOKED`/`TOKEN_EXPIRED`/`TOKEN_CONSUMED`)
emit post-lock and never carry secret material. Reach it through
`ModuleManager.getTokenManager()`; the seeded `TokenManagerModule` is a
replaceable typed module.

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
set).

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

## `LxTokenTypeInt` — extensible type SPI

```java
public interface LxTokenTypeInt {
    public String getTypeId();
    public int getMaxActiveTokens();          // <= 0 = unlimited
    public int getSecretLengthChars();        // <= 0 = manager default (32)
    public Long getDefaultTtlMicros();        // null = no expiry by default
    public boolean isSingleUse();
    public ProcessingResult<Boolean> validateScope(LxTokenScopeInt scope);          // issuance-time
    public ProcessingResult<Boolean> authorizeUse(                                  // usage-time
        LxTokenInt token, SecurityOperationKind operation, String targetSecurityId
    );
}
```

User-defined token types are first-class: register through
`LxTokenManagerInt.registerTokenType` and issue through the same
`issueToken` — limits, TTL, single-use, scope validation, revocation, audit and
`char[]` sanitization are inherited uniformly. Built-in:
`RegistryUnlockTokenTypeModule` (`"registry-unlock"` — scope restricted to
`{UNLOCK, WRITE}` on one registry id, no TTL, not single-use, cap from
`ROOT_PROTECTION_MAX_ACTIVE_TOKENS` default `8`).

**Usage** — issuing and presenting a token (compile-shaped against the real
signatures; elides unrelated boilerplate):

```java
LxTokenManagerInt tokens = ModuleManager.getTokenManager();

Set<SecurityOperationKind> ops = new LinkedHashSet<>();
ops.add(SecurityOperationKind.UNLOCK);
ops.add(SecurityOperationKind.WRITE);
LxTokenScopeInt scope = new TokenScopeModule("core-root", ops);

ProcessingResult<LxTokenInt> issued =
    tokens.issueToken("registry-unlock", "composition-root", scope);
if (!issued.getSuccess())
    return ProcessingResult.error(issued.getLogStatus(), "Cannot issue the token.");

LxTokenInt token = issued.getData();
// consume through the impl-only privileged overload on the concrete registry:
//   ((RegistryModule) rootRegistry).requestUnlock(token);
//   ((RegistryModule) rootRegistry).mutateUnlocked(token, batch);
// or validate directly:
//   tokens.validateToken(token, SecurityOperationKind.WRITE, "core-root");
```

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
