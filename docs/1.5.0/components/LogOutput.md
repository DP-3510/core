# LogOutput

`io.github.dp3510.core.tools.debugging.LogOutput` — synchronized output boundary used by
`ProcessingResult`.

By default, normal log entries are written to standard output. `ERROR`, `EXCEPTION`, and `SECURITY`
entries are written to standard error. A shared lock prevents partial line interleaving.

Tests and embedding applications can install a sink:

```java
LogOutput.setSink(new LogOutput.Sink() {
    @Override
    public void print(String output, boolean errorStream) {
        // capture or forward the log entry
    }
});
```

Restore process streams with `LogOutput.resetSink()`.

Since 1.5.0 the sink contract also has a default three-argument method receiving the
`ProcessingResult.LogStatus`. Existing two-argument sinks remain compatible. `ProcessingResult` uses
that method so sinks such as `FileLogSink` can route entries by type.

Console output and file output are independent branches of the same synchronized boundary. The
replaceable sink installed through `setSink(...)` is the console/primary sink. `FileLoggingController`
installs and removes the file sink separately; see [File logging](FileLogging.md).

`printCommandOutput(String)` is the shared console boundary for non-log terminal command blocks. It
uses the same output lock but never reaches the `FileLogSink` status files, because command output is
an interactive response rather than an operational `ProcessingResult` event. When terminal session
capture is enabled (`FILE_LOGGING_TERMINAL_CAPTURE`, default `true`), the same bytes are still mirrored
into the session log `terminal-session.log` inside the run directory, because the capture wrapper sits
on `System.out`/`System.err` below this boundary; see [File logging](FileLogging.md).
