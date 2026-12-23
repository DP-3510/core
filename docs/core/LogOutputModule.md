# LogOutputModule

`io.github.dp3510.core.tools.debugging.LogOutputModule` — synchronized output boundary used by
`ProcessingResult`.

By default, normal log entries are written to standard output. `ERROR`, `EXCEPTION`, and `SECURITY`
entries are written to standard error. A shared lock prevents partial line interleaving.

Tests and embedding applications can install a sink — the contract is
`LxLogSinkInt` (`io.github.dp3510.core.interfaces.logging`):

```java
LogOutputModule.getInstance().setSink(new LxLogSinkInt() {
    @Override
    public void print(String output, boolean errorStream) {
        // capture or forward the log entry
    }
});
```

Restore the default console sink with `LogOutputModule.getInstance().resetSink()`.

Since 1.5.0 the sink contract also has a default three-argument method receiving the
`ProcessingResult.LogStatus`. Existing two-argument sinks remain compatible. `ProcessingResult` uses
that method so sinks such as `FileLogSinkModule` can route entries by type.

Console output and file output are independent branches of the same synchronized boundary. The
replaceable sink installed through `setSink(...)` is the console/primary sink. `FileLoggingControllerModule`
installs and removes the file sink separately; see [File logging](logging/FileLogging.md).

The installed file sink is `AsyncFileLogSinkModule`, an ordered asynchronous wrapper around
`FileLogSinkModule`: `print` under the output lock performs a bounded-time offer onto a bounded
queue (capacity `RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY`, default 8192) that is drained FIFO by a
dedicated daemon writer thread, so blocking file I/O no longer serializes every log line
JVM-wide. Per-sink ordering is preserved — enqueue order equals write order — while
console↔file temporal correlation can lag by the queue depth. **No enqueue under
`OUTPUT_LOCK` blocks forever** (lifecycle-hardening c-04): overflow is resolved through the
polymorphic `LxLogOverflowPolicyInt` contract — CORE-category entries take a bounded
`RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS` wait then a counted drop, while routine entries
evict the oldest non-CORE entry then take a bounded offer; every drop increments the
`LxLogSaturationMetricsInt` counters and is throttled-reported through the stream-failure
channel. An entry that loses the race with `close()` is either still written by the draining
writer or reported through the stream-failure channel — never dropped silently.
`FileLoggingControllerModule.stop()`/`close()` drains the queue before closing the
delegate and renaming the run directory; a hard JVM kill can lose the queued-but-unwritten tail.

The built-in console sink can likewise be dispatched off `OUTPUT_LOCK`: when
`RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED=true` (default), `BoundedConsoleLogSinkModule`
enqueues each line onto a bounded queue drained by a dedicated daemon writer with the same
drop-oldest overflow policy, so a backpressured terminal pipe can never stall producers.
Custom sinks installed via `setSink(...)` always stay synchronous regardless of this toggle.

User-registered route sinks (`LxLogRouterInt.registerRoute`) dispatch through
`AsyncLogRouteDispatcher` when `RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED=true` (default):
one shared daemon writer plus per-route bounded sub-queues (capacity
`RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY`, default 1024), capped at
`RUNTIME_RESILIENCE_LOG_MAX_ROUTES` registrations. Route delivery happens **off
`OUTPUT_LOCK`** and is unordered relative to the console fan-out — a documented BC note;
setting the toggle to `false` restores synchronous dispatch, still off the lock, for embedders
that need write ordering.

## Saturation counters

Every enqueue/drop/rejection on the log path is counted in the shared
`LxLogSaturationMetricsInt` (`LogSaturationSnapshot` plain-`long` fields, visible via
`CoreRuntimeStatus.LOG_SATURATION_*` and the `$ res-stats` log-saturation section):

| Counter | Meaning |
|---------|---------|
| `ENQUEUED_TOTAL` / `WRITTEN_TOTAL` | entries accepted onto async queues / confirmed written by daemon writers |
| `DROPPED_CORE_TIMEOUT` | CORE-category entries that exhausted the bounded enqueue wait |
| `DROPPED_ROUTINE_EVICTED` | oldest routine entries evicted from the file queue to admit a new line |
| `DROPPED_ROUTINE_TIMEOUT` | routine entries dropped by the final bounded offer or withdrawn after racing `close()` |
| `ROUTE_SINK_FAILURES` | route sink exceptions, rejected registrations (route cap), dispatch failures |
| `ROUTE_SINK_TIMEBOXED_DROPS` | route deliveries dropped by the per-route queue bound or left undrained at teardown |
| `CONSOLE_DROPS` / `CONSOLE_SINK_FAILURES` | async-console queue drops / console writer failures |

`printCommandOutput(String)` is the shared console boundary for non-log terminal command blocks. It
uses the same output lock but never reaches the `FileLogSinkModule` status files, because command output is
an interactive response rather than an operational `ProcessingResult` event. When terminal session
capture is enabled (`FILE_LOGGING_TERMINAL_CAPTURE`, default `true`), the same bytes are still mirrored
into the session log `terminal-session.log` inside the run directory, because the capture wrapper sits
on `System.out`/`System.err` below this boundary; see [File logging](logging/FileLogging.md).

## Event pipeline (2.0.0-beta)

`LogOutputModule` also hosts the log event interception pipeline (ur-11):
`emitEvent(LogEvent)` runs registered `LxLogInterceptorInt` interceptors in registration order,
then the `LogEventProcessorModule` gating stage, then the `LogEventRouterModule` which owns
formatting, error-stream derivation and the built-in console/file fan-out under the same output
lock. `ProcessingResult` construction enters through this path; the flattened `print(...)`
overloads remain for pre-formatted callers. Interceptors can be added/removed at runtime via
`registerLogInterceptor`/`unregisterLogInterceptor`; an interceptor error drops the event and a
processor error suppresses it, while router failures degrade to the stream-failure reporter
without propagating to the producer. Lock order is `OUTPUT_LOCK → ROUTES_LOCK` (the route table
is the only nested acquisition; `ROUTES_LOCK` is a leaf).

**Last verified:** 2.0.0 — 2026-12-23
