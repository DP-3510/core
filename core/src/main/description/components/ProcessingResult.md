# ProcessingResult

`core.tools.debugging.ProcessingResult<T>` — the universal result wrapper and logger of the
framework. Constructing one **prints it** (according to `DebuggingConfigurations` toggles), so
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
| `MESSAGE` | milestone / progress for the operator |
| `SECURITY` | auth or permission denial |
| `WARNING` | expected-but-unusual (not found, disabled module) |
| `ERROR` | failed precondition or step |
| `EXCEPTION` | caught exception — always pass the `Throwable` |

## Log line format

`[yyyy-MM-dd] [HH:mm:ss.SSS]	[STATUS]	message` — colored per status, time shifted by
`TOGGLE_TIME_HOURS`.
