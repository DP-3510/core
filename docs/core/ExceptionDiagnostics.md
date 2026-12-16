# ExceptionDiagnostics

`io.github.dp3510.core.tools.debugging.ExceptionDiagnostics` — built-in compact exception diagnostic renderer used
by `ProcessingResult` since 1.5.0.

For a `Throwable`, it renders:

- the caller location where the `ProcessingResult` was reported;
- the real root cause, including exception type, message, and origin location;
- a bounded exception chain with the first stack frame of every cause;
- a truncation note for very deep chains;
- cycle detection for pathological cyclic causes;
- the number of suppressed exceptions, when present.

Example shape:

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

The renderer is compact by design. It is intended to answer “what caused this failure?” immediately
without flooding the terminal with a full repeated stack trace for every wrapper exception.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
