# ShutdownControllerModule

`io.github.dp3510.core.lifecycle.ShutdownControllerModule` — replaceable process-shutdown boundary.

`shutdown(status)` is **re-entry safe**: the first caller claims the shutdown under a lock and
runs the sequence; a concurrent caller receives an in-progress `WARNING` result, and a caller
after completion receives the stored result — the cleanup steps never execute twice.

**Survivable-mode suppression (since 2.0.0-beta-01):** a `status != 0` call may be *suppressed*
before the latch is claimed when an opt-in env flag is on — `MAIN_MODULE_NEVER_TERMINATE_MODE`
(app lifetime) or `MAIN_MODULE_FAILSAFE_MODE` (only while the bootstrap window is open: the
keep-alive already engaged, or no normal `TerminalModule.start()` session was ever established;
`ModuleManager`'s `KEEP_ALIVE_TERMINAL_ENGAGED` /
`NORMAL_TERMINAL_SESSION_ESTABLISHED` sticky markers track this). The stored-result and
in-progress checks still run first inside `SHUTDOWN_LOCK`, then the flag check and the
`TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` re-invocation run **outside** the lock;
the latch is claimed only after re-verifying under the lock. A suppressed call returns a
`WARNING` result naming the flag, touches no latch/lifecycle/teardown/`SHUTDOWN_HANDLER`, and
leaves `SHUTDOWN_RESULT == null` so a later `shutdown(0)` still works. `status == 0`
(`$ terminate`, `stop()`, `GracefulStop`) claims immediately and is never suppressed. Flags are
read at call time via `ModuleManager.getEnvironment()`; suppression additionally requires the
keep-alive ensure to succeed. See [TerminalKeepAliveModule.md](TerminalKeepAliveModule.md).

It runs an
ordered sequence where **every step has its own failure isolation** —
a `RuntimeException` or failed `ProcessingResult` from one step is logged and never skips the
remaining steps or JVM exit:

1. **Execution drain** — `LxExecutionManagerInt.requestGlobalShutdown(EXECUTION_MODULE_SHUTDOWN_DRAIN_MS)`
   (skipped quietly when no execution manager was ever initialized). Best-effort by design.
2. **Performance monitor stop** — `ModuleManager.getPerformanceMonitor()`.
3. **Perf-module stop** — `ModuleManager.getPerfModule()`; ordered before file logging so in-flight
   perf summaries can still be flushed to the log pipeline.
4. **File-logging stop** — `ModuleManager.getFileLoggingControllerModule()`, gracefully archiving
   the run folder.
5. **Shutdown handler** — invoked unconditionally as the last isolated step; by default it
   delegates to `System.exit(status)`.

A step counts as failed when it throws, returns no result, or returns a non-`WARNING` failure —
`WARNING`-level results are expected-but-unusual and stay non-fatal. The aggregate result is
`ProcessingResult.error` when any step failed, `success` otherwise; the handler runs either way.

Embedded applications can install a custom handler so `$ terminate` does not forcibly kill the
host process:

```java
ShutdownControllerModule.setShutdownHandler(new ShutdownHandler() {
    @Override
    public void shutdown(int status) {
        // application-specific graceful shutdown
    }
});
```

Use `ShutdownControllerModule.resetToDefault()` to restore normal process termination behavior.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
