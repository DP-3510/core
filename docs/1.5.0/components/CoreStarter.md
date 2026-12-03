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
ProcessingResult<Boolean> result = new CoreStarter("1.0.0", environment).processing();
```

`processing()` runs the two boot phases described in [architecture](../architecture/) and returns a
`ProcessingResult<Boolean>` in `1.5.0`. Each required phase is checked. Failure updates the core
lifecycle status to `FAILED`, logs a clear error, and stops startup instead of continuing with a
partial core state.

Successful basic bootstrap sets lifecycle state `BASIC_STARTED`. A fully enabled successful
bootstrap sets `STARTED`.

Prefer [CoreBootstrap](CoreBootstrap.md) in upper layers unless direct control is needed.
