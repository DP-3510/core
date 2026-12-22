# CoreStarterModule

`io.github.dp3510.core.core.CoreStarterModule` — low-level bootstrap entry point.

## Constructors

```java
new CoreStarterModule();
new CoreStarterModule("1.0.0");
new CoreStarterModule("1.0.0", environment);
```

The application version is supplied in code. The no-arg constructor uses the process environment.
The two-argument constructor accepts an immutable `LxEnvironmentInt` for tests or upper layers.

## Result-returning startup

```java
ProcessingResult<Boolean> result = new CoreStarterModule("1.0.0", environment).processingWithResult();
ProcessingResult<Boolean> injectedResult = new CoreStarterModule("1.0.0").processing(environment);
```

Both forms return `ProcessingResult<Boolean>`; there is no `void` overload in `2.0.0`.

All forms run the two boot phases described in [architecture](../../architecture/). Each required phase is
checked. Failure updates the core lifecycle status to `FAILED`, logs a clear error, and stops startup
instead of continuing with a partial core state.

Since `2.0.0-beta-01-SNAPSHOT` bootstrap renders a `core-bootstrap` progress session through
`CoreBootstrapProgressModule` (`io.github.dp3510.core.core`): a 14-unit step-mode bar covering the
basic and full bootstrap milestones. When `MAIN_MODULE_CORE_AUTO_START=false`, the seven full-bootstrap units are
recorded as skipped and completion still reaches 100%. The session always finalizes exactly once —
completed, failed, or interrupted — and emits one final colored `ProcessingResult` line. Because the
terminal starts only after core startup, bootstrap uses the pre-terminal renderer: best-effort
transient frames on a real TTY and final-output-only behavior otherwise. Progress is observability
only; it never changes bootstrap results, public signatures, or terminal startup order, and `$ interrupt`
cannot target it.

Successful basic bootstrap sets lifecycle state `BASIC_STARTED`. A fully enabled successful
bootstrap sets `STARTED`.

Right after `BASIC_STARTED` — before the `CORE_AUTO_START` early return, so both the
`CoreBootstrapModule` and the direct `CoreStarterModule` paths are covered — the survivable-mode
install point runs: when `MAIN_MODULE_FAILSAFE_MODE` or `MAIN_MODULE_NEVER_TERMINATE_MODE` parses
`true` (null-safe `isJvmLivenessFlagEnabled`), `JvmLivenessSentinelModule.ensureSentinelEngaged()`
starts the single-flight non-daemon `jvm-liveness-sentinel` park thread that pins the JVM for the
app lifetime (it never initiates an exit — only `shutdown(0)`/`terminate()`/`System.exit`/
`Runtime.halt` end it, with the JVM). `MAIN_MODULE_NEVER_TERMINATE_MODE` additionally engages
`TerminalKeepAliveModule.ensureNonDaemonTerminalAlive()` so the operator terminal stays workable
after `main()`-return; a keep-alive failure logs `WARNING` and never fails bootstrap. FAILSAFE gets
no proactive keep-alive. Flags off or unparsable engage nothing — note the asymmetry that an
unparsable `MAIN_MODULE_FAILSAFE_MODE` fails bootstrap earlier in `MainModuleBuilder`, while an
unparsable `MAIN_MODULE_NEVER_TERMINATE_MODE` falls back to off here.

Prefer [CoreBootstrapModule](CoreBootstrapModule.md) in upper layers unless direct control is needed.

## Bootstrap ordering

File-logging configuration is built with the other basic modules. `CoreStarterModule` then
starts `FileLoggingControllerModule` before marking lifecycle state `BASIC_STARTED`; when file logging is
disabled, that start is a successful no-op.

`CUSTOM_HTTP_CLIENT` is attempted ahead of remote Vault loading whenever it is configured, SSL is
enabled, and its already available secrets are sufficient: `NETWORK_MODULE_TRUST_STORE_PWD` for one-way TLS, plus
`NETWORK_MODULE_KEY_STORE_PWD` when `NETWORK_MODULE_MTLS_ENABLED=true`. This lets Vault be reached through the custom client when it
is the only configured client. When Vault itself supplies those passwords, construction is deferred to
the final client build without failing startup at the early attempt.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
