# Section 02 — Universal Module Security Contract + Universal Polymorphic Token Infrastructure (AUD-002 §4.2, §4.3.1–§4.3.3, §4.3.7–§4.3.10)

Planner: P-B. Scope: design of the security contract, the polymorphic token model, token lifecycle/limits/revocation, secure `char[]` token storage, and the core-integration surface that Planner C's root-protection section (§03) consumes. Root-protection *mode selection* (`STRICT_PROTECTION`/`DYNAMIC_ACCESS`, `ROOT_PROTECTION` env wiring, mode latch timing) is explicitly OUT of scope here — this section defines only the contracts and the `LxTokenManagerInt` surface those modes plug into.

Evidence base: `research/registry-security-token.md` (R2, esp. §3 gap list and §9), `research/prior-art-lifecycle.md` §2.1–2.5/§3, `research/logging-pipeline.md`, plus direct source reads cited inline.

---

## 1. Design decisions and rationale

### D-SEC-1 — Contract naming: `Lx*Int`, package `interfaces/security/`

House convention is unambiguous: every public contract is `Lx<Name>Int` under `interfaces/<domain>/` (`LxRegistryInt`, `LxRegistryManagerInt`, `LxSecretStoreInt`, `LxModuleRegistryInt`, `LxLogSinkInt`, …). The audit's "ModuleSecInt-style" permits either name; `LxModuleSecInt` is chosen for consistency. The audit's own text calls it "ModuleSecInt" colloquially — `LxModuleSecInt` satisfies it. All new contracts go in a NEW package `io.github.dp3510.core.interfaces.security`; all implementations go in a NEW package `io.github.dp3510.core.security` (mirroring `interfaces/registry` ↔ `registry/`, `interfaces/environment` ↔ `secrets/`).

### D-SEC-2 — `LxModuleSecInt` is opt-in and object-scoped; LOCK/UNLOCK is a capability, not a policy

The contract is implemented BY the protected object (registry, module registry, ModuleManager, managed component, user module) — never tied to `LxRegistryInt`. Three orthogonal concepts are kept separate per the mandate:

- **Protection state** (`ModuleProtectionState`): `UNPROTECTED` / `LOCKED` / `UNLOCKED`. `UNPROTECTED` is the default for functional modules — protection is strictly opt-in, so protecting management mechanisms cannot freeze functional modules (they simply don't implement the contract, or implement it reporting `UNPROTECTED`).
- **LOCK/UNLOCK capability**: the state transitions themselves (`requestLock`, `requestUnlock`, `requestProtect`, `requestUnprotect`), linearized under the object's own single monitor (same discipline as `RegistryModule.MUTATION_LOCK`).
- **Security policy** (`LxSecurityPolicyInt`): the pluggable SPI that decides whether a given `authorization` credential may perform a given `SecurityOperationKind` on a given target. The object delegates the *decision*; the infrastructure (token manager) is one possible credential validator, not the contract itself.
- **Token authorization**: tokens are credentials presented AS `authorization`; the contract never names token types.

`checkPermission(SecurityOperationKind, Object authorization)` is the single pre-execution gate every protected operation funnels through — this is the "pre-execution permission check" and "consistent concurrency / unambiguous linearization" requirement: the contract documents that state reads and transitions MUST be linearizable under one monitor per object (implementation concern, exactly like `LxRegistryInt` documents today at `LxRegistryInt.java:26-27`).

### D-SEC-3 — `RegistryModule` adopts `LxModuleSecInt` without changing `LxRegistryInt`

`LxRegistryInt` is NOT modified: `requestUnlock()`, `requestLock()`, and all entry ops keep their signatures, so every existing consumer (`SecretManagerModule`, `ModuleManagerModule`, `BuilderRegistry`, `ModuleFactoryRegistry`, execution workload store, all tests) compiles unchanged. `RegistryModule` additionally `implements LxModuleSecInt`; its existing `LOCK_STATE`/`MUTATION_LOCK` machinery becomes the linearization domain. `RegistryLockState` stays the registry-level enum; `ModuleProtectionState` is mapped from it (`LOCKED`↔`LOCKED`, `UNLOCKED`↔`UNLOCKED`; `RegistryModule` never reports `UNPROTECTED` because its lock domain always exists — non-root registries get the permissive policy so behavior is identical to today).

The privileged overloads change signature from `RegistryUnlockToken` to `LxTokenInt` (`requestUnlock(LxTokenInt)`, `mutateUnlocked(LxTokenInt, RegistryMutationBatch)`). This IS a public API break, which is acceptable: PLAN.md §4 records the owner decision that 2.0 has no backward-compat requirement, and `japicmp` is advisory-only (`core/japicmp-baseline.sh` "NEVER fails the build"). They remain impl-only (not on `LxRegistryInt`) — the cast-to-impl privilege boundary is preserved deliberately (same trust model as `storeFixedRootModule`, documented at `RegistryUnlockToken.java:8-15`).

### D-SEC-4 — Token model: record + issued handle, secret as `char[]` in BOTH, proof-at-validation

Two objects per token (this is the key storage decision):

- **`TokenRecordModule`** (package `security/`, stored as the payload of a keyed entry in the token store registry): immutable id/type/owner/scope/timestamps + `volatile SecurityTokenState STATE` + master `char[] SECRET`. This is the single source of truth for lifecycle.
- **`TokenModule implements LxTokenInt`** (the issued handle callers hold): snapshot of id/type/owner/scope/expiry + its own `TokenSecretModule` (`LxTokenSecretInt`) holding a *copy* of the secret + a back-reference used only for live `getState()` reads.

Validation (`LxTokenManagerInt.validateToken`) requires the infrastructure to check ALL of: record exists, record state ACTIVE (lazy expiry transition under the lock), scope permits `(operation, targetSecurityId)`, type policy `authorizeUse` passes, AND the presented handle's secret *matches* the record's stored secret via constant-time `char[]` compare — no `String` is ever created for the secret (generation uses `SecureRandom` over a char alphabet; comparison is a hand-rolled constant-time loop; copies are `Arrays.copyOf`, wipes are `Arrays.fill(arr,'\0')`). This makes "id separate from secret" literal: a forged `LxTokenInt` with a copied id but no secret fails; a stolen record dump without the handle's secret copy cannot reconstitute a credential (the handle copy is wiped on `clear()`).

Rejected alternative — secret stored only in the record with the handle sharing it: makes the `char[]` decorative (identity check trivially passes) and gives the holder no independent proof material. The two-copy design directly implements "minimized+cleared copies" and "controlled access contract with defined data lifetime".

### D-SEC-5 — `TokenManagerModule` backed by a NON-ROOT `RegistryModule`, single `TOKEN_LOCK` monitor

Mirrors `SecretManagerModule` exactly (`secrets/SecretManagerModule.java:25-38`): one dedicated non-root `RegistryModule` (`TOKEN_STORE`, id `"core-token-registry"`) holds `TokenRecordModule` payloads keyed by tokenId; a single `TOKEN_LOCK` monitor serializes ALL token-store access AND the `TOKEN_TYPES` map AND every lifecycle transition. Lock ordering is strictly `TOKEN_LOCK → MUTATION_LOCK` (leaf), identical to the proven `SECRET_LOCK → MUTATION_LOCK` order — no ABBA cycle because registry locks never call upward. T-0002 is honored: critical sections fill a private `DeferredResult` and every `ProcessingResult`/audit event is constructed AFTER monitor release (precedent: `RegistryManagerModule.java:20-27,359-438`).

Store registration is lazy via `ModuleManager.registerConsumerRegistryStore(TOKEN_STORE)` on first use — same pattern as `SecretManagerModule.ensureRegistryStoreRegistered()` (`SecretManagerModule.java:323-325`), so the store works both inside and after the bootstrap window.

Why not a *separate* secret-holding component/store (the audit leaves this open): two stores would need two-lock ordering for zero benefit — the record already lives under `TOKEN_LOCK`, and the handle-side secret lives in `TokenSecretModule`'s own tiny monitor. One store = atomic limit-check+insert and atomic revoke+wipe with a single linearization point.

### D-SEC-6 — Limits, revocation, expiration: all linearized under `TOKEN_LOCK`

- **Active-token limits**: per-type `LxTokenTypeInt.getMaxActiveTokens()` (`<=0` = unlimited) plus an optional manager-wide cap (ctor arg, default constant). Count = records with `state==ACTIVE && !timeExpired`, computed inside `TOKEN_LOCK` during `issueToken` — check-and-insert is one atomic section, so concurrent issuance cannot bypass the limit, and any failure after insert (scope validation, secret generation, store rejection) triggers compensating removal + `Arrays.fill` on both secret copies → "failed issuance leaves no partial token".
- **Revocation semantics** (the audit's recommended semantics, adopted verbatim): `revokeToken`/`revokeTokensForTarget` transition `ACTIVE→REVOKED` and wipe the record secret INSIDE `TOKEN_LOCK`; `validateToken`'s state check is under the SAME lock → unambiguous linearization. Whoever acquires `TOKEN_LOCK` first wins: revoke-first ⇒ all later validations denied; validate-first ⇒ that authorization completed and the in-flight op finishes per policy (revocation blocks NEW authorizations after the linearization point, never yanks in-flight work). Revoke-during-op and concurrent use/revoke are therefore defined, not racy.
- **Expiration**: `expiresAtMicros == null` ⇒ no expiry (type policy decides); otherwise lazy — `getState`/`validateToken`/`issueToken`/`sweepExpiredTokens` transition `ACTIVE→EXPIRED` + wipe under `TOKEN_LOCK` when `now >= expiresAtMicros`. `REVOKED`/`EXPIRED` records release their active slot automatically because the active count filters on `ACTIVE && !expired`. `sweepExpiredTokens()` is the explicit maintenance entry point (also called opportunistically); it collects per-token outcomes under the lock and emits audit events post-lock.
- **Single-use**: `LxTokenTypeInt.isSingleUse()` — on first successful `validateToken` the record transitions to `REVOKED` (detail `"consumed"`) inside the same `TOKEN_LOCK` hold as the authorization check, so consume-vs-validate races linearize identically. Stage-1 keeps the audit's three states (`ACTIVE`/`REVOKED`/`EXPIRED`); consumption is a revocation with a distinguishing detail, not a fourth state.
- **Reuse-after-revocation**: impossible by construction — revoked/expired records have wiped secrets, so even a retained handle fails the secret compare, and state checks fail first anyway.

### D-SEC-7 — Audit events: parallel `TokenOperationEvent` triple, post-lock emission

New `security/TokenOperationEvent` + `security/TokenOperationKind` + `security/TokenOperationEventEmitter`, mirroring `registry/RegistryOperationEvent{,Kind,Emitter}` one-for-one (same DeferredResult/post-lock discipline, same `*WithoutOutput` result fabrics, same rule that payloads NEVER carry secret material — `RegistryOperationEvent.java:33-39` precedent). Kinds: `TOKEN_ISSUED`, `TOKEN_TYPE_REGISTERED`, `TOKEN_VALIDATED`, `TOKEN_VALIDATION_DENIED`, `TOKEN_REVOKED`, `TOKEN_EXPIRED`, `TOKEN_CONSUMED`. Payload fields: `tokenId`, `tokenTypeId`, `owner`, `targetSecurityId`, `tokenState`, `operation`, `success`, `logStatus`, `detail` — never the secret, never the entry object. Extending `RegistryOperationKind` was rejected: token lifecycle is not a registry mutation and deserves its own discriminator for audit consumers (and Planner C's CORE-category work can classify both event types uniformly later).

### D-SEC-8 — `RegistryUnlockToken` is SUBSUMED, not wrapped

Per audit §4.3.9 and R2 §9, `RegistryUnlockToken` (final class, package-private ctor, `String REGISTRY_ID` only, irrevocable — `RegistryUnlockToken.java:16-18`) is deleted and replaced by a registered token TYPE: `RegistryUnlockTokenTypeModule implements LxTokenTypeInt`, `TYPE_ID = "registry-unlock"`, scope = `(targetSecurityId=registryId, permittedOperations={UNLOCK, WRITE})`, sensible `maxActiveTokens`/`ttl` per Planner C's mode config. `RegistryManagerModule.issueUnlockToken` (`RegistryManagerModule.java:221-244`) is removed — issuance moves to `LxTokenManagerInt.issueToken`, reachable through the new `ModuleManager.getTokenManager()` surface. `RegistryBootstrapModule.issueRootUnlockToken()` (`RegistryBootstrapModule.java:144-158`) is reimplemented as a thin composition-root call into the token manager. No parallel specialized token system remains.

### D-SEC-9 — User-defined token types and user-module opt-in are first-class

`LxTokenManagerInt.registerTokenType(LxTokenTypeInt)` is public: any consumer registers a type (id, limits, TTL, secret length, scope validator, usage-policy hook, single-use flag) and then issues tokens through the same `issueToken` — issuance rules, tracking, revocation, limits, expiration, scope+owner validation, audit, and `char[]` sanitization are inherited uniformly. User modules opt into security by implementing `LxModuleSecInt` and routing sensitive ops through `checkPermission`; nothing in `ModuleManagerModule`/`LxModuleRegistryInt` changes, so functional modules stay dynamically replaceable (`addModule`/`replaceModule`/`removeModule` semantics untouched).

### D-SEC-10 — JVM limitations are documented, not hidden

`char[]` discipline cannot defeat: `String` intermediates the JVM/GC may retain (documented precedent `docs/operations/known-issues.md:101-137`), heap dumps, and reflection. The contract docs state this; `@Sensitive` (`tools/security/Sensitive.java`) remains a marker only. No secret ever appears in `toString()`, `ProcessingResult` data/messages, exceptions, metrics, or test assertions on rendered output.

---

## 2. Contract sketches (signatures, not full code)

All in `io.github.dp3510.core.interfaces.security` unless noted. House rules apply: `ProcessingResult<T>` returns, `LogStatus` severity, Javadoc-lite block comments, no lambdas/streams/records/`var`/`Optional` in impls.

```java
// ModuleProtectionState.java — enum
public enum ModuleProtectionState { UNPROTECTED, LOCKED, UNLOCKED }

// SecurityOperationKind.java — enum: the "common ops" a policy can gate
public enum SecurityOperationKind { READ, WRITE, LOCK, UNLOCK, PROTECT, UNPROTECT }

// SecurityTokenState.java — enum (audit-fixed tri-state)
public enum SecurityTokenState { ACTIVE, REVOKED, EXPIRED }
```

```java
// LxSecurityPolicyInt.java — pluggable decision SPI
public interface LxSecurityPolicyInt {
    public String getPolicyId();
    // decides whether `authorization` (any credential type the policy
    // understands — LxTokenInt for token policies, null for open) may
    // perform `operation` on `target`; impls return ProcessingResult.error
    // with LogStatus.SECURITY/WARNING on denial
    public ProcessingResult<Boolean> authorize(
        SecurityOperationKind operation,
        LxModuleSecInt target,
        Object authorization
    );
}
```

```java
// LxModuleSecInt.java — the universal security contract
public interface LxModuleSecInt {
    public String getSecurityId();
    public ModuleProtectionState getProtectionState();
    public LxSecurityPolicyInt getSecurityPolicy(); // may be null => UNPROTECTED semantics

    // transitions — all linearized under the object's single monitor;
    // requesting the already-active state is idempotent success
    public ProcessingResult<ModuleProtectionState> requestLock();
    public ProcessingResult<ModuleProtectionState> requestUnlock(Object authorization);
    public ProcessingResult<ModuleProtectionState> requestProtect(Object authorization);
    public ProcessingResult<ModuleProtectionState> requestUnprotect(Object authorization);

    // THE pre-execution gate: every protected op calls this BEFORE acting;
    // error result => operation MUST NOT execute
    public ProcessingResult<Boolean> checkPermission(
        SecurityOperationKind operation,
        Object authorization
    );
}
```

```java
// LxTokenScopeInt.java — per-token permitted-operation model
public interface LxTokenScopeInt {
    public String getTargetSecurityId();                    // single bound target
    public Set<SecurityOperationKind> getPermittedOperations();
    public boolean permits(SecurityOperationKind operation, String targetSecurityId);
}
```

```java
// LxTokenSecretInt.java — controlled secret access, defined lifetime
public interface LxTokenSecretInt {
    // scoped private copy; copy zeroed in finally; no-op when cleared
    public void useSecret(TokenSecretAction action);
    // Arrays.fill(secret,'\0') + CLEARED flag; idempotent; linearized on
    // the secret's own monitor against concurrent useSecret
    public void clear();
    public boolean isCleared();

    public interface TokenSecretAction {
        public void execute(char[] secret); // private copy; must not retain
    }
}
```

```java
// LxTokenInt.java — the issued capability handle
public interface LxTokenInt {
    public String getTokenId();            // public id, NOT secret
    public String getTokenTypeId();
    public String getOwner();
    public SecurityTokenState getState();  // live-ish read via manager; authoritative check is inside validateToken
    public long getIssuedAtMicros();
    public Long getExpiresAtMicros();      // null => no expiry
    public LxTokenScopeInt getScope();
    public LxTokenSecretInt getSecret();   // the proof material — char[] only via useSecret
}
```

```java
// LxTokenTypeInt.java — extensible type/issuance/usage policy SPI
public interface LxTokenTypeInt {
    public String getTypeId();
    public int getMaxActiveTokens();        // <=0 => unlimited
    public int getSecretLengthChars();      // <=0 => manager default (32)
    public Long getDefaultTtlMicros();      // null => no expiry
    public boolean isSingleUse();
    // issuance-time scope validation (target exists, ops sane for type)
    public ProcessingResult<Boolean> validateScope(LxTokenScopeInt scope);
    // usage-time policy hook; may return null-check default = scope-only
    public ProcessingResult<Boolean> authorizeUse(
        LxTokenInt token,
        SecurityOperationKind operation,
        String targetSecurityId
    );
}
```

```java
// LxTokenManagerInt.java — centralized issuance/tracking/validation surface
public interface LxTokenManagerInt {
    public ProcessingResult<Boolean> registerTokenType(LxTokenTypeInt type);
    public ProcessingResult<LxTokenTypeInt> requireTokenType(String typeId);

    // atomic under TOKEN_LOCK: type lookup -> scope validation -> active
    // count < limit -> record insert -> secret generation -> handle build;
    // ANY failure removes the record and wipes both secret copies
    public ProcessingResult<LxTokenInt> issueToken(
        String tokenTypeId,
        String owner,
        LxTokenScopeInt scope
    );

    // linearization point for "new authorizations": ACTIVE->REVOKED +
    // record-secret wipe inside TOKEN_LOCK; revoker must equal owner or be
    // a registered privileged revoker string (composition root)
    public ProcessingResult<Boolean> revokeToken(String tokenId, String revoker);
    public ProcessingResult<Boolean> revokeTokensForTarget(String targetSecurityId, String revoker);

    // full validation: exists + ACTIVE/not-expired + scope + type policy +
    // constant-time secret match + single-use consume; emits
    // TOKEN_VALIDATED / TOKEN_VALIDATION_DENIED post-lock
    public ProcessingResult<Boolean> validateToken(
        LxTokenInt token,
        SecurityOperationKind operation,
        String targetSecurityId
    );

    public ProcessingResult<SecurityTokenState> getTokenState(String tokenId);
    public int getActiveTokenCount(String tokenTypeId);   // ACTIVE && !expired
    public Set<String> getTokenIds(SecurityTokenState state);
    public ProcessingResult<Integer> sweepExpiredTokens(); // lazy-expiry maintenance
}
```

### Implementation package map (`io.github.dp3510.core.security`)

| file | role |
|---|---|
| `TokenManagerModule.java` | `implements LxTokenManagerInt`; owns `TOKEN_STORE` (`RegistryModule("core-token-registry", false)`), `TOKEN_TYPES`, `TOKEN_LOCK`, lazy `ensureRegistryStoreRegistered()` |
| `TokenRecordModule.java` | stored payload: id/type/owner/scope/timestamps/`volatile STATE`/master `char[] SECRET` (package-private, never exposed) |
| `TokenModule.java` | `implements LxTokenInt` issued handle; owns `TokenSecretModule`; live `getState()` via manager peek |
| `TokenSecretModule.java` | `implements LxTokenSecretInt`; `char[]` + own monitor; `useSecret` copy/finally-fill; `clear()` fill+flag; static package-private `generate(int length)` (SecureRandom alphabet, no String) and `constantTimeEquals(char[], char[])` |
| `TokenScopeModule.java` | `implements LxTokenScopeInt`; unmodifiable op set |
| `RegistryUnlockTokenTypeModule.java` | `implements LxTokenTypeInt`; `TYPE_ID="registry-unlock"`; scope target=registryId, ops={UNLOCK, WRITE}; limits/TTL constants (values finalized with Planner C's mode config — placeholder defaults, open question Q-3) |
| `OpenSecurityPolicyModule.java` | `implements LxSecurityPolicyInt`; authorizes everything (non-root registries, UNPROTECTED-adjacent objects) |
| `TokenAuthorizationPolicyModule.java` | `implements LxSecurityPolicyInt`; delegates to `LxTokenManagerInt.validateToken(token, op, target.getSecurityId())`; lazily resolves `ModuleManager.getTokenManager()`; null manager/token ⇒ deny with `LogStatus.SECURITY` |
| `TokenOperationEvent.java` / `TokenOperationKind.java` / `TokenOperationEventEmitter.java` | audit triple mirroring the registry event machinery |

`core/` additions: `ModuleManager.getTokenManager()` (next to `getRegistryManager()` at `ModuleManager.java:94` and `getSecretManager()` at `:415`); `ModuleManagerModule.seedDefaults()` gains `seedBatch.addTypedReplace(OWNER_MODULE_REGISTRY, LxTokenManagerInt.class, new TokenManagerModule())` beside the `LxSecretStoreInt` seed at `ModuleManagerModule.java:592`.

`registry/` changes: `RegistryModule implements LxRegistryInt, LxModuleSecInt`; `RegistryManagerModule.issueUnlockToken` deleted; `RegistryUnlockToken.java` deleted; `RegistryBootstrapModule.issueRootUnlockToken()` rewritten onto `LxTokenManagerInt`.

---

## 3. Interface points consumed by Planner C (section 03 — root protection modes)

Defined here, consumed there — section 03 MUST NOT re-design these:

1. **Token validation entry point**: `TokenAuthorizationPolicyModule.authorize(op, target, authorization)` → `ModuleManager.getTokenManager().validateToken((LxTokenInt) authorization, op, target.getSecurityId())`. A root registry under STRICT_PROTECTION holds this policy; under DYNAMIC_ACCESS Planner C chooses the policy (likely `OpenSecurityPolicyModule` or a mode-scoped variant) — the contract already supports swapping `getSecurityPolicy()` per object.
2. **Mode → policy mapping**: `RegistryModule` exposes `getSecurityPolicy()`/policy injection point (ctor arg or setter — decided in SEC-02; recommend ctor overload `RegistryModule(String id, boolean root, LxSecurityPolicyInt policy)` keeping the 2-arg ctor delegating to the default). Planner C's mode latch selects which policy the ROOT registry gets; functional (non-root) registries always get `OpenSecurityPolicyModule`.
3. **Issuance surface for root unlock**: `RegistryBootstrapModule.issueRootUnlockToken()` returns `ProcessingResult<LxTokenInt>` issued as `RegistryUnlockTokenTypeModule.TYPE_ID` scoped to `ROOT_REGISTRY_ID` — Planner C decides WHO may call it per mode and whether DYNAMIC_ACCESS mints at all.
4. **`LxTokenManagerInt` config surface**: per-type limits live in `RegistryUnlockTokenTypeModule` constants; if env-var configurability is wanted (`MAX_ACTIVE_ROOT_UNLOCK_TOKENS`-style), it is an env-builder addition feeding the type module ctor — flagged as open question Q-3, owned jointly with section 03.
5. **CORE output classification** (section 03's other half): `TokenOperationEvent` payloads flow through the same `LogEventPipelineModule` as `RegistryOperationEvent`; section 03's category mechanism should treat both payload types uniformly — noted as a coordination point, not a dependency.

---

## 4. Step decomposition

Verification commands (from `core/pom.xml` profiles + PLAN.md §11): unit `mvn -B -ntp -f core/pom.xml test -Dtest='<Class>'`; concurrency tier `mvn -B -ntp -f core/pom.xml test -Pconcurrency-tests -Dtest='<Class>'` (`@Tag("concurrency")` re-included, `pom.xml:451-456`); jcstress `mvn -B -ntp -f core/pom.xml verify -Pjcstress` (opt-in, `pom.xml:617`); full `mvn -B -ntp -f core/pom.xml clean verify`.

### Step SEC-01 — Security + token contracts in `interfaces/security/`
- id: SEC-01
- stage: implementation
- title: Create `interfaces/security/` contract package
- goal: All enums and `Lx*Int` contracts from §2 exist and compile; one contract-shape test pins key signatures.
- depends_on: []
- touches: `core/src/main/java/io/github/dp3510/core/interfaces/security/*` (new), `core/src/test/java/io/github/dp3510/core/interfaces/security/*` (new)
- inputs: this section §2; `interfaces/registry/LxRegistryInt.java` (style precedent)
- outputs: `ModuleProtectionState`, `SecurityOperationKind`, `SecurityTokenState`, `LxSecurityPolicyInt`, `LxModuleSecInt`, `LxTokenScopeInt`, `LxTokenSecretInt`, `LxTokenInt`, `LxTokenTypeInt`, `LxTokenManagerInt`
- acceptance:
  - `mvn -B -ntp -f core/pom.xml -q compile` green
  - new `SecurityContractsTest` asserts enum values, `LxTokenSecretInt.TokenSecretAction` signature, `LxModuleSecInt` method set — `mvn -B -ntp -f core/pom.xml test -Dtest='SecurityContractsTest'` green
- size: one package / one contract group

### Step TOK-01 — Token value objects and secret holder (`security/`)
- id: TOK-01
- stage: implementation
- title: `TokenSecretModule`, `TokenSecretSupport` helpers, `TokenScopeModule`, `TokenModule`, `TokenRecordModule`
- goal: char[] secret holder with `useSecret`/`clear`/`isCleared`, `SecureRandom` generation (no String), constant-time compare, scope value object, issued handle + stored record classes.
- depends_on: [SEC-01]
- touches: `core/src/main/java/io/github/dp3510/core/security/{TokenSecretModule,TokenScopeModule,TokenModule,TokenRecordModule}.java` (new; `TokenSecretSupport` may be a static section inside `TokenSecretModule` per house style — one file preferred), `core/src/test/java/io/github/dp3510/core/security/*` (new)
- inputs: SEC-01 contracts; `secrets/SecretManagerModule.java:88-93,139-144,257-262` (copy/zero discipline)
- outputs: the five impl classes + `TokenSecretModuleTest`, `TokenScopeModuleTest`
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TokenSecretModuleTest,TokenScopeModuleTest'` green — covers: copy isolation, finally-fill, clear idempotence, `constantTimeEquals` true/false/length-mismatch, `generate` produces no `String` (assert via reflection no String field holds secret)
- size: one class group

### Step TOK-02 — Token audit event triple
- id: TOK-02
- stage: implementation
- title: `TokenOperationEvent`, `TokenOperationKind`, `TokenOperationEventEmitter`
- goal: post-lock structured audit emission identical in discipline to `RegistryOperationEventEmitter`; payload provably carries no secret.
- depends_on: [SEC-01]
- touches: `core/src/main/java/io/github/dp3510/core/security/{TokenOperationEvent,TokenOperationKind,TokenOperationEventEmitter}.java` (new), `core/src/test/java/io/github/dp3510/core/security/TokenOperationEventTest.java` (new)
- inputs: `registry/RegistryOperationEvent{,Kind,Emitter}.java` (mirror), `research/logging-pipeline.md` §2.3/§3.6
- outputs: event triple + test asserting all `TokenOperationKind` values and payload field set (no secret/entry fields — reflection check)
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TokenOperationEventTest'` green
- size: one class group; INDEPENDENT of TOK-01 (parallel wave OK — disjoint touches)

### Step TOK-03 — `TokenManagerModule`: types, issuance, tracking, limits, expiration
- id: TOK-03
- stage: implementation
- title: Token store + `issueToken`/`registerTokenType`/`getTokenState`/`getActiveTokenCount`/`getTokenIds`/`sweepExpiredTokens`
- goal: full issuance path atomic under `TOKEN_LOCK`: type lookup → `validateScope` → active-count < limit → record insert → secret generation → handle build; compensating cleanup on any failure; lazy expiry transitions.
- depends_on: [TOK-01, TOK-02]
- touches: `core/src/main/java/io/github/dp3510/core/security/TokenManagerModule.java` (new), `core/src/test/java/io/github/dp3510/core/security/TokenManagerModuleTest.java` (new)
- inputs: TOK-01/TOK-02 outputs; `secrets/SecretManagerModule.java` (store+lock+lazy-register pattern); `interfaces/security/LxTokenManagerInt.java`
- outputs: `TokenManagerModule` + issuance/state/count/sweep tests incl. limit rejection, failed-issuance cleanup, expiry transition, audit events emitted
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TokenManagerModuleTest'` green
- size: one module boundary (may be the largest step; if the implementer struggles, split issuance vs sweep — flagged, not pre-split)

### Step TOK-04 — `TokenManagerModule`: validation, revocation, single-use, concurrency hardening
- id: TOK-04
- stage: implementation
- title: `validateToken`, `revokeToken`, `revokeTokensForTarget`, consume-on-validate, race semantics
- goal: full validation pipeline (exists→state→scope→type policy→constant-time secret match→single-use consume) and revocation with the §1 D-SEC-6 linearization semantics; all outcomes audited post-lock.
- depends_on: [TOK-03]
- touches: `core/src/main/java/io/github/dp3510/core/security/TokenManagerModule.java`, `core/src/test/java/io/github/dp3510/core/security/TokenManagerModuleValidationTest.java` (new)
- inputs: TOK-03 module; §1 D-SEC-4/D-SEC-6 semantics; `RegistryModule.java:931-943` (foreign-binding rejection precedent)
- outputs: completed `LxTokenManagerInt` + validation/revocation/race tests (sequential races via latches; true concurrency in TOK-05)
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TokenManagerModuleValidationTest'` green — covers: wrong-target denial, wrong-op denial, revoked/expired denial, secret-mismatch denial (forged handle), single-use consume, revoke-releases-slot, owner-vs-stranger revocation rules
- size: one concern on one class

### Step TOK-05 — Secure-storage test matrix + concurrency/jcstress coverage (audit §4.3.11)
- id: TOK-05
- stage: tests
- title: `TokenSecureStorageTest` + `TokenManagerConcurrencyTest` (@Tag("concurrency")) + `jcstress/TokenManagerStressTest`
- goal: the mandated secure-storage guarantees are pinned by tests, and limit/revoke/validate races are stress-covered.
- depends_on: [TOK-04]
- touches: `core/src/test/java/io/github/dp3510/core/security/TokenSecureStorageTest.java`, `core/src/test/java/io/github/dp3510/core/security/TokenManagerConcurrencyTest.java`, `core/src/test/java/io/github/dp3510/core/jcstress/TokenManagerStressTest.java` (all new)
- inputs: audit §4.3.11 list (below); `secrets/SecretManagerModuleTest.java`, `jcstress/SecretManagerStressTest.java`, `registry/RegistryConcurrencyTest.java` (@Tag precedent `:42`)
- outputs: three test classes
- acceptance — `TokenSecureStorageTest` MUST cover (each = one test or parameterized group):
  1. record fields contain no `String` secret (reflection scan of `TokenRecordModule`/`TokenModule`)
  2. `toString()` of token/record/event/`ProcessingResult` never contains secret material
  3. `ProcessingResult` data/messages/exceptions never carry secret
  4. secret wiped (`Arrays.fill '\0'` verified by reflection) on: revoke, expire (lazy + sweep), `LxTokenSecretInt.clear()`, `TokenModule` lifecycle end, failed issuance, single-use consume
  5. `useSecret` copy is private (mutating copy doesn't affect stored), zeroed after action even on exception
  6. `clear()`/`destroy` idempotent; `isCleared` transitions; post-clear `useSecret` no-ops
  7. no `String` creation for comparison/transfer (assert compare path uses char[] only — code inspection + no String-valued secret fields)
  8. token id ≠ secret (id is `String`, secret is `char[]`, forgery with copied id fails `validateToken`)
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TokenSecureStorageTest'` green
  - `mvn -B -ntp -f core/pom.xml test -Pconcurrency-tests -Dtest='TokenManagerConcurrencyTest'` green — concurrent issuance at limit (no over-issue), concurrent revoke vs validate linearization, concurrent sweep vs validate
  - `mvn -B -ntp -f core/pom.xml verify -Pjcstress -Dtest='TokenManagerStressTest'` (or profile-equivalent invocation per `pom.xml:617-640`) produces acceptable outcomes for issue-at-limit and revoke-vs-validate
- size: one test-concern group

### Step SEC-02 — `RegistryModule` adopts `LxModuleSecInt` (non-root behavior preserved)
- id: SEC-02
- stage: implementation
- title: RegistryModule implements the security contract with `OpenSecurityPolicyModule`
- goal: `getSecurityId`/`getProtectionState`/`getSecurityPolicy`/`requestLock`/`requestUnlock(Object)`/`requestProtect`/`requestUnprotect`/`checkPermission` implemented on top of existing `LOCK_STATE`/`MUTATION_LOCK`; `requestUnlock()`/`requestLock()`/`mutateUnlocked` delegate through `checkPermission`; ALL existing tests pass UNCHANGED (proves `LxRegistryInt` consumers unaffected).
- depends_on: [SEC-01]
- touches: `core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java`, `core/src/main/java/io/github/dp3510/core/security/OpenSecurityPolicyModule.java` (new), `core/src/test/java/io/github/dp3510/core/registry/RegistryModuleSecurityTest.java` (new)
- inputs: SEC-01 contracts; `registry/RegistryModule.java:158-278` (transition machinery); this section §1 D-SEC-3
- outputs: contract adoption + `RegistryModuleSecurityTest` (state mapping, idempotent transitions, checkPermission gate, UNPROTECTED never reported by RegistryModule)
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryModuleTest,RegistryModuleSecurityTest,RegistryProtectionTest,RegistryConcurrencyTest'` — wait: concurrency tag excluded by default; run `RegistryModuleTest,RegistryModuleSecurityTest,RegistryProtectionTest` normally and `RegistryConcurrencyTest` under `-Pconcurrency-tests`
  - `mvn -B -ntp -f core/pom.xml clean verify` still green (full suite — no regressions)
- size: one class + one policy impl

### Step SEC-03 — Token-authorized registry paths; `RegistryUnlockToken` subsumed
- id: SEC-03
- stage: implementation
- title: `requestUnlock(LxTokenInt)`/`mutateUnlocked(LxTokenInt, batch)`, token type registration, delete `RegistryUnlockToken`, remove `RegistryManagerModule.issueUnlockToken`
- goal: root-registry UNLOCK authorization flows through `TokenAuthorizationPolicyModule` → `LxTokenManagerInt.validateToken`; `RegistryUnlockToken` class and `issueUnlockToken` are gone; non-root null-authorization behavior preserved.
- depends_on: [SEC-02, TOK-04, SEC-04]
- touches: `core/src/main/java/io/github/dp3510/core/registry/{RegistryModule,RegistryManagerModule}.java`, `core/src/main/java/io/github/dp3510/core/registry/RegistryUnlockToken.java` (delete), `core/src/main/java/io/github/dp3510/core/security/{RegistryUnlockTokenTypeModule,TokenAuthorizationPolicyModule}.java` (new), `core/src/test/java/io/github/dp3510/core/registry/*Test.java` (migrate token usages)
- inputs: SEC-02 module; TOK-04 manager; SEC-04 `ModuleManager.getTokenManager()`; §1 D-SEC-8
- outputs: migrated registry token path + type module + policy + updated registry tests
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryModuleTest,RegistryManagerModuleTest,RegistryProtectionTest,RegistryOperationEventTest'` green after migration
  - grep proves zero remaining `RegistryUnlockToken`/`issueUnlockToken` references in `src/main`
- size: one concern across two registry classes + two new security classes — borderline; implementer may split type-module vs call-site migration if needed

### Step SEC-04 — Core surface: seed `LxTokenManagerInt`, `ModuleManager.getTokenManager()`
- id: SEC-04
- stage: implementation
- title: Wire token manager into module registry and ModuleManager facade
- goal: `TokenManagerModule` seeded as typed module; `ModuleManager.getTokenManager()` accessor; token store lazy-registration verified inside and after bootstrap.
- depends_on: [TOK-04]
- touches: `core/src/main/java/io/github/dp3510/core/core/{ModuleManagerModule,ModuleManager}.java`, `core/src/test/java/io/github/dp3510/core/core/ModuleManagerRuntimeTest.java` or new `TokenManagerWiringTest.java`
- inputs: TOK-04 `TokenManagerModule`; `ModuleManagerModule.java:582-602` (seedDefaults); `ModuleManager.java:94,415`
- outputs: seeded `LxTokenManagerInt` + accessor + wiring test (seed presence, replaceability decision documented — see Q-4)
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='ModuleManagerRuntimeTest,TokenManagerWiringTest,RegistryBootstrapModuleTest'` green
- size: one wiring concern

### Step SEC-05 — Bootstrap issuance path migration
- id: SEC-05
- stage: implementation
- title: `RegistryBootstrapModule.issueRootUnlockToken()` onto `LxTokenManagerInt`; fix `ModuleManagerModule.mutateUnlocked` call site
- goal: the ONLY supported root-unlock issuance path now mints a `registry-unlock`-type `LxTokenInt` scoped to `core-root`; `ModuleManagerModule.java:465` `mutateUnlocked(null, batch)` updated to the new `LxTokenInt` signature (null authorization still valid on the always-UNLOCKED non-root store).
- depends_on: [SEC-03, SEC-04]
- touches: `core/src/main/java/io/github/dp3510/core/core/{RegistryBootstrapModule,ModuleManagerModule}.java`, `core/src/test/java/io/github/dp3510/core/core/RegistryBootstrapModuleTest.java`
- inputs: SEC-03/SEC-04 outputs; `RegistryBootstrapModule.java:134-158`; §3 interface points for Planner C
- outputs: migrated issuance path + updated bootstrap tests (issuance returns `LxTokenInt`; consumed via `requestUnlock(LxTokenInt)`)
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='RegistryBootstrapModuleTest,CoreStarterModuleTest,CoreBootstrapModuleTest'` green
  - issuance produces an ACTIVE token that validates for `UNLOCK`/`WRITE` on `core-root` and is denied for other targets — asserted in test
- size: one concern

### Step SEC-06 — Test-suite migration sweep + full verification
- id: SEC-06
- stage: tests
- title: Migrate all remaining token/registry test call sites; full `clean verify`
- goal: zero stale references; whole suite green including opt-in tiers touched by this work.
- depends_on: [SEC-05, TOK-05]
- touches: `core/src/test/java/io/github/dp3510/core/**/*Test.java` (only files still referencing old token API — expected: `jcstress/RegistryModuleStressTest.java:101` `mutateUnlocked(null,...)`, `FlexibilityAndSecurityTest`, `CoreStarterModuleProgressTest`, any `requestUnlock(token)` callers), `docs/` untouched here
- inputs: grep for `RegistryUnlockToken|issueUnlockToken|requestUnlock\(|mutateUnlocked\(` across `src/test`
- outputs: migrated tests + verification evidence
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` green
  - `mvn -B -ntp -f core/pom.xml test -Pconcurrency-tests` green (or at minimum all touched concurrency tests)
  - `grep -rn "RegistryUnlockToken\|issueUnlockToken" core/src` returns only deliberate historical mentions (CHANGELOG/docs), zero in `src/main`
- size: one sweep concern

### Step DOC-01 — Documentation
- id: DOC-01
- stage: docs
- title: `docs/core/module-security.md` + contract pages + registry/secrets doc updates + guarantees rows
- goal: documented contracts per house doc conventions (`templates/subsystem-page.md`, `docs/api/interfaces/` entry, `docs/core/README.md` index row, `docs/testing/guarantees-registry.md` rows restricted to covered/partial/documented-limitation, `**Last verified:**` footer).
- depends_on: [SEC-06]
- touches: `docs/core/module-security.md` (new), `docs/api/interfaces/security/*` (new), `docs/core/{universal-registry.md,secrets-management.md,README.md}`, `docs/testing/guarantees-registry.md`, `CHANGELOG.md`
- inputs: this section; `research/prior-art-lifecycle.md` §2.6 (doc landscape); `docs/core/universal-registry.md` limitation sections to amend (token capability-by-obscurity → superseded)
- outputs: doc updates incl. JVM-limitation notes (D-SEC-10), revocation race semantics, user opt-in guide
- acceptance:
  - `bash tools/docs/check-docs.sh` green
- size: one doc concern

Wave analysis: SEC-01 alone → {TOK-01, TOK-02, SEC-02} parallel (disjoint touches) → TOK-03 → TOK-04 → {TOK-05, SEC-04} → SEC-03 (needs SEC-02+SEC-04+TOK-04) → SEC-05 → {SEC-06} → DOC-01. TOK-05 and SEC-04 both depend on TOK-04 and touch disjoint domains → parallel.

---

## 5. Migration touch list (every existing call site — complete)

Verified by grep `RegistryUnlockToken|issueUnlockToken|issueRootUnlockToken|mutateUnlocked|requestUnlock` over `core/src`:

| site | file:line | action |
|---|---|---|
| token class | `registry/RegistryUnlockToken.java:1-35` | DELETE (subsumed by `registry-unlock` token type) |
| privileged unlock | `registry/RegistryModule.java:191-209` `requestUnlock(RegistryUnlockToken)` | change param to `LxTokenInt`, route through `checkPermission`/`TokenAuthorizationPolicyModule` |
| atomic batch | `registry/RegistryModule.java:237-256` `mutateUnlocked(RegistryUnlockToken, batch)` + `applyUnlockedBatch` `:778+` | param → `LxTokenInt`; privilege check → `checkPermission(WRITE/UNLOCK)` |
| token applicability | `registry/RegistryModule.java:931-943` `isUnlockTokenApplicable` | replaced by policy-driven `checkPermission`; foreign-binding rejection semantics preserved via scope check |
| no-arg root reject | `registry/RegistryModule.java:167-183` | unchanged behavior; message text may reference token type id |
| issuance (impl) | `registry/RegistryManagerModule.java:221-244` `issueUnlockToken` | DELETE; `UNLOCK_TOKEN_ISSUED` kind usage removed (token events now `TokenOperationKind.TOKEN_ISSUED`) |
| issuance (bootstrap) | `core/RegistryBootstrapModule.java:134-158` `issueRootUnlockToken` | rewrite onto `LxTokenManagerInt.issueToken(REGISTRY_UNLOCK_TYPE, owner, scope(core-root))`; return type `ProcessingResult<LxTokenInt>` |
| batch call site | `core/ModuleManagerModule.java:465` `MODULE_STORE.mutateUnlocked(null, batch)` | signature update only; null authorization remains valid (non-root UNLOCKED store) |
| seed defaults | `core/ModuleManagerModule.java:582-602` | add `LxTokenManagerInt` typed seed |
| facade | `core/ModuleManager.java:~94-140,~415` | add `getTokenManager()` |
| tests (token API) | `core/src/test/.../registry/{RegistryModuleTest,RegistryManagerModuleTest,RegistryProtectionTest,RegistryOperationEventTest,RegistryConcurrencyTest}.java` | migrate `RegistryUnlockToken` usages → issued `LxTokenInt` via `ModuleManager.getTokenManager()`/`RegistryBootstrapModule.issueRootUnlockToken` |
| tests (bootstrap) | `core/src/test/.../core/RegistryBootstrapModuleTest.java:19,277-286,341` | return-type + consume-path migration |
| tests (jcstress) | `core/src/test/.../jcstress/RegistryModuleStressTest.java:101` `mutateUnlocked(null, batch)` | signature update only |
| tests (other) | `FlexibilityAndSecurityTest`, `CoreStarterModuleProgressTest`, `ModuleManagerRuntimeTest`, `ColdStartBootstrapTest`, `BackwardCompatibilityTest` — verify by grep during SEC-06 | migrate any token references |
| docs | `docs/core/universal-registry.md` (token sections ~:114-124, guarantees), `docs/core/secrets-management.md` (cross-ref), `docs/operations/known-issues.md` (capability-by-obscurity note) | DOC-01 |

Note for Planner C: `RegistryManagerModule.applyUnregisterRegistry` root-unregister gate (`RegistryManagerModule.java:325-336`, `lockIfUnlocked` TOCTOU fix) is UNCHANGED by this section — it consumes lock *state*, not tokens.

---

## 6. Test matrix (summary)

| area | test class | tier |
|---|---|---|
| contract shapes | `interfaces/security/SecurityContractsTest` | unit |
| secret holder/scope | `security/TokenSecretModuleTest`, `TokenScopeModuleTest` | unit |
| audit events | `security/TokenOperationEventTest` | unit |
| issuance/limits/expiry | `security/TokenManagerModuleTest` | unit |
| validation/revocation/races (sequential) | `security/TokenManagerModuleValidationTest` | unit |
| §4.3.11 secure storage (8 mandated cases) | `security/TokenSecureStorageTest` | unit |
| concurrency (limit/revoke/validate/sweep) | `security/TokenManagerConcurrencyTest` | `@Tag("concurrency")` |
| jcstress linearization | `jcstress/TokenManagerStressTest` | `-Pjcstress` |
| registry adoption (no regressions) | existing `Registry*Test` + new `RegistryModuleSecurityTest` | unit + concurrency profile |
| bootstrap issuance | `RegistryBootstrapModuleTest` (migrated) | unit |
| wiring | `TokenManagerWiringTest`, `ModuleManagerRuntimeTest` | unit |

---

## 7. Open questions

- **Q-1 (audit fidelity):** does §4.3 require *proof-presentation* validation (caller supplies `char[]`/secret separately from the handle) rather than handle-bundled secret? Current design bundles proof in `LxTokenInt.getSecret()` and validates via constant-time match against the record — functionally equivalent for possession-proof, but if the audit intends detached credentials (id+secret presented independently, enabling reconstitution after handle loss), `validateToken` needs a `(tokenId, LxTokenSecretInt proof, …)` overload. ESCALATE to orchestrator/user if audit text is available; design supports adding the overload without breaking the bundled path.
- **Q-2:** should `LxTokenManagerInt`/`TokenManagerModule` be a fixed-root (protected) module in `FIXED_ROOT_PAIRS`/`FIXED_ROOT_KEYS`? Security-wise yes (management mechanism), but it constrains Planner C's mode design and `resetForTests`. Default plan: normal seeded typed module (replaceable), revisit with section 03.
- **Q-3 (shared with section 03):** env-var configurability of token limits/TTL (`MAX_ACTIVE_ROOT_UNLOCK_TOKENS`-style) — per-type constants vs `builders/env/` config object feeding `RegistryUnlockTokenTypeModule` ctor. Needs the mode-config decision from section 03 first.
- **Q-4:** `RegistryModule` policy injection shape — ctor overload vs setter vs lazy `ModuleManager.getTokenManager()` inside `TokenAuthorizationPolicyModule`. Plan recommends ctor overload + lazy manager resolution inside the policy (avoids bootstrap ordering issues since `TokenManagerModule` is seeded in `ModuleManagerModule`'s constructor).
- **Q-5:** unbounded growth of REVOKED/EXPIRED tombstone records in `TOKEN_STORE` — consistent with registry tombstone semantics; a `purgeEndedTokens` maintenance op is cheap to add later. Documented limitation unless audit demands bounded retention.
- **Q-6:** `LxModuleSecInt` on `ModuleManagerModule`/`ModuleManager` itself — contract supports it, but no step implements it (module-registry protection is arguably section 03/root-protection territory). Flagged for orchestrator: confirm whether AUD-002 expects ModuleManager itself to implement the contract in stage 1.

## 8. Assumptions

- 2.0 allows breaking `RegistryUnlockToken`/`issueUnlockToken`/`requestUnlock(token)` signatures (PLAN.md §4 owner decision; japicmp advisory-only).
- `LxRegistryInt` itself remains unmodified — security is additive via `LxModuleSecInt`.
- Token manager is seeded like `SecretManagerModule` (typed `LxTokenManagerInt.class` entry) and lazily registers its store — no bootstrap-ordering dependency.
- Audit event payloads follow the `RegistryOperationEvent` no-secret/no-entry-object rule by construction.

---

## 9. Orchestrator addendum — Step SEC-07 (user decision 2026-12-17, resolves Q-6 = YES)

`ModuleManager`/`ModuleManagerModule` MUST implement `LxModuleSecInt` in stage 1.

- id: SEC-07
- stage: implementation
- title: ModuleManagerModule implements LxModuleSecInt; ModuleManager facade exposes the security view
- goal: `ModuleManagerModule` (the `core-module-registry` owner) implements the universal contract; `ModuleManager` exposes a typed accessor (e.g. `getModuleRegistrySecurity()` or the module itself via existing `getModuleRegistry()`).
- depends_on: [SEC-02] (contract + OpenSecurityPolicyModule must exist); token-policy wiring may lazily resolve `ModuleManager.getTokenManager()` if SEC-04 has landed — do NOT hard-depend on it.
- Design constraints (orchestrator-approved shape):
  - `getSecurityId()` → `"core-module-registry"` (the MODULE_STORE registry id).
  - `getProtectionState()` maps the MODULE_STORE `RegistryLockState` (LOCKED↔LOCKED, UNLOCKED↔UNLOCKED); never UNPROTECTED (the store always has a lock domain).
  - `getSecurityPolicy()` → `OpenSecurityPolicyModule` for READ/WRITE — functional-module registration/replacement/removal MUST stay open (dynamic replaceability is a hard audit requirement); LOCK/UNLOCK/PROTECT/UNPROTECT transitions go through `checkPermission` with `TokenAuthorizationPolicyModule` semantics (deny when no token manager / invalid token).
  - `requestLock()`/`requestUnlock(Object)`/`requestProtect`/`requestUnprotect` delegate to the MODULE_STORE's existing lock/token paths; `checkPermission` is the single gate.
  - ModuleManager facade additions only — no signature breaks to `LxModuleRegistryInt` consumers.
- touches: `core/src/main/java/io/github/dp3510/core/core/{ModuleManagerModule,ModuleManager}.java`, new `core/src/test/java/io/github/dp3510/core/core/ModuleManagerSecurityTest.java` (or registry-package test)
- acceptance: `mvn -B -ntp -f core/pom.xml test -Dtest='ModuleManagerSecurityTest,ModuleManagerRuntimeTest,ModuleManagerModuleTest'` green + `-DskipTests compile` green; functional add/replace/remove modules still work WITHOUT any token (prove dynamic replaceability preserved); protect/unprotect transitions deny without authorization.
- size: one class + facade accessor + one test class.

### SEC-07 addendum note (2026-12-17, post-SEC-02)

SEC-02 established that a class also implementing a registry contract CANNOT directly `implements LxModuleSecInt` (generic clash on `requestLock()` return type under -Werror). `ModuleManagerModule` faces the same constraint if it implements `LxModuleRegistryInt`-family contracts — use the same `getSecurityContract()` view pattern as `RegistryModule` (see reviews/review-sec-02.md pending verdict; implementation in `registry/RegistryModule.java` `SecurityContractView`).
