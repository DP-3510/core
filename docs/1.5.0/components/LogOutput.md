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
