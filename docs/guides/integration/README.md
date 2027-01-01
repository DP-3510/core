# Integration guide

How to consume `io.github.dp-3510:core` version `2.0.1` from an application or upper
framework layer.

Core is an infrastructure-first operational runtime, not a web framework or Spring Boot replacement.
It prepares configuration, secrets, clients, terminal operations, output, modules, and lifecycle state
so SDKs and applications can concentrate on domain logic. It can run below a Spring Boot service or a
plain long-running Java process.

## 1. Install the library

The released `2.0.x` artifact resolves from Maven Central as a normal dependency. When developing
core itself, install it locally first:

```bash
mvn -B -ntp -f core/pom.xml clean install
```

Run the command from the core repository clone root.

Dependency:

```xml
<dependency>
    <groupId>io.github.dp-3510</groupId>
    <artifactId>core</artifactId>
    <version>2.0.1</version>
</dependency>
```

Requirements: Java 27. `spring-boot-starter-webmvc` is optional in core; Spring applications provide
their own Spring Boot dependency. Deployments without a local JDK can use the
[jlink runtime image](jlink-runtime.md) instead of a full JDK/JRE.

## 2. Compatibility and imports

Core `2.0.x` uses the `io.github.dp3510.core` package root. Spring applications should
prefer compile-time import of the SSL customizer:

```java
import io.github.dp3510.core.setters.SslSetterModule;
import org.springframework.context.annotation.Import;

@Import(SslSetterModule.class)
@SpringBootApplication
public class Application {
}
```

When component scanning is used instead, the core package name must be exact:

```java
@SpringBootApplication(scanBasePackages = {"your.app", "io.github.dp3510.core"})
```

The scan string is not compile-checked. A stale value such as `"core"` can compile while silently
leaving `SslSetterModule` unregistered, so core's port/SSL customization is not applied; without other
Spring configuration, embedded Tomcat starts on its default port with SSL off. Existing downstream
infra-plane integration evidence scans
`{"infra_plane", "core"}`; that stale string is cited only as a migration warning, and downstream
repositories are not edited in this core initiative.

During migration, do not mix the old `DP-3510-frameworks:core` artifact with the current
`io.github.dp-3510:core` artifact on one classpath. Because their Maven coordinates and Java package
names differ, the two artifacts can coexist as distinct binaries while each copy owns independent
static `ModuleManager` state. Modules, runtime variables, secrets, terminal ownership, and lifecycle
state can then split between the two copies. Remove the old artifact before recompiling a consumer on
the current artifact.

The legacy `1.5.x` names (`VaultServerAddapter`, `Command_Setter`, the deprecated `void` builder
entry points) were removed in `2.0.0`; only the corrected `*Module` names and
`buildBasicModules`-style result-returning methods exist under the current package root — see
[migration](../migration.md).

## 3. Bootstrap through CoreBootstrapModule

Preferred minimal bootstrap:

```java
ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
    .appVersion("1.0.0")
    .startTerminal(false)
    .build()
    .start();

if (!result.getSuccess())
    return;
```

With explicit configuration (the `.variables(...)` / `VariablesModule` API
requires core `2.1.0` — the upcoming release; on the published `2.0.x` line use
`.environment(EnvironmentModule.of(values))` instead):

```java
Map<String, String> values = new HashMap<>();
values.put("MAIN_MODULE_CORE_AUTO_START", "false");
values.put("MAIN_MODULE_APP_NAME", "my-service");

ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
    .appVersion("1.0.0")
    .variables(VariablesModule.of(values))
    .startTerminal(false)
    .build()
    .start();
```

Use `startTerminal(true)` only for applications that intentionally own the interactive process
console. The lower-level `CoreStarterModule` API remains available:

```java
ProcessingResult<Boolean> result =
    new CoreStarterModule("1.0.0", variables).processingWithResult();
```

## 4. Typed variables access

> **Requires core `2.1.0`** (the upcoming release). On the published `2.0.x`
> line the same contract is `interfaces.environment.LxEnvironmentInt`
> implemented by `tools.EnvironmentModule`, read through
> `ModuleManager.getEnvironment()`.

Upper layers can use the same typed parsing API core uses internally instead of repeating raw
`System.getenv` and `Parse` calls:

```java
LxVariablesInt variables = ModuleManager.getVariables();

ProcessingResult<Boolean> enabledResult = variables.parseBoolean("FEATURE_ENABLED", false);
ProcessingResult<Integer> workersResult = variables.parseInt("WORKER_COUNT", 4);
ProcessingResult<Integer> portResult = variables.parsePort("MAIN_MODULE_APP_PORT", 8080);
ProcessingResult<String> modeResult = variables.parseString("APP_MODE", "standalone");
```

The no-default overloads fail when a value is missing or invalid. The default overloads use the default
only when the variable is missing or empty; invalid supplied values still fail validation.

## 5. Configuration examples

### Basic bootstrap only

```bash
MAIN_MODULE_CORE_AUTO_START=false
MAIN_MODULE_IS_APP_ACTIVE=false
MAIN_MODULE_APP_NAME=my-app
```

### Plain HTTP bootstrap

```bash
MAIN_MODULE_CORE_AUTO_START=true
MAIN_MODULE_IS_APP_ACTIVE=false
MAIN_MODULE_APP_NAME=my-app
MAIN_MODULE_APP_PORT=8080
NETWORK_MODULE_SSL_ENABLED=false
VAULT_MODULE_USE=false
BUILD_DEFAULT_HTTP_CLIENT=true
HTTP_REQUESTS_TIME_OUT_MS=30000
```

### HTTPS with variable secrets and a one-way TLS custom client

```bash
MAIN_MODULE_CORE_AUTO_START=true
MAIN_MODULE_APP_PORT=8443
NETWORK_MODULE_SSL_ENABLED=true
NETWORK_MODULE_SSL_CONTEXT_NAME=TLS
NETWORK_MODULE_TLS_VERSION=TLSv1.3
NETWORK_MODULE_MTLS_ENABLED=false
NETWORK_MODULE_KEY_STORE_PATH=./certs/service-keystore.p12
NETWORK_MODULE_KEY_STORE_TYPE=PKCS12
NETWORK_MODULE_KEY_STORE_ALIAS=service
NETWORK_MODULE_KEY_STORE_PWD=...
NETWORK_MODULE_TRUST_STORE_PATH=./certs/service-truststore.p12
NETWORK_MODULE_TRUST_STORE_TYPE=PKCS12
NETWORK_MODULE_TRUST_STORE_PWD=...
BUILD_CUSTOM_HTTP_CLIENT=true
```

With `NETWORK_MODULE_MTLS_ENABLED=false`, `CustomHttpClientBuilder` uses the truststore for one-way TLS and does not
install client-certificate key managers. `NETWORK_MODULE_KEY_STORE_PWD` is still shown here because variables
network-secret loading and server-side SSL wiring have separate requirements.

### Vault-backed HTTPS/mTLS custom client

```bash
MAIN_MODULE_CORE_AUTO_START=true
NETWORK_MODULE_SSL_ENABLED=true
NETWORK_MODULE_MTLS_ENABLED=true
BUILD_CUSTOM_HTTP_CLIENT=true
VAULT_MODULE_USE=true
VAULT_MODULE_PROTOCOL=https
VAULT_MODULE_HOST=vault.example.invalid
VAULT_MODULE_PORT=8200
VAULT_MODULE_SECRET_PATH=secret/data/service/network
VAULT_MODULE_SECRET_TOKEN=...
```

The Vault payload must contain `NETWORK_MODULE_KEY_STORE_PWD` and `NETWORK_MODULE_TRUST_STORE_PWD`. With `NETWORK_MODULE_MTLS_ENABLED=true`, the
custom client uses the truststore for server verification and the keystore for client-certificate
authentication. Prefer configuring trust for the Vault certificate. The trust-all client is only an
explicit final fallback.

## 6. Upper-layer module integration

Prefer type-safe registration for concrete contracts:

```java
boolean registered = ModuleManager.addModule(MyAdapter.class, adapter);
if (!registered)
    return;

ProcessingResult<MyAdapter> adapterResult = ModuleManager.requireModule(MyAdapter.class);
if (!adapterResult.getSuccess())
    return;

MyAdapter resolvedAdapter = adapterResult.getData();
```

Use string keys only when a dynamic or cross-layer key is required. Required access can still be typed:

```java
boolean registered = ModuleManager.addAdditionalModule("example-adapter", adapter);
ProcessingResult<MyAdapter> adapterResult =
    ModuleManager.requireAdditionalModule("example-adapter", MyAdapter.class);
```

## 7. Terminal integration

```java
ModuleManager.initTerminal();
TerminalModule terminal = ModuleManager.getTerminal();
terminal.placeCommand("$ my-command", new MyCommand());
terminal.start();
```

Command names are normalized to bare lowercase kebab keys `[a-z0-9][a-z0-9-]*`; a single leading
`$` is accepted as a cosmetic sigil and stripped at registration and at parse time.
Commands implement `LxCommandInt`
(`processing(TerminalCommandInvocation) → ProcessingResult<Boolean>`; `fetchInteractiveInput()`
declares whether the command may read stdin — default `false`; interactive commands override to `true` —
and `interrupt()` is the cooperative-cancellation hook). Use `replaceCommand` to override
built-ins and `removeCommand` to disable commands. The terminal thread is a daemon by default;
use `ModuleManager.initTerminal(false)` when it must be non-daemon (keep the JVM alive).

Long-running upper-layer work can reuse core's terminal progress output through
`ModuleManager.getTerminalProgressController()`: `TerminalProgressRunnerModule` for synchronous
compositions and `TerminalProgressCommandAdapter` for interruption-aware `$` commands. Live sessions
form a nestable stack — a start while other sessions are live attaches to the innermost non-final
session as a child and the rows render root→leaf — so layer sessions may overlap, though the
`core-bootstrap` session always completes before terminal startup and never nests under later work.
See [core/terminal/TerminalProgress.md](../../core/terminal/TerminalProgress.md).

## 8. Observability and lifecycle

```java
CoreLifecycleStatus lifecycleStatus = ModuleManager.getCoreLifecycleStatus();
CoreRuntimeStatus runtimeStatus = CoreRuntimeStatus.capture();
```

`CoreRuntimeStatus` is a live operational snapshot of lifecycle, application identity, runtime tools,
HTTP clients, module registrations, and secret keys. It does not expose secret values and can be used by
upper layers when building remote service reports.

Terminal commands `$ rtm-stats`, `$ main-stats`, `$ ntw-stats`, `$ vlt-stats`,
`$ cli-stats`, and `$ prf-stats` print runtime state and configuration. `ProcessingResult` and `Output` provide structured operational
logging and readable variable output. Secret-like values are redacted by `Output` by default.

## 9. Shutdown integration

Standalone interactive services can use `$ terminate`. Embedded hosts can replace process shutdown
behavior before startup:

```java
ShutdownControllerModule.setShutdownHandler(new ShutdownHandler() {
    @Override
    public void shutdown(int status) {
        // host-specific cleanup or no-op
    }
});
```

Restore the default behavior with `ShutdownControllerModule.resetToDefault()`.

## Additional integration guides

- [Java 27 Docker application setup](docker-java-27.md)
- [jlink runtime image](jlink-runtime.md) — self-contained JDK 27 runtime for JDK-free deployments
- [Core interfaces and upper-layer examples](interfaces.md)
- [Lx layers](lx-layers.md)
- [Lx modules and shared module registration](modules.md)
**Last verified:** 2.1.0 — 2027-01-01
