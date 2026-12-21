# Hard known-issues closure — user-requested fixes for the KEEP-documented seven

User decision 2026-12-16 (2nd round): the seven items the closure assessment
(`research/known-issues-closure-assessment.md`) marked KEEP-documented are now
**FIX targets**: D3, D4, D5, D6, D13, D15, D16. This section designs concrete
fixes against the CURRENT working tree, which contains in-flight uncommitted
ki-* changes (ClientsModule fallback flags, TaskRun outcome CAS,
`ModuleManager.resetForTests`, lifecycle `SHUTTING_DOWN`/`TERMINATED` +
shutdown re-entry guard, retry knobs in `NetworkRequestSenderModule`,
`CoreStarterModule.validateSeededModules`, japicmp in `core/pom.xml`).

Step ids continue the ki-* sequence: **ki-09..ki-15** map to
D3, D4, D5, D6, D13, D15, D16 respectively.

## Track/state map for D6 (verified against current source)

Three divergent state tracks exist today:

- **T1 — authoritative lifecycle controllers.** `LifecycleControllerModule`
  instances with a validated transition table
  (`execution/LifecycleControllerModule.java:26-39`). One per workload run
  (`ExecutionManagerModule.java:273-276`, held on
  `ActiveWorkloadRun.lifecycle`) and one per task run
  (`ExecutionManagerModule.java:354-356`, held on
  `ActiveWorkloadRun.taskLifecycles`, registered at `:415`). Consumer truth is
  `LxExecutionManagerInt.fetchWorkloadStates()`
  (`ExecutionManagerModule.java:613-629` → `WorkloadStateSnapshot`) plus
  `LifecycleListenerInt` callbacks.
- **T2 — volatile mirror fields.** `WorkloadRun.state`
  (`models/WorkloadRun.java:24,51-52`) and `TaskRun.state`
  (`models/TaskRun.java:22,57-58`) with public setters. Writers:
  `TaskRunExecutionSupport.java:198` (RUNNING), `:401-403` (terminal mirror),
  `TaskRun.trySetTerminalOutcome` (`models/TaskRun.java:106`),
  `ExecutionManagerModule.java:861` and `:1146`. No production reader of
  `getState()` on these models was found — only tests
  (`ExecutionStrategyAndSchedulersTest`, `TaskRunExecutionSupportTerminalOutcomeTest`).
- **T3 — scheduler bookkeeping projection.**
  `ExecutionSchedulerModule.taskRunStates`/`taskRunWorkloads`/`scheduledRuns`
  (`ExecutionSchedulerModule.java:42-44`) of type `TaskRunState` — a *different
  enum* than `ExecutionLifecycleState` (`models/TaskRunState.java`). Driven by
  `SchedulerBookkeepingListener` (`:437-476`) plus the explicit
  `markTaskRunRunning`/`markTaskRunFinished` SPI (`:141-195`). Read only via
  `ExecutionSchedulerInt.fetchTaskRunState`/`fetchWorkloadStates`
  (`spi/ExecutionSchedulerInt.java:33-50`) — **zero production callers**;
  only tests exercise them.

## Step ki-09 — Emit `onWorkloadFinished` on shutdown force-finalize and admission rejection (D3)

- id: ki-09
- stage: implementation
- title: Notify workload-finished listeners on force-finalize instead of claim-without-notify
- goal: Every built workload run reaches exactly one consumer
  `onWorkloadFinished`; today the shutdown force-finalize and the
  never-admitted discard paths claim the notification slot *without firing*.
- root cause: `ExecutionManagerModule.forceFinalizeRun`
  (`core/src/main/java/io/github/dp3510/core/execution/ExecutionManagerModule.java:893-898`)
  calls `run.tryClaimFinishedNotification()` and discards the result — the
  comment cites "EXE-11 review finding 2"
  (`plan/execution-management/reviews/exe-11-review.md:55`). The original
  rationale is **stale**: finding 2 warned that `fireWorkloadFinished` had no
  finalized guard so a notify could double-fire when stragglers drain. That
  guard now exists — `tryClaimFinishedNotification` is the shared exactly-once
  CAS used by `TaskRunExecutionSupport.fireWorkloadFinished`
  (`TaskRunExecutionSupport.java:355`) and
  `ExecutionManagerModule.notifyWorkloadFinishedListeners` (`:1180`), and the
  in-flight ki-02 work claims every per-task terminal slot inside
  `forceFinalizeRun` (`:906-943`), so stragglers exit early at
  `TaskRunExecutionSupport.java:59` and can never re-notify.
- spec:
  - `forceFinalizeRun`: delete the claim-without-notify at `:893-898`. Keep
    the per-task `tryClaimTerminalNotification` claims (`:906-913`) and the
    per-task `trySetTerminalOutcome(FAILED, …, "shutdown-drain-exceeded")`
    loop (`:931-943`). After that loop, call
    `notifyWorkloadFinishedListeners(run, result)` with the
    `aggregateWorkloadResult(run, WorkloadOutcome.FAILED, "shutdown-drain-exceeded")`
    already built at `:915` (null outcomes aggregate as failed, so the
    snapshot is identical whether computed before or after the outcome
    claims — keep the existing call site to minimize diff, or move it after
    the loop for readability; implementer choice).
  - `notifyWorkloadFinishedListeners` already performs
    `run.tryClaimFinishedNotification()` then fires every listener
    (`:1180-1196`). `RunAggregationListener.onWorkloadFinished`
    (`:1787-1821`) will hit its `finalized` CAS — already claimed at `:888` —
    and return after `setWorkloadResult`, so no double cleanup and the
    completion latch still counts down in its `finally` (idempotent with the
    explicit `countDown` at `:951`).
  - **Same fix in `discardUnadmittedRun`** (`:1065-1067`): replace the
    claim-without-notify with `notifyWorkloadFinishedListeners(run, result)`
    after `aggregateWorkloadResult` (`:1074`). Rationale: this path already
    attached consumer listeners at `:418` before the admission CAS, so a
    ceiling-rejected or dispatch-escaped run currently leaves listeners
    waiting forever — inconsistent with `failRunBeforeDispatch` (`:804-832`)
    which *does* synthesize exactly one `onWorkloadFinished`. **DECISION
    NEEDED** — see below; recommended: include it (uniform contract "every
    built run notifies exactly once").
  - Do NOT touch `completeEmptyRun`/`failRunBeforeDispatch`/normal dispatch —
    they already notify through the same claim.
  - Ordering nit (known, exe-11 finding 6): consumer listeners are invoked
    before `RunAggregationListener` finalizes, so a consumer calling
    `fetchWorkloadStates()` inside `onWorkloadFinished` may see the run still
    tracked — unchanged by this fix; document only.
- backward-compat: behavior change — consumer listeners now receive one
  `onWorkloadFinished(FAILED, "shutdown-drain-exceeded")` (and, if the
  discard path is included, one FAILED result for never-admitted runs).
  Listeners already tolerate arbitrary terminal events; the new events fire
  during shutdown drain / JVM-exit hook, so listener code must already be
  shutdown-safe (per-listener isolation at `:1191-1195` contains throws).
  No API change.
- effort: S (mechanism) / risk: low-medium — listener callbacks now run on
  the shutdown path; mitigated by existing per-listener try/catch and the
  fact `fireWorkloadFinished` already runs listeners on worker threads.
- touches: `execution/ExecutionManagerModule.java` only.
- depends_on: none (ki-02 outcome CAS already in working tree).
- acceptance: force-finalize produces exactly one `onWorkloadFinished`
  (FAILED) per straggler run; a late-draining task emits neither
  `onTaskRunFinished` nor a second `onWorkloadFinished`; ceiling-rejected run
  notifies once (if included); `runWorkloadSync`/`awaitTermination` latches
  still release.
- tests: extend `ExecutionManagerModuleTest` /
  `TaskRunExecutionSupportTerminalOutcomeTest`-style coverage — blocking
  task + `requestGlobalShutdown(0)` → exactly one workload-finished event
  with FAILED outcome; post-finalize straggler completion → no second event;
  (if included) `EXECUTION_MODULE_MAX_WORKLOADS=1` + two runs → second run's
  listeners get exactly one FAILED `onWorkloadFinished`.
- DECISION NEEDED: (a) include `discardUnadmittedRun` notification —
  recommended yes for contract uniformity; (b) confirm emitting listener
  callbacks during JVM-shutdown-hook execution is acceptable (the
  alternative is a config flag `EXECUTION_MODULE_NOTIFY_ON_FORCE_FINALIZE`,
  default on — adds surface for a corner case; not recommended).

## Step ki-10 — OOM degraded mode, minimal viable cut (D4)

- id: ki-10
- stage: implementation
- title: OutOfMemoryError flag, emergency reporting path, and observability shed
- goal: Replace "no OOM handling; the report itself can throw" with a bounded
  degraded mode. Honest scope: a full degraded-state redesign is XL and
  deferred — this step delivers the minimal cut that makes OOM survivable
  and detectable.
- root cause (verified `research/memory-gc-oom.md` §5): no
  `OutOfMemoryError` catch anywhere; every `catch (Throwable)` allocates a
  `ProcessingResult` inside the OOM it reports; hot catch sites:
  `ExecutionWorkerPoolModule.java:419`, `TaskRunExecutionSupport.java:81,105,178,273,429`,
  `ExecutionTaskProcessorAdapter.java:113,139,175,199,212`,
  `TerminalModule.java:342` (already `Throwable` — survives but allocates).
- spec (minimal viable — option b of the three below):
  1. **Degraded flag.** Add `private static volatile boolean OUT_OF_MEMORY_DETECTED`
     + getter/setter to `core/ModuleManager.java` (static volatile field
     pattern already used there; `resetForTests` in-flight must also reset
     it). Set it on the first caught `OutOfMemoryError`.
  2. **Emergency reporter.** Add a static helper — proposed location
     `tools/debugging/ProcessingResult.java` companion or a small
     `tools/debugging/RuntimeDegradedModeModule.java` final class —
     `reportOutOfMemory(String context, OutOfMemoryError error)` that:
     sets the flag, then tries
     `ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "OutOfMemoryError while " + context + ".", error)`
     inside its own `try/catch (Throwable)`; on secondary failure falls
     back to a **preallocated constant** `System.err.println` line (no
     formatting, no allocation beyond the constant). DP-3510 style:
     `ProcessingResult` flow, `LogStatus.EXCEPTION`, message with `[values]`.
  3. **Catch wiring.** Add `catch (OutOfMemoryError oom)` *before* the
     existing `catch (Throwable t)`/`catch (Exception e)` at the inventoried
     hot sites above (worker pool body, task-run support entry points,
     processor adapter dispatch paths, terminal loop). Each calls the
     emergency reporter and continues the existing finally/slot-release
     discipline (already correct — `finally` counter restoration verified
     at `TaskRunExecutionSupport.java:84-89`, `ExecutionWorkerPoolModule.java:422-424`).
  4. **Shed non-essential allocations when degraded.** Cheapest high-value
     shed: early-return guards on the observability hot path —
     `ExecutionTaskLogSupport.emitTaskStarted/emitTaskFinished/emitWorkloadStarted/emitWorkloadFinished`
     (`execution/ExecutionTaskLogSupport.java:59,90,137,151`) and
     `PerfMetricsFacade` record methods check
     `ModuleManager.isOutOfMemoryDetected()` (single volatile read — must
     stay allocation-free and log-free on the hot path; a plain `if` with
     `return`, no `ProcessingResult`). Progress-session creation
     (`startWorkloadProgress`/`startTaskProgress`,
     `ExecutionManagerModule.java:1288-1346`) may also early-return null
     when degraded — implementer option, keep minimal.
  5. **Docs.** `docs/2.0.0/platform-support.md` + `known-issues.md`:
     recommend JVM flags `-XX:+ExitOnOutOfMemoryError` (fail-fast
     alternative) and `-XX:+HeapDumpOnOutOfMemoryError`; document that core
     detects OOM, sheds observability work, and keeps engine counters
     consistent, but cannot guarantee survival under true heap exhaustion.
- backward-compat: additive only — new static accessors on `ModuleManager`,
  new internal helper; no signature changes. Behavior changes only in the
  previously-undefined OOM window (report may now survive; observability may
  skip work after first OOM). `catch (OutOfMemoryError)` before
  `catch (Throwable)` is unobservable except improved reporting.
- effort: **M** for this cut (catch wiring is mechanical across ~6 files;
  shed guards are small). Honest note: the assessment's "L if ever done" / a
  true degraded-mode program (memory reserve, admission freeze, per-module
  shed policies) remains **XL** and is explicitly OUT of this step — record
  as future initiative B-OOM in `sections/03-hardening-backlog.md`.
- risk: medium — volatile flag reads on hot paths must allocate/log nothing;
  catch-ordering must not shadow existing `catch (Throwable)` semantics;
  tests must not rely on OOM actually occurring (use a fake
  `OutOfMemoryError` injected through a seam or direct helper invocation).
- touches: `core/ModuleManager.java`, `tools/debugging/ProcessingResult.java`
  (or new helper class), `execution/{ExecutionWorkerPoolModule,
  TaskRunExecutionSupport,ExecutionTaskProcessorAdapter,ExecutionTaskLogSupport,
  ExecutionManagerModule}.java`, `modules/perf/PerfMetricsFacade.java`,
  `terminal/TerminalModule.java`, `terminal/available_commands/main/GcCommand.java`,
  docs.
- depends_on: **ki-09** (same files — serialize), **ki-11** if both land
  (same ExecutionManagerModule regions are disjoint but serialize anyway).
- acceptance: injected `OutOfMemoryError` through the worker path sets the
  flag, emits exactly one emergency report, counters still release; a second
  OOM does not produce unbounded reporting; shed guards skip emit calls when
  flag set (verify via fake metrics/progress seams); normal-path behavior
  byte-identical.
- tests: unit test the reporter helper directly (success + forced-secondary-
  failure fallback); a test that throws `OutOfMemoryError` from a stub task's
  `processTask` asserts worker survives, flag set, slot released; shed-guard
  test asserting facade no-ops when flag set (reset flag in teardown via
  `resetForTests`).
- DECISION NEEDED: degraded scope — (a) flag+emergency report only [smallest];
  (b) **recommended**: (a) + observability shed guards above; (c) full
  degraded mode — defer to B-OOM initiative. Also: expose the flag on a
  consumer-visible surface (e.g. `CoreRuntimeStatus`/stats command) or keep
  internal-only — recommend internal-only for this cut.

## Step ki-11 — Opt-in abandon deadline for unresponsive cancellations (D5)

- id: ki-11
- stage: implementation
- title: Configurable cancellation abandon timeout force-finalizes stuck runs
- goal: Close the "task that ignores interrupt() runs forever" gap without
  violating exactly-once semantics — via opt-in bounded abandon, not thread
  killing.
- root cause: `requestWorkloadCancellation`
  (`ExecutionManagerModule.java:520-557`) only sets the cooperative token
  flag; `requestGlobalShutdown` (`:560-610`) is the only path that escalates
  (`interruptThreads=true` `:589`) and force-finalizes (`:603`). A
  `processTask` that never checkpoints and ignores interrupts holds its pool
  worker + permit indefinitely outside shutdown.
- hard-cancel feasibility assessment (verified): `Thread.stop()` is forbidden
  (deprecated/unsafe, documented in `known-issues.md` "Command interruption
  is cooperative"); executor-per-task isolation cannot kill a running thread
  either — it only changes which thread leaks. Foreign
  `LxCancellationTokenInt` implementations cannot be tracked at all
  (`TaskRunExecutionSupport.resolveTrackableToken:440-452`). **The only
  honest fix is bounded abandon**: declare the run terminal while the zombie
  worker keeps running detached.
- why abandon is now safe (post ki-02/ki-09): `forceFinalizeRun` claims every
  per-task terminal outcome (`:931-943`) and notification (`:906-913`), so a
  zombie's late completion exits at `TaskRunExecutionSupport.java:59`, its
  `completeTaskRunSlot` → `fireWorkloadFinished` loses the
  `tryClaimFinishedNotification` CAS — exactly-once is preserved. Residual
  hazards to document: zombie holds a pool worker thread + permit until it
  exits (effective ceiling reduced); shared-data strategies
  (`SharedMutableDataStrategyModule`) may see writes after the run is
  declared dead; progress/metrics already finalized.
- spec:
  - New `ExecutionModule` field `EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS`
    (long, default `0` = disabled → bit-identical status quo), wired through
    `builders/env/modules/ExecutionModuleBuilder.java` via `Parse.toLong`,
    full constructor, `ModulesDefaultsTest`-style default test, and a
    `docs/2.0.0/arguments/execution/` page + CHANGELOG.
  - `ActiveWorkloadRun`: record `cancelRequestedAtNanos` (set in
    `requestWorkloadCancellation` `:545-552` area and the shutdown/app-
    deactivation cancel sites `:571-576`, `:718-722` — or only the explicit
    API path; implementer chooses, recommend all cooperative-cancel entry
    points for uniform semantics).
  - Watchdog: ONE lazily-created daemon thread (e.g.
    `execution-abandon-watchdog`, created on first timed cancellation,
    never pinned to JVM exit) polling `activeRuns` every ~100-250 ms; for
    each run with `cancelRequestedAtNanos > 0` and age >
    `ABANDON_TIMEOUT_MS` and `!finalized`, first escalate
    `workloadToken.requestCancellation(reason, true)` (interrupt) if not
    already escalated, then after a short grace call the SAME
    `forceFinalizeRun(activeRun)` used by shutdown (`:884`) — which after
    ki-09 also emits `onWorkloadFinished`. Reuse, do not fork, the
    finalization path.
  - `requestWorkloadCancellation` return contract unchanged (cancellation
    *requested*; abandon is asynchronous). Document in
    `docs/2.0.0/execution/multi-task-and-cancellation.md` + `contracts.md`.
- backward-compat: additive config (default off = no behavior change). When
  enabled: runs can reach terminal FAILED/CANCELLED while their task threads
  still execute — new observable semantics, opt-in only. New env var +
  ExecutionModule ctor param (beta API change accepted; the shorter ctor
  keeps old defaults).
- effort: M / risk: medium — new daemon thread lifecycle, timing edge cases
  (cancel→finish race handled by finalized CAS), zombie-thread documentation
  burden.
- touches: `modules/ExecutionModule.java`,
  `builders/env/modules/ExecutionModuleBuilder.java`,
  `execution/models/ActiveWorkloadRun.java`,
  `execution/ExecutionManagerModule.java`, docs, tests.
- depends_on: **ki-09** (reuses the now-notifying `forceFinalizeRun`).
- acceptance: with timeout=small, a task ignoring interrupts is force-
  finalized within bound; exactly one `onTaskRunFinished`-free terminal +
  one `onWorkloadFinished`; zombie's late completion emits nothing; default
  config shows zero watchdog activity; `requestGlobalShutdown` path
  unchanged.
- tests: deterministic — stub task blocking on a latch ignoring interrupt;
  set abandon timeout ~200 ms; assert run finalized + events; release latch,
  assert no post-finalize events; default-off test asserting no watchdog
  thread created.
- DECISION NEEDED: (a) ship opt-in abandon (recommended) vs keep
  documented-only; (b) default `0`=off recommended — enabling by default
  changes run-lifetime guarantees; (c) whether abandon should apply to
  FAIL_FAST sibling cancellation too (recommended: yes — same mechanism,
  same token).

## Step ki-12 — Consolidate the three state tracks (D6), staged

- id: ki-12
- stage: implementation
- title: Single-source lifecycle state on run models; scheduler projection formalized
- goal: Remove the divergent volatile `state` mirrors (T2) so
  `WorkloadRun.getState()`/`TaskRun.getState()` derive from the authoritative
  lifecycle controllers (T1); formalize the scheduler bookkeeping (T3) as a
  documented diagnostic projection.
- root cause: see "Track/state map" above — T2 fields have public setters
  and engine writes that can diverge from T1 (e.g. a task lifecycle driven
  to FAILED by `driveLifecycleToTerminal` while `TaskRun.state` was last
  written by `trySetTerminalOutcome` — usually consistent but not guaranteed,
  e.g. force-finalized stragglers never get a listener-driven lifecycle
  transition today); T3 uses a different enum and is only reachable through
  SPI methods with no production callers.
- spec — **stage 1 (ki-12a, required)**:
  - `models/TaskRun.java` + `models/WorkloadRun.java`: add
    `private volatile LifecycleControllerInt lifecycle` +
    `bindLifecycle(LifecycleControllerInt)` + `getLifecycle()` (engine-
    internal binding; keep existing constructors source-compatible).
  - Wire bindings in `ExecutionManagerModule.runWorkload`: task lifecycle
    controllers already exist at `:354-356` before `TaskRun` creation at
    `:376` → `taskRun.bindLifecycle(taskLifecycle)`; workload lifecycle is
    created at `:273-276` *after* `WorkloadRun` at `:272` → either reorder
    creation or `run.bindLifecycle(lifecycle)` after `:276`.
  - `getState()` derives: `lifecycle != null ? lifecycle.getState() :
    <outcome-mapped terminal or REGISTERED>`. Delete the `state` field and
    `setState` from both models.
  - Replace every `setState` writer with lifecycle driving:
    - `TaskRunExecutionSupport.java:198` `taskRun.setState(RUNNING)` →
      `taskRun.getLifecycle().transition(RUNNING, "task-running")`
      (best-effort, ignore failure — READY→RUNNING is legal; unbound
      instances skip).
    - `trySetTerminalOutcome` (`models/TaskRun.java:96-111`): drop the
      `state` write — terminal state is owned by the lifecycle/outcome.
    - `TaskRunExecutionSupport.java:401-403` and
      `ExecutionManagerModule.java:861,1146` `run.setState(...)`: delete —
      every terminal path already drives the workload lifecycle
      (`RunAggregationListener.onWorkloadFinished:1799`,
      `failRunBeforeDispatch:814`, `forceFinalizeRun:918`,
      `completeEmptyRun` via listener).
    - **Gap to close**: `forceFinalizeRun` drives the workload lifecycle
      (`:918`) but NOT per-task lifecycles — straggler task lifecycles would
      stay RUNNING forever while `TaskRun.getState()` now reports them.
      Add a loop using `activeRun.fetchTaskLifecycle(taskRunId)` +
      `driveLifecycleToTerminal(..., FAILED, "shutdown-drain-exceeded")`
      alongside the outcome-claim loop (`:931-943`). Same for
      `discardUnadmittedRun` (`:1074-1083` region).
  - Unbound instances (tests constructing bare `TaskRun`/`WorkloadRun`):
    `getState()` falls back to outcome-derived terminal state or
    `REGISTERED`; update affected tests to bind a `LifecycleControllerModule`
    where they assert live states.
- spec — **stage 2 (ki-12b, DECISION NEEDED)**: scheduler projection.
  Option (i) **recommended**: keep `taskRunStates` bookkeeping as the live
  QUEUED/RUNNING projection, document `ExecutionSchedulerInt.fetch*/mark*`
  as diagnostic-only (may lag; authoritative = `fetchWorkloadStates()` +
  listener events), and rely on the `onWorkloadFinished` fold
  (`ExecutionSchedulerModule.java:466-473`) — which now always fires thanks
  to ki-09 — to terminate stragglers. Option (ii): remove the four SPI
  methods + `TaskRunState` + listener entirely (bigger break, dead surface).
  Option (iii): rewire `fetchTaskRunState` to derive terminal states from
  bound `TaskRun`s (requires storing taskRun refs — more churn).
- spec — **stage 3**: docs — `docs/2.0.0/execution/contracts.md`,
  `components/ExecutionSchedulerModule.md`, `known-issues.md`: state the
  single authoritative track and demote the other two explicitly.
- backward-compat: **breaking (beta-accepted)** — `setState` removed from
  both public model classes; `getState()` semantics change from
  write-mirror to lifecycle-derived (values become *more* correct); any
  external code constructing these engine-internal models and calling
  `setState` breaks at compile time (japicmp will flag — expected).
  `ExecutionSchedulerInt` unchanged under option (i).
- effort: stage1 **M** (many touch points, race subtleties around lifecycle
  transitions from worker threads), stage2 **S**, docs **S** / risk: medium —
  lifecycle transition table legality must be respected on every new drive
  site; `driveLifecycleToTerminal` is best-effort and already used for this.
- touches: `execution/models/{TaskRun,WorkloadRun}.java`,
  `execution/{TaskRunExecutionSupport,ExecutionManagerModule,
  ExecutionSchedulerModule}.java`, `execution/spi/ExecutionSchedulerInt.java`
  (javadoc only under option i), tests, docs.
- depends_on: **ki-09** (per-task force-finalize lifecycle drive composes
  with the new notify; same file).
- acceptance: no `setState` remains on run models; `getState()` on a bound
  run equals its `LifecycleControllerModule` state at every observable
  point including force-finalize; scheduler `fetchWorkloadStates` still
  returns consistent terminal states after force-finalize; full execution
  test package green.
- tests: update `ExecutionStrategyAndSchedulersTest` /
  `TaskRunExecutionSupportTerminalOutcomeTest` for bound lifecycles; new
  test asserting `taskRun.getState()` tracks the task lifecycle through
  RUNNING→terminal and that force-finalized stragglers report FAILED via
  `getState()`; scheduler projection test post-force-finalize shows
  TERMINATED fold.
- DECISION NEEDED: stage-2 option (i)/(ii)/(iii) — recommend (i);
  whether removing `setState` entirely (recommended) vs keeping a
  deprecated-free internal escape hatch.

## Step ki-13 — Secret-hygiene residual fixes + precise escape documentation (D13)

- id: ki-13
- stage: implementation
- title: Drop retained Vault JSON, redact Vault path in request logs, document unavoidable String escapes
- goal: Fix the two *achievable* leaks; precisely document the JVM-impossible
  ones.
- root cause (verified current source):
  - `NetworkSecretsLoaderModule.dataNode` is an **instance field**
    (`loaders/remote/secrets/NetworkSecretsLoaderModule.java:19,102`) holding
    the entire Vault `/data/data` JSON — every secret in the mount — for the
    loader's lifetime.
  - `NetworkRequestSenderModule` logs `sanitizeUri(uri)`
    (`tools/network/NetworkRequestSenderModule.java:280,725-762`) which
    **keeps the path**; the Vault request path embeds the secret-store
    coordinate (`VAULT_ADDR + "/v1/" + secretPath`,
    `tools/adapters/VaultServerAdapterModule.java:71-72`), so the Vault
    layout path reaches INFO logs on every fetch. The token itself is a
    header — verified NOT in the URI — and error messages at
    `VaultServerAdapterModule.java:84,88` echo only status codes: clean.
  - Unavoidable escapes (verified): `SslSetterModule.java:42,49`
    `new String(char[])` → Spring `Ssl.setKeyStorePassword(String)`
    (String-only API); `VaultServerAdapterModule.java:72,78`
    `new String(...)` → `URI`/`HttpRequest.header` (String-only APIs);
    Jackson `asString()` at `NetworkSecretsLoaderModule.java:116`;
    `System.getenv` Strings via `EnvironmentModule`/`Parse.toCharArray:48`.
    Immutable Strings cannot be cleared — JVM limit, not a bug.
- spec:
  1. `NetworkSecretsLoaderModule`: make `dataNode` a local variable —
     `readResponse(JsonNode)` returns the node (or pass it to `putSecrets`
     directly); delete the field so no secret-bearing JSON outlives the
     `execute()` call. `requireText` String intermediates are unavoidable;
     keep them method-local.
  2. `NetworkRequestSenderModule`: when the outgoing `HttpRequest` carries
     an `X-Vault-Token` header, `sanitizeUri` output must redact the path
     (e.g. append `"/v1/***"` or drop path entirely) — implement inside the
     sanitize call site (`:280` region) by checking
     `request.headers().firstValue("X-Vault-Token")`; keep scheme/host/port.
     Generic rule, no Vault-specific types leak into the sender.
  3. Docs: expand `docs/2.0.0/known-issues.md` "Secret material in immutable
     strings" + `components/SecretManagerModule.md` — enumerate exactly
     which secrets get `char[]` hygiene (keystore/truststore passwords via
     `CustomHttpClientClientBuilder` wipe at `:113-116`, Vault coordinate
     `char[]`s wiped at `VaultServerAdapterModule.java:99-102`,
     `SecretManagerModule` copy/zero discipline) vs which are uncleanable
     (Spring `Ssl` passwords, `HttpRequest` header/URI Strings, Jackson
     nodes, env Strings) and why.
- backward-compat: no API change; log output changes only for Vault-token
  requests (path redacted) — a deliberate security improvement.
- effort: S / risk: low.
- touches: `loaders/remote/secrets/NetworkSecretsLoaderModule.java`,
  `tools/network/NetworkRequestSenderModule.java`, its test,
  `loaders/remote/secrets/NetworkSecretsLoaderModuleTest.java`, docs.
- depends_on: none (disjoint from ki-* code steps; note in-flight ki-01/ki-04
  edits already present in these files — implementer works on current tree).
- acceptance: `dataNode` field gone; a Vault fetch log line contains no
  secret path; non-Vault requests keep full sanitized path; existing
  `NetworkRequestFailureClassificationTest`/`NetworkSecretsLoaderModuleTest`
  green plus new assertions.
- tests: sender test asserting `X-Vault-Token` request logs redact path;
  loader test asserting no retained JSON (reflection or behavioral — e.g.
  mutate response node post-load, assert stored secrets unaffected);
  builder/parse tests untouched.
- DECISION NEEDED: (a) redact Vault path in logs — recommended yes (cheap);
  alternative keep path (it is a coordinate, not a credential) and only
  document. (b) Whether `requireText` should switch to
  `value.asString()` → immediate `toCharArray` + `Arrays.fill` on a char[]
  intermediary instead of String — marginal gain, Strings still escape via
  Jackson internals; recommended: skip (documented limit).

## Step ki-14 — Async ordered file sink to shrink OUTPUT_LOCK blocking scope (D15)

- id: ki-14
- stage: implementation
- title: Ordered async file-log sink wrapper; OUTPUT_LOCK keeps console only-cost
- goal: Remove blocking file I/O from inside `OUTPUT_LOCK` while preserving
  exact per-sink line ordering and shutdown flush semantics.
- root cause: `LogOutputModule.print`
  (`tools/debugging/LogOutputModule.java:192-206`) holds `OUTPUT_LOCK`
  across `SINK.print` (console) AND `fileSink.print`
  (`FileLogSinkModule.print` → `synchronized(this)` → `BufferedWriter`
  writes + flush-every-10/immediate-flush-for-ERROR-EXCEPTION-SECURITY,
  `FileLogSinkModule.java:55-77,104-106,127-139`). Every log line
  JVM-wide serializes behind disk latency. The lock exists for line
  atomicity and lock-ordering safety (comment `:15-23`); the failure-
  reporter thread (`:107-157`) already handles the recursion case.
- key insight enabling a small fix: `FileLogSinkModule` synchronizes on its
  own monitor and NEVER acquires `OUTPUT_LOCK` while holding it
  (`reportFailure`/`emitDeferredFailure` only queue; the reporter thread
  writes `System.err` lock-free) — so moving file writes off the caller
  thread cannot create an ABBA cycle with current code.
- spec:
  - New class `tools/debugging/AsyncFileLogSinkModule implements LxLogSinkInt,
    AutoCloseable`: wraps a delegate `FileLogSinkModule`.
    - `print(output, errorStream, logStatus)` enqueues an immutable entry
      `(String output, boolean errorStream, LogStatus logStatus)` onto a
      `LinkedBlockingQueue` — called under `OUTPUT_LOCK`, so enqueue order
      == call order == console order.
    - One daemon thread `file-log-writer` (created lazily on first print or
      at construction) drains FIFO and calls `delegate.print(...)` —
      file order identical to today.
    - `close()`: mark closed, drain remaining entries, `delegate.close()` —
      invoked by `FileLoggingControllerModule.stopInternal`
      (`FileLoggingControllerModule.java:468-472`) and
      `closePartiallyStartedResources` (`:515-520`) BEFORE
      `renameRunDirectoryForFinish` — ordering already correct, no change
      needed there beyond the wrapper type.
    - `setModule(FileLoggingModule)` pass-through for `updateModule`
      (`:94-96`).
    - Writer thread: `catch (Throwable)` → `LogOutputModule
      .getInstance().printStreamFailure(...)` and continue — never die
      silently (mirrors existing reporter discipline).
  - `FileLoggingControllerModule.start` (`:134-135`): install
    `new AsyncFileLogSinkModule(new FileLogSinkModule(runDirectory, module))`
    — keep the wrapper reference in `fileLogSink` (field type widened to the
    wrapper or `LxLogSinkInt`+`AutoCloseable`) so `clearFileSink` identity
    check (`LogOutputModule.java:83-85`) and `close()` still work.
  - `LogOutputModule`: **no change** — `fileSink.print` under `OUTPUT_LOCK`
    becomes an O(1) enqueue.
  - Queue bound: **DECISION NEEDED** — recommend bounded
    `LinkedBlockingQueue(8192)` + blocking `put` (backpressure preserves
    today's no-loss semantics; only engages when disk is ~8k lines behind)
    vs unbounded (simpler, memory growth risk under sustained disk stall —
    ironic given D4). Drop-with-report rejected: audit logs must not lose
    lines silently.
- who relies on serialization (verified): every `ProcessingResult`
  construction (`ProcessingResult.java:309`), terminal command output
  (`printCommandOutput:163` — unchanged), file logging itself. Per-sink
  ordering is preserved; console↔file temporal correlation can lag by queue
  depth — acceptable, document.
- backward-compat: no API change (`LxLogSinkInt` impl detail). Observable:
  file writes become asynchronous — a hard JVM kill can lose queued lines
  (BufferedWriter already loses up to `FLUSH_EVERY_LINES`=10 unflushed
  lines today, so the loss window grows but stays bounded-by-design);
  orderly shutdown drains fully.
- effort: M / risk: medium-low — new thread + queue lifecycle; shutdown
  drain ordering is the critical correctness point (covered by existing
  stop-before-rename sequence).
- touches: `tools/debugging/{AsyncFileLogSinkModule (new),
  FileLoggingControllerModule}.java`, `tools/debugging/LogOutputModule.java`
  (comment only, optional), tests, `components/LogOutputModule.md` +
  `components/FileLogging.md` docs.
- depends_on: none.
- acceptance: N concurrent producers → file line order == enqueue order;
  `close()` drains queue before delegate close (assert last lines present
  after stop); writer survives a throwing delegate; `OUTPUT_LOCK` hold time
  no longer includes disk I/O (inspectable: file sink print returns after
  enqueue); existing file-logging tests green.
- tests: new `AsyncFileLogSinkModuleTest` — ordering under concurrency,
  close-drain, failure survival; `FileLoggingControllerModuleTest`-style
  integration asserting session file completeness after `stop()`.
- DECISION NEEDED: queue bound policy (recommend 8192+blocking put);
  whether `printCommandOutput` should also route through the queue (recommend
  no — it writes stdout directly, not the file sink).

## Step ki-15 — Normalize `success(WARNING)` vs `error(WARNING)` (D16)

- id: ki-15
- stage: implementation
- title: Codify the WARNING convention and flip the three genuine outliers
- goal: One predictable rule for `getSuccess()` under `LogStatus.WARNING`.
- root cause: 6 `success(WARNING)` sites vs 143 `error(WARNING)` sites
  (verified by grep). The split is *partly* meaningful but inconsistent
  inside the "target not found / could not complete" family:
  `LifecycleControllerModule.unsubscribe:191`,
  `ExecutionManagerModule` `unregisterWorkload:226`/`addRunListener:698`/
  `fetchActiveRun` cancel `:541` all use `error(WARNING)` for not-found,
  while `AppActivityControllerModule.unsubscribe:146` uses
  `success(WARNING)`+`false` for the same condition.
- convention to codify (docs/2.0.0/conventions/ + ProcessingResult docs):
  `error(WARNING)` = the requested operation was refused, failed, or its
  target does not exist; `success(WARNING)` = the operation reached its
  end-state but the result is degraded/partial/negative — branch on
  `getLogStatus()`/`getData()` when the distinction matters.
- spec — audit of the 6 sites under that rule:
  - `AppActivityControllerModule.java:146` unsubscribe-not-found →
    **FLIP to `error(LogStatus.WARNING, msg, false)`** (keep `data=false`
    payload — `ProcessingResult.error(logStatus, message, data)` overload
    exists at `ProcessingResult.java:165`; test
    `AppActivityControllerModuleTest.java:92` asserts `getData()` false).
  - `TaskLogSessionControllerModule.java:171` "Cannot prepare the task logs
    directory … stays inactive" → start did NOT happen →
    **FLIP to `error(WARNING, msg, false)`**; adjust caller
    `FileLoggingControllerModule.startTaskLogSessionController:404` which
    today sees `getSuccess()=true` and stays silent — after the flip it
    would newly emit its own ERROR line; change the check to
    `!Boolean.TRUE.equals(taskLogStartResult.getData())` to preserve the
    single-report behavior.
  - `ExecutionWorkerPoolModule.java:247` force-stopped with active workers →
    could not drain cleanly → **FLIP to `error(WARNING, msg, false)`**;
    sole caller `ExecutionManagerModule.java:596` ignores the result.
  - KEEP `success(WARNING)`: `ShutdownControllerModule.java:91`
    (in-flight ki-07 code — shutdown end-state is being achieved by the
    in-progress caller; idempotent delegation), `LogsAuditCommand.java:373`
    (partial audit completed, stats in data), `NetworkRequestSenderModule
    .java:612` (log-only retry notice, return discarded).
- backward-compat: `getSuccess()` flips true→false for the three flipped
  calls — consumers branching on success see the corrected semantics
  (beta-accepted); internal caller adjusted to keep single-report logging.
  No signature changes.
- effort: S / risk: low.
- touches: `execution/AppActivityControllerModule.java`,
  `tools/debugging/TaskLogSessionControllerModule.java`,
  `tools/debugging/FileLoggingControllerModule.java`,
  `execution/ExecutionWorkerPoolModule.java`, tests, docs
  (`docs/2.0.0/conventions/` new or existing page + `known-issues.md`).
- depends_on: none. NOTE: `ShutdownControllerModule.java:91` is in-flight
  ki-07 code — do not touch that site; the kept-as-success decision aligns
  with it.
- acceptance: the three sites return `error(WARNING)` with preserved data
  payloads; convention documented; grep shows remaining `success(WARNING)`
  sites each justified by the rule; affected tests updated/green.
- tests: update `AppActivityControllerModuleTest` (`getSuccess()` false +
  `getData()` false on unknown unsubscribe); task-log start test asserting
  error status + caller single-report; pool shutdown test asserting
  WARNING error on forced stop.
- DECISION NEEDED: (a) flip-set {unsubscribe, task-log start, pool
  force-stop} recommended vs flipping all 6 to error (over-normalizes the
  genuinely-successful-degraded cases); (b) whether to also sweep the 143
  `error(WARNING)` sites for misclassified successes — recommend NO
  (out of scope, risky).

## Ordering & waves

- Wave 1 (independent): ki-13 (loaders/adapters/network sender),
  ki-14 (tools/debugging + FileLoggingControllerModule), ki-15 (execution/
  AppActivity + tools/debugging task-log + ExecutionWorkerPoolModule —
  verify no overlap with ki-14's FileLoggingControllerModule hunk: ki-15
  touches `startTaskLogSessionController` ~`:404`, ki-14 touches
  `:134-135`/`:468-472`/`:515-520` — same file, DIFFERENT methods; serialize
  them anyway to be safe → ki-14 then ki-15, or merge-review).
- Wave 2 (serialized on ExecutionManagerModule/execution models):
  ki-09 → ki-11 → ki-12a → ki-10.
- Wave 3: ki-12b + docs pass (ki-12c, ki-13/14/15 doc updates, known-issues.md
  rewrite of the seven entries) after code lands.
- Each step: fresh implementer → independent review → fix-cycle if needed.
  Commit grouping proposal: ki-09+ki-11 (execution terminal semantics);
  ki-12 (state consolidation); ki-13; ki-14; ki-15; ki-10 last (broadest
  catch-site churn) — split further only if diffs entangle.
