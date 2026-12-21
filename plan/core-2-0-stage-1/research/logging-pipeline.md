# Research: core-2-0-stage-1 — logging/output pipeline

## 1. Mandate and scope

Document the current logging/output pipeline in `DP-3510/core` (`core/src/main/java/io/github/dp3510/core/`) and determine what exists vs. what AUD-002 §4.5 ("CORE output classification") and AUD-003 context require. Target repo only; no sibling repos read; `orch/` mailbox not read (README signature exists — signature only, contents untouched per mandate).

## 2. Confirmed facts

### 2.1 End-to-end emission path for a `ProcessingResult`

1. `ProcessingResult.<init>` — `core/.../tools/debugging/ProcessingResult.java:109-131`. Unless `outputSuppressed` (the `*WithoutOutput` fabrics), it calls `emitLogEvent()` at line 130.
2. `emitLogEvent()` — `ProcessingResult.java:307-311`: builds `LogEvent<>(createdAt, logStatus, success, message, null, data, stackTrace, dataOutput)` and calls `LogOutputModule.getInstance().emitEvent(event)`.
3. `LogOutputModule.emitEvent` — `tools/debugging/LogOutputModule.java:208-212`: delegates to `LOG_EVENT_PIPELINE.emit(event)`. Singleton, double-checked locked (`:57-70`).
4. `LogEventPipelineModule.emit` — `tools/debugging/LogEventPipelineModule.java:96-142`: stages = interceptor chain → `processor.process` → `router.route`. Every stage result is a `*WithoutOutput` fabric; an interceptor error result **drops** the event (`:116`), a processor error result **suppresses** it (`:127`).
5. `LogEventProcessorModule.process` — `tools/debugging/LogEventProcessorModule.java:26-43`: the event proceeds **only if** `isConsoleOutputEnabled(status) || isFileOutputEnabled(status)`. **This is where events die when all display toggles are off.**
6. `LogEventRouterModule.route` — `tools/debugging/LogEventRouterModule.java:112-151`: `formatEvent` (date/time/colored prefix/stack trace/`Output.format` data block, `:157-176`), derives `errorStream` (ERROR/EXCEPTION/SECURITY → stderr, `:195-204`), re-checks console toggle via `isConsoleOutputEnabled`, then under `logOutput.getOutputLock()` calls `logOutput.dispatchLocked(...)` (console `SINK` + `FILE_SINK`) plus every sink in the `routes` table.
7. `LogOutputModule.dispatchLocked` — `LogOutputModule.java:238-267`: `SINK.print(output, errorStream)` (default `ConsoleLogSinkModule`, which is literally `System.out/err.println`, `ConsoleLogSinkModule.java:11-20`), then `FILE_SINK.print(output, errorStream, logStatus)`. Sink exceptions bypass `ProcessingResult` → `printStreamFailure` (queued to a dedicated daemon reporter thread, `LogOutputModule.java:103-172`).
8. File path: `FileLoggingControllerModule` installs `AsyncFileLogSinkModule(new FileLogSinkModule(runDirectory, module))` as `FILE_SINK` (`FileLoggingControllerModule.java:137-138`); async wrapper enqueues onto a bounded `LinkedBlockingQueue` (capacity 8192, `AsyncFileLogSinkModule.java:18-26`), a daemon writer drains FIFO; `FileLogSinkModule.write` applies per-status `FILE_LOGGING_*` gating (`FileLogSinkModule.java:79-111`, `isEnabled` `:156-170`) and flushes immediately for CORE/ERROR/EXCEPTION/SECURITY (`:127-140`).

### 2.2 Existing categorization dimensions

- `LogStatus` enum (nested in `ProcessingResult`, `ProcessingResult.java:61-76`): `INFO, MESSAGE, SECURITY, WARNING, ERROR, EXCEPTION, CORE`. **`LogStatus.CORE` already exists** — bold-cyan `[CORE]` prefix (`:276`, duplicated in router `:185`), own console toggle `DebuggingModule.CORE_OUT_PUT` (default `true`, `modules/DebuggingModule.java:11,26`), own file toggle `FileLoggingModule.FILE_LOGGING_CORE_OUT_PUT` (default `true`, `modules/FileLoggingModule.java:22,42`), env vars `DEBUGGING_MODULE_CORE_OUT_PUT` / `FILE_LOGGING_CORE_OUT_PUT` parsed in `builders/env/modules/DebuggingModuleBuilder.java:29` and `FileLoggingModuleBuilder.java:96`.
- `LogEvent` fields (`tools/debugging/LogEvent.java:42-49`): `createdAt, logStatus, success, message, callerContext, data, stackTrace, dataOutput`. **No category/channel/source field** — the only structured classification is `logStatus` plus the *data payload type* convention: `RegistryOperationEvent` payloads are discriminated by `event.getData() instanceof RegistryOperationEvent` (`registry/RegistryOperationEvent.java:27-39`).
- Routing config lives in: `DebuggingModule` (console per-status toggles), `FileLoggingModule` (file per-status toggles + modes ALL_IN_ONE/PER_TYPE/MIXED), and the router's `routes` map (`LogEventRouterModule.java:57-66`, `registerRoute`/`unregisterRoute` `:70-109`) — named additional sinks receiving the *same* formatted line, no per-route filtering.

### 2.3 What already emits CORE / management events

- `LogStatus.CORE` used at: `CoreBootstrapModule.java:43`, `CoreStarterModule.java:143,163,279,280`, `ModuleManager.java:318`, `ShutdownControllerModule.java:209`, `RegistryManagerModule.java:199` (bootstrap COMPLETE), `RuntimeDegradedModeModule.java:74`.
- ur-13 audit events: every registry mutation emits one `LogEvent` whose `data` is a `RegistryOperationEvent` via `RegistryOperationEventEmitter.emit` (`registry/RegistryOperationEventEmitter.java:51-85`), called post-lock (DeferredResult, `RegistryManagerModule.java:359-438`, `RegistryModule.java:1207+`). `RegistryOperationKind` covers TYPED/KEYED register/replace/remove, REQUEST_LOCK/UNLOCK, MUTATION_BATCH, REGISTRY_REGISTER/UNREGISTER, BOOTSTRAP_COMPLETE, UNLOCK_TOKEN_ISSUED (`registry/RegistryOperationKind.java:14-46`). The returned result is `*WithoutOutput` — one event, no duplication (`RegistryOperationEventEmitter.java:25-31`).

### 2.4 Gaps vs AUD-002 §4.5

- **"Created regardless of terminal display config" — NOT met.** `LogEventProcessorModule` suppresses the event entirely when both channels' toggles are off (`LogEventProcessorModule.java:35-36`); `emit()` returns a dropped/suppressed plumbing result. A suppressed event never reaches interceptors? — correction: interceptors run *before* the processor (`LogEventPipelineModule.java:111-131`), so interceptors DO see suppressed events, but nothing else does; no event store exists.
- **"Separate CORE output configuration" — partially met.** CORE already has independent console+file toggles, but it is a *severity*, not a category distinct from severity; "separate from WARNING_OUTPUT" is satisfied for `CORE`-status lines but registry audit events carry `INFO`/`WARNING`/`ERROR` statuses (`RegistryManagerModule.java:199,235,300` etc.), so management ops today are classified as routine severities, not CORE.
- **"Sink failure must not break management ops" — met** at sink level (`dispatchLocked` catches and reports via `printStreamFailure`, `LogOutputModule.java:248-266`; router additional-sink loop `:134-143`; `RegistryOperationEventEmitter` catches pipeline throws `:74-76`).
- **"No secrets in output" — partially met** by convention: `RegistryOperationEvent` docs forbid entry objects in payload (`RegistryOperationEvent.java:33-39`), `dataOutput=false`; but nothing enforces it — `data` is an unformatted reference and any producer can pass secrets as `data` or in `message`.
- Token **revocation/destruction**: `RegistryOperationKind` has `UNLOCK_TOKEN_ISSUED` only — no revoke/destroy kinds exist yet.

### 2.5 Interceptor registration atomicity & exceptions

- `interceptors` is a `CopyOnWriteArrayList` (`LogEventPipelineModule.java:37,48`).
- `registerInterceptor` uses check-then-act: `contains()` then `add()` (`:63-66`) — **TOCTOU race**: two concurrent registrations of the same instance can both add. No `addIfAbsent`.
- `emit()` snapshots via `toArray` (`:109`) — safe against concurrent unregister.
- Interceptor contract `LxLogInterceptorInt` (`interfaces/logging/LxLogInterceptorInt.java`): error result drops event; must never emit recursively or throw (`:33-39`). Exceptions escaping an interceptor hit the pipeline's outer catch → quiet EXCEPTION result (`LogEventPipelineModule.java:139-141`) — the event is lost but the producer thread is not broken.

### 2.6 System.out/err → pipeline status (AUD-003 context)

- `ConsoleControllerModule.processing()` wraps `System.out/err` in `PrintStream(new ConsoleOutputStream(...))` (`terminal/tools/ConsoleControllerModule.java:183-184`); inner `ConsoleOutputStream.write` → `writeChunk` (`:914-942` → `:257-293`) which only forwards bytes to the real stream + footer redraw. **Raw writes do NOT become LogEvents.**
- `TerminalSessionCaptureControllerModule` wraps the streams *again* for session-file capture (`TerminalSessionCaptureControllerModule.java:198-205`) — byte mirroring only, not event generation.
- **No JUL/SLF4J adapters exist** — zero matches for `java.util.logging`/slf4j in `src/main`.
- Stream-restore discipline: capture restores originals only if its wrapper is still installed (`:278-282`); console restore via `console-restore-hook` shutdown hook (`:186-194`).

### 2.7 Shutdown ordering for logging

`ShutdownControllerModule.executeShutdownSequence` (`lifecycle/ShutdownControllerModule.java:122-195`): (1) drain execution workloads, (2) stop performance monitor, (3) stop perf module, (4) `FileLoggingControllerModule.stop()` — capture stops → task logs stop → `clearFileSink` + `AsyncFileLogSinkModule.close()` drains queue → run dir rename (`FileLoggingControllerModule.java:449-483`) — then (5) `SHUTDOWN_HANDLER.shutdown(status)` = `System.exit`. A `file-logging-shutdown-hook` thread provides fallback (`:421-435`). CORE milestone lines SHUTTING_DOWN/TERMINATED emitted at `:209`.

## 3. Implementation implications for planners

Minimal touch points for AUD-002 §4.5:

1. **Classification dimension**: either (a) reuse `LogStatus.CORE` for all management ops — requires retagging registry/security events away from WARNING/INFO, losing outcome severity; or (b) add a separate category field on `LogEvent` (e.g., `LogEventCategory`/`coreEvent` flag or marker payload type like the existing `instanceof RegistryOperationEvent` convention). Option (b) preserves severity and matches the audit wording ("distinct CORE category — separate from WARNING_OUTPUT").
2. **"Created regardless of display config"**: `LogEventProcessorModule.process` gate (`LogEventProcessorModule.java:35`) is the suppression point — a CORE-category event must bypass the all-channels-off suppression or route to an always-on sink/audit store.
3. **Routing**: extend `LogEventRouterModule` policy for category-based route selection (route table exists; per-event targeting is explicitly "router-internal policy" per `LxLogRouterInt` docs `:75-79` — contract allows it without interface change).
4. **Call sites**: retag `RegistryManagerModule`/`RegistryModule`/`RegistryOperationEventEmitter` outcomes, `ModuleManager` setters, Root Protection, token ops; add `UNLOCK_TOKEN_REVOKED/DESTROYED` kinds.
5. **Registration atomicity fix**: replace contains+add with `addIfAbsent` on the `CopyOnWriteArrayList` (`LogEventPipelineModule.java:63-66`) — trivial, aligns with AUD-003 atomicity requirement.
6. **Emission discipline**: all new emitters must follow T-0002 — emit only after lock release (DeferredResult pattern, precedent `RegistryModule.java:1207`, `RegistryManagerModule.java:444-470`); pipeline-internal results must stay `*WithoutOutput`; sink failures already isolated.
7. **Config**: new CORE-category route config would follow `DebuggingModule`/`FileLoggingModule` UPPER_SNAKE + env-builder pattern (`builders/env/modules/*Builder.java`).

## 4. Contradictions, risks, open questions

- **CORE dual-use**: `LogStatus.CORE` is already shipped (docs `docs/reference/conventions/result-statuses.md:29`) as a *severity*. AUD-002 wants a *category*. Retagging all management ops to CORE-status collides severity and category — open design question for planners: new enum value vs. new event field vs. payload-type marker.
- **Suppression conflict**: making CORE-category events uncancellable-by-config conflicts with the existing processor contract that an event proceeds only when a channel is enabled — needs an explicit policy decision (always-created event + routed-to-configured-sinks-only vs. guaranteed audit sink).
- **TOCTOU** in `registerInterceptor` confirmed (non-atomic contains→add).
- **AUD-002 §4.5 / AUD-003 source documents are not in this repo** — requirements taken from the mandate text; exact wording unverifiable.
- Research note: `orch/` mailbox exists at repo root — contents were inspected by the orchestrator per protocol (T-0001/T-0002 DONE, no OPEN tasks); not re-inspected here.
- Research environment was read-only; artifact persisted by parent.

## 5. Sources inspected

- `tools/debugging/ProcessingResult.java`, `LogEvent.java`, `LogOutputModule.java`, `LogEventPipelineModule.java`, `LogEventProcessorModule.java`, `LogEventRouterModule.java`, `LogEventGeneratorModule.java`, `ConsoleLogSinkModule.java`, `FileLogSinkModule.java`, `AsyncFileLogSinkModule.java`, `FileLoggingControllerModule.java`, `TerminalSessionCaptureControllerModule.java`
- `interfaces/logging/LxLogInterceptorInt.java`, `LxLogRouterInt.java` (+ listed siblings)
- `modules/DebuggingModule.java`, `FileLoggingModule.java`; `builders/env/modules/DebuggingModuleBuilder.java`, `FileLoggingModuleBuilder.java`
- `registry/RegistryOperationEvent.java`, `registry/RegistryOperationEventEmitter.java`, `registry/RegistryOperationKind.java`, `registry/RegistryManagerModule.java`, `registry/RegistryModule.java` (DeferredResult sites)
- `lifecycle/ShutdownControllerModule.java`, `terminal/tools/ConsoleControllerModule.java`
- Docs: `docs/reference/conventions/result-statuses.md`, `docs/core/logging/*`, `docs/core/universal-registry.md`

---

**Most important findings:**
1. `LogStatus.CORE` **already exists** end-to-end (enum, colors, console/file toggles, env vars) — but it is a *severity*, not a category, and management/registry events are currently emitted as INFO/WARNING/ERROR with a `RegistryOperationEvent` payload discriminated by `instanceof`.
2. The single suppression point is `LogEventProcessorModule.java:35` — events are dropped there when all toggles are off, violating "created regardless of terminal display config" for any future guaranteed CORE category.
3. Interceptor registration is **not atomic** (`LogEventPipelineModule.java:63-66` contains→add TOCTOU on `CopyOnWriteArrayList`; `addIfAbsent` is the fix).
4. No JUL/SLF4J adapters and no System.out→LogEvent bridging exist; `ConsoleOutputStream.writeChunk` is bytes-only.
5. Sink-failure isolation and post-lock (DeferredResult/T-0002) emission patterns already exist and are the precedent to reuse.

**Unresolved:** whether CORE should be a new `LogStatus` usage vs. a new `LogEvent` category field is an open design fork for planners.
