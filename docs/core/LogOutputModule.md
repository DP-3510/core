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
`FileLogSinkModule`: `print` under the output lock performs a queue enqueue (capacity 8192) that is
drained FIFO by a dedicated daemon writer thread, so blocking file I/O no longer serializes every
log line JVM-wide. Per-sink ordering is preserved — enqueue order equals write order — while
console↔file temporal correlation can lag by the queue depth. When the queue is full the blocking
put applies backpressure to producers; audit lines are never dropped silently — an entry that loses
the race with `close()` is either still written by the draining writer or reported through the
stream-failure channel. `FileLoggingControllerModule.stop()`/`close()` drains the queue before closing the
delegate and renaming the run directory; a hard JVM kill can lose the queued-but-unwritten tail.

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

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
