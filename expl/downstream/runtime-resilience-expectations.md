# Runtime resilience integration expectations

This note is the ecosystem-expectation contract for applications and upper
framework layers (L1 SDKs, L2 services) consuming the lifecycle-hardening
runtime-resilience surface of `io.github.dp-3510:core` (`2.0.1` published; identical on the
`2.1.0-SNAPSHOT` development line) — the degraded-mode
state model, admission control, the async logging pipeline, the terminal
secret-input lane, and the log redaction pipeline. It complements
[integration-expectations.md](integration-expectations.md); a compilable
skeleton lives at
[consumer-maven/src/main/java/consumer_example/RuntimeResilienceExample.java](../consumer-maven/src/main/java/consumer_example/RuntimeResilienceExample.java).

## Degraded mode — observe and substitute

- Read state through `ModuleManager.getDegradedMode()`
  (`LxDegradedModeInt`, `interfaces/runtime`). `getState()`/`isDegraded()` are
  allocation-free volatile reads — safe on hot paths under heap exhaustion.
  `isDegraded()` is `state != NORMAL`; once the controller module is
  registered it is exactly what `ModuleManager.isOutOfMemoryDetected()`
  derives.
- States: `NORMAL → PRESSURE → EMERGENCY` with epoch-guarded graded recovery
  (`EMERGENCY → PRESSURE → NORMAL`, one level per completed probe streak).
  The heap-probe daemon is the sole AUTOMATIC PRESSURE producer
  (`RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT`, default 85% used);
  `reportMemoryPressure`/`reportOutOfMemory` are the manual producer hooks;
  only `reportOutOfMemory` reaches EMERGENCY. Downward transitions are
  controller-only and refused during `SHUTTING_DOWN`/`TERMINATED`/`FAILED`.
- Substitute an L1/L2 policy via `ModuleManager.replaceModule(
  LxDegradedModeInt.class, impl)` — the seeded default is
  `RuntimeDegradedModeControllerModule`. Upward transitions are
  unauthenticated trusted-JVM hooks; a substitute that wants graded recovery
  must implement (or delegate) the epoch-guarded probe discipline itself.

## Admission control — substitute `LxAdmissionPolicyInt`

- `LxAdmissionPolicyInt` (`interfaces/execution`) is consulted before any
  queue slot, thread, or dispatch is allocated: worker-pool `submit`,
  `runWorkload`, terminal command start, and the command-input lane.
- `evaluate`/`evaluateWithDefer` MUST be allocation-free, never log, never do
  I/O, and never throw into the caller. `AdmissionDecision.ADMIT` is a shared
  singleton; rejections are per-kind `AdmissionRejection` singletons
  (`DEGRADED`, `SHUTTING_DOWN`, `POLICY`, `DEFER_TIMEOUT`, `INTERRUPTED`).
- The seeded `DefaultAdmissionPolicyModule` resolves state live on every
  call: NORMAL admits, PRESSURE bounded-defers up to
  `RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS` (default `0` = reject
  immediately) for non-control-plane work, EMERGENCY rejects non-control-plane
  work, and a non-accepting lifecycle rejects everything. The control-plane
  allowlist (`gc`, `*-stats`, shutdown/help/usage +
  `RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS`) stays reachable.
  `RUNTIME_RESILIENCE_ADMISSION_ENABLED=false` disables the policy entirely.
- Substitute via `ModuleManager.replaceModule(LxAdmissionPolicyInt.class,
  impl)`; the decorator pattern (wrap `ModuleManager.getAdmissionPolicy()`
  before replacing) preserves default behavior. Full contract:
  [../docs/core/execution/admission-control.md(../../docs/core/execution/admission-control.md).

## Custom `LxLogSinkInt` routes under async dispatch

Route sinks are registered through `LxLogRouterInt.registerRoute(routeKey,
sink)` — the router is `LogEventRouterModule`, owned by the
`LogEventPipelineModule` inside `LogOutputModule`. Route-table registration
is exercised through that pipeline-owned router (per-route targeting such as
task-log sessions is router-internal policy); embedders that need a custom
*destination* install a sink via `LogOutputModule.setSink`/`setFileSink`,
and embedders that need to transform events use
`LogOutputModule.registerLogInterceptor`.

Under the c-04 async semantics every route sink MUST honor the
`LxLogSinkInt` non-blocking clause: `print` implementations on the dispatch
path SHOULD complete in bounded time — prefer a bounded-time enqueue onto an
internal queue drained by a dedicated writer. With
`RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED=true` (default), route delivery
runs OFF `OUTPUT_LOCK` on one shared daemon writer with per-route bounded
sub-queues (capacity `RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY`, default
1024; registrations capped at `RUNTIME_RESILIENCE_LOG_MAX_ROUTES`, default
32). Per-sink FIFO is preserved; ordering relative to the built-in
console/file fan-out is best-effort, not serialized.
`RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED=false` restores synchronous
dispatch — still off `OUTPUT_LOCK` — for embedders that need stronger
ordering.

Overflow is per-category through `LxLogOverflowPolicyInt`: CORE-category
entries take a bounded `RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS` offer
(default 250 ms) then a counted drop; ROUTINE entries evict the oldest
non-CORE entry then take a bounded offer. Every drop/rejection is counted in
the shared `LxLogSaturationMetricsInt` (`CoreRuntimeStatus.LOG_SATURATION_*`,
`$ res-stats` log-saturation section). A minimal compliant sink:

```java
public final class AuditTrailSink implements LxLogSinkInt {
    private final ArrayBlockingQueue<String> queue =
        new ArrayBlockingQueue<>(1024);   // bounded — declared residency

    @Override
    public void print(String output, boolean errorStream) {
        // bounded offer only — NEVER block; drop + count on overflow
        if (!queue.offer(output))
            dropped.incrementAndGet();
    }

    @Override
    public void print(String output, boolean errorStream,
                      ProcessingResult.LogStatus logStatus) {
        print(output, errorStream);
    }
}
```

## Secret input lane — `LxSecretInputInt` / `writeSecret`

- Programmatic reads: `ModuleManager.getSecretInput().readSecret(prompt,
  maxLength)` returns an owned `char[]` — wipe it after the last legitimate
  use. `isInteractiveSecretInputAvailable()==false` (piped/non-TTY) means the
  typed line transits as a transient `String` — a documented residual.
- Command authors: return `true` from `LxCommandInt.fetchSecretInputExpected()`
  immediately before blocking on a secret prompt's input read, and override
  `consumeSecretInputExpected()` to clear the pending-secret marker (the
  controller invokes it automatically after a secret line is queued). The
  masked lane collects the answer as `char[]` end-to-end; session capture
  records only a `<secret>` marker.
- `LxCommandInt.fetchInteractiveInput()` must return `true` for any command
  that reads stdin (default `false` since 2.0.0 — unchanged by c-05).
- Cross-scope secret material uses `LxSecretStoreInt.openHandle(key)` →
  `LxSecretHandleInt` (`copyTo` into a caller-owned buffer, `destroy()` when
  done) instead of raw `char[]` aliases — see
  [../docs/core/secret-lifecycle.md(../../docs/core/secret-lifecycle.md).

## Operator surface

`$ res-stats` (`RuntimeResilienceStatsCommand`) prints the live degraded
state, every effective `RUNTIME_RESILIENCE_*` value (with reload semantics),
the memory-reserve held/released state, admission admit/reject counters per
`RejectionKind`, and the log-saturation counters. Knobs are enumerated in
[the runtime-resilience arguments reference](../../docs/2.0.0/arguments/runtime-resilience/);
`RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES` is the only restart-required
knob — the reserve is committed once at bootstrap.
