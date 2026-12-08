# Core Framework Documentation

Documentation for the **`DP-3510-frameworks:core`** library, version `1.5.0-SNAPSHOT`.

Core is the L0 infrastructure-first operational runtime of the framework stack. It reads configuration
from environment variables, manages secrets directly from the environment or through HashiCorp Vault,
builds HTTP clients with optional mTLS, wires SSL into Spring Boot's embedded Tomcat when Spring is used,
provides an interactive terminal that runs in its own console stream, and exposes runtime/module state for
operational debugging.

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
| **Known design constraints** | [known-issues.md](known-issues.md) | Remaining limitations and compatibility constraints |

## Quick start (for consuming applications)

```java
import core.main.CoreBootstrap;
import core.main.ModuleManager;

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

If your application embeds a web server and wants core's SSL wiring, include `core` in the Spring
component scan so `SslSetter` is registered:

```java
@SpringBootApplication(scanBasePackages = {"your.app", "core"})
```

## Boot contracts summary

Everything an application can customize on boot:

| Contract | How |
|----------|-----|
| Main / debugging / network / vault / clients configuration | environment variables, one per value — [arguments/](arguments/) |
| Network secrets (`KEY_STORE_PWD`, `TRUST_STORE_PWD`) | environment variables or Vault — [arguments/secrets/](arguments/secrets/) |
| Vault path & token for remote secret loading | environment variables — [arguments/secrets/](arguments/secrets/) |
| Application version | `CoreBootstrap.builder().appVersion("x.y.z")` or `ModuleManager.setAppVersion("x.y.z")` |
| Business activity flag | `$ start` / `$ stop` terminal commands or `IS_APP_ACTIVE` on boot |
| Terminal commands | `Terminal.placeCommand` / `replaceCommand` / `removeCommand` |
| Interactive input for commands | `ModuleManager.getScanner()` |
| Shared modules between layers | `ModuleManager.addModule(Class<T>, object)` or string-keyed additional modules |
| Runtime state snapshot | `CoreRuntimeStatus.capture()` or `$ runtime-stats` |

## Version

`1.5.0-SNAPSHOT`. The Maven build filters `core-version.properties`; `CoreVersion` reads that
resource at runtime and `MainConfigurations.CORE_VERSION` exposes it. Bump `core/pom.xml` when
releasing; the runtime value follows automatically.
