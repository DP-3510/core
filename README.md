# DP-3510 Core

`io.github.dp-3510:core` is a Java 21 library for JVM applications. It provides environment-driven
bootstrap, configuration, secrets, HTTP clients, SSL wiring for compatible Spring Boot applications,
terminal commands, structured operational output, lifecycle state, and shared modules. It is a library
JAR, not a standalone application server, web framework, or Spring Boot replacement; it can run below
Spring applications or plain long-running Java services.

The current development artifact is `2.0.0-beta-01-SNAPSHOT`. It is not available as a Maven Central release:
this repository has not completed publication, and a `-SNAPSHOT` version is not a Maven Central release
version. During development, build and install the snapshot locally before consuming it from another
project.

This development line contains breaking coordinate, package, and dependency migrations. Consumers of
the historical `DP-3510-frameworks:core` and `core.*` line must use the new Maven coordinates, rewrite
imports to `io.github.dp3510.core.*`, align compatible Spring Boot/Jackson versions, remove mixed old
artifacts, and recompile. See the [migration guide](docs/guides/migration.md).

## Current migration and versioning frame

- Maven coordinates are now `io.github.dp-3510:core:2.0.0-beta-01-SNAPSHOT`; the historical group ID was
  `DP-3510-frameworks`.
- Java packages are now under `io.github.dp3510.core.*`; the historical package root was `core.*`.
- The package rename is source and binary incompatible. The coordinate rename also means Maven treats
  the old and new artifacts as different artifacts.
- The optional Spring integration is aligned with Spring Boot `4.2.0`; core's public Jackson types use
  the Boot-managed Jackson `3.1.8` generation. Consumers using those surfaces must align their own
  dependency versions.
- The maintainer uses `2.0.0-beta-01-SNAPSHOT` as the coordinated pre-release development version
  while treating this as a pre-first-public development line, even though these are breaking changes.
  That is a deliberate versioning exception, not a claim of semantic-version compatibility for old
  consumers. A future non-SNAPSHOT release decision must address this tension explicitly.
- The legacy `1.5.x` compatibility names (`VaultServerAddapter`, `Command_Setter`, the deprecated
  `void` builder entry points, the plural `ModuleManager` additional-module methods, and the
  `configurations_secrets_managment` package segment) were removed in `2.0.0`; only the corrected
  `*Module` names exist.

The historical `1.4.x` design kept `core.*` packages and source/binary compatibility for the old
pre-migration API line. That design is now historical context only; it does not describe compatibility
of the current renamed `2.0.0-beta-01-SNAPSHOT` artifact.

## Feature highlights of the current development line

- Public names are the corrected `*Module` forms (`VaultServerAdapterModule`,
  `CommandSetterModule`, `CoreBootstrapModule`, `CoreStarterModule`, and the rest of the
  module-orientation rename inventory in the [migration guide](docs/guides/migration.md)).
- Result-returning `...WithResult` methods and `ProcessingResult<Boolean>`-returning entry points
  expose bootstrap and loading status; the deprecated `void` shapes were removed in `2.0.0`.
- Configuration can be injected through `io.github.dp3510.core.tools.EnvironmentModule` (the
  `LxEnvironmentInt` contract), so upper layers and tests are not forced to mutate process
  environment variables.
- `EnvironmentModule` provides typed parsing methods (`parseBoolean`, `parseInt`, `parsePort`,
  `parseLong`, `parseString`, and `parseCharArray`) with optional defaults.
- `CoreBootstrapModule` is the preferred upper-layer bootstrap facade and returns
  `ProcessingResult<Boolean>`.
- Type-safe upper-layer module registration is available through `ModuleManager.addModule(Class<T>, T)`
  and `ModuleManager.getModule(Class<T>)`.
- Required module access is available through `ModuleManager.requireModule` and
  `ModuleManager.requireAdditionalModule`. Boolean-returning string-keyed registration is available
  through `addAdditionalModule`, `replaceAdditionalModule`, and `removeAdditionalModule`.
- Live operational snapshots are available through `CoreRuntimeStatus` and the `$ rtm-stats`
  terminal command.
- Reusable terminal progress output renders a strict fixed-width
  `NAME [bar] PCT% ETA DESC` line for bootstrap and long-running commands, composes with the interactive input
  footer, turns red on interruption or failure, prints the final bar directly to standard output with a
  stats-only `ProcessingResult` message, and is driven through `TerminalProgressRunnerModule` or
  `TerminalProgressCommandAdapter`.
- Terminal initialization is idempotent; command names are normalized and terminal threads can be
  daemonized.
- Vault secret loading uses custom and default secure clients first; the trust-all client is only an
  explicit opt-in final fallback.
- `Output` redacts `@Sensitive` fields and secret-like variable, field, map-key, and section names.
- Shutdown behavior is replaceable through `io.github.dp3510.core.lifecycle.ShutdownControllerModule`
  (`setShutdownHandler`) for embedded hosts.
- HTTP retry logging was corrected, invalid retry counts are rejected, and optional retry delays are
  supported.
- Core lifecycle state is observable through `CoreLifecycleStatus`.
- Process logging is synchronized and routed through the replaceable `LogOutputModule`.
- Optional file logging writes run-specific files using `current-run` active folders (with
  `current-run-N` collision variants; legacy `<run>` folders are migrated on recovery) and
  date-index archive names; platform limitations are documented in the
  [platform-support guide](docs/operations/platform-support.md).
- Environment variables have safe defaults; feature-specific values are required only when used.
- Maven metadata, CI, tests, coverage, release artifacts, and open-source project files were added.

## Features

A general scroll of every capability the library provides — not only the ones new in the current
development line.

- **Bootstrap** — `CoreBootstrapModule` is the preferred builder-based facade and
  `CoreStarterModule` the low-level L0 entry point. `CoreBootstrapProgressModule` reports startup
  as a 14-unit `core-bootstrap` step session; all entry points return
  `ProcessingResult<Boolean>` status (the deprecated `void` shapes were removed in `2.0.0`).
- **Configuration** — immutable `*Module` objects in `modules/` (main, debugging,
  file-logging, network, Vault, clients, performance, performance-tuning, execution) are assembled
  from environment variables by the `builders/env/` builders orchestrated through
  `ModuleBuilderControllerModule`. `EnvironmentModule` is an injectable immutable configuration
  source behind the `LxEnvironmentInt` contract with typed parsing (`parseBoolean`, `parseInt`,
  `parsePort`, `parseLong`, `parseString`, `parseCharArray`) and optional defaults.
- **Secrets** — `SecretManagerModule` keeps secrets in memory as `char[]` with scoped
  `use`/`useAndClear` access. `DataLoadControllerModule` loads them from the environment through
  dedicated env loaders or remotely from Vault through `VaultServerAdapterModule` — custom and
  default secure clients first, the trust-all client only as an explicit opt-in final fallback.
  `@Sensitive` marks fields that `Output` redacts.
- **Network and HTTP** — default, custom-TLS, and explicit trust-everyone `HttpClient` builders in
  `builders/clients/`; `NetworkRequestSenderModule` (`LxNetworkClientInt` behind
  `ModuleManager.getNetworkClient()`) with bounded retry attempts, per-attempt timeouts, optional
  retry delays, and stall-aware stream-body buffering; `SslSetterModule` wiring SSL into
  compatible Spring Boot embedded Tomcat applications.
- **Terminal** — an interactive command loop on its own terminal thread. With an interactive TTY,
  `ConsoleControllerModule` switches the console into raw mode and gates output so the typed line is
  protected from concurrent logs; `TerminalInputStreamModule` provides editable input with cursor
  movement and command history; commands run asynchronously through
  `TerminalCommandControllerModule` while the `> ` prompt stays responsive. `CommandSetterModule`
  registers built-ins in three groups —
  main (`$ help`, `$ clear`, `$ gc`, `$ start`, `$ stop`, `$ interrupt`, `$ terminate`), status
  (`$ all-stats`, `$ main-stats`, `$ rtm-stats`, `$ dbg-stats`, `$ ntw-stats`,
  `$ vlt-stats`, `$ cli-stats`, `$ sec-stats`, `$ prf-stats`,
  `$ mod-stats`, `$ log-sessions`, `$ log-audit`, `$ exe-stats`, `$ exe-status`), and management
  (`$ env`, `$ env-var`, `$ env-edit`, `$ rb-tools`, `$ rb-modules`,
  `$ ld-ntw-sec`, `$ rm-sec`).
  `$ interrupt` requests cooperative interruption of the active command thread.
- **Progress output** — the `tools/progress` module renders reusable step or percent sessions as a
  strict fixed-width `NAME [bar] PCT% ETA DESC` line through interactive, pre-terminal, and simple
  renderers. In enhanced mode the row is composed into the footer above the input row, interrupted
  and failed states render red, and `TerminalProgressRunnerModule` plus
  `TerminalProgressCommandAdapter` encode the synchronous and `$`-command compositions with
  exactly-once finalization.
- **Live performance metrics** — `tools/performance` captures an immutable `PerformanceMetrics`
  snapshot from `java.lang.management` MXBeans (heap, non-heap, GC, threads, uptime, system load);
  `PerformanceMonitorModule` refreshes a load-colored metrics row once per second, composed above the
  progress row in the same footer block. `$ prf-stats` toggles the row in interactive mode and
  prints a one-shot performance section in simple mode. While the monitor is active, the plain-text
  stats line is also persisted to the file log as a timestamped `INFO` entry at an env-configurable
  interval (`PERFORMANCE_MODULE_STATS_LOG_ENABLED`, `PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS`, default 60 s), following the
  standard `INFO` output toggles.
- **Operational output** — `ProcessingResult`/`LogStatus` is the status-and-logging contract,
  `ExceptionDiagnostics` produces compact root-cause reports, and `Output.printSection` /
  `formatSection` renders aligned grouped sections. All output is routed through the synchronized,
  replaceable `LogOutputModule` boundary, isolated from the live footer rows.
- **Logging** — optional file logging writes per-run files below a `current-run` folder renamed
  to `yyyy.MM.dd-NN` archives on graceful shutdown (`!`-prefixed when a previous run was
  interrupted); `TerminalSessionCaptureControllerModule` mirrors console output and submitted input into
  `terminal-session.log`; file logs are always ANSI-stripped plain text.
- **Shared state** — `ModuleManager` is the process-wide static registry: volatile fields for the
  built-in modules, a type-keyed module map (`addModule(Class<T>, T)`, `getModule(Class<T>)`), and
  a string-keyed additional-modules map. `requireModule` and `requireAdditionalModule` return
  status so callers can stop when a dependency module is missing or has the wrong type.
- **Lifecycle** — `CoreLifecycleStatus` exposes the `CoreLifecycleState` state and message,
  `CoreRuntimeStatus.capture()` returns a live operational snapshot without secret values, and
  `ShutdownControllerModule`/`ShutdownHandler` make process shutdown replaceable for embedded hosts.
- **Ecosystem position** — core is the L0 layer consumed by L1 integration SDKs and L2 services
  through `LxAppStarterInt` starters and shared `ModuleManager` modules. It ships as a library JAR,
  not an application server.

## Requirements

- Java 21
- Maven 3.8+ for building from source
- Spring Boot `4.2.0` or a deliberately verified compatible Boot 4 line when using `SslSetterModule`
- Jackson `3.1.8` or the exact Boot-managed compatible line when consuming core's Jackson-bearing
  APIs

See the [migration guide](docs/guides/migration.md) before mixing core with existing Spring or Jackson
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
    <version>2.0.0-beta-01-SNAPSHOT</version>
</dependency>
```

During migration, do not mix the old `DP-3510-frameworks:core` artifact with the current artifact on
one classpath. Because their Maven coordinates and Java package names differ, the two artifacts can
coexist as distinct binaries while each copy owns independent static `ModuleManager` state, so modules,
environment, secrets, terminal ownership, and lifecycle state can split. Remove the old artifact before
recompiling a consumer; see the [migration guide](docs/guides/migration.md) and the
[integration guide](docs/guides/integration/README.md).

## Bootstrap

```java
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
    .appVersion("1.0.0")
    .startTerminal(false)
    .build()
    .start();
```

With an injected configuration source:

```java
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
    .appVersion("1.0.0")
    .environment(EnvironmentModule.of(configurationValues))
    .startTerminal(false)
    .build()
    .start();
```

Low-level startup through `CoreStarterModule` returns `ProcessingResult<Boolean>`:

```java
import io.github.dp3510.core.core.CoreStarterModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

ProcessingResult<Boolean> result = new CoreStarterModule("1.0.0").processingWithResult();
ProcessingResult<Boolean> injectedResult =
    new CoreStarterModule("1.0.0").processing(EnvironmentModule.of(values));
```

Optional terminal startup:

```java
import io.github.dp3510.core.core.ModuleManager;

ModuleManager.initTerminal();
ModuleManager.getTerminal().start();
```

The enhanced interactive terminal is Unix-specific in the current implementation. Read the
[platform-support guide](docs/operations/platform-support.md) before relying on terminal behavior outside
Linux or inside detached containers.

## Upper-layer integration

Use type-safe modules when possible:

```java
ModuleManager.addModule(MyAdapter.class, adapter);
ProcessingResult<MyAdapter> adapterResult = ModuleManager.requireModule(MyAdapter.class);
```

String-keyed additional modules remain available for dynamic contracts. The registration methods
return `boolean` status; check it during startup instead of assuming registration succeeded:

```java
boolean added = ModuleManager.addAdditionalModule("my-module", module);
boolean replaced = ModuleManager.replaceAdditionalModule("my-module", other);
Object registered = ModuleManager.getAdditionalModules("my-module");
ProcessingResult<MyModule> moduleResult =
    ModuleManager.requireAdditionalModule("my-module", MyModule.class);
```

`CoreRuntimeStatus.capture()` returns a safe live snapshot of lifecycle, runtime tools, clients,
module registrations, and secret keys without exposing secret values.

Register terminal commands with `TerminalModule.placeCommand`, `replaceCommand`, and `removeCommand`.

## Security notes

- Never use the trust-all HTTP client in production unless the risk is explicitly accepted and
  compensated by network controls.
- Prefer adding a custom Vault CA/certificate to the truststore instead of enabling the trust-all
  Vault fallback.
- Mark secret-bearing object fields with `@Sensitive` before printing objects through `Output`.
- Embedded applications can replace process shutdown behavior through `ShutdownControllerModule`.
- See [SECURITY.md](SECURITY.md).

## Documentation

Current-version documentation (evergreen tree; the frozen `docs/2.0.0/` snapshot
of the 2.0.0 line remains at [docs/2.0.0/README.md](docs/2.0.0/README.md)):

- [Documentation index](docs/README.md)
- [Migration guide](docs/guides/migration.md)
- [Platform support](docs/operations/platform-support.md)
- [Architecture](docs/architecture/README.md)
- [Environment contracts](docs/reference/configuration/variables/README.md)
- [Components](docs/api/components/README.md) and
  [core module pages](docs/core/README.md)
- [Terminal](docs/core/terminal/README.md)
- [Integration](docs/guides/integration/README.md)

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

Licensed under the [GNU General Public License, version 2](LICENSE).
