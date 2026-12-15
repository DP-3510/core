# Logging and diagnostics usage

## ProcessingResult

Use `ProcessingResult<T>` for operational methods. Constructing a result emits a synchronized operational log when the corresponding console or file output toggle is enabled.

```java
return ProcessingResult.success(LogStatus.MESSAGE, "Module was loaded.", true);
return ProcessingResult.error(LogStatus.ERROR, "Cannot load the module.");
return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading the module.", exception);
```

## Root-cause diagnostics

Exception results include compact built-in diagnostics:

- reported caller location;
- root-cause type, message, and location;
- bounded exception chain;
- root-cause marker;
- cyclic-cause detection;
- suppressed-exception count.

Callers do not need to manually walk `getCause()` chains for normal operational reporting.

## File logging

File logging is disabled by default. When enabled, `FILE_LOGGING_BASE_DIRECTORY` is mandatory. `ALL_IN_ONE` writes enabled statuses into one file; `PER_TYPE` writes one file per enabled status; `MIXED` writes each enabled status both to its per-type file and to the combined file. Console and file toggles are independent.

Run lifecycle:

```text
current-run (-2, -3, ... on collision)   active run
yyyy.MM.dd-NN                            graceful shutdown, archived under the run start date
!yyyy.MM.dd-NN                           recovered interrupted run (legacy <run> folders are migrated too)
```

`current-run` is a plain directory name — no quoting needed (`cd current-run`). Normal and abnormal folders of one date share the `NN` sequence.

The `$ log-audit` terminal command audits the log files of the current run — or of the most recent
archived run when no run is active — and prints strict tables with per-file record counts,
per-level totals and shares, error-interval statistics, a 24-hour timeline, and the most frequent
messages. See [../components/FileLogging.md](../components/FileLogging.md) for the run-folder layout
it scans.

Terminal progress live frames never reach file logging — they are transient console output only. The
single final progress `ProcessingResult` line is logged normally, and file sinks strip ANSI color
sequences, so file output always contains the plain-text bar.

## Output toggles

Console toggles use `INFO_OUT_PUT`, `MESSAGE_OUT_PUT`, `SECURITY_OUT_PUT`, `WARNING_OUT_PUT`, `ERROR_OUT_PUT`, and `EXCEPTION_OUT_PUT`. File toggles use the same status names with the `FILE_LOGGING_` prefix.
