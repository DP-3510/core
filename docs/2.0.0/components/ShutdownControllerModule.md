# ShutdownControllerModule

`io.github.dp3510.core.lifecycle.ShutdownControllerModule` — replaceable process-shutdown boundary.

`shutdown(status)` first stops an active `PerformanceMonitorModule`, then finishes the active
`FileLoggingControllerModule` (gracefully archiving the run folder), and only then invokes the shutdown
handler. By default the handler delegates to `System.exit(status)`. Embedded applications can
install a custom handler so `$ terminate` does not forcibly kill the host process:

```java
ShutdownControllerModule.setShutdownHandler(new ShutdownHandler() {
    @Override
    public void shutdown(int status) {
        // application-specific graceful shutdown
    }
});
```

Use `ShutdownControllerModule.resetToDefault()` to restore normal process termination behavior.
