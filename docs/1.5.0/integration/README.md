# Integration guide

How to consume `DP-3510-frameworks:core` version `1.4.5` from an application or upper framework
layer.

Core is an infrastructure-first operational runtime, not a web framework or Spring Boot replacement.
It prepares configuration, secrets, clients, terminal operations, output, modules, and lifecycle state
so SDKs and applications can concentrate on domain logic. It can run below a Spring Boot service or a
plain long-running Java process.

## 1. Install the library

Build and install locally until public release publication is completed:

```bash
cd core
mvn clean install
```

Dependency:

```xml
<dependency>
    <groupId>DP-3510-frameworks</groupId>
    <artifactId>core</artifactId>
    <version>1.5.0-SNAPSHOT</version>
</dependency>
```

Requirements: Java 21. `spring-boot-starter-web` is optional in core; Spring applications provide
their own Spring Boot dependency.

## 2. Compatibility and imports

Core `1.4.5` keeps the `core.*` package structure used by `1.3.x`, so existing imports do not need to
change. Spring applications can scan the root package when needed:

```java
@SpringBootApplication(scanBasePackages = {"your.app", "core"})
```

Corrected public names `VaultServerAdapter`, `CommandSetter`, and `buildBasicConfigModules` are
available beside the legacy `VaultServerAddapter`, `Command_Setter`, and `builBasicConfigModules`
names. New code should prefer the corrected names; existing `1.3.x` code can continue using the legacy
names.

## 3. Bootstrap through CoreBootstrap

Preferred minimal bootstrap:

```java
ProcessingResult<Boolean> result = CoreBootstrap.builder()
    .appVersion("1.0.0")
    .startTerminal(false)
    .build()
    .start();

if (!result.getSuccess())
    return;
```

With explicit configuration:

```java
Map<String, String> values = new HashMap<>();
values.put("CORE_AUTO_START", "false");
values.put("APP_NAME", "my-service");

ProcessingResult<Boolean> result = CoreBootstrap.builder()
    .appVersion("1.0.0")
    .environment(Environment.of(values))
    .startTerminal(false)
    .build()
    .start();
```

Use `startTerminal(true)` only for applications that intentionally own the interactive process
console. The lower-level `CoreStarter` API remains available:

```java
ProcessingResult<Boolean> result =
    new CoreStarter("1.0.0", environment).processingWithResult();
```

## 4. Typed environment access

Upper layers can use the same typed parsing API core uses internally instead of repeating raw
`System.getenv` and `Parse` calls:

```java
Environment environment = ModuleManager.getEnvironment();

ProcessingResult<Boolean> enabledResult = environment.parseBoolean("FEATURE_ENABLED", false);
ProcessingResult<Integer> workersResult = environment.parseInt("WORKER_COUNT", 4);
ProcessingResult<Integer> portResult = environment.parsePort("APP_PORT", 8080);
ProcessingResult<String> modeResult = environment.parseString("APP_MODE", "standalone");
```

The no-default overloads fail when a value is missing or invalid. The default overloads use the default
only when the variable is missing or empty; invalid supplied values still fail validation.

## 5. Configuration examples

### Basic bootstrap only

```bash
CORE_AUTO_START=false
IS_APP_ACTIVE=false
APP_NAME=my-app
```

### Plain HTTP bootstrap

```bash
CORE_AUTO_START=true
IS_APP_ACTIVE=false
APP_NAME=my-app
APP_PORT=8080
SSL_ENABLED=false
VAULT_USE=false
BUILD_DEFAULT_HTTP_CLIENT=true
HTTP_REQUESTS_TIME_OUT_MS=30000
```

### HTTPS with environment secrets

```bash
CORE_AUTO_START=true
APP_PORT=8443
SSL_ENABLED=true
SSL_CONTEXT_NAME=TLS
TLS_VERSION=TLSv1.3
mTLS_ENABLED=false
KEY_STORE_PATH=/secure/service-keystore.p12
KEY_STORE_TYPE=PKCS12
KEY_STORE_ALIAS=service
KEY_STORE_PWD=...
TRUST_STORE_PATH=/secure/service-truststore.p12
TRUST_STORE_TYPE=PKCS12
TRUST_STORE_PWD=...
```

### Vault-backed HTTPS/mTLS

```bash
CORE_AUTO_START=true
SSL_ENABLED=true
mTLS_ENABLED=true
VAULT_USE=true
VAULT_PROTOCOL=https
VAULT_HOST=vault.example.internal
VAULT_PORT=8200
NTW_VAULT_SECRET_PATH=secret/data/service/network
NTW_VAULT_SECRET_TOKEN=...
```

The Vault payload must contain `KEY_STORE_PWD` and `TRUST_STORE_PWD`. Prefer configuring trust for
the Vault certificate. The trust-all client is only an explicit final fallback.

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
boolean registered = ModuleManager.addAdditionalModule("market-data-adapter", adapter);
ProcessingResult<MyAdapter> adapterResult =
    ModuleManager.requireAdditionalModule("market-data-adapter", MyAdapter.class);
```

## 7. Terminal integration

```java
ModuleManager.initTerminal();
Terminal terminal = ModuleManager.getTerminal();
terminal.placeCommand("$ my-command", new MyCommand());
terminal.start();
```

Command names are normalized case-insensitively. Use `replaceCommand` to override built-ins and
`removeCommand` to disable commands. Use `ModuleManager.initTerminal(true)` when the terminal thread
must be a daemon.

## 8. Observability and lifecycle

```java
CoreLifecycleStatus lifecycleStatus = ModuleManager.getCoreLifecycleStatus();
CoreRuntimeStatus runtimeStatus = CoreRuntimeStatus.capture();
```

`CoreRuntimeStatus` is a live operational snapshot of lifecycle, application identity, runtime tools,
HTTP clients, module registrations, and secret keys. It does not expose secret values and can be used by
upper layers when building remote service reports.

Terminal commands `$ runtime-stats`, `$ main-stats`, `$ ntw-stats`, `$ vault-stats`, and `$ clnt-stats`
print runtime state and configuration. `ProcessingResult` and `Output` provide structured operational
logging and readable variable output. Secret-like values are redacted by `Output` by default.

## 9. Shutdown integration

Standalone interactive services can use `$ terminate`. Embedded hosts can replace process shutdown
behavior before startup:

```java
ShutdownController.setShutdownHandler(new ShutdownHandler() {
    @Override
    public void shutdown(int status) {
        // host-specific cleanup or no-op
    }
});
```

Restore the default behavior with `ShutdownController.resetToDefault()`.


## Additional integration guides

- [Java 21 Docker application setup](docker-java-21.md)
- [Core interfaces and upper-layer examples](interfaces.md)
- [Lx layers](lx-layers.md)
- [Lx modules and shared module registration](modules.md)
