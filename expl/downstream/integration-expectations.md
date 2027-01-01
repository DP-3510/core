# Downstream integration expectations

This note is the concrete integration contract for applications and upper framework layers consuming
`io.github.dp-3510:core`. The published release line is `2.0.1` (Maven Central); the import and command
examples below track the current `2.1.0-SNAPSHOT` development line — the env→var rename — which is not
published and requires a local `mvn install` (see
[../../docs/guides/migration-2.1.0.md](../../docs/guides/migration-2.1.0.md)).

Core is a Java 27 library JAR. It has no application `main` method, no standalone server process, no
database ownership, and no core-owned deployment port. The consuming application owns its entry point,
lifecycle, terminal decision, Spring application context when Spring is used, and deployment packaging.

## Maven coordinate and local installation order

`io.github.dp-3510:core:2.0.1` is published on Maven Central and resolves as a normal dependency.
`2.1.0-SNAPSHOT` is not published. When developing core itself — or consuming the `2.1.0` API shown
below — build and install it locally from the core repository clone root before building a
downstream consumer against unreleased changes:

```bash
mvn -B -ntp -f core/pom.xml clean install
```

Use this dependency in the consumer (published line; use `2.1.0-SNAPSHOT` only against a local
install of the development line):

```xml
<dependency>
    <groupId>io.github.dp-3510</groupId>
    <artifactId>core</artifactId>
    <version>2.0.1</version>
</dependency>
```

The dependency is also provided as `maven-dependency.example.xml` beside this file. During ecosystem
migration the install/build order is core first, then the downstream SDK or application that depends on
it. SDK and infra-plane migrations are later initiatives; this core initiative does not edit those
repositories or claim that they have already been migrated.

## Java imports

Current source imports use the `io.github.dp3510.core` package root. Typical imports are:

```java
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
```

The old package root is not source-compatible or binary-compatible with these imports. Rewriting Maven
coordinates alone is insufficient: downstream source, fully qualified references, reflection strings,
and package scan strings must be migrated and every consumer must be recompiled.

A minimal bootstrap shape is:

```java
ProcessingResult<Boolean> bootstrapResult = CoreBootstrapModule.builder()
    .appVersion("example-application")
    .startTerminal(false)
    .build()
    .start();
```

Use `startTerminal(true)` only when the consuming application intentionally owns the interactive process
console. `ModuleManager` is process-wide static state, so one application process must have one clear
core bootstrap owner. Do not start independent competing core bootstraps in one process.

Bootstrap updates core lifecycle state in that process-wide module state: `BASIC_STARTED` when full
auto-start is disabled, `STARTED` after a successful full bootstrap, and `FAILED` after a startup
failure. The consuming application must inspect the returned `ProcessingResult` before starting upper
layers. Shutdown remains application-owned; core's `ShutdownControllerModule.shutdown` stops file logging when
it is active and then delegates to the configured shutdown handler, whose default exits the process.

## Spring integration

Core's Spring web integration is optional. Consumers using `SslSetterModule` must provide a compatible Spring
Boot 4.2.0-generation web stack themselves; core does not force the optional web stack onto non-Spring
consumers.

Prefer compile-time-safe import of the core SSL customizer:

```java
import io.github.dp3510.core.setters.SslSetterModule;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@Import(SslSetterModule.class)
@SpringBootApplication
public class Application {
}
```

The same shape is provided as `spring-import.example.java` beside this file. If component scanning is
used instead, the core scan package string must be exactly `io.github.dp3510.core`:

```java
@SpringBootApplication(scanBasePackages = {"your.app", "io.github.dp3510.core"})
```

The scan string is not compile-checked. A stale scan string can compile while silently leaving
`SslSetterModule` unregistered, so embedded Tomcat can start without core's port, SSL, and mTLS customization.
Applications that do not use core's Spring integration have no Spring scan requirement.

## Jackson alignment

Core exposes Jackson 3 types in public or effectively public APIs, including
`tools.jackson.databind.ObjectMapper` and `tools.jackson.databind.JsonNode`. Consumers using those APIs
or Vault JSON parsing must align with the core dependency generation instead of expecting Jackson 2
types. The verified core build resolves `tools.jackson.core:jackson-databind` through the Spring Boot
4.2.0 BOM line.

## Terminal progress for upper layers

Core owns all terminal progress rendering. Upper layers that need progress output for synchronous
bootstrap-style work should compose `TerminalProgressRunnerModule` with
`ModuleManager.getTerminalProgressController()`; `$` commands that must honor `$ interrupt` should
compose `TerminalProgressCommandAdapter`. Live progress sessions form a nestable stack — a start while
other sessions are live attaches to the innermost non-final session as a child — so layer sessions may
overlap, though `core-bootstrap` always completes before terminal startup and never nests under later
work. See
[../../docs/core/terminal/TerminalProgress.md](../../docs/core/terminal/TerminalProgress.md) for the
contract, color semantics, renderer fallback behavior, and limitations.

## Terminal commands

Consumers that register `$` commands implement the reworked `LxCommandInt`
contract: `processing(TerminalCommandInvocation)` returns
`ProcessingResult<Boolean>` whose `data` flag truthfully gates `&&` chain
segments; interactive-input eligibility is declared by
`fetchInteractiveInput()` (default `true` — override to `false` for commands
that never read stdin; the former `LxNonInteractiveCommandInt` /
`LxInterruptibleCommandInt` markers are deleted); `interrupt()` is a default
no-op. Arguments are declared via `fetchCommandDocs()` — undeclared args
reject at parse time — and supplied args trigger the approval gate unless `-y`
is passed on the command line. Meta flags (`-y`, `--help`, `--change-args`)
are stripped before argument validation. See
[migration guide §11](../../docs/guides/migration.md) and the
[terminal guide](../../docs/operations/terminal.md).

## Mixed old/new artifact warning

Never mix `DP-3510-frameworks:core` and `io.github.dp-3510:core` on one application classpath. Maven
treats them as different artifacts, and the JVM treats their packages as different binary types. Both
copies can load at once, and each copy owns independent static `ModuleManager` state.

A mixed classpath can split runtime variables values, modules, secrets, terminal
ownership, typed modules, additional modules, lifecycle state, and Spring SSL/port customization. Remove
the old coordinate from the complete dependency graph and inspect dependency trees for transitive copies
before recompiling and testing a migrated consumer.

## Canonical compilable consumer

`expl/consumer-maven` is the only canonical compilable consumer example for this repository. It pins
`2.1.0-SNAPSHOT` — the development line its sources target — plus Java 27, JUnit `6.1.3`, and Surefire `3.6.1`; it performs a minimal zero-variables
in-memory bootstrap without terminal startup, secrets, Vault, MongoDB, Spring, or a host-specific path,
then runs a copyable `TerminalProgressRunnerModule` step-progress demonstration.
After installing core locally, verify it with:

```bash
mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify
```

The superseded `examples/basic-consumer` location must not be created.
