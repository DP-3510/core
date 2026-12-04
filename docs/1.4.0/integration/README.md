# Integration guide

How to consume `DP-3510-frameworks:core` from an application. This document describes core only —
what the layers above it do with these contracts is their own concern.

---

## 1. Install the library

The artifact is not published to Maven Central. Build and install it locally:

```bash
cd core
mvn clean install
```

Then depend on it (requires **Java 21**; brings `spring-boot-starter-web` and Jackson transitively):

```xml
<dependency>
    <groupId>DP-3510-frameworks</groupId>
    <artifactId>core</artifactId>
    <version>1.3.0-SNAPSHOT</version>
</dependency>
```

---

## 2. Bootstrap before everything else

```java
import core.main.CoreStarter;
import core.main.ModuleManager;

public class Main {
    public static void main(String[] args) {
        new CoreStarter("1.0.0").processing();     // must come first, version in code

        ModuleManager.initTerminal();               // optional terminal
        ModuleManager.getTerminal().start();

        // your application logic (e.g. SpringApplication.run(...))
    }
}
```

`CoreStarter.processing()` must run before anything that reads `ModuleManager` — SSL wiring and
the terminal both read it while starting.

If you embed a web server and want core's SSL wiring, include `core` in the Spring component
scan (`scanBasePackages = {"your.app", "core"}`) or `@Import(core.setters.SslSetter.class)`.
Without it Tomcat starts on its default port with SSL off — the most common integration
mistake.

---

## 3. Set the environment (boot contracts)

Everything customizable on boot is an environment variable — see [arguments/](../arguments/)
for the full per-variable reference. A single missing variable discards its whole configuration
module.

### Minimum — bootstrap only

```bash
CORE_AUTO_START=false
IS_APP_ACTIVE=false
APP_NAME=my-app
TOGGLE_TIME_HOURS=0
INFO_OUT_PUT=false
MESSAGE_OUT_PUT=true
SECURITY_OUT_PUT=true
WARNING_OUT_PUT=true
ERROR_OUT_PUT=true
EXCEPTION_OUT_PUT=true
```

### Full bootstrap — plain HTTP

```bash
CORE_AUTO_START=true
IS_APP_ACTIVE=false
APP_NAME=my-app

TOGGLE_TIME_HOURS=0
# ... all seven debugging toggles ...

APP_PORT=8080
SSL_ENABLED=false
SSL_CONTEXT_NAME=unused          # placeholders: still required by the builder
TLS_VERSION=TLSv1.3
mTLS_ENABLED=false
KEY_STORE_PATH=unused
KEY_STORE_TYPE=unused
TRUST_STORE_PATH=unused
TRUST_STORE_TYPE=unused
KEY_STORE_ALIAS=unused

VAULT_USE=false
VAULT_PROTOCOL=http
VAULT_HOST=unused
VAULT_PORT=8200

BUILD_CUSTOM_HTTP_CLIENT=false
CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS=5000
CUSTOM_HTTP_CLIENT_TLS_VERSION=TLSv1.3
BUILD_DEFAULT_HTTP_CLIENT=true
DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS=5000
DEFAULT_HTTP_CLIENT_TLS_VERSION=TLSv1.3
BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=false
TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS=5000
TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION=TLSv1.3
HTTP_REQUESTS_TIME_OUT_MS=30000
```

### Full bootstrap — HTTPS + mTLS + Vault

Same as above with `SSL_ENABLED=true`, `mTLS_ENABLED=true`, real store paths/types/alias,
`VAULT_USE=true` with a reachable Vault, and `NTW_VAULT_SECRET_PATH` / `NTW_VAULT_SECRET_TOKEN`
in the environment (or `KEY_STORE_PWD` / `TRUST_STORE_PWD` when `VAULT_USE=false`).

---

## 4. Contracts your application can customize

| Contract | API |
|----------|-----|
| Application version | `new CoreStarter("x.y.z")` or `ModuleManager.setAppVersion("x.y.z")` |
| Terminal commands | `terminal.placeCommand` / `replaceCommand` / `removeCommand` / `fetchCommand` |
| Interactive command input | `ModuleManager.getScanner()` |
| Shared modules | `ModuleManager.addAdditionalModules("kebab-key", object)` |
| Business activity | `IS_APP_ACTIVE` + `$ start` / `$ stop`, or `ProcessingController.waitForActivation()` |
| HTTP sending | `new HttpRequestSender(ModuleManager.getDefaultHttpClient())` |
| Human-readable variable output | `Output.format(...)` / `Output.print(...)` / `Output.printSection(...)` |
| Result payloads in console output | `ProcessingResult.*WithDataOutput(...)` factories |

---

## 5. Verify the bootstrap

```java
new CoreStarter("1.0.0").processing();

if (!ModuleManager.getMainConfigurations().ARE_SET)
    // Phase 1 failed — check the [ERROR] logs for the missing variable
    return;

if (ModuleManager.getNetworkConfigurations() == null)
    // Phase 2 skipped or failed — CORE_AUTO_START was false or a variable was missing
    return;
```

`$ main-stats` shows the same information at runtime, including `APP_VERSION` from
`ModuleManager`.
