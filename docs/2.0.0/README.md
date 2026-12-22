# Core Framework Documentation

Documentation for the **`io.github.dp-3510:core`** library, version `2.0.0-beta-01-SNAPSHOT`.

Core is a Java 21 library for JVM applications. It reads configuration from environment variables,
manages secrets directly from the environment or through HashiCorp Vault, builds HTTP clients with
optional mTLS, wires SSL into compatible Spring Boot embedded Tomcat applications when Spring is used,
provides an interactive terminal that can run in its own console stream, and exposes runtime/module
state for operational debugging. It is a library JAR, not a standalone application server.

`2.0.0-beta-01-SNAPSHOT` is a development snapshot and is not available as a Maven Central release. This line
contains breaking coordinate, package, and dependency migrations relative to the historical
`DP-3510-frameworks:core` and `core.*` line; read the [migration guide](migration.md) before consuming
or upgrading it.

This `docs/2.0.0` tree documents the current unreleased 2.0.0 line
(`2.0.0-beta-01-SNAPSHOT`), renamed from the former `docs/1.5.0` tree. Feature-introduction
notes keep their original `1.x` "since" tags for history; see
[migration.md](migration.md) for the breaking changes in this line.

## What this library is

- A **library JAR**, not a standalone application — it has no `main` method.
- A **configuration and tooling bootstrap** that consuming applications call before their own
  startup logic.
- **Environment-variable driven for configuration**, with safe defaults since `1.4.5`. There are
  no `application.properties` or YAML files inside this project.
- A **terminal host** with built-in commands and a registration API for layers above it.
- A **structured output toolkit** for readable arrays, maps, objects, terminal sections, and
  `ProcessingResult` payload output.

## What this library is not

- It is not a web framework or a Spring Boot replacement; Spring Boot can run above it when needed.
- It does not start a Spring Boot application by itself.
- It does not define REST endpoints or business logic.
- It does not know anything about the layers built on top of it — this documentation describes
  core only.

## Documentation map

| Section | Location | Description |
|---------|----------|-------------|
| **Getting started** | [getting-started.md](getting-started.md) | Build a core-based application from zero |
| **Usage guides** | [usage/](usage/) | Configuration, terminal, logging, output, modules |
| **Overview & architecture** | [architecture/](architecture/) | How the library is structured, boot phases, threads |
| **Boot contracts (environment variables)** | [arguments/](arguments/) | One file per variable — type, default, purpose, examples |
| **Components** | [components/](components/) | Detailed docs for each class |
| **Network adapter** | [network/](network/) | Universal HTTP egress: contract, configuration, error model, progress |
| **Execution framework** | [execution/](execution/) | Workload/task/cycle engine: contracts, config resolution, strategies, cancellation; quick path: [usage/execution-quickstart.md](usage/execution-quickstart.md) |
| **Performance module** | [performance/](performance/) | perf-module policies, CPU/thread and memory/GC configuration; quick path: [usage/performance-tuning.md](usage/performance-tuning.md) |
| **Terminal CLI** | [terminal/](terminal/) | Interactive commands, line editing, output isolation |
| **Logging** | [logging/](logging/) | Two-level log tree, `FILE_LOGGING_*` surface, per-task logs, `$ log-sessions` / `$ log-audit` |
| **Conventions** | [conventions/](conventions/README.md) | Module orientation, `$` command naming rules and registry, coding style, [progress vs `MESSAGE` reporting](usage/progress-and-messages.md) |
| **Integration guide** | [integration/](integration/) | How to consume core from an application |
| **Migration guide** | [migration.md](migration.md) | Breaking coordinate/package/dependency migration, compatibility matrix, downstream checklist |
| **Platform support** | [platform-support.md](platform-support.md) | Linux verification, Unix terminal behavior, Windows/macOS non-parity caveats, file-logging filenames |
| **Known design constraints** | [known-issues.md](known-issues.md) | Remaining limitations and compatibility constraints |

## Quick start (for consuming applications)

```java
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.core.ModuleManager;

public class Main {
    public static void main(String[] args) {
        // 1. Bootstrap the core layer; the application version is provided in code
        CoreBootstrapModule.builder().appVersion("1.0.0").build().start();

        // 2. Start the interactive terminal (optional, keeps the JVM alive)
        ModuleManager.initTerminal();
        ModuleManager.getTerminal().start();

        // 3. Run your own application logic (for example Spring Boot)
    }
}
```

Core can bootstrap with no environment variables. Enable full initialization with
`MAIN_MODULE_CORE_AUTO_START=true`; feature-specific settings are required only when that feature is enabled.

If your application embeds a web server and wants core's SSL wiring, prefer compile-time-safe import
of `SslSetterModule`:

```java
import io.github.dp3510.core.setters.SslSetterModule;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@Import(SslSetterModule.class)
@SpringBootApplication
public class Application {
}
```

Component scanning can be used instead, but the core package string must be exactly
`io.github.dp3510.core`:

```java
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = {"your.app", "io.github.dp3510.core"})
```

A stale scan string such as `"core"` still compiles because it is only text, but it silently leaves
`SslSetterModule` unregistered, so core's port/SSL customization is not applied; without other Spring
configuration, embedded Tomcat starts on its default port with SSL off.

## Boot contracts summary

Everything an application can customize on boot:

| Contract | How |
|----------|-----|
| Main / debugging / file-logging / performance / performance-tuning / execution / root-protection / security / progress / network / vault / clients / terminal configuration | environment variables, one per value — [arguments/](arguments/) |
| Network secrets (`NETWORK_MODULE_KEY_STORE_PWD`, `NETWORK_MODULE_TRUST_STORE_PWD`) | environment variables or Vault — [arguments/secrets/](arguments/secrets/) |
| Vault path & token for remote secret loading | environment variables — [arguments/secrets/](arguments/secrets/) |
| Application version | `CoreBootstrapModule.builder().appVersion("x.y.z")` or `ModuleManager.setAppVersion("x.y.z")` |
| Business activity flag | `$ start` / `$ stop` terminal commands or `MAIN_MODULE_IS_APP_ACTIVE` on boot |
| Terminal commands | `TerminalModule.placeCommand` / `replaceCommand` / `removeCommand` |
| Interactive input for commands | `ModuleManager.getScanner()` |
| Shared modules between layers | `ModuleManager.addModule(Class<T>, object)` or string-keyed additional modules |
| Runtime state snapshot | `CoreRuntimeStatus.capture()` or `$ rtm-stats` |

## Version

`2.0.0-beta-01-SNAPSHOT`. The Maven build filters `core-version.properties`; `CoreVersion` reads that
resource at runtime and `MainModule.CORE_VERSION` exposes it. A snapshot cannot be the Maven
Central release version. Any future non-SNAPSHOT release requires the manual version, signing,
namespace, migration, and portal-review decisions documented in [RELEASING.md](../../RELEASING.md).
The use of `2.0.0-beta-01-SNAPSHOT` despite breaking migration is intentional but tense with strict
semantic-versioning expectations; see [migration.md](migration.md).
