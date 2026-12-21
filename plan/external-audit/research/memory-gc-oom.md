# memory-gc-oom — external-audit verification research (claims F–I)

## 1. Mandate and scope

Verify external-audit claims about the memory subsystem of `DP-3510/core`
(~2.0.0-beta): §5.1 memory accounting (F), §5.2 GC controller (G), §5.3 OOM
behavior (H), §5.4 resource lifecycle (I). Evidence base: all Java sources
under `core/src/main/java`, perf package `modules/perf/`, execution package,
terminal package, `PerformanceTuningModule` defaults, `ModuleBuilderControllerModule`
wiring. Repo root: `/home/main/Projects/Repositories/own/sdks/core`; paths below
are relative to `core/src/main/java/io/github/dp3510/core/` unless noted.

## 2. Module wiring (context for all claims)

- Assembly: `builders/ModuleBuilderControllerModule.java:145–188` registers
  `PerfMetricsRegistryModule` (LxPerfMetricsInt), `MemoryManagerModule`
  (LxMemoryManagementInt), `GcControllerModule` (LxGcMonitoringInt),
  `AdaptivePolicyEngineModule` (LxAdaptivePolicyInt), then creates
  `PerfCoordinatorModule` and calls `start()`.
- Lifecycle: `modules/perf/PerfCoordinatorModule.java:101–170` — engines start
  in order metrics → memory → gc → adaptive, stop in reverse. Gated by flags:
  PERF_WORKLOAD_METRICS_ENABLED (default ON), memory always ON,
  PERF_GC_MONITOR_ENABLED (default ON), PERF_ADAPTIVE_ENABLED (default OFF)
  (`modules/PerformanceTuningModule.java:78–86`, defaults at lines 75–83).
- Daemons: `perf-metrics-registry`, `perf-memory-manager`,
  `perf-gc-controller`, `perf-adaptive-engine` — all single-thread daemon
  `ScheduledExecutorService`s; `stop()` calls `shutdown()` only, never
  `awaitTermination` (e.g. `MemoryManagerModule.java:159–161`,
  `GcControllerModule.java:161–163`, `PerfMetricsRegistryModule.java:199–200`).
- `requestCleanup` executes `System.gc()` itself on an allowed verdict —
  `modules/perf/MemoryManagerModule.java:325`. `$ gc` terminal command calls
  `System.gc()` unconditionally — `terminal/available_commands/main/GcCommand.java:24`.

## 3. CLAIM F — memory accounting (§5.1)

**Verdict: POTENTIAL RISK overall; one CONFIRMED unbounded-retention defect
deferred to Claim I.**

Confirmed facts:

- Allocation accounting is advisory by design and documented as such:
  `MemoryScopeRegistry.java:14–17` brackets
  `com.sun.management.ThreadMXBean.getThreadAllocatedBytes` deltas per scope;
  deltas are allocation, not live-heap retention; `-1` marks unsupported
  counters (`MemoryScopeRegistry.java:224–232`,
  `ThreadAllocationProbeModule.java:97–112`).
- Counter correctness/concurrency: all scope mutations under `REGISTRY_LOCK`
  (`MemoryScopeRegistry.java:76–97,119–135`); duplicate `beginScope` rejected
  (line 99–100); unknown/already-closed `endScope` rejected (122–124);
  `openScopeCount` decremented only on successful close (132). Only positive
  deltas accumulate (228–229). ProcessingResults built outside the lock
  (class doc line 21). Consistent — no defect found.
- Scope removal: **there is no removal API**. `SCOPES` is a `LinkedHashMap`
  (line 38) and `ScopeSample`s persist forever by design ("kept per scopeId
  across repeated begin/end cycles", lines 17–19). With the engine's unique
  per-run keys (`ExecutionMetricsRegistryModule.taskScopeKey(runId, taskRunId)`,
  used at `execution/ExecutionTaskLogSupport.java:270–285`), if scopes are
  ever wired this map grows unboundedly → retained-memory defect
  (see Claim I leak list).
- **Currently dormant (untracked allocations):** no production code calls
  `LxMemoryManagementInt.beginScope/endScope` or `registerTempResource`.
  Grep for `.beginScope(`/`.endScope(`/`.registerTempResource(` across the
  repo hits only tests, `PerfMetricsFacade.java:191/207` and
  `MemoryManagerModule.java:233/244/362` themselves. The engine emits
  scope events only to the metrics series
  (`ExecutionTaskLogSupport.java:80–81,124–126`) — memory-scope allocation
  attribution and temp-resource tracking are dead surface in this version.
  Verdict: NOT A DEFECT for accounting correctness, but the audit's
  "untracked allocations" concern is CONFIRMED — everything is untracked.
- Tracking overhead: two MXBean calls per scope begin/end — negligible.
  The sampler tick (`MemoryManagerModule.sampleTick`, 401–435) allocates a
  `MemorySample` + per-pool lists every 5 s — small, bounded.
- `PerfMetricsRegistryModule.SERIES` map: `closeScope` explicitly keeps the
  series (line 434: "its series stays queryable until unregistered"); only
  `unregisterWorkloadProfile` (254–262) removes entries. Scope keys are
  unique per task run → **unbounded growth** (see Claim I).

## 4. CLAIM G — GC controller (§5.2)

**Verdict: mostly NOT A DEFECT; one CONFIRMED TOCTOU in rate limiting;
documented gaps are honest.**

- Module is verdict-only: `evaluateGcRequest` returns allow/deny
  (`GcControllerModule.java:193–257`); the *caller* runs `System.gc()`
  (`MemoryManagerModule.java:324–325`). Policy order: config gates →
  DisableExplicitGC → cooldown → max-per-window → automatic triggers
  (lines 204–240). Manual requests skip trigger check (238–240).
- Rate limits exist: `PERF_GC_REQUEST_COOLDOWN_MS` (default 60 000) and
  `PERF_GC_REQUEST_MAX_PER_WINDOW` (default 3; window = max(60 s,
  PERF_MONITOR_INTERVAL_MS×60)) — `PerformanceTuningModule.java:82–83`,
  `GcControllerModule.java:302–311`.
- **CONFIRMED DEFECT (TOCTOU):** the window-size check
  (`GcControllerModule.java:230–235`) and the `addLast` recording
  (242–244) are two *separate* `synchronized (POLICY_LOCK)` blocks.
  Concurrent `evaluateGcRequest` callers can both observe size < max and
  both be allowed — exceeding max-per-window and bypassing cooldown
  (cooldown read/write is also lock-free, lines 216–218/246). Requests are
  rate-limited, but not strictly. Severity: low–moderate (verdicts only;
  the consumer also gates).
- Excessive requests from adaptive policies: N/A — `AdaptivePolicyEngine`
  emits only CONCURRENCY/BATCH_SIZE directives
  (`AdaptivePolicyEngine.java:227–284`), never GC requests. PRESSURE-driven
  cleanup fires once per NORMAL→CRITICAL escalation
  (`MemoryManagerModule.java:424–430`), each evaluation still subject to
  the GC rate limits. No unbounded GC flood possible by design.
- Pressure vs exhaustion: pressure machine uses heap-used % vs max,
  non-heap committed, direct buffers, allocation rate
  (`MemoryPressureMachine.java:143–181`); CRITICAL = heap% only
  (line 110–115). Observed pressure ≠ actual exhaustion — correctly
  separated; OOM itself is never detected (see Claim H).
- Heap vs committed vs RSS: `MemorySample` carries heap used/committed/max,
  non-heap used/committed, direct buffers
  (`MemoryCaptureModule.java:78–137`). **No process RSS metric exists
  anywhere** — CONFIRMED gap (potential risk for container OOM-kill
  scenarios; JVM heap% can look fine while RSS kills the process).
- GC ops measurable: yes — `GcMonitorModule` MXBean counters + bounded
  notification ring with pause/reclaimed estimates
  (`GcMonitorModule.java:155–250,273–340`); bounded ring
  (HISTORY_CAPACITY, lines 325–330).
- Unsupported GC: `-XX:+DisableExplicitGC` detection via RuntimeMXBean args
  (`MemoryManagerModule.java:591–619`) — agents/diagnostic-command
  mechanisms explicitly documented as undetected (lines 586–590). Honest,
  not a defect.
- Interference with JVM: `System.gc()` only inside `requestCleanup` on an
  allowed verdict and `$ gc` operator override (documented
  `docs/2.0.0/performance/gc-control.md:65,74`). Explicit GC OFF by
  default (PERF_EXPLICIT_GC_ENABLED=false,
  `PerformanceTuningModule.java:75`). Appropriate.

## 5. CLAIM H — OOM behavior (§5.3) — HIGH PRIORITY

**Verdict: POTENTIAL RISK (systemic). There is NO OOM-specific handling
anywhere — and no degraded mode.**

### Inventory of every Error/Throwable catch site

`OutOfMemoryError` is never caught by name; no `catch (…Error)` in
`src/main`. Sites that *do* intercept Errors via `catch (Throwable)`:

| File:line | Context | Behavior on OOM |
|---|---|---|
| `execution/ExecutionTaskProcessorAdapter.java:113,139,175,199,212` | task dispatch wrapper | OOM → `ProcessingResult.error(EXCEPTION,…,t)` — allocates message/result inside OOM handling; task marked failed; JVM not quarantined |
| `execution/TaskRunExecutionSupport.java:68,89,161,248` | slot runner, counter, dispatch-fail | `finally` consumes the slot counter (72–73,165–166) — counters ARE restored even on Error; reporting allocates |
| `execution/ExecutionWorkerPoolModule.java:419` | worker thread body | Throwable recorded, permit released in `finally` (422–424); worker loop survives an OOM |
| `tools/progress/TerminalProgressModule.java:602,936,949` | progress render loops | error reported; render thread continues |
| `terminal/tools/TerminalProgressCommandAdapter.java:158` | progress task thread | taskFailed=true; reporting allocates |

Per audit sub-questions:

- **Does recovery allocate?** Every Throwable catch calls
  `ProcessingResult.error(status, msg, throwable)` which allocates the
  result object, message strings, and log emission — e.g.
  `ExecutionWorkerPoolModule.java:419–421`. Under true heap exhaustion the
  *report itself* can throw OOM inside the catch → silent thread death.
  CONFIRMED weakness (by construction — there is no pre-allocated
  emergency path).
- **Terminal commands after OOM:** the terminal loop catches only
  `Exception` — `terminal/TerminalModule.java:326–345` (`catch (Exception e)`
  at 342). An Error thrown by a command (e.g. `$ gc` OOMs in
  `GcCommand.processing`, whose own catch is `Exception`-only at line 48)
  propagates out of `processing()` → **terminal thread dies, commands no
  longer accepted**. CONFIRMED DEFECT for "can app continue accepting
  terminal commands": NO.
- **Controlled degraded state:** none exists. No memory reserve, no OOM
  flag, no quarantine. An OOM'd task reports FAILED and the pool keeps
  running — arguably reasonable, but not a designed degraded state.
  POTENTIAL RISK.
- **Partially initialized objects/counters:** task-run slot counters are
  restored via `finally` (`TaskRunExecutionSupport.java:71–73`,
  `ExecutionWorkerPoolModule.java:422–424`) — good. Memory scopes: open
  scopes would stay open on Error (no auto-close; moot today since
  `beginScope` is never called in production). Temp resources: OOM inside
  `sweepTempResources` mid-releaser leaves remaining entries un-released
  (outer catch `Exception` at `TempResourceRegistry.java:207` doesn't even
  catch the Error — the sweep aborts, lock released; entries already
  removed stay removed — partially consistent).
- **Cleanup after OOM remains possible:** yes — `requestCleanup` /
  sweeps are state-independent, and PRESSURE cleanup triggers on
  heap% breach (which a real OOM would cross) — `MemoryManagerModule.java:429–430`.

## 6. CLAIM I — resource lifecycle (§5.4)

**Verdict: POTENTIAL RISK; concrete items below.**

Confirmed clean:
- HTTP body stream: `HttpResponseBodyReaderModule.run()` closes in
  `finally` (lines 61–63,66–77); stall path closes + interrupts the
  reader thread (`NetworkRequestSenderModule.java:650–656`); interrupt
  path closes (667). Daemon reader threads (639).
- `stty` process: `destroyForcibly()` on 5 s timeout
  (`SttyCommandExecutorModule.java:77–80`); stream read after exit (83).
- Worker pool: `shutdown` → `awaitTermination` → `shutdownNow` escalation
  (`ExecutionWorkerPoolModule.java:237–245`).
- GC notification listener: unregistered on `stop()`
  (`GcControllerModule.java:159`).
- Secrets: `SecretManagerModule` uses `char[]`, wipes on remove/clear and
  on `use`/`useAndClear` copies (lines 97–99,123–125,146–151,172–178);
  `VaultServerAdapterModule.java:99–102` wipes after fetch. No leak.
- Locks: consistent "ProcessingResult outside monitor" discipline
  (T-0002) across registries.

Concrete weaknesses / leaks:

1. **Unbounded `MemoryScopeRegistry.SCOPES`** — no removal API
   (`MemoryScopeRegistry.java:27,38`; no `remove`/`clear`). Currently
   dormant (no production beginScope), but a designed leak once wired.
   POTENTIAL RISK.
2. **Unbounded `PerfMetricsRegistryModule.SERIES`** — `closeScope` keeps
   the series (line 434); removal only via `unregisterWorkloadProfile`
   (254–262), which matches by workloadId, not per task-run scopeKey.
   Every `taskScopeKey(runId, taskRunId)` series accumulates forever →
   **CONFIRMED DEFECT (slow heap leak)** — `PerfMetricsRegistryModule.java:81,412–434`,
   keys from `ExecutionTaskLogSupport.java:270–285`.
3. **`InterruptibleInputStreamModule.SHARED_STATES`** — static
   `IdentityHashMap` keyed by InputStream
   (`terminal/tools/InterruptibleInputStreamModule.java:29`); entries are
   added per wrapped stream — verify removal on close; if never removed,
   retained streams = leak (POTENTIAL RISK, needs close() audit).
4. **Scheduler `shutdown()` without `awaitTermination`** in all perf
   module `stop()`s and `PerformanceMonitorModule.java:317` — in-flight
   ticks can race post-stop state; daemon threads so JVM exit is safe.
   Minor.
5. Temp files: no `createTempFile`/`deleteOnExit` usage found in
   `src/main` — no temp-file leak surface (TempResourceRegistry only
   tracks caller-owned runnables).
6. Sockets: no raw `Socket` usage; all HTTP via `java.net.http.HttpClient`
   (no explicit close needed). Buffered bodies replace stream with
   `ByteArrayInputStream` (`NetworkRequestSenderModule.java:618`).

## 7. Confirmed defects (summary)

1. **GC rate-limit TOCTOU** — `GcControllerModule.java:230–246`: check and
   record under separate `POLICY_LOCK` acquisitions; concurrent evaluators
   can exceed max-per-window / bypass cooldown.
2. **Unbounded SERIES map growth** — `PerfMetricsRegistryModule.java:412–434`:
   closed scopes never removed; unique per-taskRun keys → slow heap leak.
3. **Terminal dies on Error** — `TerminalModule.java:342` catches only
   `Exception`; an OOM from any command ends the command loop.
4. **No OOM path exists** — no OutOfMemoryError catch, no degraded state;
   every `catch (Throwable)` allocates during the OOM it is reporting.

## 8. Potential weaknesses (not defects)

- No process-RSS metric — JVM heap% can't see container OOM-kill pressure.
- DisableExplicitGC detection is flag-only (documented limitation).
- Scope-registry and temp-resource surfaces are dormant — no production
  callers (untracked allocations confirmed by construction).
- `System.gc()` unconditional via `$ gc` — documented operator override.
- Releaser that throws Error mid-sweep leaves remaining temp resources
  un-released (`TempResourceRegistry.java:194–201` catches Exception only
  per entry; the Error aborts the loop — entries already removed are gone).

## 9. Sources inspected

- `modules/perf/MemoryManagerModule.java` (all 620 lines)
- `modules/perf/GcControllerModule.java`, `GcMonitorModule.java`,
  `MemoryCaptureModule.java`, `MemoryPressureMachine.java`,
  `MemoryScopeRegistry.java`, `TempResourceRegistry.java`,
  `AdaptivePolicyEngine.java`, `AdaptivePolicyEngineModule.java`,
  `PerfCoordinatorModule.java`, `PerfMetricsFacade.java`,
  `PerfMetricsRegistryModule.java`, `PerfMetricsPersistenceModule.java` (grep),
  `ThreadAllocationProbeModule.java`
- `modules/PerformanceTuningModule.java` (defaults)
- `builders/ModuleBuilderControllerModule.java:140–219`
- `execution/ExecutionTaskProcessorAdapter.java`,
  `TaskRunExecutionSupport.java`, `ExecutionWorkerPoolModule.java`,
  `ExecutionTaskLogSupport.java`
- `terminal/TerminalModule.java`, `terminal/available_commands/main/GcCommand.java`,
  `terminal/tools/{SttyCommandExecutorModule,TerminalProgressCommandAdapter}.java`
- `tools/network/{NetworkRequestSenderModule,HttpResponseBodyReaderModule}.java`,
  `secrets/SecretManagerModule.java`, `tools/adapters/VaultServerAdapterModule.java`
- `docs/2.0.0/performance/{gc-control,memory-management,metrics-and-persistence}.md`
- Repo-wide greps: `OutOfMemoryError`, `catch (Throwable`, `catch (…Error`,
  `System.gc`, `.beginScope(`/`.endScope(`/`.registerTempResource(`,
  stream/socket/executor/temp-file patterns.
