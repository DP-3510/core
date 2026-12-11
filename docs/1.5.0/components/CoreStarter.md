# CoreStarter

`io.github.dp3510.core.main.CoreStarter` — low-level bootstrap entry point.

## Constructors

```java
new CoreStarter();
new CoreStarter("1.0.0");
new CoreStarter("1.0.0", environment);
```

The application version is supplied in code. The no-arg constructor uses the process environment.
The two-argument constructor accepts an immutable `Environment` for tests or upper layers.

## processing()

```java
new CoreStarter("1.0.0", environment).processing();
```

The no-argument `processing()` method keeps its original `void` signature for `1.3.x` compatibility.
Use the result-returning API when startup status is needed:

```java
ProcessingResult<Boolean> result = new CoreStarter("1.0.0", environment).processingWithResult();
ProcessingResult<Boolean> injectedResult = new CoreStarter("1.0.0").processing(environment);
```

All forms run the two boot phases described in [architecture](../architecture/). Each required phase is
checked. Failure updates the core lifecycle status to `FAILED`, logs a clear error, and stops startup
instead of continuing with a partial core state.

Since `1.5.1-beta-01-SNAPSHOT` bootstrap renders a `core-bootstrap` progress session through
`CoreBootstrapProgressController` (`io.github.dp3510.core.main`): a 13-unit step-mode bar covering the
basic and full bootstrap milestones. When `CORE_AUTO_START=false`, the six full-bootstrap units are
recorded as skipped and completion still reaches 100%. The session always finalizes exactly once —
completed, failed, or interrupted — and emits one final colored `ProcessingResult` line. Because the
terminal starts only after core startup, bootstrap uses the pre-terminal renderer: best-effort
transient frames on a real TTY and final-output-only behavior otherwise. Progress is observability
only; it never changes bootstrap results, public signatures, or terminal startup order, and `$ interrupt`
cannot target it.

Successful basic bootstrap sets lifecycle state `BASIC_STARTED`. A fully enabled successful
bootstrap sets `STARTED`.

Prefer [CoreBootstrap](CoreBootstrap.md) in upper layers unless direct control is needed.

## Bootstrap ordering

File-logging configuration is built with the other basic configuration modules. `CoreStarter` then
starts `FileLoggingController` before marking lifecycle state `BASIC_STARTED`; when file logging is
disabled, that start is a successful no-op.

`CUSTOM_HTTP_CLIENT` is attempted ahead of remote Vault loading whenever it is configured, SSL is
enabled, and its already available secrets are sufficient: `TRUST_STORE_PWD` for one-way TLS, plus
`KEY_STORE_PWD` when `mTLS_ENABLED=true`. This lets Vault be reached through the custom client when it
is the only configured client. When Vault itself supplies those passwords, construction is deferred to
the final client build without failing startup at the early attempt.
