# Core Framework Documentation

Documentation for the **`io.github.dp-3510:core`** library, version `1.5.1-beta-01-SNAPSHOT`.

Core is a Java 21 library for JVM applications. It reads configuration from environment variables,
manages secrets directly from the environment or through HashiCorp Vault, builds HTTP clients with
optional mTLS, wires SSL into compatible Spring Boot embedded Tomcat applications when Spring is used,
provides an interactive terminal that can run in its own console stream, and exposes runtime/module
state for operational debugging. It is a library JAR, not a standalone application server.

`1.5.1-beta-01-SNAPSHOT` is a development snapshot and is not available as a Maven Central release. This line
contains breaking coordinate, package, and dependency migrations relative to the historical
`DP-3510-frameworks:core` and `core.*` line; read the [migration guide](migration.md) before consuming
or upgrading it.

This `docs/1.5.0` tree documents the whole unreleased 1.5.x line. The coordinated artifact advanced
from `1.5.0-beta-01-SNAPSHOT` to `1.5.1-beta-01-SNAPSHOT` during the line (adding the reusable terminal
progress API described in [components/TerminalProgress.md](components/TerminalProgress.md) and the live
performance metrics row described in
[components/PerformanceMonitor.md](components/PerformanceMonitor.md)); no separate `docs/1.5.1` tree
exists yet.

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
| **Terminal CLI** | [terminal/](terminal/) | Interactive commands, line editing, output isolation |
| **Integration guide** | [integration/](integration/) | How to consume core from an application |
| **Migration guide** | [migration.md](migration.md) | Breaking coordinate/package/dependency migration, compatibility matrix, downstream checklist |
| **Platform support** | [platform-support.md](platform-support.md) | Linux verification, Unix terminal behavior, Windows/macOS non-parity caveats, file-logging filenames |
| **Known design constraints** | [known-issues.md](known-issues.md) | Remaining limitations and compatibility constraints |

## Quick start (for consuming applications)

```java
import io.github.dp3510.core.main.CoreBootstrap;
import io.github.dp3510.core.main.ModuleManager;

public class Main {
    public static void main(String[] args) {
        // 1. Bootstrap the core layer; the application version is provided in code
        CoreBootstrap.builder().appVersion("1.0.0").build().start();

        // 2. Start the interactive terminal (optional, keeps the JVM alive)
        ModuleManager.initTerminal();
        ModuleManager.getTerminal().start();

        // 3. Run your own application logic (for example Spring Boot)
    }
}
```

Core can bootstrap with no environment variables. Enable full initialization with
`CORE_AUTO_START=true`; feature-specific settings are required only when that feature is enabled.

If your application embeds a web server and wants core's SSL wiring, prefer compile-time-safe import
of `SslSetter`:

```java
import io.github.dp3510.core.setters.SslSetter;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@Import(SslSetter.class)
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
`SslSetter` unregistered, so core's port/SSL customization is not applied; without other Spring
configuration, embedded Tomcat starts on its default port with SSL off.

## Boot contracts summary

Everything an application can customize on boot:

| Contract | How |
|----------|-----|
| Main / debugging / file-logging / performance / network / vault / clients configuration | environment variables, one per value — [arguments/](arguments/) |
| Network secrets (`KEY_STORE_PWD`, `TRUST_STORE_PWD`) | environment variables or Vault — [arguments/secrets/](arguments/secrets/) |
| Vault path & token for remote secret loading | environment variables — [arguments/secrets/](arguments/secrets/) |
| Application version | `CoreBootstrap.builder().appVersion("x.y.z")` or `ModuleManager.setAppVersion("x.y.z")` |
| Business activity flag | `$ start` / `$ stop` terminal commands or `IS_APP_ACTIVE` on boot |
| Terminal commands | `Terminal.placeCommand` / `replaceCommand` / `removeCommand` |
| Interactive input for commands | `ModuleManager.getScanner()` |
| Shared modules between layers | `ModuleManager.addModule(Class<T>, object)` or string-keyed additional modules |
| Runtime state snapshot | `CoreRuntimeStatus.capture()` or `$ runtime-stats` |

## Version

`1.5.1-beta-01-SNAPSHOT`. The Maven build filters `core-version.properties`; `CoreVersion` reads that
resource at runtime and `MainConfigurations.CORE_VERSION` exposes it. A snapshot cannot be the Maven
Central release version. Any future non-SNAPSHOT release requires the manual version, signing,
namespace, migration, and portal-review decisions documented in [RELEASING.md](../../RELEASING.md).
The use of `1.5.1-beta-01-SNAPSHOT` despite breaking migration is intentional but tense with strict
semantic-versioning expectations; see [migration.md](migration.md).
