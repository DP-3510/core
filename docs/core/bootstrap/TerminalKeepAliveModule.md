# TerminalKeepAliveModule

`io.github.dp3510.core.lifecycle.TerminalKeepAliveModule` — shared non-daemon terminal
keep-alive (since 2.0.0-beta-01).

`ensureNonDaemonTerminalAlive()` guarantees a started, **non-daemon** `TERMINAL` session so
the JVM stays alive for operator access after a bootstrap failure or a suppressed
failure-status shutdown. It is **single-flight**: the whole check-upgrade-start sequence
runs under a private `KEEP_ALIVE_LOCK`, so concurrent callers cannot double-start or race
the daemon-mode upgrade. Outcomes:

- No terminal registered → `ModuleManager.initTerminal(false)` builds it non-daemon.
- Terminal exists with an **active** session (`fetchTerminalEnabled()`) → no-op success;
  a live session is never replaced or re-moded.
- Terminal exists but **inactive** → `stopAndWait(5000)` joins the previous read loop
  (bounded wait — `stop()` alone does not join), then `TerminalModule.ensureNonDaemon()`
  flips the daemon flag **in place** — preserving the command registry, including commands
  registered by upper layers — then the module is marked and started.
- `KEEP_ALIVE_TERMINAL_ENGAGED` is latched **before** `start()` on every engaging path, so
  `TerminalModule.start()` records a keep-alive session rather than a normal one
  (`NORMAL_TERMINAL_SESSION_ESTABLISHED` stays unset); a start that reports the
  "already running" early return (`data=false`) counts as failure.

Callers: `CoreStarterModule` (proactive engagement at bootstrap when
`MAIN_MODULE_NEVER_TERMINATE_MODE=true`, so the operator terminal works after
`main()`-return — FAILSAFE deliberately gets no proactive engagement),
`CoreBootstrapModule.tryFailsafeTerminalKeepAlive` (failsafe mode on bootstrap
failure) and `ShutdownControllerModule.evaluateShutdownSuppression`
(re-invoked per suppressed `status != 0` shutdown).

`KEEP_ALIVE_TERMINAL_ENGAGED` is a one-way **engagement** latch, not a
liveness check: it is set before `start()` and is never cleared when the
session later dies or a `start()` attempt fails after the latch. Under
`MAIN_MODULE_NEVER_TERMINATE_MODE` that is deliberate — an already-engaged
keep-alive keeps shutdown suppression active even when a fresh ensure
re-invoke fails, because the sentinel still pins the JVM and every suppressed
call retries the ensure. FAILSAFE suppression, by contrast, requires a fresh
keep-alive success on every suppressed call.

Note: the in-place upgrade changes only `TerminalModule`'s thread daemon flag.
Per-command worker threads spawned by `TerminalCommandControllerModule` keep their
construction-time daemon setting and are not upgraded.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
