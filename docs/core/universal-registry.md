# Universal registry and the log event pipeline

**Source:** `io.github.dp3510.core.registry` — `RegistryModule`, `RegistryManagerModule`, `RegistryEntryModule`, `RegistryMutationBatch`, `RegistryOperationEvent`, `RegistryOperationKind`, `RegistryOperationEventEmitter`; `io.github.dp3510.core.core` — `RegistryBootstrapModule`; `io.github.dp3510.core.modules` — `RootProtectionModule`; `io.github.dp3510.core.security` — `TokenManagerModule`, `TokenModule`, `TokenRecordModule`, `TokenScopeModule`, `TokenSecretModule`, `RegistryUnlockTokenTypeModule`, `TokenAuthorizationPolicyModule`, `RootRegistrySecurityPolicyModule`, `OpenSecurityPolicyModule`, `TokenOperationEvent`, `TokenOperationKind`, `TokenOperationEventEmitter`; `io.github.dp3510.core.tools.debugging` — `LogOutputModule`, `LogEvent`, `LogEventCategory`, `LogEventPipelineModule`, `LogEventGeneratorModule`, `LogEventProcessorModule`, `LogEventRouterModule`, `CoreOperationEvent`, `CoreOperationKind`, `CoreOperationEventEmitter`, `ProcessingResult`
**API surface:** `LxRegistryInt`, `LxRegistryManagerInt`, `LxRegistryEntryInt`, `RegistryBootstrapPhase`, `RegistryEntryState`, `RegistryLockState`, `RootProtectionMode` (`interfaces/registry/`); `LxTokenInt`, `LxTokenManagerInt`, `LxTokenScopeInt`, `LxTokenTypeInt`, `LxTokenSecretInt`, `SecurityOperationKind`, `SecurityTokenState` (`interfaces/security/`); `LxSecurityPolicyInt`, `LxModuleSecInt` (`interfaces/security/`); `LxLogEventGeneratorInt`, `LxLogInterceptorInt`, `LxLogProcessorInt`, `LxLogRouterInt`, `LxLogSinkInt` (`interfaces/logging/`)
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
| `LxRegistryInt` | One registry: typed + keyed entries, `getRegistryId()`, `isRoot()`, `getLockState()`, `requestUnlock()`/`requestLock()`, register/replace/remove/exists/require/get per store kind, `getEntries()`/`getEntry()` metadata snapshots (`interfaces/registry/LxRegistryInt.java:31`). The token/mutation-window overloads (`requestUnlock(LxTokenInt)`, `mutateUnlocked(LxTokenInt, batch)`) are impl-only on `RegistryModule` — the cast to the concrete class is the privilege boundary |
| `LxRegistryManagerInt` | Registry-of-registries: `registerRegistry`/`unregisterRegistry`/`getRegistry`/`requireRegistry`/`getRegistryIds`/`getRootRegistry`/`getBootstrapPhase`/`completeBootstrap`/`getProtectionMode` (`interfaces/registry/LxRegistryManagerInt.java:36`) |
| `LxRegistryEntryInt` | Immutable entry metadata snapshot: entryId, registryId, type, key, entry, owner, registeredAtMicros, state |
| `RegistryBootstrapPhase` | `IN_PROGRESS` / `COMPLETED` — the manager's bootstrap marker |
| `RegistryEntryState` | `ACTIVE` / `REMOVED` tombstone states |
| `RegistryLockState` | `UNLOCKED` / `LOCKED` — the per-registry mutation gate |
| `RootProtectionMode` | `STRICT_PROTECTION` / `DYNAMIC_ACCESS` — the latched root-protection mode; both modes require a token for every root mutation and differ only in the token issuance window (`interfaces/registry/RootProtectionMode.java`) |
| `LxTokenInt` / `LxTokenManagerInt` | Universal token handle and the centralized token store (`TokenManagerModule`): two-phase `issueToken`/`validateToken` — all user SPI (`validateScope`, `getMaxActiveTokens`, `authorizeUse`, `getSecret`/`useSecret`) runs in the lock-free preview phase and the `TOKEN_LOCK` commit re-verifies record identity + `VERSION` epoch + `ACTIVE` state (`"state-changed"` on an epoch mismatch, `"not-active"` on the `ACTIVE`/lazy-expiry rechecks) before the verdict order record exists → ACTIVE/not-expired → scope permits → type `authorizeUse` → constant-time secret match → single-use consume; `revokeToken`/`revokeTokensForTarget`, `getTokenState`/`getTokenIds`/`sweepExpiredTokens` (`interfaces/security/`, `security/TokenManagerModule.java`) |
| `LxTokenScopeInt` / `LxTokenTypeInt` | Token scope (target security id + permitted `SecurityOperationKind`s) and per-type policy: active-token limit, secret length, default TTL, single-use flag, `validateScope`/`authorizeUse` (`interfaces/security/`) |
| `LxSecurityPolicyInt` / `LxModuleSecInt` | Per-registry authorization policy plug-in point (`RegistryModule.checkPermission`) and the security-contract view a policy authorizes against; the production root runs the fail-closed `RootRegistrySecurityPolicyModule`, `OpenSecurityPolicyModule` is the open default for policy-less registries, `TokenAuthorizationPolicyModule` is the selective token-only variant |
| `LogEventCategory` | `ROUTINE` / `CORE` — the structural output dimension on `LogEvent`, orthogonal to `LogStatus` severity (`tools/debugging/LogEventCategory.java`) |

Implementation classes are deliberately split: `RegistryModule` and
`RegistryManagerModule` are the sole implementations; `RegistryMutationBatch`
is a plain-data op list consumed atomically by `mutateUnlocked`
(`core/registry/RegistryModule.java`). Root UNLOCK/WRITE privilege is an
`LxTokenInt` minted under the registered `registry-unlock` token type
(`security/RegistryUnlockTokenTypeModule.java`) exclusively through the
impl-only privileged issuance channel — public `issueToken` cannot mint it
(FSR-03) — the retired specialized `RegistryUnlockToken` class no longer
exists.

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
| `core-token-registry` | `TokenManagerModule` (`security/TokenManagerModule.java:58-70`) | lazy self-registration via `ensureRegistryStoreRegistered` → `ModuleManager.registerConsumerRegistryStore` on the first token operation (`security/TokenManagerModule.java:1009`) |

The manager itself is reachable through the facade:
`ModuleManager.getRegistryManager()` (`core/core/ModuleManager.java:94`)
returns the `LxRegistryManagerInt` stored under the reserved key, `null`
before bootstrap open.

## Configuration

| Variable | Default | Effect |
|----------|---------|--------|
| `ROOT_PROTECTION_MODE` | `STRICT_PROTECTION` | Root-protection mode latched at bootstrap close; `STRICT_PROTECTION` or `DYNAMIC_ACCESS` (validated by `RootProtectionModuleBuilder`, parsed into `modules/RootProtectionModule.java`, built as the `root-protection-module` basic module) |
| `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` | `8` | Active-token cap enforced by the token infrastructure for the `registry-unlock` type; must be `>= 1` |
| `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` | `true` | Console gate for `LogEventCategory.CORE` events (`DebuggingModule.CORE_EVENT_OUT_PUT`) |
| `FILE_LOGGING_CORE_EVENT_OUT_PUT` | `true` | File gate for `LogEventCategory.CORE` events (`FileLoggingModule.FILE_LOGGING_CORE_EVENT_OUT_PUT`) |
| `FILE_LOGGING_CORE_EVENT_FILE_NAME` | `core-events.log` | Dedicated file name for CORE-category events in every `FILE_LOGGING_MODE`; must be a valid file name and differ from `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` and `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` |

Per-status console/file gating for `ROUTINE` events stays owned by
`DebuggingModule.*_OUT_PUT` / `FileLoggingModule.FILE_LOGGING_*`, evaluated
in `LogEventProcessorModule` (`tools/debugging/LogEventProcessorModule.java:49,73`).
Per-variable pages live under
[reference/configuration/variables/](../reference/configuration/variables/)
(`root-protection/`, `debugging/`, `file-logging/` groups).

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
  through the log pipeline; the event `operation` is a `RegistryOperationKind`
  — `TYPED_REGISTER`/`TYPED_REPLACE`/`TYPED_REMOVE`/`KEYED_REGISTER`/
  `KEYED_REPLACE`/`KEYED_REMOVE` (entry mutations), `REQUEST_LOCK`/
  `REQUEST_UNLOCK`/`MUTATION_BATCH` (lock-state transitions),
  `REGISTRY_REGISTER`/`REGISTRY_UNREGISTER`/`BOOTSTRAP_COMPLETE`/
  `UNLOCK_TOKEN_ISSUED` (retired — no producer remains)/
  `PROTECTION_MODE_SELECTED`/`ROOT_MUTATION_DENIED` (registry-manager
  mutations). The payload never carries the entry object, so
  stored `char[]` secrets cannot leak into sinks. Pipeline plumbing results
  use the quiet `*WithoutOutput` factories and never recurse into the
  pipeline.
- **Lock-state gate.** While a registry is `LOCKED`, every mutation
  (`register`/`replace`/`remove`/batch legs) is rejected with a `WARNING`
  result (`core/registry/RegistryModule.java:954` and siblings); reads stay
  allowed. Transitions are idempotent: `requestLock()` on a LOCKED registry
  and `requestUnlock()` on an UNLOCKED one succeed idempotently — `WARNING`
  on the root registry, `INFO` on non-root stores.
- **Root privilege — token mandatory under both modes.** On the ROOT
  registry the no-arg `requestUnlock()` is always `WARNING`-rejected
  (`core/registry/RegistryModule.java`); UNLOCK requires an `LxTokenInt`
  whose scope binds the registry id (`core-root`) and permits `UNLOCK`,
  consumed by `requestUnlock(token)`; every root entry mutation requires
  the same credential permitting `WRITE` inside the atomic
  `mutateUnlocked(token, batch)` window. Direct `register`/`replace`/`remove`
  calls on a ROOT registry are rejected outside that window
  (`IN_PRIVILEGED_BATCH` guard), so a persistently UNLOCKED root authorizes
  no entry mutation — the earlier bypass is closed. The only supported
  issuance path is `RegistryBootstrapModule.issueRootUnlockToken()`
  (`core/core/RegistryBootstrapModule.java`), which binds the
  `registry-unlock` type through the impl-only
  `TokenManagerModule.registerPrivilegedTokenType` and mints a token scoped
  to `core-root` with permitted operations `{UNLOCK, WRITE}` through the
  impl-only `issuePrivilegedToken` — the public `issueToken` rejects the type
  (`"type-not-issuable"`, FSR-03) and the ROOT gate additionally requires the
  handle's unforgeable `isPrivilegedTypeToken()` stamp;
  the issued credential is reusable (not single-use, no TTL) and stays
  valid until revoked through `LxTokenManagerInt.revokeToken` /
  `revokeTokensForTarget` or expired — the active-token cap is
  `ROOT_PROTECTION_MAX_ACTIVE_TOKENS`. Authorization itself is delegated
  to the registry's `LxSecurityPolicyInt` (`checkPermission`): the
  production root built by `RegistryManagerModule.createWithRootRegistry`
  carries `RootRegistrySecurityPolicyModule`
  (`security/RootRegistrySecurityPolicyModule.java`), a fail-closed policy
  that delegates every `LxTokenInt` credential to
  `TokenAuthorizationPolicyModule` → `LxTokenManagerInt.validateToken`
  (two-phase preview → `TOKEN_LOCK` commit with `VERSION`-epoch recheck;
  record exists → `ACTIVE`/not-expired → scope permits → type
  `authorizeUse` → constant-time secret match → single-use consume),
  permits a `null` credential only for the unprivileged `LOCK` transition,
  and denies non-token credentials outright. The structural scope-binding
  pre-check (`isUnlockTokenApplicable` → `isTokenApplicableToRegistry` →
  `handle.getScope().permits(...)`, plus the ROOT privileged-type stamp
  check) is resolved BEFORE registry `MUTATION_LOCK` is acquired
  (final-sec-002): for core-issued handles the scope is the built-in
  immutable `TokenScopeModule` snapshot (zero user code); a FOREIGN
  `LxTokenInt` handle can run user `permits()` but only lock-free, never
  inside the registry monitor — same trusted-input class as the token
  trusted-identity boundary
  ([module-security.md](module-security.md)). `OpenSecurityPolicyModule`
  remains the default only for registries built without a policy argument.
- **Protection-mode latch (one-time selection).**
  `RegistryBootstrapModule.completeBootstrap()` resolves the configured
  `RootProtectionModule` (absent → `STRICT_PROTECTION` fail-safe) and
  latches the mode through the impl-only
  `RegistryManagerModule.selectProtectionMode` **before** re-asserting the
  root `requestLock()` and flipping the phase — a latch failure leaves
  everything untouched, a LOCK failure leaves the mode latched while the
  phase stays `IN_PROGRESS` and the retry re-selects the same mode
  idempotently. Re-selection with a different mode is `WARNING`-rejected,
  and any selection after `COMPLETED` is rejected — the mode can never be
  re-driven once bootstrap closes. `getProtectionMode()` is the read
  contract on `LxRegistryManagerInt`.
- **Issuance gate matrix.** `isRootTokenIssuancePermitted()` (impl-only)
  permits root-token issuance for the whole `IN_PROGRESS` window in both
  modes, and after `COMPLETED` only under `DYNAMIC_ACCESS`; under
  `STRICT_PROTECTION` post-bootstrap issuance is denied with
  `LogStatus.SECURITY`. The modes differ **only** in this issuance
  policy — token presentation is mandatory for every root mutation under
  both.
- **CORE output category.** `LogEvent` carries a `LogEventCategory`
  (`ROUTINE` default, `CORE`) orthogonal to `LogStatus` severity.
  CORE-category events are core-infrastructure management/security audit
  events (registry operations, protection-mode changes, module-registry
  management ops, lifecycle state changes, shutdown steps, token
  lifecycle): `LogEventProcessorModule` never suppresses them on the
  all-channels-off check, the router gates console output on
  `DebuggingModule.CORE_EVENT_OUT_PUT` **and** the per-status `*_OUT_PUT`
  toggle for the event's `LogStatus`,
  and `FileLogSinkModule` routes them to `FILE_LOGGING_CORE_EVENT_FILE_NAME`
  (`core-events.log` default) in every `FILE_LOGGING_MODE`, gated only by
  `FILE_LOGGING_CORE_EVENT_OUT_PUT` with immediate flush — never mixed
  into `core.log` or the per-status files. The routed line keeps the
  severity prefix; category is structural, not textual. `LxLogSinkInt`
  gained a 4-arg `print` overload carrying the category; foreign sinks
  keep working through the default delegation.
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
  `TerminalModule`, `SecretManagerModule`, `TokenManagerModule`, and
  `ExecutionManagerModule` expose the raw `RegistryModule`: `get(key)`
  returns live payloads and direct mutations bypass consumer locks (e.g.
  `SECRET_LOCK`). Test and bootstrap inspection only. reg-2 (audit F30):
  the `SECRET_STORE` and `TOKEN_STORE` instances additionally carry an
  `OwnerCredentialSecurityPolicyModule`, so EVERY entry point on those
  two references — reads, writes, lock transitions, listings, the
  `applySeedBatch` batch-apply and the `clearForTests` wipe (both of
  which also have credential-carrying overloads; the no-arg forms pass
  a null credential and are denied on owner-policy stores) — requires
  the owner-bound credential the owning module holds privately
  (`storeAccessCredential()`, package-private); callers without it
  observe only null/false/empty/denied outcomes. reg-2 (audit F48): all
  `LxRegistryInt` read methods are now `READ`-policy gated on every
  registry — contract calls present a null credential, so a restrictive
  policy (root token policy, owner-credential policy) denies them while
  the default `OpenSecurityPolicyModule` keeps consumer stores
  permissive; credential-carrying overloads exist on the concrete
  `RegistryModule` only.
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
        LOCKED --> UNLOCKED : requestUnlock(token) — root requires an LxTokenInt scoped to the registry id, non-root unprivileged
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
mutable; `completeBootstrap()` latches the protection mode, re-asserts
`requestLock()` and only then flips the phase, so a failed LOCK leaves the
phase retryable (`core/core/RegistryBootstrapModule.java`). After
`COMPLETED`, root UNLOCK/mutations need a scope-bound `LxTokenInt` and root
unregister needs `lockIfUnlocked()`.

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
    F --> G["LogEventRouterModule.route<br/>LogEventRouterModule.java<br/>category-aware console gate + 4-arg sink dispatch"]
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
- [module-security.md](module-security.md) — the `LxModuleSecInt` contract,
  `LxSecurityPolicyInt` policies and the `LxTokenManagerInt` token
  infrastructure behind the root-mutation credentials described above
- [output-and-progress-conventions.md](output-and-progress-conventions.md) —
  `ProcessingResult` factories and the `*WithoutOutput` quiet variants the
  pipeline relies on
- [LogOutputModule.md](LogOutputModule.md),
  [api/components/ProcessingResult.md](../api/components/ProcessingResult.md)
  — component pages (ur-16 behavior notes included)

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
