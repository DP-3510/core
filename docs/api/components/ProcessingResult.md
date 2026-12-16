# ProcessingResult

`io.github.dp3510.core.tools.debugging.ProcessingResult<T>` — the universal result wrapper and logger of the
framework. Constructing one **prints it** (according to `DebuggingModule` toggles), so
an unused result is the normal way to log. Nothing throws across module boundaries.

## Factories

```java
ProcessingResult.success("message");
ProcessingResult.success(LogStatus.MESSAGE, "message");
ProcessingResult.success(LogStatus.INFO, "message", data);
ProcessingResult.success(data);

ProcessingResult.error("message");
ProcessingResult.error(LogStatus.ERROR, "message");
ProcessingResult.error(LogStatus.SECURITY, "message", data);
ProcessingResult.error(LogStatus.EXCEPTION, "message", throwable);       // parses stack trace
ProcessingResult.error(LogStatus.EXCEPTION, "message", throwable, data);
```

Payloads passed to these standard factories are available through `getData()` but are **not**
printed. Use the explicit data-output factories when the payload should be visible in the console:

```java
ProcessingResult.successWithDataOutput("message", data);
ProcessingResult.successWithDataOutput(LogStatus.MESSAGE, "message", data);

ProcessingResult.errorWithDataOutput("message", data);
ProcessingResult.errorWithDataOutput(LogStatus.ERROR, "message", data);
ProcessingResult.errorWithDataOutput(LogStatus.EXCEPTION, "message", throwable, data);
```

Since 1.5.1 the quiet factories `successWithoutOutput(...)` and `errorWithoutOutput(...)` build a
result that stores its payload and status **without emitting any log record** — `getData()` and
`getLog()` keep working, but nothing reaches the console or file sinks. They exist for hot paths
that must report status per item without flooding the logs (the `$ log-audit` engine uses them per
scanned line); normal operational code should keep using the standard factories.

## Caller pattern

```java
ProcessingResult<Klines> klineResult = fetchKlines(...);
if (!klineResult.getSuccess())
    return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to fetch klines.");
Klines klines = klineResult.getData();
```

## LogStatus

| Status | Meaning |
|--------|---------|
| `INFO` | routine outcome |
| `MESSAGE` | milestone / progress for the operator — milestones only; anything that *advances* (steps, items, retries in a loop) must render as a progress bar instead. See [guides/progress-and-messages.md](../../guides/progress-and-messages.md) |
| `SECURITY` | auth or permission denial |
| `WARNING` | expected-but-unusual (not found, disabled module) |
| `ERROR` | failed precondition or step |
| `EXCEPTION` | caught exception — always pass the `Throwable` |
| `CORE` | core milestone — rare, high-importance lifecycle event (bootstrap, shutdown, degraded mode); see [reference/conventions/result-statuses.md](../../reference/conventions/result-statuses.md) |

The `success(...)` vs `error(...)` choice under `WARNING` follows a codified rule:
`error(WARNING)` means the operation was refused, failed, or its target does not exist;
`success(WARNING)` means the operation reached its end-state but the result is degraded or
partial — see [reference/conventions/result-statuses.md](../../reference/conventions/result-statuses.md). Consumers
should still branch on `getLogStatus()`/`getData()` when the degraded-vs-clean distinction
matters.

## Exception diagnostics

Since 1.5.0 factories that accept a `Throwable` build compact diagnostics through
[ExceptionDiagnostics](../../core/ExceptionDiagnostics.md). The diagnostics walk the complete cause chain and
show the real root cause directly:

```text
Reported at: com.example.Service.fetch(Service.java:42)
Root cause: java.io.IOException: root disk failure
Root cause location: com.example.Store.read(Store.java:87)
Exception chain:
  [1] java.lang.IllegalStateException: wrapper failure
      at com.example.Service.fetch(Service.java:42)
  [2] java.io.IOException: root disk failure (root cause)
      at com.example.Store.read(Store.java:87)
```

`getStackTrace()` retains the rendered diagnostic text for compatibility. The original `Throwable`
is still not retained by `ProcessingResult`; the formatted value is bounded, includes cycle and
truncation notes, and reports suppressed-exception counts when present.

## Log line format

`[yyyy-MM-dd] [HH:mm:ss.SSS]	[STATUS]	message` — colored per status, time shifted by
`DEBUGGING_MODULE_TOGGLE_TIME_HOURS`.

A result created with a `*WithDataOutput` factory appends the payload as an indented tree rendered
by [Output](Output.md):

```text
[2026-12-02] [23:49:06.773]	[MESSAGE]	Data output test.
	data: [Map size=2]
	  first  : one
	  numbers: [int[] size=3]
	    [0]: 1
	    [1]: 2
	    [2]: 3
```

The tree is bounded by `Output`'s depth, item-count and text-length limits, so large payloads cannot
flood the terminal. Do not use data-output factories for secret-bearing payloads unless exposing
those values is explicitly intended.

## Lazy log line

The log line is built **only when it is needed**: when the status' `*_OUT_PUT` toggle is on
(the line is printed at construction, exactly as before), or on the first `getLog()` call.
A result whose status is muted costs no timestamp formatting and no `String.format`, which
matters in hot loops that create many `INFO` results (about 5x cheaper per muted result).

- `getLog()` always returns the same single log line as before; the timestamp inside it is the
  creation time (`getCreatedAt()`), not the time of the first `getLog()` call. The optional data
  tree is console output only and is not included in `getLog()`.
- The line is cached after the first build. Building it from several threads at once is safe
  (the same immutable `String` is produced).
- Printing, colors, stack-trace output and the toggles themselves are unchanged. Data formatting
  also happens only after the output toggle allows printing, so muted `*WithDataOutput` results do
  not format their payloads.

## Emission pipeline (2.0.0-beta)

Construction no longer writes to `LogOutputModule` directly: the result is wrapped in a
`LogEvent` (carrying the result's own `createdAt`, so the routed line stays byte-identical) and
emitted through the interception pipeline hosted by `LogOutputModule` —
interceptors → processor (per-status `*_OUT_PUT`/`FILE_LOGGING_*` gating) → router (formatting,
error-stream derivation, console/file fan-out). Consequences:

- Custom `LxLogInterceptorInt` implementations can observe, replace or **drop** every
  `ProcessingResult` event; a processor error **suppresses** the line. These stages did not
  exist before, so a faulty interceptor can now silence output that previously always printed.
- `*WithoutOutput` factories bypass the pipeline entirely (they must — emitting a result from
  inside the pipeline would recurse), so quiet bulk paths still cost nothing.
- The `RegistryOperationEvent` payloads emitted by registry mutations (ur-13) travel the same
  pipeline; sinks see them as ordinary events with `dataOutput=false`.

## Output boundary

`ProcessingResult` writes through `LogOutputModule`. Output entries are synchronized as complete log
entries. `ERROR`, `EXCEPTION`, and `SECURITY` entries go to standard error by default; other entries
go to standard output. Tests and embedding applications can replace the sink through
`LogOutputModule.getInstance().setSink(...)` and restore it with
`LogOutputModule.getInstance().resetSink()`.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
