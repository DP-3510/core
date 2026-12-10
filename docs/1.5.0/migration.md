# Migration guide — `1.5.0-beta-01-SNAPSHOT`

This guide explains the breaking migration from the historical core coordinate/package line to the
current `io.github.dp-3510:core:1.5.0-beta-01-SNAPSHOT` development artifact.

## Status and scope

- `1.5.0-beta-01-SNAPSHOT` is a development snapshot, not a Maven Central release. Build and install it
  locally during development; do not write consumer documentation that assumes it can already be
  downloaded from Maven Central.
- The migration is breaking for old coordinate and package consumers. This documentation does not
  claim semantic-version compatibility with `DP-3510-frameworks:core` or `core.*` consumers.
- The maintainer uses `1.5.0-beta-01-SNAPSHOT` as the coordinated pre-release development version
  while applying breaking coordinate, package, and dependency migrations and while treating the line
  as pre-first-public development. That treatment is a deliberate semantic-versioning tension, not
  proof that the break is harmless. A future non-SNAPSHOT release decision must state how the
  maintainer resolved that tension.
- Except for the user-directed coordinated `1.5.0-beta-01-SNAPSHOT` artifact-version amendment, this
  core initiative does **not** migrate downstream repositories. The SDK and infra-plane coordinate,
  package, dependency, and Spring migration work belongs to their own later initiatives.

## Compatibility matrix

| Line | Maven coordinate | Java package root | Consumer effect |
| --- | --- | --- | --- |
| Pre-migration development line | `DP-3510-frameworks:core` | `core.*` | Legacy source/binary identity; not migrated automatically. |
| Current renamed development line | `io.github.dp-3510:core` | `io.github.dp3510.core.*` | Requires dependency edit, import rewrite, dependency alignment, removal of old artifacts, and recompilation. |

The artifact ID `core` did not change during the coordinate/package migration; the current coordinated
development version is `1.5.0-beta-01-SNAPSHOT`. Both the Maven group ID and every Java binary type
name did change.

## Breaking changes

### Maven coordinate identity

`DP-3510-frameworks` and `io.github.dp-3510` are different Maven group IDs. Maven does not treat them
as two versions of one artifact. Dependency mediation therefore cannot reliably choose one logical
core copy when both coordinates are present.

### Java source and binary identity

`core.main.CoreStarter` and `io.github.dp3510.core.main.CoreStarter` are different source and binary
types. The same rule applies to the rest of the API:

- old source imports do not compile against only the new artifact;
- already compiled consumer bytecode references the old binary names and cannot link against only the
  new artifact;
- reflection or string-based package references must be updated manually;
- there is no dual-package compatibility layer in this initiative.

### Dependency-generation migration

The current core build uses the following dependency generation:

| Area | Current core line | Migration consequence |
| --- | --- | --- |
| Java | Java 21 | Core bytecode requires a Java 21-or-newer runtime; building core itself currently enforces Java `[21,22)`. |
| Spring Boot | Spring Boot BOM `4.2.0` | `SslSetter` is compiled against Boot 4 packages. Boot 3 consumers are not compatible with this integration surface. |
| Optional Spring web integration | `org.springframework.boot:spring-boot-starter-webmvc`, optional | Consumers using Spring must provide a compatible Boot web stack; core does not force it through transitive dependencies. |
| Jackson | `tools.jackson.core:jackson-databind`, Boot-managed at `3.1.8` | Public or effectively public `ObjectMapper`/`JsonNode` types are Jackson 3 types, not Jackson 2 types. |
| JUnit | `org.junit.jupiter:junit-jupiter`, test scope, Boot-managed at `6.1.3` | This affects core's own tests and consumer test alignment, not core's runtime API. |

Pay special attention to these public coupling points:

- `ModuleManager` ObjectMapper accessors expose `tools.jackson.databind.ObjectMapper`;
- Vault adapter methods expose `tools.jackson.databind.JsonNode` and use Jackson 3 parsing behavior;
- `SslSetter` references Boot 4 Tomcat factory classes and customizes embedded Tomcat SSL, port, and
  mTLS behavior.

Align those dependencies instead of mixing Jackson 2/Jackson 3 or Boot 3/Boot 4 assumptions. If a
consumer does not use Spring or Jackson-bearing APIs, those surfaces can remain unused, but the
versions are still part of core's verified compatibility contract.

## Relocation metadata and old-artifact distribution

Maven relocation metadata can redirect coordinate resolution, but it cannot preserve Java source or
binary compatibility after a package rename. Even a perfect relocation POM would not make old
`core.*` bytecode link to new `io.github.dp3510.core.*` types.

At the time this guide was written, public Maven Central inspection did not show a published
`DP-3510-frameworks:core` artifact. That evidence is not conclusive proof about private repositories,
local installations, direct file distribution, or every possible public channel, and the maintainer
has not confirmed the old-artifact distribution question.

Therefore this documentation intentionally uses conditional wording:

- **If** the old coordinates were never publicly distributed, no relocation POM is planned for them.
- **If** later maintainer or public evidence proves that old artifacts were publicly distributed,
  relocation metadata, a final old-coordinate relocation release, migration ordering, and the release
  version decision must be reconsidered before publication.
- In either case, relocation metadata is only a dependency-resolution hint; it is not compatibility
  with the renamed Java packages.

## Preserved deprecated APIs and public misspellings

This migration intentionally performs a package rename only. It does not remove deprecated
compatibility APIs and does not correct existing public misspellings. Examples preserved under the
new package root include:

- `VaultServerAddapter` beside `VaultServerAdapter`;
- `Command_Setter` beside `CommandSetter`;
- `builBasicConfigModules` beside corrected result-returning builder methods;
- `setBuildInCommands`;
- the `configurations_secrets_managment` package segment;
- deprecated legacy `void` methods and plural additional-module registration methods.

Deprecation remains a compile-time warning. The package rename itself is still breaking even though
those names were preserved.

## Mixed old/new artifact warning

Never treat `DP-3510-frameworks:core` and `io.github.dp-3510:core` as interchangeable copies in one
application. Because both coordinates and package names differ, Maven and the JVM can load both at
the same time. They do not overwrite each other's classes, but each copy owns independent static
`ModuleManager` state.

A mixed classpath can therefore split:

- runtime environment values;
- configuration modules;
- secrets;
- terminal ownership and command registries;
- typed and string-keyed modules;
- lifecycle state;
- Spring SSL/port customization.

Remove the old coordinate from the full dependency graph before recompiling and testing a migrated
consumer. Inspect dependency trees rather than relying only on the direct dependency list.

## Downstream migration checklist

Use this checklist for each consuming application or library:

1. Replace the dependency coordinate with:

   ```xml
   <dependency>
       <groupId>io.github.dp-3510</groupId>
       <artifactId>core</artifactId>
       <version>1.5.0-beta-01-SNAPSHOT</version>
   </dependency>
   ```

2. Build and install the snapshot locally until an approved non-SNAPSHOT release exists.
3. Rewrite Java imports and fully qualified references from `core.` to `io.github.dp3510.core.`.
4. Search for non-import package strings, reflection, configuration files, and operational scripts;
   import-only refactoring does not find those automatically.
5. Spring users: prefer compile-time-safe import:

   ```java
   import io.github.dp3510.core.setters.SslSetter;
   import org.springframework.boot.autoconfigure.SpringBootApplication;
   import org.springframework.context.annotation.Import;

   @Import(SslSetter.class)
   @SpringBootApplication
   public class Application {
   }
   ```

   If component scanning is used instead, the core package string must be exactly
   `io.github.dp3510.core`:

   ```java
   import org.springframework.boot.autoconfigure.SpringBootApplication;

   @SpringBootApplication(scanBasePackages = {"your.app", "io.github.dp3510.core"})
   ```

   A stale scan string such as `"core"` can still compile while silently leaving `SslSetter`
   unregistered, so embedded Tomcat may start without core's port/SSL customization.
6. Align Spring Boot with the Boot `4.2.0` generation when using `SslSetter`; do not assume Boot 3
   compatibility.
7. Align Jackson usage with Jackson 3 `3.1.8` when using `ObjectMapper`, `JsonNode`, Vault parsing,
   or module-builder APIs exposed by core.
8. Remove all old `DP-3510-frameworks:core` artifacts from the dependency graph and inspect for
   mixed transitive copies.
9. Recompile every downstream module. Do not deploy old precompiled bytecode against only the new
   core artifact.
10. Run integration smoke tests covering bootstrap, module lookup, terminal behavior when used,
    Spring SSL/port behavior when used, Vault parsing when used, and operational output.
11. For the later SDK/infra-plane initiatives, verify HTTP `ProcessingResult` JSON compatibility
    with explicit cross-process contract tests. The logical fields are expected to be ordinary
    properties, but package-independent wire compatibility is an inference until those initiatives
    prove it.
12. Update downstream documentation, examples, coordinates, imports, and Spring alignment in the
    downstream initiatives. The coordinated beta version amendment does not perform that migration.

## Semantic-versioning tension

Strict semantic versioning treats incompatible API changes as major-version changes for published
consumers. This repository nevertheless uses `1.5.0-beta-01-SNAPSHOT` because the maintainer is treating
the line as coordinated pre-first-public development. That choice can be reasonable only if the old
line was never meaningfully published to external consumers; the old-artifact distribution question is
not fully proven here.

The correct way to handle the tension is transparency:

- do not call the renamed artifact compatible with old consumers;
- do not hide the breaking coordinate/package/dependency migration;
- do not infer that the coordinated `1.5.0-beta-01-SNAPSHOT` version makes the change non-breaking;
- make the future non-SNAPSHOT release version and any relocation decision explicitly before real
  publication.
