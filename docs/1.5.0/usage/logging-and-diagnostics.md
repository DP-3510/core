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

File logging is disabled by default. When enabled, `FILE_LOGGING_BASE_DIRECTORY` is mandatory. `ALL_IN_ONE` writes enabled statuses into one file; `PER_TYPE` writes one file per enabled status. Console and file toggles are independent.

Run lifecycle:

```text
running-<start-time>             active run
<start-time>-<end-time>          graceful shutdown
!<start-time>-unknown            recovered interrupted run
```

## Output toggles

Console toggles use `INFO_OUT_PUT`, `MESSAGE_OUT_PUT`, `SECURITY_OUT_PUT`, `WARNING_OUT_PUT`, `ERROR_OUT_PUT`, and `EXCEPTION_OUT_PUT`. File toggles use the same status names with the `FILE_LOGGING_` prefix.
