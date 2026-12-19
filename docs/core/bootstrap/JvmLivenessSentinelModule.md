# JvmLivenessSentinelModule

`io.github.dp3510.core.lifecycle.JvmLivenessSentinelModule` — JVM liveness pin for
survivable modes (since 2.0.0-beta-01).

`ensureSentinelEngaged()` is **single-flight**: the whole engage sequence runs under a
private `SENTINEL_LOCK`, so concurrent callers cannot double-start, and re-engaging on a
live thread is a no-op. It spawns ONE thread named `jvm-liveness-sentinel`,
**non-daemon**, on an interruptible ~30 s poll loop that exits on interrupt or when the
core lifecycle reaches `SHUTTING_DOWN`/`TERMINATED` (read via
`ModuleManager.getCoreLifecycleStatus()`, null-safe). The sentinel **never** initiates an
exit — no `SHUTDOWN_HANDLER`, no `System.exit` — so it is invisible to shutdown:
`shutdown(0)`, `terminate()`, `$ g-stop` and `Runtime.halt` are unaffected, and every real
exit path kills the thread together with the JVM.

Engagement gate: `CoreStarterModule` calls it right after `BASIC_STARTED` — before the
`CORE_AUTO_START` early return, so both the `CoreBootstrapModule` and the direct
`CoreStarterModule` paths are covered — when `MAIN_MODULE_FAILSAFE_MODE` **or**
`MAIN_MODULE_NEVER_TERMINATE_MODE` parses `true` via the null-safe
`isJvmLivenessFlagEnabled` helper. Flags off or unparsable engage nothing. Both flags pin
identically; the flag difference stays in `ShutdownControllerModule` suppression
semantics. `MAIN_MODULE_NEVER_TERMINATE_MODE` additionally engages
`TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` at the same point so the
operator terminal stays workable after `main()`-return; FAILSAFE gets no proactive
engagement.

`isSentinelEngaged()` reports the **engagement latch** (`sentinelThread != null`), not
thread liveness — a sentinel that already exited on `SHUTTING_DOWN`/`TERMINATED` still
reports engaged until cleanup. `resetForTests()` interrupts and joins (bounded) the
thread, clears the reference only after confirmed death, and restores the 30 s poll
interval; `ModuleManager.resetForTests()` invokes it first, before the registry reset
clears the lifecycle status the loop polls.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
