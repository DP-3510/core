# Example — consumer-owned locked registry store

A consumer module that owns a small protected configuration store can keep it
in a dedicated `RegistryModule` instead of the shared `ModuleManager` maps.
Constructing the store `LOCKED` gives an explicit protection cycle: every
mutation is rejected until the owner calls `requestUnlock()`, and the store can
be re-locked at any time — or mutated in one atomic `mutateUnlocked` window.
For the underlying contracts see [module-registry.md](../../module-registry.md)
and [universal-registry.md](../../universal-registry.md).

## Scenario

`MyConfigModule` caches parsed settings (`MySettings`, keyed overrides under
`"endpoint-url"`, etc.) that must not drift while the module is running. The
consumer wants the store visible to diagnostics (`getEntries()` metadata) but
immutable to every caller except the module's own reload path.

## Create and register the store

`RegistryModule` is the sole `LxRegistryInt` implementation. The three-arg
constructor takes `(registryId, root, initialLockState)`; `root=false` marks a
consumer store and `RegistryLockState.LOCKED` seeds the protection gate
(`RegistryModule.java:75-89`).

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.registry.RegistryMutationBatch;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// non-root consumer store, born LOCKED — mutations rejected until unlocked
RegistryModule configStore =
    new RegistryModule("my-config-store", false, RegistryLockState.LOCKED);

// lazy self-registration with the registry-of-registries; a no-op while the
// core bootstrap manager is not open yet, so call it on first use — or use
// ModuleManager.registerConsumerRegistryStore(configStore), which applies the
// same null/root/duplicate guards
LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
if (registryManager != null) {
    ProcessingResult<Boolean> registered = registryManager.registerRegistry(configStore);
    if (!registered.getSuccess())
        return ProcessingResult.error(LogStatus.ERROR, "Cannot register the config store.");
}
```

Keep the concrete `RegistryModule` reference: `mutateUnlocked` and the
token-accepting `requestUnlock` overload exist only on the concrete class, not
on `LxRegistryInt`.

## Seed entries during the open window

While the store is `LOCKED`, `register`/`replace`/`remove` are rejected with a
`WARNING` `ProcessingResult` — reads (`get`, `exists`, `getEntries`) stay
allowed. The reload path opens the store explicitly:

```java
// LOCKED -> UNLOCKED; unprivileged on a non-root store, idempotent
ProcessingResult<RegistryLockState> unlocked = configStore.requestUnlock();
if (!unlocked.getSuccess())
    return ProcessingResult.error(LogStatus.ERROR, "Cannot unlock the config store.");

ProcessingResult<Boolean> typed =
    configStore.register("my-config-module", MySettings.class, new MySettings());
ProcessingResult<Boolean> keyed =
    configStore.register("my-config-module", "endpoint-url", "https://api.example");

// UNLOCKED -> LOCKED; unprivileged and idempotent on every registry
ProcessingResult<RegistryLockState> locked = configStore.requestLock();
if (!locked.getSuccess())
    return ProcessingResult.error(LogStatus.ERROR, "Cannot lock the config store.");
```

Every transition and mutation completes exactly one `ProcessingResult` — check
`getSuccess()` and return early on failure, per the house error-handling
convention.

## Atomic one-shot mutation

Prefer `mutateUnlocked` when a reload touches several entries at once: it runs
UNLOCK -> ops -> restore inside a single monitor hold, so the temporary
UNLOCKED state is never observable and concurrent mutations cannot interleave.
The batch is all-or-nothing — the first failing op rolls back every earlier
op. A non-root store accepts a `null` unlock token (a foreign-bound token is
still rejected); only root registries require an `LxTokenInt` of the
`registry-unlock` token type minted through `ModuleManager.getTokenManager()`
by the composition root (`RegistryBootstrapModule.issueRootUnlockToken()`).

```java
RegistryMutationBatch batch = new RegistryMutationBatch();
batch.addTypedReplace("my-config-module", MySettings.class, refreshedSettings);
batch.addKeyedRemove("obsolete-endpoint-key");

// prior lock state (LOCKED) is restored after the batch — the store stays
// protected without an explicit requestLock()
ProcessingResult<Boolean> batchResult = configStore.mutateUnlocked(null, batch);
if (!batchResult.getSuccess())
    return ProcessingResult.error(LogStatus.ERROR, "Cannot apply the config reload batch.");
```

Build the batch fully before calling `mutateUnlocked` — do not add ops while it
executes.

## Behavior notes

- **Reads are ungated.** `get`/`exists`/`require`/`getEntries`/`getEntry` work
  in both lock states; only mutations check `LOCK_STATE`.
- **Transitions are idempotent.** `requestLock()` on a LOCKED store and
  `requestUnlock()` on an UNLOCKED one succeed and report the current state —
  `INFO` on non-root stores (`WARNING` marks root-registry transitions).
- **Root is different.** `root=true` stores reject the no-arg `requestUnlock()`
  unconditionally and require an `LxTokenInt` of the `registry-unlock` token
  type bound to the registry id; consumer stores like this one never need a
  token. Only the composition root can issue root tokens through
  `ModuleManager.getTokenManager()`, so consumers cannot escalate a non-root
  store into root semantics — and `ModuleManager.registerConsumerRegistryStore`
  silently ignores root-flagged stores.
- **Tombstones.** `remove` leaves a `REMOVED` entry retaining its payload for
  the store's lifetime; re-`register` replaces the tombstone. Do not use a
  registry store for high-churn data — see
  [universal-registry.md](../../universal-registry.md#behavior-notes).
- **Manager gates.** `registerRegistry` rejects duplicate ids; after bootstrap
  `COMPLETED` it also rejects additional root-flagged registries. Store ids
  should be unique kebab-case strings.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
