# DP-3510 Core

`io.github.dp-3510:core` is a Java 27 library for JVM applications — the L0 layer under Spring
apps and plain services. It ships as a library JAR, not a server or framework.

Latest published artifact: `2.0.1` on [Maven Central](https://central.sonatype.com/artifact/io.github.dp-3510/core)
(`2.0.0` is also published; `2.0.2` was tagged `v2.0.2` but never published to Central).
Current development line: `2.1.0-SNAPSHOT` — it renames the environment-variable API to the universal
**var** API; see [docs/guides/migration-2.1.0.md](docs/guides/migration-2.1.0.md).

**Requires Java 27+** (bytecode is class-file version 71; consumers without a local JDK 27 can
run on the bundled jlink runtime image — see
[docs/guides/integration/jlink-runtime.md](docs/guides/integration/jlink-runtime.md)).

## What it gives you

- **Bootstrap & lifecycle** — `CoreBootstrapModule` facade / `CoreStarterModule` entry point,
  `CoreLifecycleStatus`/`CoreRuntimeStatus` snapshots, `ShutdownControllerModule`
  drain-and-escalate shutdown, replaceable `ShutdownHandler`.
  → [docs](docs/core/bootstrap-and-lifecycle.md) · [bootstrap pages](docs/core/bootstrap/README.md)
- **Configuration** — var-driven immutable `*Module` configs via `builders/variables/`, injectable
  `VariablesModule` with typed parsing; 206 documented variables.
  → [docs](docs/reference/configuration/variables/README.md)
- **Builders, factories & loaders** — `builders/variables/modules` config builders,
  `builders/clients` HTTP-client builders, `ModuleBuilderControllerModule` +
  `BuilderRegistry`/`ModuleFactoryRegistry` keyed factories, `loaders/var` + `loaders/remote`
  (remote config/secret fetch).
  → [docs](docs/core/variables-and-module-builders.md) · [builders](docs/core/modules/ModuleBuilderControllerModule.md)
- **Universal var API** — source-agnostic variable resolution behind `LxVariablesInt`
  (`interfaces/variables` + `interfaces/secrets`): OS env vars, `--key=value` args and
  `.conf`/file layers merge in core (`config/CoreVarBootstrap`, `DotConf*` parsers/writers,
  `DotConfSpec` app declarations); `$ var`/`$ var-get`/`$ var-set`/`$ var-sync` are the
  single inspect/edit/persist surface.
  → [docs](docs/guides/configuration.md) · [migration 2.1.0](docs/guides/migration-2.1.0.md)
- **Layer-colored output** — every styled terminal surface resolves a kebab-case layer id
  (`LayerOutput`, `LayerDescriptorRegistry`, `Output` layer overloads,
  `TERMINAL_OUTPUT_*` knobs) mapped to SGR styles with operator CSV overrides.
  → [docs](docs/guides/layer-colored-output.md)
- **Secrets** — `SecretManagerModule` (`char[]` only, defensive copies), Vault remote loading +
  `VaultServerAdapterModule`, `@Sensitive` redaction.
  → [docs](docs/core/secrets-management.md) · [@Sensitive](docs/api/components/Sensitive.md)
- **Network & HTTP** — default/custom-TLS/trust-all client builders (trust-all = double opt-in),
  `NetworkRequestSenderModule` with idempotency-aware bounded retry + `NetworkRequestStage`
  error model, `SslSetterModule` Spring wiring.
  → [docs](docs/core/http-clients.md) · [network](docs/core/network/README.md)
- **Logging & output** — `LogStatus`/`ProcessingResult` contract, synchronized `LogOutputModule`,
  per-run file logs, `LogEventCategory.CORE` management events → dedicated `core-events.log`,
  audit events, `ExceptionDiagnostics`, degraded-mode fallback.
  → [docs](docs/core/logging/README.md) · [audit](docs/core/logging/audit.md)
- **Tools & primitives** — `Parse`/`Output` value parsers & formatters, `tools/debugging`
  log sinks/pipeline/router, `tools/progress` nested terminal progress renderers,
  `tools/performance` metrics monitor.
  → [docs](docs/core/output-and-progress-conventions.md) · [components](docs/api/components/README.md)
- **Terminal** — interactive command loop, raw-mode console, editable input + history, built-in
  `$` commands via `CommandSetterModule`, nested `NAME [bar] PCT% ETA` progress bars.
  → [docs](docs/core/terminal/README.md)
- **Execution engine** — workloads of `TaskRun`s via pluggable schedulers/strategies/worker pool,
  mark-based dispatch accounting, cooperative cancellation, drain-and-escalate shutdown,
  `ExecutionMetricsRegistryModule` observability.
  → [docs](docs/core/execution/README.md)
- **Registry, security & tokens** — universal `RegistryModule` store; root mutations require scoped
  `LxTokenInt` through fail-closed `RootRegistrySecurityPolicyModule`; `TokenManagerModule`
  (issue/validate/revoke/expire, `char[]` secrets, two-phase SPI outside `TOKEN_LOCK` + record
  `VERSION` epoch recheck); opt-in `LxModuleSecInt` contract; `STRICT_PROTECTION`/`DYNAMIC_ACCESS`.
  → [docs](docs/core/module-security.md) · [registry](docs/core/universal-registry.md)
- **Shared state, SPI & performance** — `ModuleManager` static registry (typed + string-keyed
  modules), every subsystem behind an `Lx*Int` interface you can swap, MXBean metrics monitor,
  adaptive perf policies.
  → [docs](docs/core/modules/ModuleManager.md) · [perf](docs/core/performance/README.md) ·
  [SPI contracts](docs/api/README.md)

## Requirements

Java 27 · Maven 3.8+ · Spring Boot 4.2.x / Jackson 3.3.x only when using the optional Spring/JSON surfaces.
Consumers without a local JDK can run on the bundled jlink runtime image — see
[docs/guides/integration/jlink-runtime.md](docs/guides/integration/jlink-runtime.md).

## Build, install, use

```bash
mvn -B -ntp -f core/pom.xml clean verify   # build + tests + jacoco
mvn -B -ntp -f core/pom.xml clean install  # into local repo
```

```xml
<dependency>
    <groupId>io.github.dp-3510</groupId>
    <artifactId>core</artifactId>
    <version>2.0.1</version>
</dependency>
```

```java
ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
    .appVersion("1.0.0")
    .startTerminal(false)
    .build()
    .start();
```

Note the coordinate/package split: the Maven `groupId` is `io.github.dp-3510` (hyphens —
legal in Maven coordinates) while the Java package root is `io.github.dp3510.core`
(hyphens are illegal in Java identifiers). This is intentional, not a typo.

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
  [variables](docs/reference/configuration/variables/README.md) ·
  [testing guarantees](docs/testing/guarantees-registry.md)
- [Changelog](CHANGELOG.md) · [Contributing](CONTRIBUTING.md) ·
  [Security policy](SECURITY.md) · [Code of conduct](CODE_OF_CONDUCT.md)

## License

Copyright 2026 Dmytro Pylypenko.

Licensed under the [Apache License, Version 2.0](LICENSE).
