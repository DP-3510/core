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
leaves `SHUTDOWN_RESULT == null` so a later intentional terminate still works. Flags are
read at call time via `ModuleManager.getEnvironment()`. Suppression requires the keep-alive
ensure to succeed — **except** under `MAIN_MODULE_NEVER_TERMINATE_MODE` when a keep-alive was
**already engaged** (the marker is a one-way engagement latch snapshotted before the re-invoke,
not a liveness check): an already-engaged session keeps suppressing even if the fresh ensure
fails, while FAILSAFE still requires a fresh success on every suppressed call. See
[TerminalKeepAliveModule.md](TerminalKeepAliveModule.md).

**Intentional terminate bypass:** `terminate()` is the named entry for deliberate shutdown —
`$ terminate` (`TerminateCommand`) and `stop()` (`LxStoppableInt`) route through it. It runs the
exact same claim-and-sequence logic as `shutdown(0)` but skips survivable-mode flag verification
unconditionally; `shutdown(0)` itself also claims immediately and is never suppressed (BC
preserved for external callers such as `GracefulStop`).

It runs an
ordered sequence where **every step has its own failure isolation** —
a `RuntimeException` or failed `ProcessingResult` from one step is logged and never skips the
remaining steps or JVM exit. Step names are stable and their position is contract:
`execution-drain` → `teardown-walk` → `registry-freeze` → `performance-monitor-stop` →
`perf-module-stop` → `file-logging-stop` → `shutdown-handler`.

1. **Execution drain** — `LxExecutionManagerInt.requestGlobalShutdown(EXECUTION_MODULE_SHUTDOWN_DRAIN_MS)`
   (skipped quietly when no execution manager was ever initialized). Best-effort by design.
2. **Teardown walk** (lifecycle-hardening b-02) — registry-driven: `TeardownWalkModule`
   captures an immutable module snapshot via `ModuleManagerModule.snapshotModules()`,
   classifies every registered stoppable candidate (`TeardownCandidate`), and invokes
   `stop()` polymorphically — `LxTeardownInt` modules honor `teardownOwnership()` +
   `teardownOrder()`; a plain `LxStoppableInt` runs as `CORE_INFRA` order `0` with a
   one-time WARNING. Order: `APP` candidates before `CORE_INFRA`, `teardownOrder()`
   ascending, reverse registration order (LIFO) within a class; `EXTERNAL` modules are
   audit-logged but never invoked. Candidates are deduplicated by instance and each
   `stop()` gets its own failure isolation. `ShutdownControllerModule`,
   `FileLoggingControllerModule`, `LxPerformanceMonitorInt`, and `LxPerfModuleInt` are
   excluded because they have dedicated steps. `LxStoppableInt.stop()` is now contractual:
   idempotent, re-entrant (concurrent and post-failure calls included), and never
   blocking indefinitely.
3. **Registry freeze** (Area-3 slot, a-05) — the registry-management freeze
   (`RegistryManagerModule.terminateRegistryManagement()`) denies further registry
   mutations while reads stay live; it occupies this exact position — after the drain
   and the teardown walk, before the perf/file-logging stops and the exit handler.
4. **Performance monitor stop** — `ModuleManager.getPerformanceMonitor()`.
5. **Perf-module stop** — `ModuleManager.getPerfModule()`; ordered before file logging so in-flight
   perf summaries can still be flushed to the log pipeline.
6. **File-logging stop** — `ModuleManager.getFileLoggingControllerModule()`, gracefully archiving
   the run folder.
7. **Shutdown handler** — invoked unconditionally as the last isolated step; by default it
   delegates to `System.exit(status)`.

A step counts as failed when it throws, returns no result, or returns a non-`WARNING` failure —
`WARNING`-level results are expected-but-unusual and stay non-fatal. The aggregate result is
`ProcessingResult.error` when any step failed, `success` otherwise; the handler runs either way.

**What the teardown walk releases** (lifecycle-hardening b-01..b-03 — previously these
survived a non-exiting shutdown for the JVM lifetime): the HTTP body-reader executor
(`NetworkRequestSenderModule.stop()`, bounded by `HTTP_BODY_READER_SHUTDOWN_DRAIN_MS`);
every token and secret-store `char[]` copy (`TokenManagerModule`/`SecretManagerModule`
in-place wipes); the app-activity subscription and the execution manager's JVM shutdown
hook and abandon watchdog; open terminal-progress sessions; execution metrics series;
terminal/liveness threads; and the log-sink async writers
(`LogOutputModule.shutdownAsyncChannels()` via `LogOutputTeardownModule`).
**Deliberately surviving** (freeze ≠ clear): the module registries themselves,
`CoreLifecycleStatus`/`APP_VERSION`/`OUT_OF_MEMORY_DETECTED`/keep-alive latches, and the
bounded abandoned-run audit registry — so a non-exiting host can still answer
`fetchWorkloadStates()`/`fetchAbandonedRuns()` after shutdown.

Embedded applications can install a custom handler so `$ terminate` does not forcibly kill the
host process — with lifecycle-hardening, a non-exiting shutdown now actually releases
the resources above instead of leaving them alive for the JVM lifetime:

```java
ShutdownControllerModule.setShutdownHandler(new ShutdownHandler() {
    @Override
    public void shutdown(int status) {
        // application-specific graceful shutdown
    }
});
```

Use `ShutdownControllerModule.resetToDefault()` to restore normal process termination behavior.

**Last verified:** 2.0.0 — 2026-12-23
