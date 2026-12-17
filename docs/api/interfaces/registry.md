# Universal registry contracts

**Source:** `io.github.dp3510.core.interfaces.registry`
**Audience:** contributors — **status: implemented (ur-01..ur-20 wave, uncommitted on `dev`)**
**Built-in implementations:** `core.registry.RegistryModule` (`LxRegistryInt`),
`core.registry.RegistryManagerModule` (`LxRegistryManagerInt`),
`core.registry.RegistryEntryModule` (`LxRegistryEntryInt`) — see
`docs/core/universal-registry.md` for the store inventory and bootstrap flow.

> This package landed with the universal-registry initiative (ur-01..ur-13) and
> is wired into `CoreStarterModule` via `core.core.RegistryBootstrapModule`;
> `ModuleManager.getRegistryManager()` / `registerConsumerRegistryStore` are the
> composition-root accessors. Contracts are documented as written.

Three enums carry the state machines; three interfaces define the registry-of-
registries manager, the per-registry contract, and the read-only entry view.

## Enums

| Type | Values | Meaning |
|------|--------|---------|
| `RegistryLockState` | `UNLOCKED`, `LOCKED` | Mutation gate of one registry; a LOCKED registry rejects every mutating operation until an explicit UNLOCK transition succeeds |
| `RegistryEntryState` | `ACTIVE`, `REMOVED` | Entry lifecycle; ACTIVE entries are live, REMOVED entries survive only as tombstone metadata |
| `RegistryBootstrapPhase` | `IN_PROGRESS`, `COMPLETED` | Manager bootstrap marker; transitions exactly once `IN_PROGRESS → COMPLETED` |
| `RootProtectionMode` | `STRICT_PROTECTION`, `DYNAMIC_ACCESS` | Root-protection mode of `core-root`, latched once at bootstrap close; both modes require a token for every root mutation and differ only in the post-bootstrap token issuance window (`LxRegistryManagerInt.getProtectionMode`) |

Every mutation also emits a structured audit event whose `operation` field is a
`RegistryOperationKind` (`core/registry/RegistryOperationKind.java`):
`TYPED_REGISTER`/`TYPED_REPLACE`/`TYPED_REMOVE`/`KEYED_REGISTER`/
`KEYED_REPLACE`/`KEYED_REMOVE` (entry mutations), `REQUEST_LOCK`/
`REQUEST_UNLOCK`/`MUTATION_BATCH` (lock-state transitions), and
`REGISTRY_REGISTER`/`REGISTRY_UNREGISTER`/`BOOTSTRAP_COMPLETE`/
`UNLOCK_TOKEN_ISSUED` (retired — no producer remains)/`PROTECTION_MODE_SELECTED`/
`ROOT_MUTATION_DENIED` (registry-manager mutations).

## `LxRegistryInt` — per-registry contract

```java
public interface LxRegistryInt {
    // identity — isRoot is declared at construction, never changes
    public String getRegistryId();
    public boolean isRoot();

    // lock gate — every mutating op below MUST be rejected while LOCKED
    public RegistryLockState getLockState();
    public ProcessingResult<RegistryLockState> requestUnlock();
    public ProcessingResult<RegistryLockState> requestLock();

    // TYPED ENTRIES — owner recorded verbatim; literal null args are ambiguous
    // between Class/String overloads and MUST be cast by the caller
    public <T> ProcessingResult<Boolean> register(String owner, Class<T> type, T entry);
    public <T> ProcessingResult<Boolean> replace(String owner, Class<T> type, T entry);
    public <T> T get(Class<T> type);
    public ProcessingResult<Boolean> remove(Class<?> type);
    public boolean exists(Class<?> type);
    public <T> ProcessingResult<T> require(Class<T> type);
    public Set<Class<?>> getRegisteredTypes();        // registration order preserved

    // KEYED ENTRIES
    public ProcessingResult<Boolean> register(String owner, String key, Object entry);
    public ProcessingResult<Boolean> replace(String owner, String key, Object entry);
    public Object get(String key);
    public <T> T get(String key, Class<T> type);      // typed-keyed fetch+verify in one call
    public ProcessingResult<Boolean> remove(String key);
    public boolean exists(String key);
    public ProcessingResult<Object> require(String key);
    public <T> ProcessingResult<T> require(String key, Class<T> type);
    public Set<String> getRegisteredKeys();          // registration order preserved

    // ENTRY METADATA
    public ProcessingResult<LxRegistryEntryInt> getEntry(Class<?> type);
    public ProcessingResult<LxRegistryEntryInt> getEntry(String key);
    public Set<LxRegistryEntryInt> getEntries();
}
```

Universal typed+keyed entry storage with metadata and a per-registry
LOCK/UNLOCK mutation gate. Root-registry protection has no exceptions
(D-UR-2): while LOCKED every register/replace/remove is rejected.

## `LxRegistryEntryInt` — read-only entry view

```java
public interface LxRegistryEntryInt {
    public String getEntryId();
    public String getRegistryId();
    public Class<?> getType();        // null for key-only entries
    public String getKey();           // null for type-only entries
    public Object getEntry();
    public String getOwner();         // caller-supplied at register/replace, verbatim
    public long getRegisteredAtMicros();
    public RegistryEntryState getState();
}
```

An entry registered by type exposes a null key; by key exposes a null type;
under both exposes both.

## `LxRegistryManagerInt` — registry-of-registries

```java
public interface LxRegistryManagerInt {
    public ProcessingResult<Boolean> registerRegistry(LxRegistryInt registry);
    public ProcessingResult<Boolean> unregisterRegistry(String registryId);
    public LxRegistryInt getRegistry(String registryId);
    public ProcessingResult<LxRegistryInt> requireRegistry(String registryId);
    public Set<String> getRegistryIds();              // registration order preserved
    public LxRegistryInt getRootRegistry();           // null until bootstrap installs it

    public RegistryBootstrapPhase getBootstrapPhase();
    public ProcessingResult<RegistryBootstrapPhase> completeBootstrap(); // rejected (WARNING) when already COMPLETED
    public RootProtectionMode getProtectionMode();   // latched mode; null before bootstrap close
}
```

Owns every universal registry and carries the bootstrap-phase marker gating
the initial availability window before root protection engages. Mutation rules
(enforced by `RegistryManagerModule`; root unregister additionally consumes the
root's `lockIfUnlocked()` atomic transition so a removed root ends LOCKED):

- while `IN_PROGRESS` any registry registration/unregistration is allowed;
- after `COMPLETED` only non-root registries may be registered/unregistered,
  and a root-flagged registry is rejected once a root exists (exactly one);
- `unregisterRegistry` on the root is rejected unless the root's own
  `LxRegistryInt.getLockState()` is `UNLOCKED` — the manager consults the
  registry's lock state, never a parallel gate.

Root-registry privilege is token-gated (core-2.0 stage 1): the impl-only
`RegistryModule.requestUnlock(LxTokenInt)` and
`mutateUnlocked(LxTokenInt, RegistryMutationBatch)` overloads accept an
`LxTokenInt` credential scoped to the registry id — authorization is delegated
to the registry's `LxSecurityPolicyInt` (`checkPermission`), and the production
root runs the fail-closed `RootRegistrySecurityPolicyModule`. The
`RegistryUnlockToken` capability class no longer exists; root credentials are
`registry-unlock`-type tokens minted exclusively through the impl-only
privileged channel (`TokenManagerModule.registerPrivilegedTokenType` /
`issuePrivilegedToken`, reached via
`RegistryBootstrapModule.issueRootUnlockToken()`) — the public
`LxTokenManagerInt.issueToken` rejects the type (`"type-not-issuable"`) and
the ROOT UNLOCK/WRITE gate additionally requires the handle's
`isPrivilegedTypeToken()` stamp; see
[core/module-security.md](../../core/module-security.md) and
[core/universal-registry.md](../../core/universal-registry.md).

**Usage** — obtain the manager through the composition root
(`ModuleManager.getRegistryManager()`); the intended shape mirrors the module
registry (typed + keyed + require variants), e.g.:

```java
LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
LxRegistryInt registry = registryManager.getRootRegistry();

ProcessingResult<Boolean> registered =
    registry.register("my-module", MyContract.class, myImplementation);
MyContract contract = registry.get(MyContract.class);
```

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17 *(core-2.0 stage 1: RootProtectionMode enum + token-gated root privilege documented)*
