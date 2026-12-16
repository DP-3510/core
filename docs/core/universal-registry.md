# Universal registry and the log event pipeline

**Source:** `io.github.dp3510.core.registry` — `RegistryModule`, `RegistryManagerModule`, `RegistryEntryModule`, `RegistryMutationBatch`, `RegistryUnlockToken`, `RegistryOperationEvent`, `RegistryOperationKind`, `RegistryOperationEventEmitter`; `io.github.dp3510.core.core` — `RegistryBootstrapModule`; `io.github.dp3510.core.tools.debugging` — `LogOutputModule`, `LogEvent`, `LogEventPipelineModule`, `LogEventGeneratorModule`, `LogEventProcessorModule`, `LogEventRouterModule`, `ProcessingResult`
**API surface:** `LxRegistryInt`, `LxRegistryManagerInt`, `LxRegistryEntryInt`, `RegistryBootstrapPhase`, `RegistryEntryState`, `RegistryLockState` (`interfaces/registry/`); `LxLogEventGeneratorInt`, `LxLogInterceptorInt`, `LxLogProcessorInt`, `LxLogRouterInt`, `LxLogSinkInt` (`interfaces/logging/`)
**Audience:** contributors, consumers (upper layers)

File references below are relative to `core/src/main/java/io/github/dp3510/core/`.

## Purpose

The universal registry is the single named-entry store every core subsystem
uses: one `LxRegistryInt` implementation (`RegistryModule`,
`core/registry/RegistryModule.java:51`) holds typed (`Class<?>`) and keyed
(`String`) entries under one monitor, with immutable entry metadata
(`RegistryEntryModule`), ACTIVE/REMOVED tombstones, and an UNLOCKED/LOCKED
gate. `RegistryManagerModule` (`core/registry/RegistryManagerModule.java`)
is the registry-of-registries that tracks the bootstrap phase and the root
registry `core-root`. `RegistryBootstrapModule`
(`core/core/RegistryBootstrapModule.java:38`) opens and closes the bootstrap
window inside `CoreStarterModule.processing()`
(`core/core/CoreStarterModule.java:95-96,160,275`).

The log event pipeline is the structured counterpart: every
`ProcessingResult` construction emits one `LogEvent` through
`LogOutputModule.emitEvent` (`tools/debugging/LogOutputModule.java:208`)
into `LogEventPipelineModule.emit`
(`tools/debugging/LogEventPipelineModule.java:96`), which runs interception
-> processing -> routing before any sink sees a line.

## Contracts

| Contract | Role |
|----------|------|
| `LxRegistryInt` | One registry: typed + keyed entries, `getRegistryId()`, `isRoot()`, `getLockState()`, `requestUnlock()`/`requestUnlock(token)`/`requestLock()`, register/replace/remove/exists/require/get per store kind, `getEntries()`/`getEntry()` metadata snapshots (`interfaces/registry/LxRegistryInt.java:31`) |
| `LxRegistryManagerInt` | Registry-of-registries: `registerRegistry`/`unregisterRegistry`/`getRegistry`/`requireRegistry`/`getRegistryIds`/`getRootRegistry`/`getBootstrapPhase`/`completeBootstrap` (`interfaces/registry/LxRegistryManagerInt.java:36`) |
| `LxRegistryEntryInt` | Immutable entry metadata snapshot: entryId, registryId, type, key, entry, owner, registeredAtMicros, state |
| `RegistryBootstrapPhase` | `IN_PROGRESS` / `COMPLETED` — the manager's bootstrap marker |
| `RegistryEntryState` | `ACTIVE` / `REMOVED` tombstone states |
| `RegistryLockState` | `UNLOCKED` / `LOCKED` — the per-registry mutation gate |

Implementation classes are deliberately split: `RegistryModule` and
`RegistryManagerModule` are the sole implementations; `RegistryUnlockToken`
has a package-private constructor so only `core.registry` code can mint one
(`core/registry/RegistryUnlockToken.java`); `RegistryMutationBatch` is a
plain-data op list consumed atomically by `mutateUnlocked`
(`core/registry/RegistryModule.java:237`).

## Registry store inventory

Every migrated store is a NON-ROOT `RegistryModule` — UNLOCKED for the
process lifetime, its lock domain consumer-owned — except `core-root`.

| Store id | Owner module | Registration path |
|----------|--------------|-------------------|
| `core-root` | `RegistryBootstrapModule` (`ROOT_REGISTRY_ID`, `core/core/RegistryBootstrapModule.java:42`) | `RegistryManagerModule.createWithRootRegistry` (`core/registry/RegistryManagerModule.java:252`) at bootstrap open; LOCKED by `completeBootstrap()` |
| `core-module-registry` | `ModuleManagerModule` (`MODULE_STORE`, `core/core/ModuleManagerModule.java:49,80`) | registered with the manager by `RegistryBootstrapModule.registerModuleRegistryStores` (`core/core/RegistryBootstrapModule.java:167`) |
| `core-builder-registry` | `BuilderRegistry` (`core/core/BuilderRegistry.java:27,34`) | same bootstrap path |
| `core-module-factory-registry` | `ModuleFactoryRegistry` (`core/core/ModuleFactoryRegistry.java:27,34`) | same bootstrap path |
| `registry-manager` (keyed fixed root) | `RegistryBootstrapModule` via `storeFixedRootModule` | composition-root only; reserved fixed-root key `ModuleManagerModule.REGISTRY_MANAGER_KEY` (`core/core/ModuleManagerModule.java:47`) |
| `core-terminal-command-registry` | `TerminalModule` (`terminal/TerminalModule.java:32,63`) | lazy `ModuleManager.registerConsumerRegistryStore` on first command mutation (`core/core/ModuleManager.java:111`; call sites `TerminalModule.java:137,162,187`) |
| `core-secret-registry` | `SecretManagerModule` (`secrets/SecretManagerModule.java:28,36`) | lazy self-registration (`SecretManagerModule.java:324`); consumer `SECRET_LOCK` preserved (`:32`) |
| `core-execution-workload-registry` | `ExecutionManagerModule` (`execution/ExecutionManagerModule.java:88,128`) | lazy self-registration (`ExecutionManagerModule.java:1359`) |

The manager itself is reachable through the facade:
`ModuleManager.getRegistryManager()` (`core/core/ModuleManager.java:94`)
returns the `LxRegistryManagerInt` stored under the reserved key, `null`
before bootstrap open.

## Configuration

N/A — no configuration surface. The registry and the log pipeline read no
env vars; store ids, owners, and the root flag are hardcoded per module as
tabled above. Per-status console/file gating stays owned by
`DebuggingModule.*_OUT_PUT` / `FileLoggingModule.FILE_LOGGING_*`, evaluated
in `LogEventProcessorModule` (`tools/debugging/LogEventProcessorModule.java:49,73`).

## Usage

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;

// manager facade — null before CoreStarterModule opens the bootstrap window
LxRegistryManagerInt manager = ModuleManager.getRegistryManager();
LxRegistryInt root = manager.getRootRegistry();           // "core-root"

// consumer-owned store: construct NON-ROOT, register lazily on first use
RegistryModule store = new RegistryModule("my-store", false);
ModuleManager.registerConsumerRegistryStore(store);       // no-op until manager open
store.register("my-owner", "my-key", payload);
```

Root mutation requires the composition-root token path — see
[Behavior notes](#behavior-notes).

## Behavior notes

- **One `ProcessingResult` per mutation.** Every registry operation —
  including reads-through-mutations like `exists`-gated flows — completes
  exactly one `ProcessingResult` (one log line). `RegistryOperationEventEmitter`
  (`core/registry/RegistryOperationEventEmitter.java:51`) additionally emits
  one structured `LogEvent<RegistryOperationEvent>` per mutation entry point
  through the log pipeline; the payload never carries the entry object, so
  stored `char[]` secrets cannot leak into sinks. Pipeline plumbing results
  use the quiet `*WithoutOutput` factories and never recurse into the
  pipeline.
- **Lock-state gate.** While a registry is `LOCKED`, every mutation
  (`register`/`replace`/`remove`/batch legs) is rejected with a `WARNING`
  result (`core/registry/RegistryModule.java:954` and siblings); reads stay
  allowed. Transitions are idempotent: `requestLock()` on a LOCKED registry
  and `requestUnlock()` on an UNLOCKED one succeed idempotently — `WARNING`
  on the root registry, `INFO` on non-root stores.
- **Root privilege (D-UR-2, no exceptions).** On the ROOT registry the
  no-arg `requestUnlock()` is always `WARNING`-rejected
  (`core/registry/RegistryModule.java:167-178`); UNLOCK requires a
  `RegistryUnlockToken` bound to the registry id, consumed by
  `requestUnlock(token)` or `mutateUnlocked(token, batch)`. The only
  supported issuance path is `RegistryBootstrapModule.issueRootUnlockToken()`
  (`core/core/RegistryBootstrapModule.java:144`); `issueUnlockToken` exists
  only on the concrete `RegistryManagerModule`, not on
  `LxRegistryManagerInt`. This is capability-by-obscurity, not access
  control — a determined in-process caller can mint a token; enforcement is
  "explicit UNLOCK + WARNING audit events".
- **Atomic mutation window.** `mutateUnlocked(token, batch)` runs
  UNLOCK -> ops -> restore inside ONE `MUTATION_LOCK` hold
  (`core/registry/RegistryModule.java:237-258`); the temporary UNLOCKED is
  unobservable and the batch is all-or-nothing via pre-batch snapshots.
  `storeFixedRootModule` uses this to write typed+keyed fixed-root pairs
  atomically (`core/core/ModuleManagerModule.java:462-463`).
- **DeferredResult / T-0002.** Critical sections fill a `DeferredResult`
  under the monitor and build the `ProcessingResult` only after release —
  `ProcessingResult` construction emits a log event through `OUTPUT_LOCK`,
  so building it inside `MUTATION_LOCK`/`REGISTRIES_LOCK` would create an
  ABBA edge. Never construct a `ProcessingResult` inside a held lock.
- **Tombstones.** `remove` leaves a REMOVED entry retaining its payload for
  the registry lifetime; only test-scoped `clearForTests()` purges. Do not
  migrate high-churn or large-payload stores — that is the recorded
  NOT-A-REGISTRY criterion.
- **`getRegistryStore()` is dangerous-use.** The concrete-store accessors on
  `ModuleManagerModule`, `BuilderRegistry`, `ModuleFactoryRegistry`,
  `TerminalModule`, `SecretManagerModule`, and `ExecutionManagerModule`
  expose the raw `RegistryModule`: `get(key)` returns live payloads and
  direct mutations bypass consumer locks (e.g. `SECRET_LOCK`). Test and
  bootstrap inspection only.
- **Manager gates.** `registerRegistry` rejects duplicate ids and, after
  `COMPLETED`, any additional root-flagged registry
  (`core/registry/RegistryManagerModule.java:286-293`). `unregisterRegistry`
  on the root after COMPLETED requires the atomic `lockIfUnlocked()`
  consume — a removed root is left LOCKED
  (`core/registry/RegistryManagerModule.java:303-330`).
- **Pipeline drop semantics.** In `LogEventPipelineModule.emit`, a failing
  interceptor drops the event (WARNING plumbing result), a failing processor
  suppresses it, and a failing router reports back — none of these produce
  sink output or recursive logging
  (`tools/debugging/LogEventPipelineModule.java:109-135`).

## Diagrams

### Architecture overview

```mermaid
flowchart TB
    subgraph contracts["interfaces/ — public contracts"]
        LRI["LxRegistryInt"]
        LRMI["LxRegistryManagerInt"]
        enums["RegistryBootstrapPhase / RegistryEntryState / RegistryLockState"]
        pipe["LxLogEventGeneratorInt / LxLogInterceptorInt / LxLogProcessorInt / LxLogRouterInt / LxLogSinkInt"]
    end

    subgraph impl["implementations"]
        RM["RegistryModule<br/>sole LxRegistryInt — MUTATION_LOCK per store"]
        RMM["RegistryManagerModule<br/>sole LxRegistryManagerInt — REGISTRIES_LOCK"]
        RBB["RegistryBootstrapModule<br/>bootstrap window wiring"]
        stores["NON-ROOT stores:<br/>core-module-registry, core-builder-registry,<br/>core-module-factory-registry, core-terminal-command-registry,<br/>core-secret-registry, core-execution-workload-registry"]
    end

    subgraph boot["bootstrap"]
        CSS["CoreStarterModule.processing()"]
    end

    subgraph logpipe["tools/debugging — log event pipeline"]
        PR["ProcessingResult ctor"]
        LE["LogEvent"]
        LOM["LogOutputModule<br/>OUTPUT_LOCK + LOG_EVENT_PIPELINE"]
        LPM["LogEventPipelineModule.emit<br/>interceptors -> processor -> router"]
        sinks["console SINK / FILE_SINK / named routes"]
    end

    CSS -->|"open window :95-96"| RBB
    RBB -->|"createWithRootRegistry"| RMM
    RBB -->|"registerModuleRegistryStores"| stores
    RMM -->|"registry-of-registries"| RM
    stores -.->|"lazy registerConsumerRegistryStore"| RMM
    PR -->|"emitLogEvent :303"| LE
    LE -->|"emitEvent :208"| LOM
    LOM --> LPM
    LPM --> sinks
    LRI -.->|"implemented by"| RM
    LRMI -.->|"implemented by"| RMM
```

### Registry state machine — lock states and bootstrap phases

```mermaid
stateDiagram-v2
    state "per-registry lock state (RegistryLockState)" as lock {
        [*] --> UNLOCKED : ctor default (RegistryModule.java:84)
        UNLOCKED --> LOCKED : requestLock() — unprivileged, idempotent
        LOCKED --> UNLOCKED : requestUnlock(token) — root requires RegistryUnlockToken, non-root unprivileged
        UNLOCKED --> UNLOCKED : mutateUnlocked(token, batch) — atomic window, prior state restored
        LOCKED --> UNLOCKED : mutateUnlocked(token, batch) — privileged force-unlock inside MUTATION_LOCK, prior state restored
    }

    state "manager bootstrap phase (RegistryBootstrapPhase)" as phase {
        [*] --> IN_PROGRESS : RegistryBootstrapModule.processing() — root UNLOCKED, all mutations allowed
        IN_PROGRESS --> COMPLETED : completeBootstrap() — root requestLock() BEFORE phase flip
        COMPLETED --> COMPLETED : completeBootstrap() again — WARNING rejection
    }
```

Root-registry specifics: while `IN_PROGRESS` the root is UNLOCKED and
mutable; `completeBootstrap()` re-asserts `requestLock()` first and only
then flips the phase, so a failed LOCK leaves the phase retryable
(`core/core/RegistryBootstrapModule.java:113-135`). After `COMPLETED`, root
UNLOCK needs a token and root unregister needs `lockIfUnlocked()`.

### Logging interception pipeline

```mermaid
flowchart LR
    A["ProcessingResult ctor<br/>tools/debugging/ProcessingResult.java:127"] --> B["emitLogEvent -> new LogEvent<br/>ProcessingResult.java:303-307"]
    B --> C["LogOutputModule.emitEvent<br/>LogOutputModule.java:208"]
    C --> D["LogEventPipelineModule.emit<br/>LogEventPipelineModule.java:96"]
    D --> E["interceptor chain<br/>CopyOnWriteArrayList snapshot :109"]
    E -->|"intercept fails / returns null"| X["event dropped — WARNING plumbing result"]
    E --> F["LogEventProcessorModule.process<br/>LogEventProcessorModule.java:27<br/>console/file gating :49,:73"]
    F -->|"suppressed"| X
    F --> G["LogEventRouterModule.route<br/>LogEventRouterModule.java:111"]
    G --> H["format line -> OUTPUT_LOCK -> dispatchLocked<br/>LogOutputModule.java:238<br/>console SINK + volatile FILE_SINK"]
    G --> I["named routes<br/>ROUTES_LOCK snapshot :212-219"]
    J["RegistryOperationEventEmitter.emit<br/>core/registry/RegistryOperationEventEmitter.java:51"] -.->|"registry ops only"| C
    K["LogEventPipelineModule.emitRaw<br/>raw-field producers :147"] -.-> D
```

The flattened `print(...)` path (`LogOutputModule.java:275-278`) still
serves non-event prints; `printCommandOutput` (`:178`) stays a
console-only `System.out` channel by design. Stream-failure reporting
bypasses the whole chain through `STREAM_FAILURE_QUEUE` +
`FAILURE_REPORTER_LOCK` so failure reports can never deadlock against
`OUTPUT_LOCK`.

### Module migration map

```mermaid
flowchart LR
    subgraph before["pre-universal-registry storage"]
        CHM["ConcurrentHashMap typed/keyed<br/>ModuleManagerModule"]
        TCHM["ConcurrentHashMap commands<br/>TerminalModule"]
        SCHM["synchronized map + char[] discipline<br/>SecretManagerModule"]
        WCHM["ConcurrentHashMap workloads<br/>ExecutionManagerModule"]
    end

    subgraph after["universal registry stores"]
        MS["core-module-registry"]
        BS["core-builder-registry"]
        FS["core-module-factory-registry"]
        TS["core-terminal-command-registry"]
        SS["core-secret-registry"]
        WS["core-execution-workload-registry"]
    end

    MGR["RegistryManagerModule<br/>registry-of-registries"]
    ROOT["core-root (ROOT)<br/>LOCKED after bootstrap"]

    CHM --> MS
    CHM --> BS
    CHM --> FS
    TCHM --> TS
    SCHM --> SS
    WCHM --> WS
    MS --> MGR
    BS --> MGR
    FS --> MGR
    TS -->|"lazy registerConsumerRegistryStore"| MGR
    SS -->|"lazy registerConsumerRegistryStore"| MGR
    WS -->|"lazy registerConsumerRegistryStore"| MGR
    MGR --- ROOT
```

NOT-A-REGISTRY mechanisms stay on their existing concurrency structures —
see the stage-1 inventory verdicts in `plan/universal-registry/research/`
(a local planning artifact, not shipped): worker-pool `ownerTokens` and
permit gate, perf `SERIES`/`HISTORY`/`seriesByScope`, scheduler bookkeeping
CHMs, progress `SESSIONS`/`CONTROLLER_LOCK`, and execution admission
atomics (`inFlightRuns`, `activeRuns`) all remain CHM/atomic-based.

## Related

- [module-registry.md](module-registry.md) — `ModuleManager` facade,
  fixed-root contract, seeded modules (consumer-facing view of the same
  stores)
- [bootstrap-and-lifecycle.md](bootstrap-and-lifecycle.md) — where
  `RegistryBootstrapModule` sits in the `CoreStarterModule` boot sequence
- [secrets-management.md](secrets-management.md) — `core-secret-registry`
  store and the `SECRET_LOCK` copy-on-read discipline
- [output-and-progress-conventions.md](output-and-progress-conventions.md) —
  `ProcessingResult` factories and the `*WithoutOutput` quiet variants the
  pipeline relies on
- [LogOutputModule.md](LogOutputModule.md),
  [api/components/ProcessingResult.md](../api/components/ProcessingResult.md)
  — component pages (ur-16 behavior notes included)

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
