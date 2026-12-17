# DP-3510 Core

`io.github.dp-3510:core` is a Java 21 library for JVM applications — the L0 layer under Spring
apps and plain services. It ships as a library JAR, not a server or framework.

Current artifact: `2.0.0-beta-01-SNAPSHOT` (not on Maven Central — `mvn install` locally first).

## What it gives you

- **Bootstrap & lifecycle** — `CoreBootstrapModule` facade / `CoreStarterModule` entry point,
  `ProcessingResult` status everywhere, runtime snapshots, replaceable shutdown.
  → [docs](docs/core/bootstrap-and-lifecycle.md)
- **Configuration** — env-var-driven immutable `*Module` configs via `builders/env/`, injectable
  `EnvironmentModule` with typed parsing; 122 documented variables.
  → [docs](docs/reference/configuration/variables/README.md)
- **Secrets** — `SecretManagerModule` (`char[]` only, defensive copies), Vault remote loading,
  `@Sensitive` redaction.
  → [docs](docs/core/secrets-management.md)
- **Network & HTTP** — default/custom-TLS/trust-all client builders (trust-all = double opt-in),
  `NetworkRequestSenderModule` with idempotency-aware bounded retry, Spring SSL wiring.
  → [docs](docs/core/http-clients.md)
- **Logging & output** — `LogStatus`/`ProcessingResult` contract, synchronized `LogOutputModule`,
  per-run file logs, `LogEventCategory.CORE` management events → dedicated `core-events.log`.
  → [docs](docs/core/logging/README.md)
- **Terminal** — interactive command loop, raw-mode console, editable input + history, built-in
  `$` commands, nested `NAME [bar] PCT% ETA` progress bars.
  → [docs](docs/core/terminal/README.md)
- **Execution engine** — workloads of `TaskRun`s via pluggable schedulers/strategies/worker pool,
  mark-based dispatch accounting, cooperative cancellation, drain-and-escalate shutdown, metrics.
  → [docs](docs/core/execution/README.md)
- **Registry, security & tokens** — universal `RegistryModule` store; root mutations require scoped
  `LxTokenInt` through fail-closed `RootRegistrySecurityPolicyModule`; `TokenManagerModule`
  (issue/validate/revoke/expire, `char[]` secrets, single `TOKEN_LOCK`); opt-in `LxModuleSecInt`
  contract; `STRICT_PROTECTION`/`DYNAMIC_ACCESS` modes.
  → [docs](docs/core/module-security.md) · [registry](docs/core/universal-registry.md)
- **Shared state & performance** — `ModuleManager` static registry (typed + string-keyed modules),
  MXBean metrics monitor, adaptive perf policies.
  → [docs](docs/core/modules/ModuleManager.md) · [perf](docs/core/performance/README.md)

## Requirements

Java 21 · Maven 3.8+ · Spring Boot 4.2.x / Jackson 3.3.x only when using the optional Spring/JSON surfaces.

## Build, install, use

```bash
mvn -B -ntp -f core/pom.xml clean verify   # build + tests + jacoco
mvn -B -ntp -f core/pom.xml clean install  # into local repo
```

```xml
<dependency>
    <groupId>io.github.dp-3510</groupId>
    <artifactId>core</artifactId>
    <version>2.0.0-beta-01-SNAPSHOT</version>
</dependency>
```

```java
ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
    .appVersion("1.0.0")
    .startTerminal(false)
    .build()
    .start();
```

Upper layers register modules via `ModuleManager.addModule(Class, T)` /
`addAdditionalModule(key, obj)`; fetch with `requireModule`/`requireAdditionalModule`.
Full examples: [quickstart & integration](docs/guides/integration/README.md).

## Security notes

Trust-all TLS client needs two explicit opt-in flags — never in production. Root registry access
requires tokens; see [SECURITY.md](SECURITY.md) and
[module-security docs](docs/core/module-security.md) for trust boundaries.

## Documentation

- [Docs index](docs/README.md) · [architecture](docs/architecture/README.md) ·
  [core pages](docs/core/README.md) · [API contracts](docs/api/README.md) ·
  [env vars](docs/reference/configuration/variables/README.md) ·
  [testing guarantees](docs/testing/guarantees-registry.md)
- [Changelog](CHANGELOG.md) · [Contributing](CONTRIBUTING.md) ·
  [Security policy](SECURITY.md) · [License](LICENSE) (Apache-2.0)
