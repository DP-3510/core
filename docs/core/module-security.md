# Module security contract and token infrastructure

**Source:** `io.github.dp3510.core.interfaces.security` — `LxModuleSecInt`, `LxSecurityPolicyInt`, `LxTokenInt`, `LxTokenManagerInt`, `LxTokenScopeInt`, `LxTokenSecretInt`, `LxTokenTypeInt`, `ModuleProtectionState`, `SecurityOperationKind`, `SecurityTokenState`; `io.github.dp3510.core.security` — `TokenManagerModule`, `TokenModule`, `TokenRecordModule`, `TokenScopeModule`, `TokenSecretModule`, `TokenAuthorizationPolicyModule`, `RootRegistrySecurityPolicyModule`, `OpenSecurityPolicyModule`, `RegistryUnlockTokenTypeModule`, `TokenOperationEvent`, `TokenOperationKind`, `TokenOperationEventEmitter`
**API surface:** [api/interfaces/security.md](../api/interfaces/security.md), [api/interfaces/registry.md](../api/interfaces/registry.md) — `ModuleManager.getTokenManager()` / `ModuleManager.getModuleRegistrySecurity()`
**Audience:** consumers, contributors

File references below are relative to `core/src/main/java/io/github/dp3510/core/`.

## Purpose

Core 2.0 stage 1 (AUD-002) added two cooperating layers. The **module security
contract** (`LxModuleSecInt`) is an opt-in contract implemented BY the protected
object — a registry, the module registry, or any user module — exposing a
protection state, LOCK/UNLOCK/PROTECT/UNPROTECT transitions, and a single
pre-execution gate `checkPermission`. The **token infrastructure**
(`LxTokenManagerInt` + `LxTokenInt` + the `LxTokenTypeInt`/`LxTokenScopeInt`/
`LxTokenSecretInt` support contracts) is the credential machinery behind
selective security policies: it issues, tracks, validates, expires, consumes
and revokes scoped, secret-bearing tokens whose proof material is `char[]`
end to end. Protection is strictly opt-in: functional modules that never
implement the contract (or report `UNPROTECTED`) are unaffected, and the
default `OpenSecurityPolicyModule` permits everything so adopting the contract
changes no observable behavior.

## Configuration

| Variable / knob | Default | Since | Notes |
|-----------------|---------|-------|-------|
| `ROOT_PROTECTION_MODE` | `STRICT_PROTECTION` | 2.0 | `RootProtectionModule` field latched once at `RegistryBootstrapModule.completeBootstrap()`; `STRICT_PROTECTION` or `DYNAMIC_ACCESS` — see [universal-registry.md](universal-registry.md) for the issuance-gate matrix |
| `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` | `8` | 2.0 | Active-token cap for the `registry-unlock` type (`RegistryUnlockTokenTypeModule.getMaxActiveTokens` reads it lazily, `>= 1` enforced by `RootProtectionModuleBuilder`) |

Per-variable pages: [reference/configuration/variables/root-protection/](../reference/configuration/variables/root-protection/).

## Usage

### Consuming the token manager

`TokenManagerModule` is seeded as a regular typed module
(`ModuleManagerModule.seedDefaults`, `core/core/ModuleManagerModule.java`);
`ModuleManager.getTokenManager()` returns the live `LxTokenManagerInt`
(`core/core/ModuleManager.java:451`). It is replaceable through the standard
typed-module `replaceModule` path like any other seeded module — a
security-relevant consequence: both `TokenAuthorizationPolicyModule` and
`RootRegistrySecurityPolicyModule` resolve `ModuleManager.getTokenManager()`
lazily on every authorization decision, so
`replaceModule(LxTokenManagerInt.class, permissiveImpl)` swaps the oracle that
decides every root mutation (a fail-open risk in the same consumer-misuse
class as removing seeded modules).

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.security.*;
import io.github.dp3510.core.security.TokenScopeModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

LxTokenManagerInt tokens = ModuleManager.getTokenManager();

// register a consumer token type, then issue a scoped credential
ProcessingResult<Boolean> registered =
tokens.registerTokenType(new MyTokenTypeModule());          // implements LxTokenTypeInt

Set<SecurityOperationKind> ops = new LinkedHashSet<>();
ops.add(SecurityOperationKind.WRITE);
LxTokenScopeInt scope = new TokenScopeModule("my-security-id", ops);

ProcessingResult<LxTokenInt> issued =
tokens.issueToken("my-token-type", "owner-principal", scope);
if (!issued.getSuccess())
    return ProcessingResult.error(issued.getLogStatus(), "Cannot issue the token.");

LxTokenInt token = issued.getData();

// present the token wherever an LxModuleSecInt target gates an operation
ProcessingResult<Boolean> allowed =
tokenManager.validateToken(token, SecurityOperationKind.WRITE, "my-security-id");
```

### Root unlock tokens (composition root only)

The only built-in privileged credential is the `registry-unlock` token type
(`security/RegistryUnlockTokenTypeModule.java`, `TYPE_ID = "registry-unlock"`):
scope = one `targetSecurityId` + permitted operations restricted to
`{UNLOCK, WRITE}`, no TTL, not single-use, capped by
`ROOT_PROTECTION_MAX_ACTIVE_TOKENS`. `RegistryBootstrapModule.issueRootUnlockToken()`
(`core/core/RegistryBootstrapModule.java:312`) is the ONLY supported issuance
path for `core-root` — it lazily registers the type and mints a token scoped to
`core-root` through `ModuleManager.getTokenManager()`, gated by
`RegistryManagerModule.isRootTokenIssUancePermitted()` (impl-only; a foreign
`LxRegistryManagerInt` cannot prove the gate and is rejected). Consumers
consume the handle through the impl-only `RegistryModule.requestUnlock(LxTokenInt)`
/ `mutateUnlocked(LxTokenInt, batch)` overloads — the cast to the concrete
class is the second half of the privilege boundary, the same trust model as
`storeFixedRootModule`.

**Issuance-gate scope.** `isRootTokenIssuancePermitted()` is consulted only on
the sanctioned `RegistryBootstrapModule.issueRootUnlockToken()` composition-root
path — it protects only that path, not the token surface. In-process callers can
still mint `core-root`-scoped `{UNLOCK, WRITE}` credentials through the public
`LxTokenManagerInt.issueToken`/`registerTokenType` API:
`RegistryUnlockTokenTypeModule.validateScope` is target-agnostic (any non-empty
target security id) and any permissive user token type works. Under
`STRICT_PROTECTION` the mode is therefore a composition-root policy, not an
in-process security boundary — see
[operations/known-issues.md](../operations/known-issues.md) "Root protection is
token-gated end to end".

### Opting a user module into protection

A user module opts in by implementing `LxModuleSecInt` and routing sensitive
operations through `checkPermission` before acting; the policy it reports via
`getSecurityPolicy()` decides which credentials authorize which
`SecurityOperationKind`. Plugging `TokenAuthorizationPolicyModule` makes every
gate a full `validateToken` pipeline call; `OpenSecurityPolicyModule` keeps the
adoption behavior-neutral.

## Behavior notes

- **Contract shape.** `LxModuleSecInt` fixes the transition request shape and
  the `checkPermission` gate, not the concurrency mechanism — implementations
  MUST linearize state reads and transitions under one monitor per object.
  Requesting the already-active state is an idempotent success. An error
  `ProcessingResult` from `checkPermission` means the operation MUST NOT
  execute.
- **View pattern.** `RegistryModule` and `ModuleManagerModule` do NOT implement
  `LxModuleSecInt` directly — `LxRegistryInt.requestLock()` and
  `LxModuleSecInt.requestLock()` clash on the `ProcessingResult` generic under
  `-Werror`, so each exposes `getSecurityContract()` returning a private
  delegating view (`RegistryModule.SecurityContractView`,
  `ModuleManagerModule.SecurityContractView`). `ModuleManager.getModuleRegistrySecurity()`
  is the facade accessor for the module-registry view. On `LxTokenInt`
  credentials the view delegates straight to the privileged
  `requestUnlock(LxTokenInt)` path WITHOUT a pre-check — a second validation
  would double-consume single-use tokens and double-emit audit events.
- **Token lifecycle.** `issueToken` is atomic under the manager's single
  `TOKEN_LOCK`: type lookup → `validateScope` → lazy expiry pass → active
  count below the type limit → unique id → `SecureRandom` secret generation →
  record insert → handle build. ANY post-insert failure removes the record and
  wipes both secret copies — failed issuance leaves no partial token.
  `validateToken` runs record-exists → `ACTIVE`/not-expired (lazy expiry) →
  scope permits `(operation, targetSecurityId)` → type `authorizeUse` →
  constant-time `char[]` secret match → single-use consume, all inside
  `TOKEN_LOCK`; audit events (`TOKEN_ISSUED`, `TOKEN_TYPE_REGISTERED`,
  `TOKEN_VALIDATED`, `TOKEN_VALIDATION_DENIED`, `TOKEN_REVOKED`,
  `TOKEN_EXPIRED`, `TOKEN_CONSUMED`) are emitted post-lock and never carry
  secret material.
- **Two-copy secret model.** The stored `TokenRecordModule` holds the master
  `char[]`; the issued `TokenModule` handle holds an independent defensive
  copy inside `TokenSecretModule`. The token id is a public identifier, never
  the secret — a forged handle with a copied id but no matching secret fails
  validation by construction, and the record's scope (not the handle's
  snapshot) is what `validateToken` consults.
- **Revocation race semantics.** `revokeToken`, `revokeTokensForTarget`,
  `validateToken` and single-use consume all linearize under the same
  `TOKEN_LOCK`: whoever acquires the lock first wins. Revoke-first ⇒ every
  later validation is denied; validate-first ⇒ that authorization completed
  and in-flight work finishes — revocation blocks NEW authorizations after the
  linearization point and never yanks in-flight work. Reuse after
  revocation/expiry is impossible: the record secret is wiped, so even a
  retained handle fails the secret compare (and the state check fails first).
  Revokers must equal the record owner or be a registered privileged revoker
  (`TokenManagerModule.registerPrivilegedRevoker`, impl-only composition-root
  surface).
- **Expiration is lazy.** `expiresAtMicros == null` ⇒ no expiry (the type
  decides the default TTL). Due `ACTIVE` records flip to `EXPIRED` with secret
  wipe on the next state read, validation, issuance, `getTokenIds`, or
  `sweepExpiredTokens()` pass — all inside `TOKEN_LOCK`. `REVOKED`/`EXPIRED`
  records release their active-token slot automatically.
- **Single-use is a revocation.** `LxTokenTypeInt.isSingleUse()` consumes a
  token on its first successful `validateToken`: `ACTIVE → REVOKED` with a
  `TOKEN_CONSUMED` audit detail inside the same lock hold — the audit-fixed
  tri-state (`ACTIVE`/`REVOKED`/`EXPIRED`), not a fourth state.
- **Storage.** Records live as keyed entries in a dedicated NON-ROOT
  `RegistryModule` (`core-token-registry`, `TokenManagerModule.TOKEN_STORE`)
  that self-registers lazily via `ModuleManager.registerConsumerRegistryStore`
  on first use — it works inside and after the bootstrap window. Lock order
  is strictly `TOKEN_LOCK → MUTATION_LOCK` (leaf), the proven
  `SECRET_LOCK → MUTATION_LOCK` order; T-0002 holds — every
  `ProcessingResult`/audit event is built AFTER monitor release.
- **JVM limitations (documented, not hidden — D-SEC-10).** `char[]` discipline
  cannot defeat `String` intermediates the JVM/GC may retain, heap dumps, or
  reflection; `@Sensitive` (`tools/security/Sensitive.java`) remains a marker
  only. No secret ever appears in `toString()`, `ProcessingResult`
  data/messages, exceptions, metrics, or audit payloads. See
  [operations/known-issues.md](../operations/known-issues.md) "Secret material
  in immutable strings".
- **Impl-cast trust boundaries.** `isRootTokenIssUancePermitted()`,
  `selectProtectionMode`, `mutateUnlocked`, `requestUnlock(LxTokenInt)` and
  `registerPrivilegedRevoker` are impl-only — reachable only by casting to the
  concrete class, the same trust model as `storeFixedRootModule`. A foreign
  `LxRegistryManagerInt`/`LxRegistryInt` implementation cannot prove the
  issuance gate and is rejected.
- **Test-scoped escapes.** `TokenManagerModule.getRegistryStore()` exposes the
  raw `RegistryModule`: `get(key)` returns live records and direct mutations
  bypass `TOKEN_LOCK` and the wipe discipline — test/bootstrap inspection
  only, same dangerous-use contract as the other `getRegistryStore()`
  accessors. Registries built without a policy argument keep the open
  `OpenSecurityPolicyModule` default; only the factory-built production root
  carries `RootRegistrySecurityPolicyModule`.
- **Stage-2 follow-up (token-manager trust root).** Because
  `LxTokenManagerInt` is a replaceable seeded module and the STRICT issuance
  gate covers only `issueRootUnlockToken`, stage 2 should consider a
  fixed-root token manager and/or centralized issuance gating so neither
  credential minting nor the authorization oracle can be swapped by an
  in-process consumer.

## Diagrams

### Token lifecycle

```mermaid
stateDiagram-v2
    [*] --> ACTIVE : issueToken — atomic under TOKEN_LOCK<br/>(type lookup → validateScope → lazy expiry →<br/>limit check → id → secret → insert → handle)
    ACTIVE --> REVOKED : revokeToken / revokeTokensForTarget<br/>(owner or privileged revoker; secret wiped)
    ACTIVE --> REVOKED : validateToken success on single-use type<br/>(TOKEN_CONSUMED detail — not a 4th state)
    ACTIVE --> EXPIRED : expiresAtMicros due — lazy transition on next<br/>locked read/validation/issue/sweep (secret wiped)
    REVOKED --> [*] : slot released; retained handles fail secret compare
    EXPIRED --> [*] : slot released; retained handles fail secret compare
```

### Authorization flow

```mermaid
flowchart LR
    OP["protected operation"] --> GATE["LxModuleSecInt.checkPermission<br/>(SecurityOperationKind, authorization)"]
    GATE --> POL["LxSecurityPolicyInt.authorize<br/>target = security-contract view"]
    POL -->|"LxTokenInt credential"| VM["LxTokenManagerInt.validateToken<br/>under TOKEN_LOCK"]
    VM --> V1["record exists → ACTIVE/not-expired<br/>→ scope permits → type authorizeUse<br/>→ constant-time char[] match → single-use consume"]
    V1 -->|"success"| ALLOW["operation proceeds"]
    V1 -->|"error result"| DENY["operation MUST NOT execute<br/>TOKEN_VALIDATION_DENIED audit event"]
    POL -->|"null credential"| OPEN{"policy decides"}
    OPEN -->|"OpenSecurityPolicyModule"| ALLOW
    OPEN -->|"RootRegistrySecurityPolicyModule"| LOCKONLY["LOCK only — every other op denied"]
```

## Related

- [universal-registry.md](universal-registry.md) — `core-root` protection
  modes, root-mutation token flow, store inventory (`core-token-registry`),
  CORE-category audit routing
- [secrets-management.md](secrets-management.md) — `char[]` secret hygiene and
  the documented `String`-escape boundary the token model shares
- [module-registry.md](module-registry.md) — `ModuleManagerModule` seeded
  modules and the `getSecurityContract()` view
- [api/interfaces/security.md](../api/interfaces/security.md) — contract
  signatures for every `interfaces/security` type
- [api/interfaces/registry.md](../api/interfaces/registry.md) — registry
  contracts the token store and root registry implement
- [testing/guarantees-registry.md](../testing/guarantees-registry.md) —
  "Root protection, tokens & core output" guarantee rows
- [operations/known-issues.md](../operations/known-issues.md) — JVM secret
  hygiene limitations

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
