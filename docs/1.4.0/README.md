# Core Framework Documentation

Documentation for the **DP-3510-frameworks:core** library, version `1.3.0`.

Core is the L0 bootstrap layer of the framework stack. It reads configuration from environment
variables, manages secrets (directly from env or via HashiCorp Vault), builds HTTP clients with
optional mTLS, wires SSL into Spring Boot's embedded Tomcat, and provides an interactive terminal
that runs in its own console stream — application output never breaks the command you are typing.

## What this library is

- A **library JAR**, not a standalone application — it has no `main` method.
- A **configuration and tooling bootstrap** that consuming applications call before their own
  startup logic.
- **Environment-variable driven for configuration** — there are no `application.properties` or
  YAML files inside this project. Since `1.3.0` the application version is **not** an environment
  variable anymore: it is set in code via the `CoreStarter` constructor or `ModuleManager`.
- A **terminal host** with built-in commands and a registration API for layers above it.
- A **structured output toolkit** for readable arrays, maps, objects, terminal sections and
  `ProcessingResult` payload output.

## What this library is not

- It does not start a Spring Boot application by itself.
- It does not define REST endpoints or business logic.
- It does not know anything about the layers built on top of it — this documentation describes
  core only.

## Documentation map

| Section | Location | Description |
|---------|----------|-------------|
| **Overview & architecture** | [architecture/](architecture/) | How the library is structured, boot phases, threads |
| **Boot contracts (environment variables)** | [arguments/](arguments/) | One file per variable — type, purpose, examples |
| **Components** | [components/](components/) | Detailed docs for each class |
| **Terminal CLI** | [terminal/](terminal/) | Interactive commands, line editing, output isolation |
| **Integration guide** | [integration/](integration/) | How to consume core from an application |
| **Known issues** | [known-issues.md](known-issues.md) | Where behaviour differs from what the naming implies |

## Quick start (for consuming applications)

```java
import core.main.CoreStarter;
import core.main.ModuleManager;

public class Main {
    public static void main(String[] args) {
        // 1. Bootstrap the core layer, version goes in code since 1.3.0
        new CoreStarter("1.0.0").processing();

        // 2. Start the interactive terminal (optional, keeps the JVM alive)
        ModuleManager.initTerminal();
        ModuleManager.getTerminal().start();

        // 3. Run your own application logic (e.g. Spring Boot)
    }
}
```

If your application embeds a web server and wants core's SSL wiring, include `core` in the Spring
component scan so `SslSetter` is registered:

```java
@SpringBootApplication(scanBasePackages = {"your.app", "core"})
```

## Boot contracts summary

Everything an application can customize on boot:

| Contract | How | Since |
|----------|-----|-------|
| Main / debugging / network / vault / clients configuration | environment variables, one per value — [arguments/](arguments/) | 1.2.x |
| Network secrets (`KEY_STORE_PWD`, `TRUST_STORE_PWD`) | environment variables or Vault — [arguments/secrets/](arguments/secrets/) | 1.2.x |
| Vault path & token for remote secret loading | environment variables — [arguments/secrets/](arguments/secrets/) | 1.2.x |
| Application version | `new CoreStarter("x.y.z")` or `ModuleManager.setAppVersion("x.y.z")` | 1.3.0 |
| Business activity flag | `$ start` / `$ stop` terminal commands or `IS_APP_ACTIVE` on boot | 1.2.x |
| Terminal commands | `Terminal.placeCommand` / `replaceCommand` / `removeCommand` | 1.2.x |
| Interactive input for commands | `ModuleManager.getScanner()` | 1.2.x |
| Shared modules between layers | `ModuleManager.addAdditionalModules("kebab-key", object)` | 1.2.x |

## Version

`1.3.0`. The version lives in two places and must be bumped together:
`core/pom.xml` and `MainConfigurations.CORE_VERSION`.
