# EXPL operator guide

This directory contains concrete copy-and-adapt examples for `io.github.dp-3510:core:2.1.0`,
the current published release line on Maven Central (the development line is `2.1.1-SNAPSHOT`;
build and `mvn install` core locally only when developing core itself).
Core is a Java 27 library JAR, not a standalone application server. The examples show how a consuming
application or upper framework layer can configure, integrate, deploy, and smoke-test that library. They are
not service definitions and they are not a second production implementation.

Use this README as the operator index for the directory. It explains every example artifact, the safe way to
copy it, and the artifact categories that deliberately do not exist for core. This README itself is only a
guide: do not copy it as a variables file, Maven file, Java source file, Vault payload, or deployment
configuration.

## Safety and secret hygiene

1. Every committed example value is a placeholder, reserved example name, or safe documented default. No real
   secret is intentionally stored in this directory.
2. Never commit real Vault tokens, keystore passwords, truststore passwords, private keys, certificates
   containing private material, operator hosts, operator-local paths, or operator-created `.env`/`*.env`
   files.
3. Copy an `*.env.example` file before editing it. Edit only the operator-created copy. The copy is local
   deployment configuration and must remain outside publication content.
4. Core does not automatically load `.env` files. A consuming application, test, process manager, container
   runtime, or deployment template must provide the values as process variables or inject them
   through `io.github.dp3510.core.tools.VariablesModule`.
5. `vault.example.invalid` is a reserved example host, not a real Vault server. `REPLACE_ME` and angle-bracket
   values are placeholders, not usable credentials or paths.
6. The trust-all HTTP client is insecure and opt-in only. Prefer a correct truststore or a protected secret
   deployment mechanism; do not use the trust-all fallback in production.
7. `2.0.x` and `2.1.x` releases are published on Maven Central — consumers resolve them as normal
   dependencies. The `2.1.1-SNAPSHOT` development line is **not** published; install it locally
   with `mvn -B -ntp -f core/pom.xml clean install` only when developing core itself.

## Artifact categories intentionally not present

Core is a library, so several service-owned artifact categories are not relevant and are deliberately absent:

- **Remote-config example:** not relevant. Core has no remote-config fetch or ownership contract; upper
  layers own such documents when they exist. No fake remote-config JSON is provided.
- **Remote-report example:** not relevant. `CoreRuntimeStatus` can be embedded by an upper layer, but core
  does not define or publish a remote service-report schema. No fake remote-report JSON is provided.
- **Databases and collections:** not relevant. Core does not access MongoDB or another database and does not
  define collections or repository documents.
- **infra-plane access policy:** not relevant. Core does not call infra-plane and requires no infra-plane
  token permission. Downstream integration expectations are documented separately in
  [downstream/integration-expectations.md](downstream/integration-expectations.md).

Do not invent service artifacts for those categories when using these examples.

## Canonical layout

```text
expl/
├── README.md
├── consumer-maven/
│   ├── pom.xml
│   ├── src/main/java/consumer_example/Main.java
│   ├── src/main/java/consumer_example/TerminalProgressExample.java
│   ├── src/main/java/consumer_example/TeardownExample.java
│   ├── src/main/java/consumer_example/RuntimeResilienceExample.java
│   └── src/test/java/consumer_example/CoreBootstrapConsumerTest.java
├── docker/
│   └── java-27-template-expectations.md
├── downstream/
│   ├── integration-expectations.md
│   ├── maven-dependency.example.xml
│   ├── runtime-resilience-expectations.md
│   └── spring-import.example.java
├── variables/
│   ├── basic-bootstrap.env.example
│   ├── file-logging.env.example
│   ├── plain-http.env.example
│   └── vault-mtls.env.example
├── jlink-runtime/
│   ├── pom.xml
│   ├── run-with-runtime.sh
│   ├── README.md
│   ├── src/main/java/jlink_example/Main.java
│   └── src/test/java/jlink_example/CoreBootstrapJlinkTest.java
└── vault/
    ├── network-secret.example.json
    └── vault-expectations.md
```

`expl/consumer-maven` is the canonical binary-consumption example and
`expl/jlink-runtime` is the canonical jlink-runtime-image example; both are
standalone compilable consumer locations. The older
`examples/basic-consumer` location is superseded and must not be created.

## Variables examples

The four files in [variables/](variables/) are alternative starting points, not files that core reads by
itself. Choose one scenario, or merge several intentionally after checking every variable in the
[arguments reference](../docs/reference/configuration/variables/README.md). The generic copy shape is:

```bash
cp expl/variables/basic-bootstrap.env.example <deployment-dir>/basic-bootstrap.env
```

Replace `<deployment-dir>` with the consuming application's private deployment directory, replace the example
filename with the selected template, edit only the copy, and then supply those variables through the selected
runtime mechanism. When Docker Compose is used, prefer the copy workflow documented in
[docker/java-27-template-expectations.md](docker/java-27-template-expectations.md) and the
[Docker guide](../docs/guides/integration/docker-java-27.md).

### `variables/basic-bootstrap.env.example`

[This file](variables/basic-bootstrap.env.example) is the minimal zero/low-configuration bootstrap example.
It keeps `MAIN_MODULE_CORE_AUTO_START=false`, names the application `example-application`, keeps the application activity
flag off, uses safe console-output defaults, and disables file logging. Because full auto-start is disabled,
Vault, network, and HTTP-client modules are not part of this scenario.

Copy/adapt it when smoke-testing basic bootstrap behavior or embedding core without network features. Adapt
at least `MAIN_MODULE_APP_NAME` and the output toggles for the consuming application. Keep `MAIN_MODULE_CORE_AUTO_START=false` unless
the application intentionally needs the full bootstrap phase.

### `variables/plain-http.env.example`

[This file](variables/plain-http.env.example) is the plain-HTTP full-bootstrap example. It enables
`MAIN_MODULE_CORE_AUTO_START=true`, uses `MAIN_MODULE_APP_PORT=8080`, disables SSL, mTLS, and Vault, enables the secure default JDK
HTTP client, and keeps the custom TLS and trust-all clients disabled.

Copy/adapt it for a compatible application intentionally using plain HTTP inside a controlled network. Adapt
`MAIN_MODULE_APP_NAME`, `MAIN_MODULE_APP_PORT`, timeouts, and output toggles. Do not treat plain HTTP as a public-facing production
security posture. If TLS is needed, start from the Vault/mTLS example or follow the network and client
variable documentation instead of editing this file blindly.

### `variables/file-logging.env.example`

[This file](variables/file-logging.env.example) is the focused file-logging example. It keeps
`MAIN_MODULE_CORE_AUTO_START=false`, enables file logging below neutral relative `./logs`, selects `ALL_IN_ONE`, keeps
`core.log` as the combined file name, and documents the `ALL_IN_ONE`, `PER_TYPE`, and `MIXED` alternatives in
comments.

Copy/adapt it only after choosing a writable base directory owned by one application instance. Adapt
`FILE_LOGGING_BASE_DIRECTORY`, `FILE_LOGGING_MODE`, the combined filename, and per-status output toggles. Read
the [platform-support guide](../docs/operations/platform-support.md) before relying on the `current-run` folder,
date-index archive names, platform limitations, container volume permissions, or multi-instance behavior.

### `variables/vault-mtls.env.example`

[This file](variables/vault-mtls.env.example) is the Vault plus mTLS full-bootstrap example. It enables
`MAIN_MODULE_CORE_AUTO_START=true`, SSL, mTLS, and Vault; uses the reserved host `vault.example.invalid`; uses placeholder
keystore/truststore paths, types, and alias; and uses the placeholder KV-v2 path
`secret/data/example-application/network`. `VAULT_MODULE_SECRET_TOKEN=REPLACE_ME` is a placeholder only.

Copy/adapt it for a deployment that intentionally loads network secrets from Vault. In the private copy,
replace the Vault host, port, KV-v2 path, token placeholder, certificate-store paths, store types, alias, and
timeouts with operator-managed values. Do not put `NETWORK_MODULE_KEY_STORE_PWD` or `NETWORK_MODULE_TRUST_STORE_PWD` in that copy when they
are meant to come from Vault, and never commit the resulting private file. Keep the trust-all client disabled
unless a controlled development case explicitly requires the insecure fallback.

## Vault artifacts

### `vault/network-secret.example.json`

[This file](vault/network-secret.example.json) shows the exact Vault KV-v2 response shape consumed at
`/data/data`: the nested data object must contain string values for `KEY_STORE_PWD` and `TRUST_STORE_PWD`.
It models a Vault response; it is not itself a `vault kv put` write payload.

Copy/adapt it only as a shape reference for a private Vault fixture, test double, or operator runbook. Keep
the two key names unchanged, replace placeholder passwords only in private systems, and never commit the real
secret-bearing JSON. For real Vault use, write the secret material directly into Vault through the operator's
approved secret-management process.

### `vault/vault-expectations.md`

[This file](vault/vault-expectations.md) explains when Vault is used, the explicit host requirement,
protocol/port expectations, the `X-Vault-Token` header, the `/data/data` extraction contract, secure-client
ordering, the insecure trust-all fallback warning, and removal of Vault coordinate secrets after successful
remote loading.

Read it before adapting `variables/vault-mtls.env.example`. It does not need to be copied into an
application. If an operator runbook needs a local copy, copy it as documentation only and keep real Vault
connection values in the protected deployment system rather than in the copied note.

## Docker artifact

### `docker/java-27-template-expectations.md`

[This file](docker/java-27-template-expectations.md) explains the repository's Java 27 Docker Compose
template. Core has no standalone executable image; the template is for a consuming application JAR that uses
core as a library.

Use it together with the real template under `docker/java-27/` and the detailed
[Docker guide](../docs/guides/integration/docker-java-27.md). The concrete adaptation workflow is: copy the
template into the consuming application's deployment workspace, copy `.env.example` to `.env`, copy
`add-var/add.env.example` to `add-var/add.env`, copy `add-var/infr.env.example` to `add-var/infr.env`, copy
each `core-var/*.env.example` to the matching `core-var/*.env`, edit only those copies, and then run Docker
Compose with the operator-created `.env`. Adapt the application JAR name, host/container paths, external
network, ports, JVM options, TLS mounts, and application-specific .env files. Never commit the real runtime
files or secret values.

## Downstream integration artifacts

### `downstream/integration-expectations.md`

[This file](downstream/integration-expectations.md) is the integration contract for applications and upper
framework layers. It covers Maven Central resolution plus local installation when developing core itself, the current Maven coordinate, Java package imports,
bootstrap ownership, Spring `@Import(SslSetterModule.class)`, the exact component-scan alternative, Jackson 3
alignment, mixed old/new artifact risk, terminal ownership, the reworked
`LxCommandInt` command contract, lifecycle state, and the boundary of downstream
migration initiatives.

Use it as a checklist when migrating or creating a consumer. It is documentation, not a runtime file. Adapt
the application-specific choices it describes — bootstrap owner, terminal decision, Spring usage, dependency
alignment, and verification order — inside the consuming application.

### `downstream/maven-dependency.example.xml`

[This file](downstream/maven-dependency.example.xml) is the copyable Maven dependency fragment for the
published `io.github.dp-3510:core:2.1.0` release line.

Copy the `<dependency>` element into a consumer POM when that consumer intentionally uses published core
`2.1.0`, which resolves from Maven Central. Do not wrap it in a second `<dependencies>` element if
the target POM already has one. Change the version only when the maintainer intentionally publishes
or installs a different approved core version.

### `downstream/spring-import.example.java`

[This file](downstream/spring-import.example.java) is a minimal Spring integration shape showing preferred
compile-time-safe `@Import(SslSetterModule.class)` with the current core package. Its comments also record the exact
component-scan alternative `{"your.app", "io.github.dp3510.core"}`.

Copy/adapt the shape into a Spring Boot application only when that application uses core's optional Spring SSL
integration. Replace `your.app` and `Application` with the application's package and entry-point class, provide
the compatible Spring Boot dependency generation in that application, and prefer `@Import` over scan-string
coupling. Applications without core Spring integration do not need this file.

### `downstream/runtime-resilience-expectations.md`

[This file](downstream/runtime-resilience-expectations.md) is the integration contract for the
lifecycle-hardening runtime-resilience surface (since `2.0.0`): the `LxDegradedModeInt`/
`RuntimeDegradedState` degraded-mode model, `LxAdmissionPolicyInt` substitution, custom
`LxLogSinkInt` route sinks under the async/overflow dispatch semantics, the `LxSecretInputInt`/
`writeSecret` masked secret lane, `LxSecretHandleInt` cross-scope secret containers, and the
`$ res-stats` operator surface.

Use it as a checklist when an L1/L2 layer integrates degraded-mode shedding, admission control, or
secret prompts. It is documentation, not a runtime file.

## Canonical consumer Maven example

The [consumer-maven/](consumer-maven/) project is a minimal binary-consumption proof. It is deliberately small
example code rather than a production service template. It has no Vault, MongoDB, Spring dependency, terminal
startup, real secret, or host-specific path.

The verification order from the core repository root is:

The examples below depend on the published `io.github.dp-3510:core:2.1.0`, which resolves from
Maven Central — no local install is required. When developing core itself, install the current
`2.1.1-SNAPSHOT` locally first so the examples build against your changes:

```bash
mvn -B -ntp -f core/pom.xml clean install
mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify
```

The second command compiles the consumer against the binary artifact and runs its smoke test.
These commands do not publish anything.

### `consumer-maven/pom.xml`

[This file](consumer-maven/pom.xml) is the complete Maven project file for the canonical consumer. It uses
Java 27, depends on `io.github.dp-3510:core:2.1.0`, uses JUnit `6.1.3` for the smoke test,
and configures Surefire `3.6.1` so `clean verify` executes the test.

Copy the whole `consumer-maven/` directory when creating a temporary smoke-test consumer, or adapt this POM
when creating a real application POM. Replace the example consumer group/artifact/version and application
metadata for a real project. Keep the core coordinate aligned with the locally installed or approved released
artifact; do not reintroduce the historical `DP-3510-frameworks` coordinate.

### `consumer-maven/src/main/java/consumer_example/Main.java`

[This file](consumer-maven/src/main/java/consumer_example/Main.java) is the minimal executable example. It
injects an empty in-memory variables, starts core through `CoreBootstrapModule`, disables terminal startup, checks
the returned `ProcessingResult`, and exits nonzero when bootstrap fails.

Copy/adapt it as a smoke-test entry point only. In a real application, replace the application version,
provide intentional configuration, decide explicitly whether the process owns the interactive terminal, keep
one clear bootstrap owner, and continue to application startup only after inspecting the result. Do not treat
this zero-variables example as a complete production configuration.

### `consumer-maven/src/main/java/consumer_example/TerminalProgressExample.java`

[This file](consumer-maven/src/main/java/consumer_example/TerminalProgressExample.java) is a copyable
terminal-progress usage demonstration. `Main` invokes it after bootstrap; it initializes the
`ModuleManager` progress controller, runs a four-step `STEPS` session through `TerminalProgressRunnerModule`
with an anonymous `LxProgressTaskInt`, and returns the runner's `ProcessingResult`. `Main` exits
nonzero when the example fails.

Copy/adapt it when an application needs synchronous progress output for bootstrap-style work. The runner
owns session start and exactly-once finalization (interrupted, failed, or completed); `$` commands that
must honor `$ interrupt` should instead compose through `TerminalProgressCommandAdapter`. See
[../docs/core/terminal/TerminalProgress.md](../docs/core/terminal/TerminalProgress.md) for the full
progress contract, renderer behavior, and limitations.

### `consumer-maven/src/main/java/consumer_example/TeardownExample.java`

[This file](consumer-maven/src/main/java/consumer_example/TeardownExample.java) is a copyable
lifecycle-hardening example covering two consumer-facing surfaces (since `2.0.0`):

- `ConsumerResourceModule` implements `LxTeardownInt` — the opt-in teardown
  classification the shutdown walk discovers through the module registry. It shows the
  required `TeardownOwnership` (`APP` for consumer-owned modules, stopped before
  `CORE_INFRA`), the default `teardownOrder()`, and an idempotent/re-entrant/bounded
  `stop()` — the hardened `LxStoppableInt` contract the walk relies on.
- `printAbandonedRunAudit()` calls `LxExecutionManagerInt.fetchAbandonedRuns()` — a
  **default** method (empty success list on foreign implementations) that the engine
  overrides with the bounded `AbandonedRunRecord` audit of force-finalized
  (`ABANDONED`) runs. Permanently-blocked zombie workers are observe-only forever, so
  this audit plus the `execution.permits.leaked.*` gauges is the operator surface.

`Main` does not invoke it — copy the class (or its methods) into an application that owns a
consumer module and/or an operator surface. See
[../docs/core/bootstrap-and-lifecycle.md](../docs/core/bootstrap-and-lifecycle.md) for the
teardown sequence and
[../docs/core/execution/multi-task-and-cancellation.md](../docs/core/execution/multi-task-and-cancellation.md#abandoned-runs-and-leaked-permits)
for the abandoned-run semantics.

### `consumer-maven/src/main/java/consumer_example/RuntimeResilienceExample.java`

[This file](consumer-maven/src/main/java/consumer_example/RuntimeResilienceExample.java) is a copyable
lifecycle-hardening example covering the consumer-facing runtime-resilience surface (since `2.0.0`):

- `printDegradedState()` reads `ModuleManager.getDegradedMode()` — the
  `LxDegradedModeInt`/`RuntimeDegradedState` (`NORMAL → PRESSURE → EMERGENCY`)
  surface behind `isOutOfMemoryDetected()`; `getState()`/`isDegraded()` are
  allocation-free volatile reads.
- `installLoggingAdmissionDecorator()` shows the L1/L2 substitution pattern
  for `LxAdmissionPolicyInt`: wrap the seeded `DefaultAdmissionPolicyModule`
  and re-register through `ModuleManager.replaceModule` — `evaluate`/
  `evaluateWithDefer` must stay allocation-free, non-logging, non-throwing.
- `SecretPromptCommand` implements `LxCommandInt` with the c-05 secret-lane
  markers (`fetchSecretInputExpected()`/`consumeSecretInputExpected()` +
  `fetchInteractiveInput() == true`) that route the next awaited input line
  through the masked `char[]` lane; `readSecretDirectly` shows the
  programmatic `LxSecretInputInt.readSecret` consumer (caller-owned `char[]`,
  wipe after use); `useSecretHandleExample` shows `LxSecretHandleInt` for
  secret material held across a scope.

`Main` does not invoke it — copy the class (or its methods) into an application
that owns an operator surface or command set. Route-sink registration under
the new async semantics is documented in
[downstream/runtime-resilience-expectations.md](downstream/runtime-resilience-expectations.md);
see [../docs/core/execution/admission-control.md](../docs/core/execution/admission-control.md)
and [../docs/core/secret-lifecycle.md](../docs/core/secret-lifecycle.md) for
the full contracts.

### `consumer-maven/src/test/java/consumer_example/CoreBootstrapConsumerTest.java`

[This file](consumer-maven/src/test/java/consumer_example/CoreBootstrapConsumerTest.java) is the consumer
smoke test. It performs a zero-variables bootstrap through `VariablesModule.of(Collections.emptyMap())`, keeps
the terminal disabled, and asserts `ProcessingResult.getSuccess()`.

Copy/adapt it as the first binary-compatibility smoke test in a consumer test suite. Keep the injected
in-memory variables and disabled terminal so the test remains independent of the operator machine. Add
separate tests for application-specific configuration instead of widening this minimal contract test into a
service test.

### Generated `consumer-maven/target` files

Maven verification may create generated output below `consumer-maven/target/`. The currently generated files
are:

```text
consumer-maven/target/classes/consumer_example/Main.class
consumer-maven/target/consumer-maven-example-1.0.0-SNAPSHOT.jar
consumer-maven/target/maven-archiver/pom.properties
consumer-maven/target/maven-status/maven-compiler-plugin/compile/default-compile/createdFiles.lst
consumer-maven/target/maven-status/maven-compiler-plugin/compile/default-compile/dependencies.lst
consumer-maven/target/maven-status/maven-compiler-plugin/compile/default-compile/inputFiles.lst
consumer-maven/target/maven-status/maven-compiler-plugin/testCompile/default-testCompile/createdFiles.lst
consumer-maven/target/maven-status/maven-compiler-plugin/testCompile/default-testCompile/dependencies.lst
consumer-maven/target/maven-status/maven-compiler-plugin/testCompile/default-testCompile/inputFiles.lst
consumer-maven/target/surefire-reports/TEST-consumer_example.CoreBootstrapConsumerTest.xml
consumer-maven/target/surefire-reports/consumer_example.CoreBootstrapConsumerTest.txt
consumer-maven/target/test-classes/consumer_example/CoreBootstrapConsumerTest.class
```

Maven or Surefire updates may add or rename generated files in the future. Every file below
`consumer-maven/target/` has the same disposable-output treatment regardless of its exact name.

Those generated files are disposable build output, not source examples. Do not copy, adapt, publish, or commit
them. Rebuild them with the consumer verification command or remove them with Maven's clean lifecycle.

## jlink runtime image example

The [jlink-runtime/](jlink-runtime/) project proves that a consumer application boots on the stripped JDK 27
runtime image produced by [tools/jlink/build-runtime.sh](../tools/jlink/build-runtime.sh), with core and its
dependencies on the plain classpath — no local JDK/JRE required at runtime. Its
[jlink-runtime/README.md](jlink-runtime/README.md) documents the prerequisite (`mvn -B -ntp -f core/pom.xml
install -DskipTests`), the end-to-end smoke (`bash expl/jlink-runtime/run-with-runtime.sh`), and the manual
launch recipe `runtime/bin/java -cp "app.jar:deps/*" <main>`.

The smoke script is a manual verification tool only — it is never wired into surefire or CI test lanes. Image size expectations (~44 MB uncompressed, ~24 MB zipped on JDK
27.0.1.1) and the release-packaging recipe are documented in
[tools/jlink/README.md](../tools/jlink/README.md).

## Suggested operator workflow

1. Read the [integration guide](../docs/guides/integration/README.md) and
   [migration guide](../docs/guides/migration.md) before choosing coordinates, imports, Spring integration, or
   dependency versions.
2. Choose one variables scenario from `expl/variables/` and copy it into private deployment configuration.
3. Validate every variable against the [arguments reference](../docs/reference/configuration/variables/README.md). Supply real
   secrets only through the approved protected mechanism.
4. If Vault is used, compare the private Vault deployment with
   [vault-expectations.md](vault/vault-expectations.md) and the KV-v2 shape in
   [network-secret.example.json](vault/network-secret.example.json).
5. If Docker is used, adapt the consuming-application template according to
   [java-27-template-expectations.md](docker/java-27-template-expectations.md) and the
   [Docker guide](../docs/guides/integration/docker-java-27.md).
6. Create or migrate the consumer using the downstream artifacts, then run the
   canonical consumer verification commands above (install core locally only when developing core itself).
7. Check platform constraints in the [platform-support guide](../docs/operations/platform-support.md), especially
   terminal raw mode, file-logging filenames, filesystem permissions, and container TTY behavior.
8. Before any release decision, read [RELEASING.md](../RELEASING.md). The examples do not authorize or perform
   publication.

## Related documentation

- [Core documentation index](../docs/README.md)
- [Variables arguments reference](../docs/reference/configuration/variables/README.md)
- [Integration guide](../docs/guides/integration/README.md)
- [Migration guide](../docs/guides/migration.md)
- [Platform-support guide](../docs/operations/platform-support.md)
- [Docker Java 27 guide](../docs/guides/integration/docker-java-27.md)
- [Release runbook](../RELEASING.md)
