# DP-3510 Core

`io.github.dp-3510:core` is a Java 21 library for JVM applications. It provides environment-driven
bootstrap, configuration, secrets, HTTP clients, SSL wiring for compatible Spring Boot applications,
terminal commands, structured operational output, lifecycle state, and shared modules. It is a library
JAR, not a standalone application server, web framework, or Spring Boot replacement; it can run below
Spring applications or plain long-running Java services.

The current development artifact is `1.5.1-beta-01-SNAPSHOT`. It is not available as a Maven Central release:
this repository has not completed publication, and a `-SNAPSHOT` version is not a Maven Central release
version. During development, build and install the snapshot locally before consuming it from another
project.

This development line contains breaking coordinate, package, and dependency migrations. Consumers of
the historical `DP-3510-frameworks:core` and `core.*` line must use the new Maven coordinates, rewrite
imports to `io.github.dp3510.core.*`, align compatible Spring Boot/Jackson versions, remove mixed old
artifacts, and recompile. See the [migration guide](docs/1.5.0/migration.md).

## Current migration and versioning frame

- Maven coordinates are now `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`; the historical group ID was
  `DP-3510-frameworks`.
- Java packages are now under `io.github.dp3510.core.*`; the historical package root was `core.*`.
- The package rename is source and binary incompatible. The coordinate rename also means Maven treats
  the old and new artifacts as different artifacts.
- The optional Spring integration is aligned with Spring Boot `4.2.0`; core's public Jackson types use
  the Boot-managed Jackson `3.1.8` generation. Consumers using those surfaces must align their own
  dependency versions.
- The maintainer uses `1.5.1-beta-01-SNAPSHOT` as the coordinated pre-release development version
  while treating this as a pre-first-public development line, even though these are breaking changes.
  That is a deliberate versioning exception, not a claim of semantic-version compatibility for old
  consumers. A future non-SNAPSHOT release decision must address this tension explicitly.
- Existing deprecated compatibility APIs and public misspellings are preserved under the new package
  root in this migration. Examples include `VaultServerAddapter`, `Command_Setter`,
  `builBasicConfigModules`, `setBuildInCommands`, and the `configurations_secrets_managment` package
  segment. They are not cleaned up in this step.

The historical `1.4.x` design kept `core.*` packages and source/binary compatibility for the old
pre-migration API line. That design is now historical context only; it does not describe compatibility
of the current renamed `1.5.1-beta-01-SNAPSHOT` artifact.

## Feature highlights of the current development line

- Corrected public names `VaultServerAdapter`, `CommandSetter`, and `buildBasicConfigModules` are
  available together with the preserved legacy names.
- Result-returning overloads and `...WithResult` methods expose bootstrap and loading status while
  legacy no-argument `void` methods remain present as deprecated API shapes.
- Configuration can be injected through `io.github.dp3510.core.tools.Environment`, so upper layers
  and tests are not forced to mutate process environment variables.
- `Environment` provides typed parsing methods (`parseBoolean`, `parseInt`, `parsePort`, `parseLong`,
  `parseString`, and `parseCharArray`) with optional defaults.
- `CoreBootstrap` is the preferred upper-layer bootstrap facade and returns
  `ProcessingResult<Boolean>`.
- Type-safe upper-layer module registration is available through `ModuleManager.addModule(Class<T>, T)`
  and `ModuleManager.getModule(Class<T>)`.
- Required module access is available through `ModuleManager.requireModule` and
  `ModuleManager.requireAdditionalModule`. Status-returning string-keyed registration is available
  through `addAdditionalModule`, `replaceAdditionalModule`, and `removeAdditionalModule`.
- Live operational snapshots are available through `CoreRuntimeStatus` and the `$ runtime-stats`
  terminal command.
- Reusable terminal progress output renders a colored `[####....] 38.46 %`-style line capped
  at one third of the detected terminal width for bootstrap and long-running commands, composes with the interactive input
  footer, turns red on interruption or failure, prints the final bar directly to standard output with a
  stats-only `ProcessingResult` message, and is driven through `TerminalProgressRunner` or
  `TerminalProgressCommandAdapter`.
- Terminal initialization is idempotent; command names are normalized and terminal threads can be
  daemonized.
- Vault secret loading uses custom and default secure clients first; the trust-all client is only an
  explicit opt-in final fallback.
- `Output` redacts `@Sensitive` fields and secret-like variable, field, map-key, and section names.
- Shutdown behavior is replaceable through `io.github.dp3510.core.lifecycle.ShutdownController` for
  embedded hosts.
- HTTP retry logging was corrected, invalid retry counts are rejected, and optional retry delays are
  supported.
- Core lifecycle state is observable through `CoreLifecycleStatus`.
- Process logging is synchronized and routed through replaceable `LogOutput`.
- Optional file logging writes run-specific files using literal `<run>` active folders and date-index
  archive names; platform limitations are documented in the
  [platform-support guide](docs/1.5.0/platform-support.md).
- Environment variables have safe defaults; feature-specific values are required only when used.
- Maven metadata, CI, tests, coverage, release artifacts, and open-source project files were added.

## Features

A general scroll of every capability the library provides — not only the ones new in the current
development line.

- **Bootstrap** — `CoreBootstrap` is the preferred builder-based facade and `CoreStarter` the
  low-level L0 entry point. `CoreBootstrapProgressController` reports startup as a 13-unit
  `core-bootstrap` step session, and `...WithResult` APIs and overloads return
  `ProcessingResult<Boolean>` status alongside the preserved legacy `void` shapes.
- **Configuration** — immutable `*Configurations` objects in `configs/` (main, debugging,
  file-logging, network, Vault, clients) are assembled from environment variables by the
  `builders/env/` builders orchestrated through `ModuleBuilderController`. `Environment` is an
  injectable immutable configuration source with typed parsing (`parseBoolean`, `parseInt`,
  `parsePort`, `parseLong`, `parseString`, `parseCharArray`) and optional defaults.
- **Secrets** — `SecretManager` keeps secrets in memory as `char[]` with scoped
  `use`/`useAndClear` access. `DataLoadController` loads them from the environment through
  dedicated env loaders or remotely from Vault through `VaultServerAdapter` — custom and default
  secure clients first, the trust-all client only as an explicit opt-in final fallback. `@Sensitive`
  marks fields that `Output` redacts.
- **Network and HTTP** — default, custom-TLS, and explicit trust-everyone `HttpClient` builders in
  `builders/clients/`; `HttpRequestSender` with bounded retry attempts, per-attempt timeouts,
  optional retry delays, and stall-aware stream-body buffering; `SslSetter` wiring SSL into
  compatible Spring Boot embedded Tomcat applications.
- **Terminal** — an interactive command loop on its own terminal thread. With an interactive TTY,
  `ConsoleController` switches the console into raw mode and gates output so the typed line is
  protected from concurrent logs; `TerminalInputStream` provides editable input with cursor
  movement and command history; commands run asynchronously through `TerminalCommandController`
  while the `> ` prompt stays responsive. `CommandSetter` registers built-ins in three groups —
  main (`$ help`, `$ clear`, `$ gc`, `$ start`, `$ stop`, `$ interrupt`, `$ terminate`), status
  (`$ all-stats`, `$ main-stats`, `$ runtime-stats`, `$ debugging-stats`, `$ network-stats`,
  `$ vault-stats`, `$ clients-stats`, `$ secrets-stats`, `$ perf-stats`), and management
  (`$ edit-env-var`, `$ rebuild-tools`, `$ rebuild-config`, `$ modules-stats`,
  `$ load-network-secrets`, `$ remove-secrets`) — under canonical names plus hidden short aliases.
  `$ interrupt` requests cooperative interruption of the active command thread.
- **Progress output** — the `tools/progress` module renders reusable step or percent sessions as a
  `[####....] 38.46 %`-style line capped at one third of the terminal width through interactive, pre-terminal, and simple
  renderers. In enhanced mode the row is composed into the footer above the input row, interrupted
  and failed states render red, and `TerminalProgressRunner` plus `TerminalProgressCommandAdapter`
  encode the synchronous and `$`-command compositions with exactly-once finalization.
- **Live performance metrics** — `tools/performance` captures an immutable `PerformanceMetrics`
  snapshot from `java.lang.management` MXBeans (heap, non-heap, GC, threads, uptime, system load);
  `PerformanceMonitor` refreshes a load-colored metrics row once per second, composed above the
  progress row in the same footer block. `$ perf-stats` toggles the row in interactive mode and
  prints a one-shot performance section in simple mode. While the monitor is active, the plain-text
  stats line is also persisted to the file log as a timestamped `INFO` entry at an env-configurable
  interval (`PERF_STATS_LOG_ENABLED`, `PERF_STATS_LOG_INTERVAL_MS`, default 60 s), following the
  standard `INFO` output toggles.
- **Operational output** — `ProcessingResult`/`LogStatus` is the status-and-logging contract,
  `ExceptionDiagnostics` produces compact root-cause reports, and `Output.printSection` /
  `formatSection` renders aligned grouped sections. All output is routed through the synchronized,
  replaceable `LogOutput` boundary, isolated from the live footer rows.
- **Logging** — optional file logging writes per-run files below a literal `<run>` folder renamed
  to `yyyy.MM.dd-NN` archives on graceful shutdown (`!`-prefixed when a previous run was
  interrupted); `TerminalSessionCaptureController` mirrors console output and submitted input into
  `terminal-session.log`; file logs are always ANSI-stripped plain text.
- **Shared state** — `ModuleManager` is the process-wide static registry: volatile fields for the
  built-in modules, a type-keyed module map (`addModule(Class<T>, T)`, `getModule(Class<T>)`), and
  a string-keyed additional-modules map. `requireModule` and `requireAdditionalModule` return
  status so callers can stop when a dependency module is missing or has the wrong type.
- **Lifecycle** — `CoreLifecycleStatus` exposes the `CoreLifecycleState` state and message,
  `CoreRuntimeStatus.capture()` returns a live operational snapshot without secret values, and
  `ShutdownController`/`ShutdownHandler` make process shutdown replaceable for embedded hosts.
- **Ecosystem position** — core is the L0 layer consumed by L1 integration SDKs and L2 services
  through `LxAppStarterInt` starters and shared `ModuleManager` modules. It ships as a library JAR,
  not an application server.

## Requirements

- Java 21
- Maven 3.8+ for building from source
- Spring Boot `4.2.0` or a deliberately verified compatible Boot 4 line when using `SslSetter`
- Jackson `3.1.8` or the exact Boot-managed compatible line when consuming core's Jackson-bearing
  APIs

See the [migration guide](docs/1.5.0/migration.md) before mixing core with existing Spring or Jackson
dependencies.

## Build and test

Run the canonical verification command from the repository root:

```bash
mvn -B -ntp -f core/pom.xml clean verify
```

The build treats compiler warnings as errors, runs JUnit tests, and produces a JaCoCo report at
`core/target/site/jacoco/index.html`.

## Install locally

Maven Central does not provide the current snapshot. Install it into the local Maven repository from
this source tree:

```bash
mvn -B -ntp -f core/pom.xml clean install
```

Dependency:

```xml
<dependency>
    <groupId>io.github.dp-3510</groupId>
    <artifactId>core</artifactId>
    <version>1.5.1-beta-01-SNAPSHOT</version>
</dependency>
```

During migration, do not mix the old `DP-3510-frameworks:core` artifact with the current artifact on
one classpath. Because their Maven coordinates and Java package names differ, the two artifacts can
coexist as distinct binaries while each copy owns independent static `ModuleManager` state, so modules,
environment, secrets, terminal ownership, and lifecycle state can split. Remove the old artifact before
recompiling a consumer; see the [migration guide](docs/1.5.0/migration.md) and the
[integration guide](docs/1.5.0/integration/README.md).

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
import io.github.dp3510.core.tools.debugging.ProcessingResult;

ProcessingResult<Boolean> result = CoreBootstrap.builder()
    .appVersion("1.0.0")
    .environment(Environment.of(configurationValues))
    .startTerminal(false)
    .build()
    .start();
```

Legacy startup remains present in the renamed API:

```java
import io.github.dp3510.core.main.CoreStarter;

new CoreStarter("1.0.0").processing();
```

Result-returning startup is available through an overload or the explicit result method:

```java
ProcessingResult<Boolean> result = new CoreStarter("1.0.0").processingWithResult();
ProcessingResult<Boolean> injectedResult = new CoreStarter("1.0.0").processing(Environment.of(values));
```

Optional terminal startup:

```java
import io.github.dp3510.core.main.ModuleManager;

ModuleManager.initTerminal();
ModuleManager.getTerminal().start();
```

The enhanced interactive terminal is Unix-specific in the current implementation. Read the
[platform-support guide](docs/1.5.0/platform-support.md) before relying on terminal behavior outside
Linux or inside detached containers.

## Upper-layer integration

Use type-safe modules when possible:

```java
ModuleManager.addModule(MyAdapter.class, adapter);
ProcessingResult<MyAdapter> adapterResult = ModuleManager.requireModule(MyAdapter.class);
```

String-keyed additional modules remain available for dynamic contracts. The legacy plural methods keep
their original `void` signatures; use the singular methods when registration status is needed:

```java
ModuleManager.addAdditionalModules("legacy-module", module);
boolean registered = ModuleManager.addAdditionalModule("my-module", module);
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

- [1.5.1-beta-01-SNAPSHOT documentation](docs/1.5.0/README.md) (the `docs/1.5.0` tree covers the
  unreleased 1.5.x line)
- [Migration guide](docs/1.5.0/migration.md)
- [Platform support](docs/1.5.0/platform-support.md)
- [Architecture](docs/1.5.0/architecture/README.md)
- [Environment contracts](docs/1.5.0/arguments/README.md)
- [Components](docs/1.5.0/components/README.md)
- [Terminal](docs/1.5.0/terminal/README.md)
- [Integration](docs/1.5.0/integration/README.md)

Historical documentation:

No separate 1.4.0 documentation tree is present in this repository. Compatibility notes in the
`1.4.5` changelog section describe the historical pre-migration design, not current compatibility.

Project files:

- [Changelog](CHANGELOG.md)
- [Release process](RELEASING.md)
- [Contributing](CONTRIBUTING.md)
- [Security policy](SECURITY.md)
- [Code of conduct](CODE_OF_CONDUCT.md)

## License

Copyright 2026 Dmytro Pylypenko.

Licensed under the [Apache License, Version 2.0](LICENSE).
