# Core Framework Documentation

Welcome to the documentation for the **own-frameworks:core** library (version `1.2.1-SNAPSHOT`).

This library is a reusable Java 21 bootstrap layer. It reads configuration from environment variables, manages secrets (directly or via HashiCorp Vault), builds HTTP clients with optional mTLS, wires SSL into Spring Boot's embedded Tomcat, and provides an interactive terminal CLI.

## What this library is

- A **library JAR**, not a standalone application — it has no `main` method.
- A **configuration and tooling bootstrap** that consuming applications call before their own startup logic.
- **100% environment-variable driven** — there are no `application.properties` or YAML files inside this project.

## What this library is not

- It does not start a Spring Boot application by itself.
- It does not define REST endpoints or business logic.
- It does not ship with tests or sample configuration files.

## Documentation map

| Section | Location | Description |
|---------|----------|-------------|
| **Overview & architecture** | [architecture/](architecture/) | How the library is structured and how it boots |
| **Environment variables** | [arguments/](arguments/) | One file per variable — type, purpose, examples |
| **Components** | [components/](components/) | Detailed docs for each major class |
| **Terminal CLI** | [terminal/](terminal/) | Interactive commands available at runtime |
| **Integration guide** | [integration/](integration/) | How to use this library in your own application |

## Quick start (for consuming applications)

```java
import core.main.CoreStarter;

public class Main {
    public static void main(String[] args) {
        // 1. Bootstrap the core layer
        new CoreStarter().processing();

        // 2. Run your own application logic (e.g. Spring Boot)
        SpringApplication.run(MyApp.class, args);
    }
}
```

Your Spring Boot application must include `core` in its component scan so that `SslSetter` is registered:

```java
@SpringBootApplication(scanBasePackages = {"your.app", "core"})
```

## Required environment variables

At minimum, these variables must be set **before** calling `CoreStarter.processing()`:

### Always required (basic bootstrap)

| Variable | Category |
|----------|----------|
| `CORE_AUTO_START` | [main](arguments/main/CORE_AUTO_START.md) |
| `IS_APP_ACTIVE` | [main](arguments/main/IS_APP_ACTIVE.md) |
| `APP_NAME` | [main](arguments/main/APP_NAME.md) |
| `APP_VERSION` | [main](arguments/main/APP_VERSION.md) |
| `TOGGLE_TIME_HOURS` | [debugging](arguments/debugging/TOGGLE_TIME_HOURS.md) |
| `INFO_OUT_PUT` | [debugging](arguments/debugging/INFO_OUT_PUT.md) |
| `WARNING_OUT_PUT` | [debugging](arguments/debugging/WARNING_OUT_PUT.md) |
| `ERROR_OUT_PUT` | [debugging](arguments/debugging/ERROR_OUT_PUT.md) |
| `EXCEPTION_OUT_PUT` | [debugging](arguments/debugging/EXCEPTION_OUT_PUT.md) |

### Required when `CORE_AUTO_START=true`

All network, vault, clients, and secret variables. See the full index at [arguments/README.md](arguments/README.md).

## Bootstrap phases

```
Phase 1 (always)
├── Build debugging + main configurations from env
└── Build basic tools (ObjectMapper, Scanner)

Phase 2 (only if CORE_AUTO_START=true)
├── Build vault + network + clients configurations
├── Build HTTP clients (first pass, before secrets)
├── Load secrets (env → Vault API)
├── Rebuild HTTP clients (second pass, with secrets loaded)
└── Log "CORE LAYER LOGS ENDS HERE"
```

After Phase 2, Spring Boot starts and `SslSetter` applies SSL settings to Tomcat using the loaded network config and secrets.

## Technology stack

| Technology | Version | Purpose |
|------------|---------|---------|
| Java | 21 | Language |
| Spring Boot Web | 3.5.11 | Tomcat SSL customization, dependency BOM |
| Jackson | 2.17.4 | JSON parsing (Vault responses) |
| Java HttpClient | built-in | HTTP clients for Vault and outbound calls |

## Source code layout

```
src/main/java/core/
├── main/              Entry point (CoreStarter) and global registry (ModuleManager)
├── configs/           Immutable configuration POJOs
├── module_builders/   Builders that read env vars → configs & HTTP clients
├── loaders/           Secret loading (env + remote/Vault)
├── setters/           Spring SSL wiring + terminal command registration
├── secrets/           In-memory secret store
├── terminal/          Interactive CLI
├── tools/             Parsing, Vault adapter, debugging utilities
└── interfaces/        Extension-point contracts
```
