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

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
