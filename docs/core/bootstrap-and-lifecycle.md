# Core bootstrap and lifecycle

**Source:** `io.github.dp3510.core.core`, `io.github.dp3510.core.lifecycle`, `io.github.dp3510.core.execution`, `io.github.dp3510.core.loaders` — `CoreBootstrapModule`, `CoreStarterModule`, `CoreBootstrapProgressModule`, `CoreRuntimeStatus`, `CoreVersion`, `ShutdownControllerModule`, `AppActivityControllerModule`
**API surface:** `LxStartableInt`, `LxStoppableInt`, `LxExecutableInt`, `LxAppStarterInt` (`io.github.dp3510.core.interfaces.lifecycle`); internal — no dedicated public bootstrap contract
**Audience:** consumers, contributors

## Purpose

`CoreBootstrapModule` is the L0 entry point: its `Builder` collects an optional
app version, an environment override, and whether to start the terminal, then
`start()` runs `CoreStarterModule.processing`, the ordered bootstrap sequence
that builds every config module, loads secrets, builds the HTTP clients,
assembles the perf module, and drives the core lifecycle state machine to
`STARTED`. `ShutdownControllerModule` runs the reverse sequence exactly once
per JVM. Per-class pages:
[bootstrap/CoreBootstrapModule.md](bootstrap/CoreBootstrapModule.md),
[bootstrap/CoreStarterModule.md](bootstrap/CoreStarterModule.md),
[bootstrap/ShutdownControllerModule.md](bootstrap/ShutdownControllerModule.md),
[bootstrap/CoreRuntimeStatus.md](bootstrap/CoreRuntimeStatus.md).

## Boot sequence

`CoreStarterModule.processing(environment)` executes these steps in order;
every step failure sets `CoreLifecycleStatus` to `FAILED` and returns an
`ERROR`/`EXCEPTION` `ProcessingResult` — core never half-starts:

1. `validateSeededModules` — the seeded `LxEnvironmentInt` must be registered
   (it is the one module bootstrap cannot rebuild).
2. `initTerminalProgressController()` + `CoreBootstrapProgressModule.start()` —
   the 14-unit bootstrap progress bar (fixed root
   `terminal-progress-controller`).
3. `ModuleManager.setEnvironment(...)` → `RegistryBootstrapModule.processing()`
   opens the registry bootstrap window (ur-03 — module-registry stores and
   fixed roots are still mutable) → `buildBasicModules` →
   `buildBasicToolsWithResult` (ObjectMapper, Scanner, progress controller).
4. `initAppActivity()` — `IS_APP_ACTIVE` watchdog (`AppActivityControllerModule`).
5. File logging start via `FileLoggingControllerModule`; missing
   `FileLoggingModule` fails bootstrap.
6. `setCoreLifecycleStatus(BASIC_STARTED)` + `"<=== L0 CORE STARTED ===>"`,
   then the survivable-mode install point: when `MAIN_MODULE_FAILSAFE_MODE`
   or `MAIN_MODULE_NEVER_TERMINATE_MODE` parses `true`,
   `JvmLivenessSentinelModule.ensureSentinelEngaged()` starts the single
   non-daemon `jvm-liveness-sentinel` park thread (pins the JVM for the app
   lifetime; invisible to shutdown — it never initiates an exit and only
   `shutdown(0)`/`terminate()`/`System.exit`/`Runtime.halt` end it with the
   JVM), and `MAIN_MODULE_NEVER_TERMINATE_MODE` additionally engages
   `TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` so the operator
   terminal stays workable after `main()`-return (a keep-alive failure logs
   `WARNING` and never fails bootstrap; FAILSAFE gets no proactive
   engagement).
7. `MAIN_MODULE.CORE_AUTO_START` gate — when `false` (explicit opt-out; the default is `true`), remaining
   units are skipped and bootstrap returns success with "Full bootstrap is
   disabled."
8. `buildAdditionalModules` (`vault-module`, `network-module`, `clients-module`).
9. SSL guard: `NETWORK_MODULE_SSL_ENABLED` requires a registered `LxSecretStoreInt`.
10. `loadEnvSecrets()` → build `DEFAULT_HTTP_CLIENT` → build
    `TRUST_EVERY_ONE_HTTP_CLIENT` → conditional early `CUSTOM_HTTP_CLIENT`
    (when `BUILD_CUSTOM_HTTP_CLIENT`, SSL on, and store passwords already
    present) → `loadRemoteSecrets()` → `buildHttpClientsWithResult()` →
    `initNetworkClient()`.
11. `assemblePerfModuleWithResult()` — perf constraints, metrics registry,
    memory manager, GC controller, adaptive engine, coordinator.
12. `registryBootstrap.completeBootstrap()` closes the registry window →
    `setCoreLifecycleStatus(STARTED)` +
    `"<=== L0 CORE LAYER LOGS ENDS HERE ===>"`. On the
    `CORE_AUTO_START=false` exit the same `completeBootstrap()` runs before the
    early success return.

Steps 10–11 detail: see [secrets-management.md](secrets-management.md) and
[http-clients.md](http-clients.md).

## Bootstrap transaction and rollback

`CoreStarterModule.processing()` is a transaction owned by
`BootstrapTransactionModule` (lifecycle-hardening a-03). `begin()` takes a
dedicated-monitor single-flight claim — a concurrent `processing()` call is
rejected with a `WARNING` result and never marks the lifecycle `FAILED` — and
captures pre-bootstrap snapshots of the three module-domain stores (payload
references), the secret store's key set (never values), and the three shared
`HttpClient` refs. Every bootstrap step that starts a side effect outside
those stores records a compensation; on any step failure `failBootstrap()`
runs `rollback()` FIRST — compensations in reverse record order, then the
built-in secret-key diff and `HttpClient` restore — while the a-02 mutation
gate still permits the undo mutations, and only then marks the lifecycle
`FAILED`. The registry bootstrap window close is a phase-guarded
compensation (a no-op success note once the phase is `COMPLETED`/`TERMINATED`).
Per-compensation failures are isolated, aggregated into a
`BootstrapRollbackReport`, and emitted once as a `BOOTSTRAP_ROLLBACK` event —
rollback never masks the original failure, and the claim is released on every
exit so a later sequential bootstrap is never wedged. Documented bound:
secret keys overwritten during bootstrap are not restored (key-set diff only).
`CoreBootstrapModule.start()` adds its own single-flight guard around the
post-core terminal-start tail.

## Usage

```java
import io.github.dp3510.core.core.CoreBootstrapModule;

// minimal — system environment, no terminal
CoreBootstrapModule.builder().start();

// full — app version, env overrides, terminal
CoreBootstrapModule.builder()
    .appVersion("1.4.0")
    .property("MAIN_MODULE_APP_NAME", "my-app")
    .startTerminal(true)
    .build()
    .start();
```

`Builder.property(key, value)` applies `environment.with(key, value)` — an
immutable override tracked by `isOverridden` (see
[environment-and-module-builders.md](environment-and-module-builders.md)).
Upper layers (`L1AppStarter`, `L2AppStarter`) call the same `start()` after
registering their own modules — the `<=== Lx NAME STARTED ===>` banner
convention brackets each layer.

## Lifecycle states

`CoreLifecycleState` (`lifecycle/`): `NOT_STARTED` → `BASIC_STARTED` →
`STARTED`, with `FAILED`, `SHUTTING_DOWN`, `TERMINATED` as the exit paths.
`CoreLifecycleStatus` is an immutable snapshot (state + message +
`ZonedDateTime`) replaced on every transition via
`ModuleManager.setCoreLifecycleStatus`; `$ rtm-stats` and
`CoreRuntimeStatus.capture()` expose it.

`setCoreLifecycleStatus` validates transitions (audit F45): the progress
states are forward-only (`NOT_STARTED` < `BASIC_STARTED` < `STARTED`),
`FAILED` is reachable from any pre-terminal state and latches with no
outgoing transitions (a `FAILED` → `STARTED` bootstrap retry is rejected),
`SHUTTING_DOWN` is reachable from any pre-terminal state and leads only to
`TERMINATED`, and `TERMINATED` latches the same way. A rejected transition
logs an error and leaves the stored status untouched; a same-state write on
a non-terminal state is an idempotent re-mark.

Do not confuse this with `LifecycleControllerModule`
(`execution/LifecycleControllerModule.java`) — that is the **per-run**
execution state machine (`ExecutionLifecycleState`: REGISTERED → READY →
RUNNING, with STOP_REQUESTED → STOPPING → STOPPED as the cooperative stop
path and COMPLETED/FAILED/ABANDONED as the terminal outcomes — `ABANDONED`
means "declared terminal while the worker may still run") created per
workload/task run, not a ModuleManager module.

## Shutdown

`ShutdownControllerModule.shutdown(status)` / `terminate()` / `stop()`
(`terminate()` is the named intentional-terminate bypass — `$ terminate` and
`stop()` route through it; it and `shutdown(0)` skip survivable-mode flag
verification entirely):

- A static latch guarantees the sequence runs **exactly once**: concurrent
  callers get an "already in progress" `WARNING` result, later callers get the
  stored result.
- Step order (each isolated — one step's failure never skips the rest or the
  JVM exit): drain execution workloads (`EXECUTION_MODULE_SHUTDOWN_DRAIN_MS`,
  default `5000` ms, quiet typed fetch so shutdown never lazily builds the
  engine) → **teardown walk** (registry-driven `stop()` on every registered
  `LxTeardownInt`/`LxStoppableInt` module — APP before CORE_INFRA,
  `teardownOrder()` ascending, LIFO within a class, EXTERNAL audit-only) →
  **registry freeze** (Area-3 slot: registry mutations denied, reads stay
  live) → `LxPerformanceMonitorInt.stop()` → `LxPerfModuleInt.stop()` →
  `FileLoggingControllerModule.stop()` → `SHUTDOWN_HANDLER.shutdown(status)`.
- `SHUTDOWN_HANDLER` defaults to `System.exit(status)`;
  `setShutdownHandler(...)` lets embedders substitute (tests, app servers);
  `resetToDefault()` is test support.
- `TERMINATED` is reported regardless of step failures; `WARNING` step results
  are expected-but-unusual and do not fail the sequence.

## Configuration

| Variable / knob | Default | Since | Notes |
|-----------------|---------|-------|-------|
| `MAIN_MODULE_CORE_AUTO_START` | `true` | 2.0 | `false` stops bootstrap after `BASIC_STARTED` — full module/secret/client build is skipped. Parsed in `builders/env/modules/MainModuleBuilder.java`. |
| `MAIN_MODULE_APP_NAME` | `"not-set"` | 2.0 | Display name in status output. |
| `MAIN_MODULE_IS_APP_ACTIVE` | `false` | 2.0 | Initial app-activity flag; the watchdog propagates later changes. |
| `MAIN_MODULE_FAILSAFE_MODE` | `false` | 2.0 | On core bootstrap failure, engages the non-daemon terminal keep-alive for operator access; also suppresses `status != 0` shutdowns while the bootstrap window is open (see Behavior notes); either survivable flag engages the `jvm-liveness-sentinel` JVM pin at bootstrap. Re-read from the environment at failure and shutdown-call time by `CoreBootstrapModule`/`ShutdownControllerModule`. |
| `MAIN_MODULE_NEVER_TERMINATE_MODE` | `false` | 2.0 | Suppresses every `ShutdownControllerModule.shutdown(status != 0)` for the app lifetime — no latch claim, no teardown, no `System.exit`; engages the `jvm-liveness-sentinel` pin **and** the non-daemon terminal keep-alive at bootstrap so the app stays alive and workable after `main()`-return; `terminate()`/`shutdown(0)` is never suppressed. Read at bootstrap and shutdown-call time. |
| `CORE_DEFAULT_PRESET_FALLBACK` | `false` | 2.0 | On a failed module build in the core groups, `ModuleBuilderControllerModule` falls back to the builder's `LxBuildableInt.buildDefaultPreset()` factory default (WARNING-logged); no exclusions. |
| `EXECUTION_MODULE_SHUTDOWN_DRAIN_MS` | `5000` | 2.0 | Shutdown drain budget (see [network-request-sender.md](network-request-sender.md) for the module table). |

`CoreVersion` reads `core-version.properties` (Maven-filtered) with `"unknown"`
fallback; `ModuleManager.getAppVersion()` is the *application* version set via
`CoreStarterModule`/`CoreBootstrapModule.appVersion` — the two are distinct.

## Behavior notes

- `processing()` returns `ProcessingResult<Boolean>`; on any step failure the
  lifecycle is `FAILED` and the bootstrap progress bar completes failed.
- `CoreBootstrapModule.start()` returns the starter's result; when
  `startTerminal` is true it additionally requires a non-null `TerminalModule`
  and calls `terminal.start()`.
- Bootstrap-failure failsafe (`MAIN_MODULE_FAILSAFE_MODE`, default `false`):
  on **any** core bootstrap failure — both the `CoreStarterModule` error-result
  path and the `CoreBootstrapModule` exception path — `start()` first calls
  `tryFailsafeTerminalKeepAlive`, which re-reads the flag from the environment
  at failure time (so it still applies when `MainModule` itself failed to
  build) and delegates to the shared
  `TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` helper (see
  [bootstrap/TerminalKeepAliveModule.md](bootstrap/TerminalKeepAliveModule.md)).
  When `true`, the `TERMINAL` module is initialized **non-daemon** — or an
  existing inactive terminal is upgraded to non-daemon **in place**, preserving
  its command registry — and started regardless of the `startTerminal` flag, a
  `WARNING` is logged, and the **original failure `ProcessingResult` is
  returned unchanged** — the core lifecycle stays `FAILED` but the operator
  keeps a fully workable terminal because the non-daemon input loop pins JVM
  exit. Scope: bootstrap failure only; a successful bootstrap is unchanged.
  Limitation: a consumer that calls `System.exit()` directly on the failure
  result still exits the process — suppression covers only shutdowns routed
  through `ShutdownControllerModule`. A terminal failure during failsafe
  activation is logged and swallowed so it never masks the original bootstrap
  failure.
- JVM liveness sentinel (`MAIN_MODULE_FAILSAFE_MODE` or
  `MAIN_MODULE_NEVER_TERMINATE_MODE`, both default `false`): right after
  `BASIC_STARTED` — before the `CORE_AUTO_START` early return, so both the
  `CoreBootstrapModule` and the direct `CoreStarterModule` paths are covered —
  `CoreStarterModule` engages `JvmLivenessSentinelModule.ensureSentinelEngaged()`
  when either flag parses `true` via the null-safe
  `isJvmLivenessFlagEnabled` helper. The sentinel is a single-flight,
  **non-daemon** thread named `jvm-liveness-sentinel` on a ~30 s interruptible
  poll; it exits on interrupt or on `SHUTTING_DOWN`/`TERMINATED` and **never**
  initiates an exit — it is invisible to shutdown, so `shutdown(0)`,
  `terminate()`, `$ g-stop` and `Runtime.halt` are unaffected and every real
  exit kills the thread with the JVM. Flags off or unparsable engage nothing
  (note the asymmetry: an unparsable `MAIN_MODULE_FAILSAFE_MODE` actually fails
  bootstrap earlier — `MainModuleBuilder` parses it strictly — while an
  unparsable `MAIN_MODULE_NEVER_TERMINATE_MODE` falls back to off here).
  `MAIN_MODULE_NEVER_TERMINATE_MODE` additionally engages the non-daemon
  terminal keep-alive at the same point so the operator terminal works after
  `main()`-return; a keep-alive failure logs `WARNING` but never fails
  bootstrap — the sentinel pin still holds the JVM.
- Survivable-mode shutdown suppression (`MAIN_MODULE_FAILSAFE_MODE` +
  `MAIN_MODULE_NEVER_TERMINATE_MODE`, both default `false`):
  `ShutdownControllerModule.shutdown(status)` with `status != 0` is suppressed
  — no latch claim, no lifecycle marks, no teardown, no `SHUTDOWN_HANDLER`, a
  `WARNING` result naming the flag — when `MAIN_MODULE_NEVER_TERMINATE_MODE` is
  on (app lifetime) or when `MAIN_MODULE_FAILSAFE_MODE` is on **and** the
  bootstrap window is still open: `ModuleManager.isKeepAliveTerminalEngaged()`
  or `!ModuleManager.isNormalTerminalSessionEstablished()`. Both markers are
  one-way volatile latches cleared only by `resetForTests()`;
  `KEEP_ALIVE_TERMINAL_ENGAGED` is set by the keep-alive helper before
  `start()` — it is an **engagement latch, not a liveness check**, so under
  NEVER_TERMINATE suppression survives a later keep-alive re-invoke failure —
  and `NORMAL_TERMINAL_SESSION_ESTABLISHED` is set by a real
  `TerminalModule.start()` only for a **non-daemon** session while the
  keep-alive is not engaged — once a normal session exists, failsafe
  suppression is permanently inert, while a survived keep-alive keeps failsafe
  suppression for the session (there is no bootstrap-retry path). Flags are
  read at shutdown-call time through `ModuleManager.getEnvironment()`; every
  suppressed call re-invokes the keep-alive ensure, and suppression requires
  its success **except** that an already-engaged keep-alive keeps
  NEVER_TERMINATE suppressing even when the fresh ensure fails (FAILSAFE still
  requires a fresh success on every suppressed call). Intentional termination
  is never suppressed: `terminate()` — the named bypass used by `$ terminate`
  and `stop()` — and `shutdown(0)` (`GracefulStop` and other external callers)
  both skip flag verification entirely and run the full sequence.
- Default-preset fallback (`CORE_DEFAULT_PRESET_FALLBACK`, default `false`):
  inside `buildBasicModules`/`buildAdditionalModules`, a failed `builder.build()`
  triggers `builder.buildDefaultPreset()` — all twelve env builders override it
  with an empty-environment rebuild (`ARE_SET=true` factory defaults). The
  original failure keeps its `ERROR` logs; the fallback logs a `WARNING` naming
  the module key, and there are **no exclusions** — a `main-module` fallback
  produces `CORE_AUTO_START=false` (explicit opt-out), so bootstrap "succeeds" with Phase 2
  skipped. Preset-unavailable builders (e.g. the HTTP client builders, which
  inherit the interface default) keep the original failure. Scope: L0 core
  groups only — upper-layer (`L1`/`L2`) module builds bypass the controller.
- `CoreRuntimeStatus` (`$ rtm-stats`) captures an immutable operational
  snapshot: lifecycle state, module availability flags, secret **key names**
  (never values), typed/keyed module counts, `OUT_OF_MEMORY_DETECTED`.
- `ModuleManager.isOutOfMemoryDetected()` is a one-way volatile flag set by
  `RuntimeDegradedModeModule` on the first caught `OutOfMemoryError` — shed
  guards stay active for the rest of the JVM lifetime. `setOutOfMemoryDetected`
  is mark-only (audit F44): `false` writes are ignored so the flag cannot be
  cleared in-process; only the test-scoped `resetForTests()` /
  `resetOutOfMemoryDetectedForTests()` reset it.

## Diagrams

Core lifecycle state machine (`lifecycle/CoreLifecycleState.java`; transitions
are written by `ModuleManager.setCoreLifecycleStatus` during bootstrap and by
`ShutdownControllerModule` during shutdown):

```mermaid
stateDiagram-v2
    [*] --> NOT_STARTED
    NOT_STARTED --> BASIC_STARTED : basic modules + file logging up
    BASIC_STARTED --> STARTED : CORE_AUTO_START full bootstrap up
    NOT_STARTED --> FAILED : bootstrap step failure
    BASIC_STARTED --> FAILED : bootstrap step failure
    STARTED --> FAILED : bootstrap step failure
    NOT_STARTED --> SHUTTING_DOWN : ShutdownControllerModule.shutdown
    BASIC_STARTED --> SHUTTING_DOWN : ShutdownControllerModule.shutdown
    STARTED --> SHUTTING_DOWN : ShutdownControllerModule.shutdown
    SHUTTING_DOWN --> TERMINATED : sequence ran to completion
    note right of FAILED : terminal latch — no outgoing transitions
    note right of TERMINATED : terminal latch — no outgoing transitions
```

`FAILED` is set on any bootstrap step failure together with a failed
`completeFailed()` progress session; `TERMINATED` is reported regardless of
individual shutdown step failures.

Shutdown sequence (`lifecycle/ShutdownControllerModule.java` — the static latch
makes it run exactly once per JVM; concurrent callers get an in-progress
`WARNING`, later callers get the stored result):

```mermaid
flowchart TD
    A["shutdown(status) evaluates survivable-mode suppression first"] -->|"status != 0 and suppressed"| S["return WARNING — latch, markers and teardown untouched"]
    A -->|"status == 0 or not suppressed"| B["claims the once-only latch, marks SHUTTING_DOWN"]
    B --> C["drainExecutionWorkloads: STOP_REQUESTED, cooperative cancel, bounded await EXECUTION_MODULE_SHUTDOWN_DRAIN_MS (5000 ms default), interrupt escalation, pool shutdown"]
    C --> D["teardown walk: TeardownWalkModule stops every registered LxTeardownInt/LxStoppableInt — APP before CORE_INFRA, teardownOrder asc, LIFO, EXTERNAL audit-only"]
    D --> E["registry freeze: registry mutations denied, reads stay live (Area-3 slot)"]
    E --> F["LxPerformanceMonitorInt.stop"]
    F --> G["LxPerfModuleInt.stop (perf summaries still flush to file logging)"]
    G --> H["FileLoggingControllerModule.stop"]
    H --> I["SHUTDOWN_HANDLER.shutdown(status) — default System.exit, replaceable via setShutdownHandler"]
    I --> J["mark TERMINATED + store result for re-entry callers"]
    C -.->|step failure isolated| D
    D -.->|step failure isolated| E
    E -.->|step failure isolated| F
    F -.->|step failure isolated| G
    G -.->|step failure isolated| H
    H -.->|step failure isolated| I
```

## lifecycle-hardening (Areas 4-5) — shutdown teardown & lifecycle contract

- **Teardown ownership model.** `LxTeardownInt` (`interfaces/lifecycle/`)
  extends `LxStoppableInt` with `teardownOwnership()` (`TeardownOwnership`:
  `APP`, `CORE_INFRA`, `EXTERNAL`) and `teardownOrder()` (default `0`). The
  teardown walk stops `APP` candidates first, then `CORE_INFRA` — consumers
  release their holds on infrastructure while it is still alive —
  `teardownOrder()` ascending and reverse registration (LIFO) within a class.
  `EXTERNAL` modules are audit-logged but never invoked. A `LxStoppableInt`
  that never migrated defaults to `CORE_INFRA`/`0` with a one-time WARNING.
- **`stop()` is now contractual.** `LxStoppableInt.stop()` MUST be idempotent,
  re-entrant (concurrent and post-failure calls included), and MUST NOT block
  indefinitely — the walk invokes it on every registered stoppable module,
  including consumer `LxStoppableInt`s, on non-exiting shutdowns. Custom
  `ShutdownHandler` hosts therefore actually release resources now.
- **What teardown releases** (previously surviving for the JVM lifetime): the
  HTTP body-reader executor (`HTTP_BODY_READER_SHUTDOWN_DRAIN_MS`, default
  `5000`), token and secret-store `char[]` copies (in-place wipes), the
  app-activity subscription, the execution JVM shutdown hook and abandon
  watchdog, open terminal-progress sessions, execution metrics series,
  terminal/liveness threads, and log-sink async writers. **Surviving by
  design:** module registries (the freeze denies mutations, it does not clear),
  `CoreLifecycleStatus`/`APP_VERSION`/`OUT_OF_MEMORY_DETECTED`/keep-alive
  latches, and the bounded abandoned-run audit registry.
- **`ABANDONED` lifecycle/outcome vocabulary.** Force-finalized runs (abandon
  watchdog, shutdown drain exceeded, dispatch escape) record `ABANDONED` —
  "declared terminal while the worker may still run" — reachable from
  REGISTERED/READY/RUNNING/STOP_REQUESTED/STOPPING and itself terminal.
  `WorkloadStateSnapshot` gained `cancelRequestedAtNanos`/
  `cancelAcknowledgedAtNanos`/`lastCheckpointLocation` (BC break for direct
  constructor callers); `fetchWorkloadStates()` exposes the requested /
  acknowledged / still-cancelling split, and
  `LxExecutionManagerInt.fetchAbandonedRuns()` (new default method, empty
  list) exposes the bounded audit bounded by
  `EXECUTION_MODULE_ABANDONED_RUNS_MAX`. See
  [execution/multi-task-and-cancellation.md](execution/multi-task-and-cancellation.md)
  and [execution/observability.md](execution/observability.md).

## Related

- [bootstrap/CoreBootstrapModule.md](bootstrap/CoreBootstrapModule.md),
  [bootstrap/CoreStarterModule.md](bootstrap/CoreStarterModule.md),
  [bootstrap/JvmLivenessSentinelModule.md](bootstrap/JvmLivenessSentinelModule.md),
  [bootstrap/TerminalKeepAliveModule.md](bootstrap/TerminalKeepAliveModule.md),
  [bootstrap/CoreRuntimeStatus.md](bootstrap/CoreRuntimeStatus.md),
  [bootstrap/CoreLifecycleStatus.md](bootstrap/CoreLifecycleStatus.md),
  [bootstrap/LifecycleControllerModule.md](bootstrap/LifecycleControllerModule.md)
  (note: that page covers the *execution* lifecycle controller)
- [module-registry.md](module-registry.md), [secrets-management.md](secrets-management.md),
  [http-clients.md](http-clients.md), [environment-and-module-builders.md](environment-and-module-builders.md)
- [architecture/README.md](../architecture/README.md) (boot phases),
  [guides/getting-started.md](../guides/getting-started.md)

---

**Last verified:** 2.0.0 — 2026-12-23
