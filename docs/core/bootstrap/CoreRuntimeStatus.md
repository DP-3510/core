# CoreRuntimeStatus

`io.github.dp3510.core.core.CoreRuntimeStatus` — immutable live operational snapshot of the core
runtime.

```java
CoreRuntimeStatus status = CoreRuntimeStatus.capture();
```

The snapshot is designed for local diagnostics, terminal output, and upper-layer service reports. It
contains operational metadata only; secret values are never exposed.

## Captured state

| Group | Fields |
|-------|--------|
| Core | `CORE_VERSION`, `MAIN_MODULE_CORE_AUTO_START`, `CORE_STATE`, `CORE_STATE_MESSAGE`, `CREATED_AT` |
| Application | `MAIN_MODULE_IS_APP_ACTIVE`, `MAIN_MODULE_APP_NAME`, `APP_VERSION` |
| Runtime tools | `TERMINAL_AVAILABLE`, `TERMINAL_ENABLED`, `OBJECT_MAPPER_AVAILABLE`, `SCANNER_AVAILABLE`, `MAIN_MODULE_AVAILABLE`, `CORE_LIFECYCLE_STATUS_AVAILABLE`, `SECRET_MANAGER_AVAILABLE` |
| HTTP clients | `CUSTOM_HTTP_CLIENT_AVAILABLE`, `DEFAULT_HTTP_CLIENT_AVAILABLE`, `TRUST_EVERY_ONE_HTTP_CLIENT_AVAILABLE` |
| Modules | `ADDITIONAL_MODULE_COUNT`, `ADDITIONAL_MODULE_KEYS`, `TYPED_MODULE_COUNT`, `TYPED_MODULE_TYPES` |
| Secrets | `SECRET_COUNT`, `SECRET_KEYS` |

All fields are public final snapshot values. Module key/type sets and secret key sets are copied when
the snapshot is created, so later registry changes do not mutate the snapshot.

## Terminal usage

The same runtime view is available through:

```text
$ rtm-stats
```

Since 1.5.0 the terminal view begins with a colored `[MODULE] => [STATUS]` integration summary for
terminal, object mapper, scanner, file logging, and HTTP-client modules. Detailed runtime facts are
rendered in strict `Output` blocks after that summary.

`$ all-stats` includes the runtime status section before the detailed configuration sections.

## Upper-layer usage

SDKs and applications can use the snapshot when building operational reports:

```java
CoreRuntimeStatus status = CoreRuntimeStatus.capture();

if (!status.DEFAULT_HTTP_CLIENT_AVAILABLE && !status.CUSTOM_HTTP_CLIENT_AVAILABLE) {
    ProcessingResult.error(LogStatus.ERROR, "No usable HTTP client is available.");
    return;
}
```

Because the snapshot contains no secret values, it is safer to print or serialize than the raw module
registry. Secret keys are still operational metadata and should be treated as internal diagnostic
information.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
