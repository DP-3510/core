# Logging & audit contracts

**Source:** `io.github.dp3510.core.interfaces.logging`
**Audience:** logging/audit integrators, sink implementers
**Built-in implementations:** `LogOutputModule` (`LxLoggerInt`),
`ConsoleLogSinkModule` / `FileLogSinkModule` / `AsyncFileLogSinkModule`
(`LxLogSinkInt`), `LogFileReaderModule`, `LogLineParserModule`,
`LogAuditTargetResolverModule`, `LogAuditStatisticsModule`, and the
universal log-event pipeline — `LogEventGeneratorModule`
(`LxLogEventGeneratorInt`), `LogEventProcessorModule`
(`LxLogProcessorInt`), `LogEventRouterModule` (`LxLogRouterInt`) wired
through `LogEventPipelineModule` (`LxLogInterceptorInt` is consumer-implemented,
registered on the pipeline).

## `LxLoggerInt`

```java
public interface LxLoggerInt {
    public void print(String output, boolean errorStream);
    public void print(String output, boolean errorStream, ProcessingResult.LogStatus logStatus);
    public void print(String output, boolean errorStream, ProcessingResult.LogStatus logStatus, boolean consoleOutput);
    public void printCommandOutput(String output);
    public void printStreamFailure(String message);
    public void setSink(LxLogSinkInt sink);
    public void resetSink();
    public void setFileSink(LxLogSinkInt sink);
    public void clearFileSink(LxLogSinkInt sink);
}
```

Console/file log facade implemented by `LogOutputModule`. `print` routes a
line to stdout or stderr (`errorStream`) with an optional `LogStatus` badge;
`consoleOutput=false` suppresses the console echo while still hitting sinks.
`setSink`/`resetSink` manage the primary sink; `setFileSink`/`clearFileSink`
manage an additional file sink independently (used when file logging is
rebuilt). This is the sink every `ProcessingResult` log line flows through.

## `LxLogSinkInt`

```java
public interface LxLogSinkInt {
    public void print(String output, boolean errorStream);
    public default void print(String output, boolean errorStream, ProcessingResult.LogStatus logStatus) {
        print(output, errorStream);
    }
}
```

Minimal sink contract — one `print` is enough; the `LogStatus` overload has a
default so simple sinks keep compiling. Implemented by the console/file/async
sink modules.

**Blocking contract (lifecycle-hardening c-04):** sinks invoked from
lock-held dispatch paths (notably `OUTPUT_LOCK` inside `LogOutputModule`)
SHOULD NOT block indefinitely — prefer a bounded-time enqueue onto an
internal queue drained by a dedicated writer (the `Async*` wrappers:
`AsyncFileLogSinkModule`, `AsyncLogRouteDispatcher`,
`BoundedConsoleLogSinkModule`). Route sinks registered through
`LxLogRouterInt.registerRoute` are dispatched OFF `OUTPUT_LOCK` on a shared
daemon writer when `RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED` is on, so
their `print` implementations SHOULD still complete in bounded time but are
no longer on the logging lock path; ordering relative to the built-in
console/file channels is best-effort, not serialized.

## `LxLogFileReaderInt`

```java
public interface LxLogFileReaderInt {
    public ProcessingResult<Integer> processing(Path file, LxLogAuditVisitorInt visitor);
}
```

Streams a log file line-by-line into a visitor; returns the number of lines
visited. Implemented by `LogFileReaderModule`; used by the `$ log-audit`
command path.

## `LxLogLineParserInt`

```java
public interface LxLogLineParserInt {
    public ProcessingResult<LogEntry> processing(String line);
}
```

Parses one raw log line into a `LogEntry` (timestamp, status, message).
Implemented by `LogLineParserModule`; lines that fail to parse are routed to
`LxLogAuditVisitorInt.visitUnparsable`.

## `LxLogAuditVisitorInt`

```java
public interface LxLogAuditVisitorInt {
    public ProcessingResult<Boolean> visit(LogEntry entry);
    public default ProcessingResult<Boolean> visitUnparsable(String line) {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Unparsable line visited.", Boolean.TRUE);
    }
}
```

Consumer callback for the audit reader — implement `visit` to collect/aggregate
entries; `visitUnparsable` has a default so visitors only override it when
they care about malformed lines.

## `LxLogAuditTargetResolverInt`

```java
public interface LxLogAuditTargetResolverInt {
    public ProcessingResult<Path> resolveRunDirectory(FileLoggingControllerModule fileLoggingController, FileLoggingModule module);
    public ProcessingResult<List<Path>> selectLogFiles(Path runDirectory, FileLoggingModule module);
    public ProcessingResult<List<LogAuditSessionInfo>> listAuditableSessions(Path baseDirectory);
    public ProcessingResult<List<Path>> listDateSessionDirectories(Path appSessionDir);
    public ProcessingResult<Path> resolveDateSessionDirectory(Path appSessionDir, FileLoggingControllerModule fileLoggingController);
}
```

Resolves *which* log files an audit run should read: run directory → log file
list → app-session/date-session directory browsing with per-session audit
statistics, newest first. Implemented by `LogAuditTargetResolverModule`; used
by `LogsAuditCommand`.

## `LxLogEventGeneratorInt`

```java
public interface LxLogEventGeneratorInt {
    public <T> ProcessingResult<LogEvent<T>> generate(
        LogStatus logStatus, Boolean success, String message,
        String callerContext, T data, String stackTrace, boolean dataOutput);
}
```

Generation stage of the universal log-event pipeline
(`io.github.dp3510.core.tools.debugging.LogEvent`): turns raw log input into a
structured, unformatted `LogEvent`. Generators never format output and never
write to sinks — emission is the router's job. A `null` `logStatus` derives
the severity from `success`; an error `ProcessingResult` reports rejected
input without failing the producing operation. Implemented by
`LogEventGeneratorModule`.

## `LxLogInterceptorInt`

```java
public interface LxLogInterceptorInt {
    public String getInterceptorId();
    public ProcessingResult<LogEvent<?>> intercept(LogEvent<?> event);
}
```

Interception stage — the pipeline's suppression point. Interceptors run as an
ordered chain in registration order; a success result continues the (possibly
replaced/enriched) event downstream, an error result **drops** the event
before processing/routing. `getInterceptorId()` is a kebab-case diagnostics
key, not an ordering mechanism. **Consumer-implemented**: register instances
on `LogEventPipelineModule.registerInterceptor` for audit, capture,
enrichment, sampling, or suppression.

## `LxLogProcessorInt`

```java
public interface LxLogProcessorInt {
    public ProcessingResult<LogEvent<?>> process(LogEvent<?> event);
}
```

Processing stage — receives the intercepted event and returns the event to
route (same or enriched instance); an error result suppresses the event with
the reason attached. Implemented by `LogEventProcessorModule`.

## `LxLogRouterInt`

```java
public interface LxLogRouterInt {
    public ProcessingResult<Boolean> registerRoute(String routeKey, LxLogSinkInt sink);
    public ProcessingResult<Boolean> unregisterRoute(String routeKey);
    public ProcessingResult<Boolean> route(LogEvent<?> event);
}
```

Routing stage — the terminal stage that emits events to named `LxLogSinkInt`
routes. `registerRoute`/`unregisterRoute` manage the route table;
`route(LogEvent)` fans the event out to its registered sinks. Implemented by
`LogEventRouterModule`; the whole generate → intercept → process → route
sequence is driven by `LogEventPipelineModule.emit`/`emitRaw`.

**Async dispatch (c-04):** route registrations are owned by
`AsyncLogRouteDispatcher` — one shared daemon writer drains per-route bounded
sub-queues (capacity `RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY`, default
1024), preserving per-sink FIFO; registrations are capped at
`RUNTIME_RESILIENCE_LOG_MAX_ROUTES` (default 32) with excess rejected and
counted. Overflow applies the per-category `LxLogOverflowPolicyInt` (see
below). `RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED=false` restores
synchronous dispatch — still off `OUTPUT_LOCK` — as the documented
ordering/debug escape hatch.

## Async overflow & saturation (c-04)

```java
public interface LxLogOverflowPolicyInt {
    public String getPolicyId();
    public <T extends LogQueueEntryInt> LogEnqueueOutcome tryEnqueue(
        BlockingQueue<T> queue, T entry, long timeoutMillis);
    public LogOverflowAction onOverflow(LogEventCategory category, int queueSize);
}
```

Per-category overflow contract behind every bounded async log queue
(`AsyncFileLogSinkModule`, `AsyncLogRouteDispatcher`,
`BoundedConsoleLogSinkModule`). `tryEnqueue` MUST complete within
`timeoutMillis` (`<= 0` = fail-fast single offer) — it is never called under
`OUTPUT_LOCK` with an unbounded wait; that block-forever path is the removed
defect. Supporting types in the same package:

- `LogOverflowPolicyResolverInt` — maps `LogEventCategory` → policy;
  `LogOverflowPolicies.DEFAULT_RESOLVER` is the built-in mapping
  (`CORE → bounded-offer`, everything else → `evict-oldest-then-bounded-offer`).
  L1/L2 substitute their own resolver via the sink constructor.
- `LogQueueEntryInt` — minimal entry surface (`getCategory()` + close-marker
  protection) the eviction scan honors.
- `LogEnqueueOutcome` — `ENQUEUED` / `DROPPED_EVICTED` (accepted after
  evicting an older entry; the evicted entry counts as a policy drop) /
  `DROPPED_POLICY` (bounded wait expired or fail-fast drop; counted).
- `LogOverflowAction` — `EVICT_ROUTINE_ENTRY` / `BOUNDED_OFFER` / `DROP`.

```java
public interface LxLogSaturationMetricsInt {
    public long getEnqueuedTotal();
    public long getWrittenTotal();
    public long getDroppedCoreTimeout();
    public long getDroppedRoutineEvicted();
    public long getDroppedRoutineTimeout();
    public long getRouteSinkFailures();
    public long getRouteSinkTimeboxedDrops();
    public long getConsoleDrops();
    public long getConsoleSinkFailures();
    public LogSaturationSnapshot snapshot();
}
```

ONE shared counter set for the whole async logging pipeline — the async file
sink, console sink and route dispatcher all aggregate into the same
`LogSaturationMetrics` (`LogOutputModule.getLogSaturationMetrics()`). The
plain-`long` `LogSaturationSnapshot` is also surfaced read-only through
`CoreRuntimeStatus.LOG_SATURATION_*` and the `$ res-stats` log-saturation
section; `LogSaturationSnapshot.deltaSince(...)` gives per-interval deltas.
Drop reports are throttled to at most one human-readable line per kind per
`RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS` (default 60000) — the
counters carry the truth, never a per-drop flood.

`LogEvent` gained copy-on-write `withMessage(String)` /
`withStackTrace(String)` (c-06): pipeline stages that rewrite content — the
built-in `SecretRedactionInterceptor` — return a new event preserving every
other field, so the original event is never mutated.

---

**Last verified:** 2.0.0 — 2026-12-23
