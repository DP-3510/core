# Registry / Security / Token current-state inventory vs AUD-002

Researcher: R2 (read-only; artifact persisted by orchestrator). All paths relative to `core/src/main/java/io/github/dp3510/core/` unless noted.

## 1. Registry type inventory

| Type | Path | Role | State |
|---|---|---|---|
| `LxRegistryInt` | `interfaces/registry/LxRegistryInt.java:31` | Universal registry contract: typed+keyed storage, `getRegistryId()`, `isRoot()`, `getLockState()`, `requestUnlock()`/`requestLock()`, register/replace/get/remove/exists/require (typed & keyed), entry metadata | Shipped, `@since 2.0.0-beta` |
| `LxRegistryManagerInt` | `interfaces/registry/LxRegistryManagerInt.java:36` | Registry-of-registries contract: register/unregister/get/require/getRegistryIds/getRootRegistry + bootstrap phase (`getBootstrapPhase`, `completeBootstrap`). **No token issuance on the contract** | Shipped |
| `LxRegistryEntryInt` | `interfaces/registry/LxRegistryEntryInt.java:19` | Immutable entry metadata snapshot: entryId, registryId, type, key, entry, owner, registeredAtMicros, state | Shipped |
| `RegistryBootstrapPhase` | `interfaces/registry/RegistryBootstrapPhase.java:13` | Enum: `IN_PROGRESS`, `COMPLETED` — exactly one transition | Shipped |
| `RegistryLockState` | `interfaces/registry/RegistryLockState.java:14` | Enum: `UNLOCKED`, `LOCKED` | Shipped |
| `RegistryEntryState` | `interfaces/registry/RegistryEntryState.java:13` | Enum: `ACTIVE`, `REMOVED` (tombstones) | Shipped |
| `RegistryModule` | `registry/RegistryModule.java:51` | Sole impl of `LxRegistryInt`. `REGISTRY_ID`, `ROOT` flag, single `MUTATION_LOCK` monitor, `ENTRIES`/`TYPED_INDEX`/`KEYED_INDEX` LinkedHashMaps | Shipped |
| `RegistryEntryModule` | `registry/RegistryEntryModule.java` | Entry snapshot impl | Shipped |
| `RegistryManagerModule` | `registry/RegistryManagerModule.java:28` | Registry-of-registries impl: `REGISTRIES_LOCK` monitor, `REGISTRIES` map, `BOOTSTRAP_PHASE`; `issueUnlockToken(String)` at `:221` (impl-only); `createWithRootRegistry` at `:252` | Shipped |
| `RegistryUnlockToken` | `registry/RegistryUnlockToken.java:19` | Final class; **package-private ctor** (`:26`); single field `String REGISTRY_ID`; reusable, non-revocable ("revocation is out of scope", `:17-18`) | Shipped |
| `RegistryMutationBatch` | `registry/RegistryMutationBatch.java:25` | Ordered all-or-nothing op list (6 MutationKind values) | Shipped |
| `RegistryOperationEvent` | `registry/RegistryOperationEvent.java:43` | Structured audit payload: registryId, operation, entryId, owner, entryState, lockState, detail, success, logStatus. Deliberately never carries the entry object (`:33-39` — notes `char[]` secrets must not leak) | Shipped |
| `RegistryOperationKind` | `registry/RegistryOperationKind.java:14` | 13 op kinds incl. `REQUEST_LOCK`, `REQUEST_UNLOCK`, `MUTATION_BATCH`, `REGISTRY_REGISTER/UNREGISTER`, `BOOTSTRAP_COMPLETE`, `UNLOCK_TOKEN_ISSUED` | Shipped |
| `RegistryOperationEventEmitter` | `registry/RegistryOperationEventEmitter.java:36` | Package-private; emits ONE `LogEvent<RegistryOperationEvent>` via `LogOutputModule.emitEvent` post-lock; returns `*WithoutOutput` results | Shipped |
| `RegistryBootstrapModule` | `core/RegistryBootstrapModule.java:38` | Composition root: opens manager (`processing()`, `:56`), `completeBootstrap()` (`:113`), `issueRootUnlockToken()` (`:144`); `ROOT_REGISTRY_ID = "core-root"` (`:42`) | Shipped |
| `ModuleManagerModule` | `core/ModuleManagerModule.java:37` | `LxModuleRegistryInt` impl ON TOP of a non-root `RegistryModule` (`MODULE_STORE`, id `"core-module-registry"`, `:49,80`). `FIXED_ROOT_KEYS` (`:52-58`), `FIXED_ROOT_PAIRS` (`:67-72`), `storeFixedRootModule` overloads (`:442`, `:475`) | Shipped |
| `ModuleManager` | `core/ModuleManager.java:59` | Static facade; `getRegistryManager()` (`:94`), `registerConsumerRegistryStore(LxRegistryInt)` (`:111`) | Shipped |
| `SecretManagerModule` | `secrets/SecretManagerModule.java:25` | `LxSecretStoreInt` impl backed by non-root `RegistryModule` (`SECRET_STORE`, id `"core-secret-registry"`, `:28,36`) + `SECRET_LOCK` | Shipped |

Test coverage: `src/test/.../registry/RegistryModuleTest`, `RegistryManagerModuleTest`, `RegistryConcurrencyTest`, `RegistryOperationEventTest`, `RegistryProtectionTest`; `core/RegistryBootstrapModuleTest`; `jcstress/SecretManagerStressTest`.

## 2. Root protection today (exact mechanism + token flow)

- **Gate**: `RegistryModule.requestUnlock()` (no-arg) is *always* rejected on a root registry — `RegistryModule.java:167-183` (`"root-unlock-requires-token"` detail, WARNING). Privileged overload `requestUnlock(RegistryUnlockToken)` exists only on the concrete class (`:191-209`), NOT on `LxRegistryInt`.
- **Token check**: `isUnlockTokenApplicable` (`:931-943`): root requires non-null token whose `getRegistryId()` equals this registry's id; non-root accepts null but rejects foreign-bound tokens.
- **Atomic window**: `mutateUnlocked(token, batch)` (`:237`) runs `applyUnlockedBatch` (`:778-846`) under one `MUTATION_LOCK` hold — internal UNLOCK→ops→restore invisible; all-or-nothing via pre-batch snapshots; rollback on op rejection AND on throwable (`:822-845`).
- **TOCTOU fix**: `lockIfUnlocked()` (`:264-278`) — atomic UNLOCKED-consume used by manager root-unregister (`RegistryManagerModule.java:325-336`).
- **Minting**: `RegistryManagerModule.issueUnlockToken(registryId)` (`:221-244`) — impl-only (deliberately absent from `LxRegistryManagerInt`, `:216-220`); requires the registry to be registered; token = `new RegistryUnlockToken(registryId)` (`:235`).
- **Issuance path**: `RegistryBootstrapModule.issueRootUnlockToken()` (`:144-158`) is "the ONLY supported issuance path" — casts manager to `RegistryManagerModule` and mints for `ROOT_REGISTRY_ID`.
- **Bootstrap ordering invariant** (`RegistryBootstrapModule.completeBootstrap`, `:113-132`): root `requestLock()` re-asserted BEFORE phase flip to COMPLETED; failure leaves phase IN_PROGRESS (retryable).
- **Manager gates** (`RegistryManagerModule.applyRegisterRegistry`/`applyUnregisterRegistry`, `:275-341`): during IN_PROGRESS anything goes except a 2nd root; after COMPLETED root registration rejected and root unregistration requires root's own UNLOCKED state.
- Root lock/unlock and root batch mutations log `LogStatus.WARNING` as security events (`RegistryModule.java:751`, `:832`).

## 3. Token infrastructure vs AUD-002 — the critical delta (mostly MISSING)

**Exists**: one token type (`RegistryUnlockToken`); binding to a single registry id; minting via manager; consumption via `requestUnlock(token)`/`mutateUnlocked(token,batch)`; audit event kind `UNLOCK_TOKEN_ISSUED`.

**Missing entirely** (verified by grep across the repo):

- No polymorphic token abstraction — no `*TokenInt` contract; `RegistryUnlockToken` is a concrete final class, not a module behind an interface.
- **No revocation** — explicitly declared "out of scope" (`RegistryUnlockToken.java:17-18`).
- **No TTL/expiration** — token is a bare `String REGISTRY_ID`, no timestamps, no expiry field.
- **No scopes/policies** — binary possession = full UNLOCK privilege on the bound registry; no scope objects anywhere.
- **No active-token tracking or atomic limit enforcement** — minting just `new`s a token; no registry of issued tokens, no count, no CAS-style limit check.
- **No user-defined token types** — package-private ctor + hardcoded `RegistryManagerModule.issueUnlockToken` path prevents extension.
- **No token audit trail beyond a single issue event** — no validation/revocation/expiry events.
- `ExecutionCancellationToken` (`execution/ExecutionCancellationToken.java`) is an unrelated cooperative-cancel concept, not a security token.
- Root protection modes: **no `STRICT_PROTECTION` / `DYNAMIC_ACCESS` anywhere** — grep for `STRICT|DYNAMIC_ACCESS|PROTECTION_MODE` = 0 hits. Today's model is a single hardcoded mode: bootstrap window open → root LOCKED at completion with token-gated unlock.

## 4. Security contract today — no ModuleSecInt

- **No `interfaces/security/` package exists.** Grep for `ModuleSecInt` = 0 hits. `interfaces/` contains: commands, configuration, environment, execution, lifecycle, logging, modules, network, performance, progress, registry, terminal.
- The closest thing to a security contract is the *implicit* privilege model embedded in `RegistryModule` itself: the `ROOT` flag + token-overload methods + `RegistryLockState` gate — i.e., the "lock" contract is coupled to registries by construction (`requestUnlock(token)` is a RegistryModule method taking a registry-bound token).
- Security-signaling exists only as `LogStatus.SECURITY` in `ProcessingResult.LogStatus` (`ProcessingResult.java:67`) and `LogStatus.CORE` (`:75`) for milestones — used for lifecycle events (`RegistryManagerModule.java:199`, `ModuleManager.java:318`, `CoreStarterModule.java:143,279`), NOT yet a general event-classification taxonomy.
- `tools/security/Sensitive.java:12` — marker `@interface Sensitive` (FIELD target, RUNTIME retention); only annotations, no behavior. Only declaration found in production code.
- Generalizing to a `ModuleSecInt` would touch: `RegistryModule` (root gate at `:167-209`, token check `:931`, batch privilege `:783-791`), `RegistryManagerModule.issueUnlockToken` (`:221`), `RegistryBootstrapModule.issueRootUnlockToken` (`:144`), and `LxRegistryInt` docs which delegate privilege to impl (`LxRegistryInt.java:52-55`).

## 5. Secure storage today — strong precedent exists

`SecretManagerModule` (`secrets/SecretManagerModule.java`) is the canonical `char[]`-with-sanitization implementation:

- Store: secrets as `char[]` inside a non-root `RegistryModule`; all fetch/mutate serialized on `SECRET_LOCK` (`:31-32,88`).
- `put`: stores `Arrays.copyOf`, zeroes displaced array after successful swap (`:89-93`).
- `get`: returns a private copy made under lock (`:139-144`).
- `remove`/`clear`: zero stored array only after successful removal (`:174-181`, `:215-227`).
- `use`/`useAndClear`: scoped-copy pattern, `Arrays.fill(secretCopy,'\0')` in `finally` (`:257-262`, `:283-310`).
- Contract `LxSecretStoreInt` (`interfaces/environment/LxSecretStoreInt.java:21`) incl. nested `SecretAction` callback (`:108`).
- Precedents elsewhere: `VaultServerAdapterModule.java:55-105` (`char[]` Vault coordinates, `Arrays.fill` in finally), `EnvironmentModule.parseCharArray`, `Parse.toSha256(char[])`.
- Documented limitation (`docs/operations/known-issues.md:103-134`, `docs/core/secrets-management.md:43`): String-escape boundary — env vars, SSL, Vault internals produce unavoidable `String` intermediates; core wipes `char[]` only where it controls them.
- `RegistryUnlockToken` itself is **not secret-bearing** (holds only a registry id `String`); no token-secret material exists to sanitize — a gap if AUD-002 wants token secrets in `char[]`.

## 6. Bootstrap/lifecycle coordination

- Phase machine: `RegistryBootstrapPhase` IN_PROGRESS→COMPLETED, single transition enforced under `REGISTRIES_LOCK` (`RegistryManagerModule.java:189-208`); double-complete → WARNING.
- `RegistryBootstrapModule.processing()` is idempotent (`:56-97`); concurrent-open protection via double-check `synchronized (ModuleManager.class)` at `:68-71`.
- `completeBootstrap()` ordering: lock root → flip phase (`:113-132`).
- `CoreStarterModule` wires it: opens at `CoreStarterModule.java:95-102`; closes either at `:160` (basic bootstrap, `CORE_AUTO_START=false`) or `:275` (full).
- Separate `CoreLifecycleStatus`/`CoreLifecycleState` (NOT_STARTED/BASIC_STARTED/STARTED/FAILED) in `lifecycle/` — orthogonal to the registry phase.
- **No protection-mode selection point exists** — nothing reads a mode at bootstrap; root protection is unconditional (D-UR-2 "no exceptions").

## 7. User-facing surface

- **User-defined registries**: `LxRegistryManagerInt.registerRegistry` is public on the interface — any consumer can `new RegistryModule(id,false)` and register it (non-root only post-bootstrap). `ModuleManager.registerConsumerRegistryStore` (`:111-132`) is the lazy self-registration helper used by `SecretManagerModule` (`:323-325`) and terminal-command stores; skips root stores and is a no-op pre-bootstrap.
- **Terminal commands**: command setters in `setters/CommandSetterModule.java` (~28 placeCommand calls); **no registry/security/token commands found** — grep for `registry|unlock|token` across commands = no relevant hits.
- **ModuleManager accessors**: `getRegistryManager()` (`:94`) exposes the manager (interface type); `getSecretManager()` (`:415`).
- **Env config**: no env var configures registry/security/protection today; secret env vars (`KEY_STORE_PWD`, `TRUST_STORE_PWD`, `NTW_VAULT_*`) are `char[]`-loaded via env secret loaders (`loaders/env/secrets/`).

## 8. Concurrency model (as documented in code comments)

- Per-registry `MUTATION_LOCK` (`RegistryModule.java:57`); manager `REGISTRIES_LOCK` (`RegistryManagerModule.java:31`); `SECRET_LOCK` for char[] discipline.
- T-0002 ABBA rule: no `ProcessingResult` construction inside any registry monitor — `DeferredResult` carrier + post-lock emission (`RegistryModule.java:22-26`, `RegistryManagerModule.java:20-27`). Lock ordering strictly manager→registry.
- Linearization points: all mutations under the one monitor; `mutateUnlocked` makes the unlock window invisible; `lockIfUnlocked` consumes UNLOCKED atomically.

## 9. Implementation implications for planners

- **Reusable**: `RegistryModule`/`RegistryManagerModule` storage + lock/batch/event machinery; `SecretManagerModule` as the sanitization reference impl; `RegistryOperationEvent`/emitter pattern extends naturally to token events (new `RegistryOperationKind` or a parallel `TokenOperationEvent`); `LogStatus.CORE`/`SECURITY` already exist for classification.
- **Must be built**: `interfaces/security/` (e.g., `LxModuleSecInt`/`ModuleSecInt`) decoupled from `LxRegistryInt`; a token package (`security/token/`) with polymorphic token contract (issuance/validation/revocation/TTL/scopes/active-limit tracking), a `TokenManagerModule` storing tokens — likely itself on a `RegistryModule`; a bootstrap mode enum (`RootProtectionMode` STRICT_PROTECTION/DYNAMIC_ACCESS) selected once in `RegistryBootstrapModule`/`CoreStarterModule` (env-var builder per house config style).
- **Migration off RegistryUnlockToken**: token consumers are few — `RegistryModule.requestUnlock(token)`/`mutateUnlocked(token,batch)`, `ModuleManagerModule` internal `mutateUnlocked(null,...)` calls (`:465`, `:717`), `RegistryBootstrapModule.issueRootUnlockToken`, tests. A new token type can implement a shared contract while keeping `RegistryUnlockToken` as one concrete module (deprecate rather than break — public API is japicmp-checked, `core/japicmp-baseline.sh`).
- Style constraints to honor: `Int` interface suffix, `...Module` impls, `ProcessingResult` returns, no lambdas/streams/records, monitor+DeferredResult for anything emitting results.

## 10. Contradictions, risks, open questions

- `RegistryUnlockToken` javadoc says revocation is "out of scope" — direct conflict with AUD-002; treat as superseded requirement.
- `issueUnlockToken` trust model is "cast to impl = privilege" (same as `storeFixedRootModule`) — AUD-002 presumably wants a stronger boundary; open question whether token verification moves behind a security contract without breaking that deliberate design decision (D-UR-2).
- `getRegistryStore()` on `SecretManagerModule`/`ModuleManagerModule` returns live stores with a documented DANGEROUS-USE contract — a universal security layer may need to close or gate these raw-store escapes.
- Unknown: whether AUD-002 expects token secret material hashed/char[]-held (current token carries no secret at all) and whether DYNAMIC_ACCESS permits post-bootstrap root mutations without tokens or with policy-based authorization.

## 11. Sources inspected

All registry + interfaces/registry sources listed in §1; `core/RegistryBootstrapModule.java`, `core/CoreStarterModule.java`, `core/ModuleManager.java:1-500`, `core/ModuleManagerModule.java` (full), `secrets/SecretManagerModule.java`, `interfaces/environment/LxSecretStoreInt.java`, `tools/security/Sensitive.java`, `tools/debugging/ProcessingResult.java:55-84`, `tools/adapters/VaultServerAdapterModule.java:55-105` (grep), `docs/core/universal-registry.md`, `docs/core/secrets-management.md`, `docs/operations/known-issues.md:103-134`, `docs/testing/guarantees-registry.md:97-98`, `docs/api/interfaces/environment.md`. Repo-wide greps: `STRICT_PROTECTION|DYNAMIC_ACCESS|ModuleSecInt`, `AUD-002`, `PROTECTION_MODE`, `char[]|Arrays.fill`, `placeCommand`.
