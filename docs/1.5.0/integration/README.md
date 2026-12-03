# Integration guide

How to consume `io.github.dp-3510:core` version `1.5.0` from an application or upper framework
layer.

## 1. Install the library

Build and install locally until public release publication is completed:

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

Requirements: Java 21. `spring-boot-starter-web` is optional in core; Spring applications provide
their own Spring Boot dependency.

## 2. Migrate imports for 1.5.0

All core packages moved from `core.*` to `io.github.dp3510.core.*`. Update application imports and
Spring scanning:

```java
@SpringBootApplication(scanBasePackages = {"your.app", "io.github.dp3510.core"})
```

Corrected public names are `VaultServerAdapter`, `CommandSetter`, and
`buildBasicConfigModules`. Older misspelled names are not kept in this breaking line.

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
    new CoreStarter("1.0.0", environment).processing();
```

## 4. Configuration examples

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

## 5. Upper-layer module integration

Prefer type-safe registration for concrete contracts:

```java
ModuleManager.addModule(MyAdapter.class, adapter);
MyAdapter adapter = ModuleManager.getModule(MyAdapter.class);
```

Use string keys only when a dynamic or cross-layer key is required:

```java
ModuleManager.addAdditionalModules("market-data-adapter", adapter);
```

## 6. Terminal integration

```java
ModuleManager.initTerminal();
Terminal terminal = ModuleManager.getTerminal();
terminal.placeCommand("$ my-command", new MyCommand());
terminal.start();
```

Command names are normalized case-insensitively. Use `replaceCommand` to override built-ins and
`removeCommand` to disable commands. Use `ModuleManager.initTerminal(true)` when the terminal thread
must be a daemon.

## 7. Observability and lifecycle

```java
CoreLifecycleStatus status = ModuleManager.getCoreLifecycleStatus();
```

Terminal commands `$ main-stats`, `$ ntw-stats`, `$ vault-stats`, and `$ clnt-stats` print runtime
configuration. `ProcessingResult` and `Output` provide structured operational logging and readable
variable output. Secret-like values are redacted by `Output` by default.

## 8. Shutdown integration

Standalone interactive services can use `$ terminate`. Embedded hosts can replace process shutdown
behavior before startup:

```java
ShutdownController.setHandler(new ShutdownHandler() {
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
