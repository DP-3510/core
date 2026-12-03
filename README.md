# DP-3510 Core

`io.github.dp-3510:core` is the Java 21 infrastructure-first operational runtime for DP-3510 services.
It prepares the deployable service foundation — environment-driven configuration, secrets, HTTP clients,
SSL wiring, terminal commands, structured operational output, lifecycle state, and shared modules — so
upper layers can focus on SDK capabilities and domain logic instead of rewriting bootstrap plumbing.
It is not a web framework or a Spring Boot replacement; it can run below Spring applications or plain
long-running Java services.

Version `1.5.0` is a breaking architecture and hardening line. It improves the features introduced
in the `1.3.x` and `1.4.x` internal lines instead of preserving their exact API surface.

## What is new in 1.5.0

- Reverse-DNS package structure under `io.github.dp3510.core` and corrected public naming: `VaultServerAdapter`, `CommandSetter`, and `buildBasicConfigModules`.
- Versioned documentation trees: `docs/1.4.0` and `docs/1.5.0` describe their own core behavior.
- Configuration can be injected through `io.github.dp3510.core.tools.Environment`, so upper layers and tests are not
  forced to mutate process environment variables.
- `Environment` now provides typed parsing methods (`parseBoolean`, `parseInt`, `parsePort`, `parseLong`,
  `parseString`, and `parseCharArray`) with optional defaults.
- `CoreBootstrap` is the preferred upper-layer bootstrap facade and returns `ProcessingResult<Boolean>`.
- `CoreStarter` accepts an injected `Environment` instance and also returns `ProcessingResult<Boolean>`.
- Type-safe upper-layer module registration through `ModuleManager.addModule(Class<T>, T)` and
  `ModuleManager.getModule(Class<T>)`.
- Required module access through `ModuleManager.requireModule` and `ModuleManager.requireAdditionalModule`,
  plus boolean registration results for explicit startup validation.
- Live operational snapshots through `CoreRuntimeStatus` and the `$ runtime-stats` terminal command.
- Terminal initialization is idempotent; command names are normalized and terminal threads can be daemonized.
- Vault secret loading uses custom and default secure clients first; the trust-all client is only an
  explicit opt-in final fallback.
- `Output` redacts `@Sensitive` fields and secret-like variable, field, map-key, and section names.
- Shutdown behavior is replaceable through `io.github.dp3510.core.lifecycle.ShutdownController` for embedded hosts.
- HTTP retry logging was corrected, invalid retry counts are rejected, and optional retry delays are supported.
- Core lifecycle state is observable through `CoreLifecycleStatus`.
- Process logging is synchronized and routed through replaceable `LogOutput`.
- Environment variables have safe defaults; feature-specific values are required only when used.
- Maven metadata, CI, tests, coverage, release artifacts, and open-source project files were added.

## Requirements

- Java 21
- Maven 3.8+ for building from source

## Build and test

```bash
cd core
mvn clean verify
```

The build treats compiler warnings as errors, runs JUnit tests, and produces a JaCoCo report at
`core/target/site/jacoco/index.html`.

## Install locally

```bash
cd core
mvn clean install
```

Dependency:

```xml
<dependency>
    <groupId>io.github.dp-3510</groupId>
    <artifactId>core</artifactId>
    <version>1.5.0-SNAPSHOT</version>
</dependency>
```

## Bootstrap

```java
import io.github.dp3510.core.main.CoreBootstrap;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

ProcessingResult<Boolean> result = CoreBootstrap.builder()
    .appVersion("1.0.0")
    .startTerminal(false)
    .build()
    .start();
```

With an injected configuration source:

```java
import io.github.dp3510.core.main.CoreBootstrap;
import io.github.dp3510.core.tools.Environment;

ProcessingResult<Boolean> result = CoreBootstrap.builder()
    .appVersion("1.0.0")
    .environment(Environment.of(configurationValues))
    .startTerminal(false)
    .build()
    .start();
```

Optional terminal startup:

```java
import io.github.dp3510.core.main.ModuleManager;

ModuleManager.initTerminal();
ModuleManager.getTerminal().start();
```

## Upper-layer integration

Use type-safe modules when possible:

```java
ModuleManager.addModule(MyAdapter.class, adapter);
ProcessingResult<MyAdapter> adapterResult = ModuleManager.requireModule(MyAdapter.class);
```

String-keyed additional modules remain available for dynamic contracts:

```java
boolean registered = ModuleManager.addAdditionalModules("my-module", module);
ProcessingResult<MyModule> moduleResult =
    ModuleManager.requireAdditionalModule("my-module", MyModule.class);
```

`CoreRuntimeStatus.capture()` returns a safe live snapshot of lifecycle, runtime tools, clients,
module registrations, and secret keys without exposing secret values.

Register terminal commands with `Terminal.placeCommand`, `replaceCommand`, and `removeCommand`.

## Security notes

- Never use the trust-all HTTP client in production unless the risk is explicitly accepted and
  compensated by network controls.
- Prefer adding a custom Vault CA/certificate to the truststore instead of enabling the trust-all
  Vault fallback.
- Mark secret-bearing object fields with `@Sensitive` before printing objects through `Output`.
- Embedded applications can replace process shutdown behavior through `ShutdownController`.
- See [SECURITY.md](SECURITY.md).

## Documentation

Current-version documentation:

- [1.5.0 documentation](docs/1.5.0/README.md)
- [Architecture](docs/1.5.0/architecture/README.md)
- [Environment contracts](docs/1.5.0/arguments/README.md)
- [Components](docs/1.5.0/components/README.md)
- [Terminal](docs/1.5.0/terminal/README.md)
- [Integration](docs/1.5.0/integration/README.md)

Historical documentation:

- [1.4.0 documentation](docs/1.4.0/README.md)

Project files:

- [Changelog](CHANGELOG.md)
- [Contributing](CONTRIBUTING.md)
- [Security policy](SECURITY.md)
- [Code of conduct](CODE_OF_CONDUCT.md)

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
