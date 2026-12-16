# CallerUtil

`io.github.dp3510.core.tools.debugging.CallerUtil` — stack-frame formatting and caller-location helper.

Since 1.5.0 the utility skips its own infrastructure frames (`Thread`, `CallerUtil`,
`ProcessingResult`, and `ExceptionDiagnostics`) and reflection frames. `getCaller()` therefore
reports the first application or module frame that created the result instead of reporting the
debugging utility itself.

The standard location format is:

```text
fully.qualified.ClassName.methodName(FileName.java:123)
```

`formatStackTraceElement(...)` formats a single frame in the same format and is used by exception
diagnostics for exception origin locations.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
