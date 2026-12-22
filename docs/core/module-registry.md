# Module registry and the fixed-root contract

**Source:** `io.github.dp3510.core.core` — `ModuleManager`, `ModuleManagerModule`, `BuilderRegistry`, `ModuleFactoryRegistry`, `CoreVersion`
**API surface:** `LxModuleRegistryInt`, `LxBuildableInt`, `LxModuleFactoryInt` (`io.github.dp3510.core.interfaces.modules`), `LxRegistryInt` family (`io.github.dp3510.core.interfaces.registry`)
**Audience:** consumers, contributors

## Purpose

`ModuleManager` is the static facade every core module uses to share state;
behind it sits `ModuleManagerModule`, the single `LxModuleRegistryInt`
implementation holding three stores: a **typed registry** (modules keyed by
`Class<?>`), an **additional/keyed registry** (modules keyed by `String`), and
two helper registries — `BuilderRegistry` (`LxBuildableInt` factories) and
`ModuleFactoryRegistry` (`LxModuleFactoryInt` factories). A small set of
**fixed-root** entries is reserved for bootstrap-critical modules and cannot be
replaced or removed through the public API. Per-class detail lives in
[modules/ModuleManager.md](modules/ModuleManager.md) and
[modules/ModuleBuilderControllerModule.md](modules/ModuleBuilderControllerModule.md);
the role-interface catalog is in
[architecture/module-orientation.md](../architecture/module-orientation.md).

## Registry structure

```java
ModuleManager.getModuleRegistry()          // LxModuleRegistryInt facade
ModuleManager.getBuilderRegistry()         // keyed LxBuildableInt registry
ModuleManager.getModuleFactoryRegistry()   // keyed LxModuleFactoryInt registry
```

- **Typed registry** — `ConcurrentHashMap<Class<?>, Object>`; entries are
  fetched by exact class (`getModule(MainModule.class)`). Config POJOs are
  stored under their concrete class, not under `LxConfigurableInt`.
- **Keyed registry** — `ConcurrentHashMap<String, Object>`; the kebab-case keys
  consumers use via `addAdditionalModule`/`getAdditionalModules` (see
  [environment-and-module-builders.md](environment-and-module-builders.md) for
  the builder keys).
- Both maps are concurrent; mutation methods return `boolean`/`ProcessingResult`
  and log their own failures — callers check the result, they do not catch.

## Fixed roots

Fixed roots exist so bootstrap-critical modules always resolve to the instance
the composition root installed — never to a consumer-replaced impostor.

| Reserved key (`FIXED_ROOT_KEYS`) | Reserved type (`isFixedRootType`) |
|----------------------------------|-----------------------------------|
| `module-registry` | `ModuleManagerModule` |
| `terminal` | `TerminalModule` |
| `terminal-progress-controller` | `LxProgressControllerInt` |
| `network-request-sender` | `LxNetworkClientInt` |
| `registry-manager` | — (keyed only; populated by `RegistryBootstrapModule` via the keyed `storeFixedRootModule` overload) |

Rules enforced in `ModuleManagerModule` (note the asymmetry — the guards are
per-method, not blanket):

- **Keyed** `addModule(key, module)` rejects fixed-root *keys*; keyed
  `replaceModule`/`removeModule` reject them too — all with a `WARNING` result
  (`"cannot be registered again/replaced/removed"`).
- **Typed** `addModule(Class, module)` performs **no** fixed-root-type check —
  it is a plain `putIfAbsent`, so a caller can claim a fixed-root type whose
  slot is still empty (`LxNetworkClientInt`, `LxProgressControllerInt`,
  `TerminalModule` are installed lazily, not seeded). Typed
  `replaceModule`/`removeModule` *do* check `isFixedRootType` and reject with
  a `WARNING` result.
- `storeModule(Class, module)` (the internal placement path used by
  `placeBuiltModule`) silently refuses fixed-root types; `null` removes the
  entry.
- `storeFixedRootModule` (two overloads) is the **composition-root-only** bypass:
  it writes the typed and keyed entries atomically, accepts only
  fixed-root type/key pairs, and rejects `null` modules (fixed roots cannot be
  cleared). The keyed overload also refuses `module-registry` itself; `registry-manager` is accepted only through this composition-root bypass.
- `ModuleManager.setNetworkClient(...)`, `initNetworkClient()`,
  `initTerminalProgressController()`, and `ModuleManager.initTerminal()`
  all route through `storeFixedRootModule`, which is why the guards hold for
  every caller — there is no unguarded bypass.
- `initNetworkClient()`/`getNetworkClient()` lazily install a
  `NetworkRequestSenderModule` under `LxNetworkClientInt` on first use; the
  no-arg sender resolves the preferred shared `HttpClient` per send, so it
  survives client rebuilds (see
  [network-request-sender.md](network-request-sender.md)).

## Seeded modules

`ModuleManagerModule.seedDefaults()` runs at construction (and again after the
test-only `resetForTests()`):

| Typed key | Seed value |
|-----------|------------|
| `LxEnvironmentInt` | `EnvironmentModule.system()` (live `System.getenv()` snapshot) |
| `MainModule`, `DebuggingModule`, `FileLoggingModule`, `PerformanceModule`, `ExecutionModule` | no-arg defaults (`ARE_SET=false`) — later replaced by configured instances from the env builders |
| `CoreLifecycleStatus` | `NOT_STARTED` snapshot |
| `LxSecretStoreInt` | `SecretManagerModule` |
| `LxTokenManagerInt` | `TokenManagerModule` |
| `HttpClientModules` (internal holder) | empty volatile client slots |
| `ModuleManagerModule` + key `module-registry` | the registry itself (self-hosting) |

`ModuleManager.resetForTests()` is **test support only** — it restores the
post-seed state and clears facade statics; production code must never call it.

## Builder and factory registries

`ModuleBuilderControllerModule` registers one `LxBuildableInt` builder and one
`DefaultModuleInstanceFactory` per module key before building:

| Group | Keys |
|-------|------|
| Basic (built first) | `debugging-module`, `file-logging-module`, `main-module`, `performance-module`, `performance-tuning-module`, `execution-module`, `root-protection-module`, `security-module`, `progress-module` |
| Additional (built after `CORE_AUTO_START` gate) | `vault-module`, `network-module`, `clients-module` |
| HTTP clients (built on demand) | `default-http-client`, `custom-http-client`, `trust-every-one-http-client` |

Registration is **add-or-refresh**: an existing builder/factory of a different
class is preserved (foreign registrations win); only same-class entries are
replaced with the current environment. `placeBuiltModule` stores each built
config under its concrete class via `storeModule`, which is why
`ModuleManager.getMainModule()` etc. resolve the configured instance.

## Configuration

N/A — no configuration surface. The registry is populated programmatically at
bootstrap and by consumers; it reads no env vars and exposes no knobs. Module
*contents* are configured via the env builders — see
[environment-and-module-builders.md](environment-and-module-builders.md).

## Usage

```java
import io.github.dp3510.core.core.ModuleManager;

// typed access — prefer the named getters when they exist
MainModule main = ModuleManager.getMainModule();

// generic typed access for upper layers
LxExecutionManagerInt manager = ModuleManager.getModule(LxExecutionManagerInt.class);
ProcessingResult<LxExecutionManagerInt> required =
    ModuleManager.requireModule(LxExecutionManagerInt.class); // ERROR result when absent

// keyed access for consumer modules
ModuleManager.addAdditionalModule("my-key", myModule);
Object module = ModuleManager.getAdditionalModules("my-key");
```

### Consumer example — registration, fixed-root protection, mutation batches

The snippet below exercises the full consumer surface: typed and keyed
registration through the `ModuleManager` facade, fixed-root rejection, the
framework-only `storeModule` upsert, and an atomic mutation batch on a
consumer-owned universal-registry store. `MyService`, `MyConfig`, and
`obsoletePayload` are placeholders for consumer types.

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.registry.RegistryMutationBatch;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// --- typed registration: add -> get -> replace -> remove ---
boolean added = ModuleManager.addModule(MyService.class, new MyService());   // true
MyService service = ModuleManager.getModule(MyService.class);               // the instance

// replaceModule fails when the entry is absent — it does NOT upsert
boolean replaced = ModuleManager.replaceModule(MyService.class, new MyService()); // true
boolean removed = ModuleManager.removeModule(MyService.class);              // true

// --- keyed registration (kebab-case keys) ---
ModuleManager.addAdditionalModule("my-service", service);
Object keyed = ModuleManager.getAdditionalModules("my-service");

// --- fixed-root protection: rejections are WARNING results / false, never exceptions ---
// "terminal" is a reserved keyed fixed root; TerminalModule a reserved type.
boolean keyedReplaceRejected =
    ModuleManager.replaceAdditionalModule("terminal", new TerminalModule()); // false + WARNING
boolean keyedRemoveRejected = ModuleManager.removeAdditionalModule("terminal"); // false + WARNING
boolean typedReplaceRejected =
    ModuleManager.replaceModule(TerminalModule.class, new TerminalModule());   // false + WARNING

// storeModule is the unconditional framework upsert (null removes the entry);
// it silently skips fixed-root types. Reach it through the registry contract:
ModuleManager.getModuleRegistry().storeModule(MyService.class, new MyService());
ModuleManager.getModuleRegistry().storeModule(MyService.class, null); // removes

// --- consumer-owned universal-registry store + atomic mutation batch ---
// NON-ROOT stores are UNLOCKED for the process lifetime; register the store
// with the registry manager once it exists (no-op before bootstrap completes).
RegistryModule store = new RegistryModule("my-store", false);
ModuleManager.registerConsumerRegistryStore(store);

ProcessingResult<Boolean> registered =
    store.register("my-owner", MyConfig.class, new MyConfig());        // typed entry
ProcessingResult<Boolean> keyedRegistered =
    store.register("my-owner", "my-key", obsoletePayload);             // keyed entry

// mutateUnlocked runs UNLOCK -> ops -> restore inside one atomic window;
// a non-root store accepts a null unlock token. The batch is all-or-nothing:
// the first failing op rolls back every earlier op.
RegistryMutationBatch batch = new RegistryMutationBatch();
batch.addTypedReplace("my-owner", MyConfig.class, new MyConfig());
batch.addKeyedRemove("obsolete-key");
ProcessingResult<Boolean> batchResult = store.mutateUnlocked(null, batch);
```

Notes:

- `addModule`/`addAdditionalModule` are put-if-absent — they return `false`
  (logged) on duplicates; use `replaceModule`/`replaceAdditionalModule`
  intentionally for rebuilds, and only after `existModule`/`existAdditionalModules`
  confirms the entry exists (typed `replaceModule` fails on absent entries).
- Typed `addModule(Class, module)` performs **no** fixed-root-type check, but
  typed `replaceModule`/`removeModule` and all keyed fixed-root operations are
  rejected — see the asymmetry table above.
- `RegistryModule` is the sole `LxRegistryInt` implementation; `mutateUnlocked`
  and the token-accepting `requestUnlock(LxTokenInt)` overloads exist only on
  the concrete class, not on the interface. Root-registry UNLOCK/WRITE
  requires an `LxTokenInt` of the `registry-unlock` token type scoped to the
  registry id, minted through `ModuleManager.getTokenManager()` by the
  composition root (`RegistryBootstrapModule.issueRootUnlockToken()`) — the
  retired `RegistryUnlockToken` class no longer exists. See
  [universal-registry.md](universal-registry.md#behavior-notes) and
  [module-security.md](module-security.md).
- Per-store lock semantics, tombstones, and the registry-of-registries gates
  are documented in [universal-registry.md](universal-registry.md).
- Runnable walkthrough: a consumer-owned `LOCKED` store with the
  unlock/mutate/lock cycle and the atomic `mutateUnlocked` batch —
  [module-registry/examples/custom-locked-store.md](module-registry/examples/custom-locked-store.md).

## Behavior notes

- Facade getters return `null` for absent modules; `requireModule` /
  `requireAdditionalModule` return an `ERROR` `ProcessingResult` instead —
  use them when absence is a caller-visible failure.
- `replaceModule`/`removeModule` on fixed-root types are `WARNING` rejections,
  not exceptions; check the boolean/result.
- `storeModule(Class, null)` removes the typed entry — the internal removal
  path used by facade setters; it refuses fixed-root types.
- Consumer registry-store self-registration is collision-surfaced:
  `registerConsumerRegistryStore` is the void convenience wrapper; use
  `tryRegisterConsumerRegistryStore` when the outcome matters. A *different*
  store instance already occupying the same registry id loses the race — the
  registered store wins, the collision is logged at `SECURITY` level, and the
  caller's store is not registered (the check+register pair runs under the
  store's own monitor, so concurrent first-uses cannot double-register).
- `APP_VERSION` is a facade-level volatile static (`"not-set"` default), set by
  `CoreStarterModule` from `CoreBootstrapModule`'s `appVersion`; the library
  version itself comes from `CoreVersion` reading `core-version.properties`
  (`"unknown"` fallback).

## Related

- [modules/ModuleManager.md](modules/ModuleManager.md),
  [modules/Modules.md](modules/Modules.md),
  [modules/ModuleBuilderControllerModule.md](modules/ModuleBuilderControllerModule.md)
- [bootstrap-and-lifecycle.md](bootstrap-and-lifecycle.md),
  [environment-and-module-builders.md](environment-and-module-builders.md),
  [network-request-sender.md](network-request-sender.md) (fixed-root sender),
  [module-dependency-graphs.md](module-dependency-graphs.md) (who wires whom —
  mermaid edge maps verified against source)
- [architecture/module-orientation.md](../architecture/module-orientation.md)

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
