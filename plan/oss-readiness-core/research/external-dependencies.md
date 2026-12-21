# External dependencies and build-plugin version research

- initiative: `oss-readiness-core`
- research date / access date: 2026-12-09
- target repository: `/home/main/Projects/Repositories/own/sdks/core`
- authorized read-only evidence repositories:
  - `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk`
  - `/home/main/Projects/Repositories/own/apps/infra-plane`

## 1. Mandate and scope

The mandate was to:

1. Inventory every external dependency and build plugin declared in the Maven POMs of `core`, `infra-plane-integration-sdk`, and `infra-plane`.
2. Distinguish direct dependencies, BOM/parent-managed dependencies, test dependencies, and plugins.
3. Determine current latest stable versions for Spring Boot, Jackson, JUnit Jupiter, Maven plugins, Spring Data MongoDB, and other materially relevant external dependencies.
4. Determine whether latest stable Spring Boot is a new major line beyond 3.x, what Java version it requires, and the migration risk for `infra-plane` and the BOM use in `core`/SDK.
5. Identify dependencies and plugins that are current, outdated, missing explicit versions, or inconsistently aligned.
6. Recommend exact target versions for `core` first and describe downstream implications.

Scope interpretation: this artifact inventories every dependency and plugin declared in the three POMs, plus transitive dependencies that are directly imported by production source or are material to migration risk. It does not enumerate every artifact managed by the Spring Boot BOMs; the complete BOM POMs are cited as external evidence.

No files were edited. No secrets, `.env` files, private keys, mailboxes, or controller-side state were read. No Maven commands were executed, so locally resolved dependency trees were not produced; version resolution evidence comes from the POMs and official Maven Central/Spring BOM documents.

Important later intake caveat: the researcher inspected the currently checked-out feature branches. The user subsequently chose strict latest `main` as the initiative base, so planners must verify whether dependency evidence differs on `origin/main` before implementation.

## 2. Confirmed facts

### 2.1 Current dependency inventory

#### 2.1.1 `core` dependency inventory

Evidence: `/home/main/Projects/Repositories/own/sdks/core/core/pom.xml`.

| Artifact | Kind and scope | Version declaration | Effective current version | Evidence |
| --- | --- | --- | --- | --- |
| `org.springframework.boot:spring-boot-dependencies` | imported BOM | `${spring-boot.version}` = `3.5.11` | `3.5.11` | `core/pom.xml:49`, `core/pom.xml:53-63` |
| `org.springframework.boot:spring-boot-starter-web` | direct compile dependency, optional | no explicit version; managed by imported Boot BOM | `3.5.11` | `core/pom.xml:66-70` |
| `com.fasterxml.jackson.core:jackson-databind` | direct compile dependency | no explicit version; managed through Boot BOM | Jackson 2 `2.19.4` | `core/pom.xml:72-75`; Boot BOM evidence below |
| `org.junit.jupiter:junit-jupiter` | direct test dependency | explicit `${junit.version}` = `5.12.2` | `5.12.2` | `core/pom.xml:50`, `core/pom.xml:77-82` |

Important details:

- `spring-boot-starter-web` is optional, so consumers of `core` do not receive Spring Boot transitively from `core` (`core/pom.xml:66-70`).
- `jackson-databind` is not optional, so consumers currently receive Jackson 2 through `core` (`core/pom.xml:72-75`).
- The explicit JUnit version is redundant today because Boot `3.5.11` also manages JUnit Jupiter `5.12.2`, but it creates future drift risk if the Boot BOM is upgraded without editing the property.
- The Boot `3.5.11` BOM manages Jackson BOM `2.19.4`, JUnit Jupiter `5.12.2`, MongoDB driver `5.5.2`, Spring Data BOM `2025.0.9`, and Spring Framework `6.2.16`: https://repo1.maven.org/maven2/org/springframework/boot/spring-boot-dependencies/3.5.11/spring-boot-dependencies-3.5.11.pom, accessed 2026-12-09.
- Spring Data BOM `2025.0.9` contains Spring Data MongoDB `4.5.9`.
- Boot `3.5.11` uses embedded Tomcat `10.1.52`.

#### 2.1.2 `infra-plane-integration-sdk` dependency inventory

Evidence: `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk/infra-plane-integration-sdk/pom.xml`.

| Artifact | Kind and scope | Version declaration | Effective current version | Evidence |
| --- | --- | --- | --- | --- |
| `org.springframework.boot:spring-boot-dependencies` | imported BOM | `${spring-boot.version}` = `3.5.11` | `3.5.11` | SDK `pom.xml:48`, `pom.xml:52-62` |
| `DP-3510-frameworks:core` | direct internal dependency | `1.5.0-SNAPSHOT` | `1.5.0-SNAPSHOT` | SDK `pom.xml:64-69` |
| `com.fasterxml.jackson.core:jackson-databind` | direct compile dependency | no explicit version; managed through Boot BOM | Jackson 2 `2.19.4` | SDK `pom.xml:71-74` |
| `org.junit.jupiter:junit-jupiter` | direct test dependency | explicit `${junit.version}` = `5.12.2` | `5.12.2` | SDK `pom.xml:49`, `pom.xml:76-81` |

Important details:

- The SDK declares no Spring Boot starter and does not directly import Spring classes in production source. Its use of the large Spring Boot BOM is primarily dependency-management alignment for Jackson and JUnit.
- The SDK directly uses Jackson types, so the direct Jackson dependency is appropriate even though `core` also brings Jackson transitively.

#### 2.1.3 `infra-plane` dependency inventory

Evidence: `/home/main/Projects/Repositories/own/apps/infra-plane/infra-plane/pom.xml`.

| Artifact | Kind and scope | Version declaration | Effective current version | Evidence |
| --- | --- | --- | --- | --- |
| `org.springframework.boot:spring-boot-starter-parent` | Maven parent | `3.5.11` | `3.5.11` | `infra-plane/pom.xml:8-13` |
| `DP-3510-frameworks:core` | direct internal dependency | `1.5.0-SNAPSHOT` | `1.5.0-SNAPSHOT` | `infra-plane/pom.xml:27-31` |
| `org.springframework.boot:spring-boot-starter-web` | direct compile dependency | no explicit version; parent-managed | `3.5.11` | `infra-plane/pom.xml:33-36` |
| `org.springframework.boot:spring-boot-starter-data-mongodb` | direct compile dependency | no explicit version; parent-managed | `3.5.11` | `infra-plane/pom.xml:38-41` |

Important details:

- `infra-plane` has no declared test dependencies in its POM (`infra-plane/pom.xml:26-42`), and no Java test files were found under `infra-plane/src/test`.
- `infra-plane` directly imports `com.fasterxml.jackson.databind.JsonNode` in production source but does not declare `jackson-databind` directly. Evidence: `infra-plane/src/main/java/infra_plane/additional_modules/loaders/remote/AdditionalSecrets_Loader.java:5`.
- The application uses MongoDB driver and BSON types directly, but those are intentionally supplied by the MongoDB starter.

### 2.2 Current plugin inventory

#### 2.2.1 `core` plugins

Evidence: `/home/main/Projects/Repositories/own/sdks/core/core/pom.xml`.

| Plugin | Current version | Evidence | Latest stable found | Status |
| --- | ---: | --- | ---: | --- |
| `org.apache.maven.plugins:maven-enforcer-plugin` | `3.4.1` | `core/pom.xml:94-116` | `3.7.0` | outdated |
| `org.apache.maven.plugins:maven-resources-plugin` | `3.3.1` | `core/pom.xml:118-125` | `3.5.0` | outdated |
| `org.apache.maven.plugins:maven-compiler-plugin` | `3.11.0` | `core/pom.xml:127-138` | `3.16.0` | outdated |
| `org.apache.maven.plugins:maven-surefire-plugin` | `3.2.5` | `core/pom.xml:140-147` | `3.6.1` | outdated |
| `org.jacoco:jacoco-maven-plugin` | `0.8.12` | `core/pom.xml:149-167` | `0.8.16` | outdated |
| `org.sonatype.central:central-publishing-maven-plugin` | `0.12.0` | `core/pom.xml:169-177` | `0.12.0` | current |
| `org.apache.maven.plugins:maven-source-plugin` release profile | `3.3.1` | `core/pom.xml:186-199` | `3.4.0` | outdated |
| `org.apache.maven.plugins:maven-javadoc-plugin` release profile | `3.11.2` | `core/pom.xml:201-217` | `3.12.0` | outdated |
| `org.apache.maven.plugins:maven-gpg-plugin` release profile | `3.2.7` | `core/pom.xml:219-232` | `3.2.8` | outdated |

Build constraints and configuration facts:

- Java release is `21` (`core/pom.xml:46`).
- Enforcer requires Java `[21,22)` and Maven `[3.8,)` (`core/pom.xml:105-112`).
- Compiler warnings are enabled and treated as errors through `-Xlint:all` and `-Werror` (`core/pom.xml:131-136`).
- Central publishing is already on the latest plugin version and uses `<extensions>true</extensions>` with `publishingServerId` `central` (`core/pom.xml:169-177`).

#### 2.2.2 `infra-plane-integration-sdk` plugins

The SDK repeats the same six non-release plugin versions as `core`: enforcer `3.4.1`, resources `3.3.1`, compiler `3.11.0`, surefire `3.2.5`, JaCoCo `0.8.12`. Evidence: SDK `pom.xml:93-166`.

The SDK does not currently declare the Central publishing, source, Javadoc, or GPG release plugins that `core` has. That is a downstream open-source readiness gap for the later SDK initiative.

#### 2.2.3 `infra-plane` plugins

- The only explicitly declared build plugin is `org.springframework.boot:spring-boot-maven-plugin`, without an explicit version (`infra-plane/pom.xml:44-50`).
- This is not an unmanaged-version error because the Spring Boot parent supplies plugin management. The resolved version is therefore aligned with the parent, currently `3.5.11`.
- Latest stable `spring-boot-maven-plugin` is `4.2.0`.

The Boot `3.5.11` dependency/plugin management evidence includes compiler `3.14.1`, resources `3.3.1`, enforcer `3.5.0`, surefire `3.5.4`, javadoc `3.11.3`, and source `3.3.1`. Consequently, `infra-plane` already uses newer parent-managed compiler and surefire versions than the explicitly pinned versions in `core`/SDK, while `core`/SDK use newer explicit enforcer configuration than Boot `3.5.11` manages. This is an alignment inconsistency across the ecosystem.

### 2.3 Direct external-library usage in production source

#### 2.3.1 Spring Boot usage in `core`

`core` directly exposes and implements Spring Boot web-server types:

- `Ssl`, `TomcatServletWebServerFactory`, `WebServerFactoryCustomizer`, and `@Configuration` are imported in `core/src/main/java/core/setters/SslSetter.java:4-7`.
- `SslSetter` implements `WebServerFactoryCustomizer<TomcatServletWebServerFactory>` at `SslSetter.java:14`.
- It configures `Ssl`, client authentication, protocols, port, keystore, and truststore at `SslSetter.java:24-58`.
- The test also imports and instantiates the same Tomcat factory at `core/src/test/java/core/setters/SslSetterTest.java:7`, `:45-48`.

This makes `core` binary-sensitive to Spring Boot package relocations even though the Spring Boot dependency is optional in the POM.

#### 2.3.2 Jackson usage in `core`

Jackson types are part of `core` public API and module state:

- `ObjectMapper` is imported in `ModuleManager.java:9`.
- `OBJECT_MAPPER` is stored in `ModuleManager.java:335`.
- Public getter/setter signatures expose `ObjectMapper` at `ModuleManager.java:343-347` and `:373-377`.
- `new ObjectMapper()` is installed in `ModuleBuilderController.java:137-140`.
- `VaultServerAdapter` imports `JsonNode` and `ObjectMapper` at `VaultServerAdapter.java:9-10`, returns `ProcessingResult<JsonNode>` at `VaultServerAdapter.java:22-27`, and parses through `objectMapper.readTree(...)` at `VaultServerAdapter.java:85`.
- `NetworkSecretsLoader` stores and returns `JsonNode`-based state and uses `asText()` at `NetworkSecretsLoader.java:5`, `:17-19`, and `:81-87`.

Therefore a Jackson 2 to Jackson 3 migration is a source and binary breaking change for `core` consumers, not an internal implementation detail.

#### 2.3.3 Jackson usage in `infra-plane-integration-sdk`

The SDK exposes Jackson types broadly in public API signatures:

- `InfraPlaneAdapter` imports `JsonNode` and public methods accept or return it.
- `ResponseHandler` imports `JsonNode` and `ObjectMapper`, obtains the shared mapper, parses with `readTree`, and uses `asText()`.
- `RequestBodyValidator` accepts `JsonNode` and uses `isContainerNode()`, `isTextual()`, and `asText()`.
- `DocumentsRecover` uses `JsonNode`, `asText()`, and `elements()`.

Several of those methods were renamed or changed in Jackson 3, so the SDK migration is broader than a simple package rename.

#### 2.3.4 Spring and MongoDB usage in `infra-plane`

`infra-plane` uses standard Spring Boot application and Spring MVC annotations:

- `Banner`, `SpringApplication`, `@SpringBootApplication`, and `@ComponentScan` imports in `Main.java:4-7`.
- Component scanning includes both `infra_plane` and `core`: `Main.java:20`.
- `SpringApplication` startup and banner/log configuration: `Main.java:78-83`.

The application uses the MongoDB driver directly:

- `MongoClient` bean construction through `MongoClientSettings.builder()` and `MongoClients.create(...)`: `MongoDBSetter.java:35-68`.
- Direct collection operations through `MongoCollection<Document>`: `Universal_RepositoryImpl.java:47-52`.

No `@BsonDiscriminator`, `PojoCodec`, `CodecRegistry`, or discriminator usage was found in `infra-plane` production source. That reduces direct exposure to the MongoDB POJO-discriminator vulnerability, although the dependency should still be patched.

`infra-plane` also directly uses Jackson 2 `JsonNode` and `asText()` without declaring Jackson directly.

### 2.4 Latest stable versions and migration-relevant external facts

#### 2.4.1 Spring Boot

Confirmed facts:

1. Latest stable Spring Boot is `4.2.0`, released 2026-11-19:
   - https://spring.io/blog/2026/11/19/spring-boot-4-2-0-available-now/
   - https://central.sonatype.com/artifact/org.springframework.boot/spring-boot-starter-parent
2. Spring Boot `4.2.0` is a new major line beyond 3.x.
3. Spring Boot `4.2.0` requires at least Java 17 and is compatible up to Java 27. It uses Spring Framework `7.1.0` or above and supports Tomcat `11.0.x`/Servlet `6.1`: https://docs.spring.io/spring-boot/system-requirements.html.
4. Java 21 therefore remains valid for all three repositories. No Java-version increase is required.
5. Latest and final OSS Spring Boot 3.x release is `3.5.16`; Spring states it is the last OSS release of the 3.5.x generation and instructs users to upgrade to 4.x: https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/.
6. The currently used `3.5.11` is therefore not merely behind on patches; the entire 3.5 line is outside OSS support.

#### 2.4.2 Spring Boot 4 migration mechanics relevant to these repositories

Confirmed facts:

1. Spring Boot 4 is modularized into smaller technology modules and matching starters:
   - https://spring.io/blog/2025/10/28/modularizing-spring-boot/
   - https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide
2. `spring-boot-starter-web` is deprecated in favor of `spring-boot-starter-webmvc`. The old artifact still exists in `4.2.0`, but its own description says it is deprecated.
3. `spring-boot-starter-webmvc` is the correct Spring MVC/Tomcat starter in Boot 4.
4. `TomcatServletWebServerFactory` moved:
   - Boot 3/current code: `org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory`
   - Boot 4: `org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory`
   Evidence: https://docs.spring.io/spring-boot/api/java/org/springframework/boot/tomcat/servlet/TomcatServletWebServerFactory.html.
5. `org.springframework.boot.web.server.Ssl` remains the correct package in Boot `4.2.0`, including the methods used by `SslSetter`.
6. `setSsl` and `setPort` remain available through the configurable web-server factory hierarchy.
7. `SpringApplication`, `Banner.Mode.OFF`, `setBannerMode`, and `setLogStartupInfo` remain available in Boot `4.2.0`.
8. Spring Framework 7 keeps a Java 17 baseline but moves to Jakarta EE 11, Servlet 6.1, Jackson 3 support, and JUnit 6.
9. Spring Framework 7 removes support for `javax.annotation` and `javax.inject` annotations. No production-source usage of those annotations was found in the three repositories.
10. Spring Boot 4.2 deprecates `RestTemplate`/`TestRestTemplate` support. No production-source usage of those types was found in the three repositories.

#### 2.4.3 Jackson

Confirmed facts:

1. Jackson 3 is the current major generation.
2. The Jackson 3 Maven group and Java package changed from `com.fasterxml.jackson` to `tools.jackson`; `jackson-annotations` is an exception and remains on the old group/package for compatibility: https://github.com/FasterXML/jackson/blob/main/jackson3/MIGRATING_TO_JACKSON_3.md.
3. No Jackson annotation usage was found in the three repositories' production source, so the annotation exception is not currently material.
4. Latest overall Jackson 3 stable artifact version found was `3.3.0`; latest patch on the Jackson 3.1 LTS line was `3.1.9`.
5. Jackson project documentation explicitly says Jackson `3.1.x` is the first LTS line in the 3.x generation, while `3.0.x` is transitional and `3.3.x` is the latest release branch but not LTS.
6. Latest overall Jackson 2 branch version found was `2.23.0`; latest Jackson 2.21 LTS patch was `2.21.9`.
7. Spring Boot 4 switches the default Jackson classpath detection, dependencies, and auto-configuration to Jackson 3, while still providing dependency management for Jackson 2 as a temporary migration aid. Spring deprecates Jackson 2 support for later removal:
   - https://spring.io/blog/2025/10/07/introducing-jackson-3-support-in-spring/
   - https://docs.spring.io/spring-boot/reference/features/json.html
8. Spring Boot `4.2.0` dependency management imports Jackson 3 BOM `3.1.8` and Jackson 2 BOM `2.21.8`: https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-dependencies/4.2.0/spring-boot-dependencies-4.2.0.pom.
9. Boot `4.2.0`'s `spring-boot-jackson` module depends on `tools.jackson.core:jackson-databind:3.1.8`.
10. Relevant Jackson 3 API renames include:
    - `asText()` -> `asString()`
    - `isTextual()` -> `isString()`
    - `isContainerNode()` -> `isContainer()`
    - `elements()` -> `values()`, with collection- rather than iterator-oriented API implications
11. Jackson 3 makes `ObjectMapper` immutable and builder-configured, but the no-argument constructor still exists in the 3.x source. Since current usage performs no mapper customization, the construction migration is likely small; default-behavior verification is still required.
12. As of the access date, public Jackson release notes showed CVE-2026-142546 fixes assigned to not-yet-released `3.1.10`/`3.3.1` and 2.x patch lines. Public vulnerability data already flags `3.1.9`, but the exact affected-version range was not established in this research.

#### 2.4.4 JUnit Jupiter

Confirmed facts:

1. Latest stable JUnit Jupiter is `6.1.3`; `6.2.0-M1` exists but is a milestone, not stable.
2. JUnit 6 requires Java 17 at runtime.
3. JUnit 6 requires Maven Surefire `3.0.0` or newer.
4. Boot `4.2.0` already manages JUnit Jupiter `6.1.3`.
5. Current project tests use mainstream Jupiter annotations and assertions. No unusual JUnit 4/vintage dependency or custom engine usage was found.

#### 2.4.5 Spring Data MongoDB and MongoDB Java driver

Confirmed facts:

1. Spring Data MongoDB latest stable is `5.2.0`, released with Spring Data release train `2026.1.0`.
2. Spring Boot `4.2.0` manages Spring Data BOM `2026.1.0`, hence Spring Data MongoDB `5.2.0`.
3. Spring Data MongoDB 5.x requires Java 17+, Spring Framework 7.1+, and MongoDB Java driver 5.6+ minimum.
4. Boot `4.2.0` manages MongoDB driver `5.13.0`.
5. Latest stable MongoDB synchronous Java driver is `5.17.0`, published 2026-12-08.
6. CVE-2026-141347 affects MongoDB Java driver versions from `3.5.0` before `5.16.0`; patched versions are `5.16.0` and later:
   - https://github.com/mongodb/mongo-java-driver/security/advisories/GHSA-gpjx-w425-mpvj
   - https://github.com/mongodb/mongo-java-driver/releases/tag/r5.16.0
7. Consequently both the current Boot `3.5.11`-managed driver `5.5.2` and the Boot `4.2.0`-managed driver `5.13.0` are in the affected range. The direct exploit requires discriminator-driven POJO decoding, which was not found in `infra-plane`; nevertheless the dependency should be raised to at least `5.16.0` in the later infra-plane initiative.

#### 2.4.6 Embedded Tomcat

1. Boot `3.5.11` uses embedded Tomcat `10.1.52`.
2. Boot `4.2.0` manages embedded Tomcat `11.0.27`.
3. Latest standalone Tomcat `11.0.x` found was `11.0.30`.
4. No direct Tomcat artifact should be declared merely to chase `11.0.30`; embedded container patch alignment should normally remain Boot-managed unless a security advisory forces a controlled override.

#### 2.4.7 Maven runtime

1. Latest stable Apache Maven is `3.10.2`.
2. Maven `4.0.0-rc-7` is still a preview/release candidate, not GA.
3. The current enforcer floor of Maven `[3.8,)` admits modern Maven 3.x versions. Whether to raise the documented floor is a policy decision, not a technical requirement of Boot 4.

#### 2.4.8 Maven plugin latest-version evidence

Primary evidence accessed 2026-12-09:

| Plugin | Latest stable | Evidence |
| --- | ---: | --- |
| `maven-compiler-plugin` | `3.16.0` | Apache Maven plugin release pages |
| `maven-resources-plugin` | `3.5.0` | Apache Maven plugin release pages |
| `maven-surefire-plugin` | `3.6.1` | Apache Maven Surefire release catalog |
| `maven-enforcer-plugin` | `3.7.0` | Apache Maven Enforcer release catalog |
| `maven-javadoc-plugin` | `3.12.0` | Apache Maven Javadoc release catalog |
| `maven-source-plugin` | `3.4.0` | Apache Maven Source release catalog |
| `maven-gpg-plugin` | `3.2.8` | Apache Maven GPG release catalog |
| `jacoco-maven-plugin` | `0.8.16` | https://www.jacoco.org/jacoco/ |
| `central-publishing-maven-plugin` | `0.12.0` | https://central.sonatype.org/publish/publish-portal-maven/ |
| `spring-boot-maven-plugin` | `4.2.0` | Maven Central |

Important qualification: Maven compiler/resources/source plugin `4.x` artifacts found during research are beta/pre-release artifacts tied to Maven 4. Maven 4 itself is still a release-candidate preview, so those 4.x plugin lines are explicitly excluded from “latest stable” recommendations.

## 3. Implementation implications for planners

### 3.1 Recommended exact `core` target dependency set

Recommended first implementation target for `core`:

| Area | Recommended target | Rationale |
| --- | --- | --- |
| Java release | `21` unchanged | Boot 4, Jackson 3, and JUnit 6 all support Java 17+; existing Java 21 baseline remains valid. |
| Spring Boot BOM | `4.2.0` | Latest stable, supported major line; Boot 3.5 is end-of-OSS-support. |
| Spring web optional dependency | `org.springframework.boot:spring-boot-starter-webmvc`, optional, no explicit version | Boot-managed; replaces deprecated `spring-boot-starter-web`. |
| Jackson dependency | `tools.jackson.core:jackson-databind`, no explicit version, resolving to Boot-managed `3.1.8` | Moves to the Jackson 3 LTS minor line while staying inside the Boot 4.2-tested dependency constellation. |
| JUnit dependency | `org.junit.jupiter:junit-jupiter`, test scope, resolving to `6.1.3` | Latest stable and already managed by Boot 4.2. Prefer removing the redundant explicit version rather than pinning `5.12.2`. |
| MongoDB artifacts | none in `core` | No core change; downstream-only concern. |

Jackson version recommendation nuance:

- Do not target Jackson `3.3.0` for `core` by default. It is the newest branch but not the LTS line, while Boot `4.2.0` manages Jackson `3.1.x`.
- Do not independently override to Jackson `3.1.9` in the first controlled migration unless planners explicitly prefer the newest LTS patch over Boot-tested alignment. Boot `4.2.0` already manages `3.1.8`.
- Immediately before implementation, recheck whether Jackson `3.1.10` or a Boot patch release has appeared with the CVE-2026-142546 fix. If a patched GA version is available by then, planners should re-evaluate the exact patch target rather than blindly freezing on `3.1.8`.
- If a deliberate `3.1.9` override is approved despite the alignment cost, the correct mechanism for `core`/SDK is to import `tools.jackson:jackson-bom:3.1.9` in `dependencyManagement` before the Spring Boot BOM. Spring documents that property overriding does not work the same way for an import-scoped Boot BOM as it does for the Spring Boot parent; overrides must precede the imported BOM.

### 3.2 Recommended exact `core` target plugin set

| Plugin | Recommended target |
| --- | ---: |
| `maven-enforcer-plugin` | `3.7.0` |
| `maven-resources-plugin` | `3.5.0` |
| `maven-compiler-plugin` | `3.16.0` |
| `maven-surefire-plugin` | `3.6.1` |
| `jacoco-maven-plugin` | `0.8.16` |
| `central-publishing-maven-plugin` | `0.12.0` unchanged |
| `maven-source-plugin` release profile | `3.4.0` |
| `maven-javadoc-plugin` release profile | `3.12.0` |
| `maven-gpg-plugin` release profile | `3.2.8` |

Additional build recommendation:

- Verify locally and in CI with Maven `3.10.2`.
- Do not switch to Maven 4 or Maven 4 beta plugin lines during this initiative.
- Keep the Java enforcer range `[21,22)` unless the initiative intentionally changes the supported Java baseline.
- The existing Maven enforcer floor `[3.8,)` can remain technically valid, but planners should decide whether the public build documentation should continue promising Maven 3.8 or instead recommend/test Maven 3.10.2.

### 3.3 Required `core` source migration points

The minimal Spring Boot 4 migration in `core` is concentrated:

1. Replace optional `spring-boot-starter-web` with optional `spring-boot-starter-webmvc`.
2. Replace the `TomcatServletWebServerFactory` import in `SslSetter` and `SslSetterTest`:
   - old: `org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory`
   - new: `org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory`
3. Keep `org.springframework.boot.web.server.Ssl` and `WebServerFactoryCustomizer` usage unless compilation proves otherwise; the checked Boot 4.2 APIs still contain the methods used by `SslSetter`.
4. Migrate Jackson imports from `com.fasterxml.jackson.databind.*` to `tools.jackson.databind.*`.
5. Replace Jackson 2 method usage in `core`, especially `asText()` with `asString()`.
6. Verify Vault response parsing behavior after the Jackson 3 migration, because `VaultServerAdapter.fetchSecrets` parses remote JSON and returns `JsonNode` publicly.
7. Expect `-Werror` to make migration warnings fatal. This is desirable for an OSS-readiness initiative but means even small deprecation warnings become build-blocking implementation work.

A possible later optimization is replacing the whole `spring-boot-starter-webmvc` optional dependency with the narrower Boot 4 `spring-boot-tomcat` module, because `core` only customizes embedded Tomcat and does not use Spring MVC. This should be treated as a compile-verified optimization, not the initial low-risk target.

### 3.4 Cross-repository compatibility implications

#### Binary lockstep risk

`infra-plane` component-scans both `infra_plane` and `core` (`Main.java:20`). Therefore `core.setters.SslSetter` is part of the runtime Spring context.

This creates a hard version-coupling constraint:

- A `core` jar compiled against Boot 3 references the old Tomcat factory package and will fail under Boot 4.
- A `core` jar migrated to Boot 4 references the new Tomcat factory package and will fail under Boot 3.
- Because `spring-boot-starter-web` is optional in `core`, Maven will not automatically protect consumers from this mismatch.

Planners should treat the Spring Boot migration as a controlled breaking ecosystem migration and document the required downstream Boot line in `core` documentation.

#### Jackson public API lockstep risk

`core` exposes `ObjectMapper` and `JsonNode` in public signatures; SDK exposes `JsonNode` even more broadly; `infra-plane` consumes core's Vault adapter and directly uses `JsonNode`.

Therefore the Jackson migration cannot be completed in `core` without downstream consequences:

1. SDK source will not compile against a Jackson 3 core until its imports and method calls are migrated.
2. `infra-plane` source will not compile until `AdditionalSecrets_Loader` is migrated.
3. Any external consumer using `ModuleManager.getObjectMapper()` or `VaultServerAdapter.fetchSecrets()` will experience source and binary incompatibility.

This is acceptable under the confirmed user policy only as a deliberate controlled breaking migration. It should be documented prominently in release notes and migration documentation.

### 3.5 Downstream implications for the later SDK initiative

Recommended downstream SDK direction, after `core` is migrated and installed:

1. Move to the same Jackson 3 LTS line as `core`.
2. Migrate imports from `com.fasterxml.jackson.databind.*` to `tools.jackson.databind.*`.
3. Replace at least:
   - `asText()` -> `asString()`
   - `isTextual()` -> `isString()`
   - `isContainerNode()` -> `isContainer()`
   - `elements()` -> `values()` with iteration adjusted for the Jackson 3 collection-oriented API
4. Remove the redundant explicit JUnit `5.12.2` pin or replace it with BOM-managed JUnit `6.1.3`.
5. Update common build plugins to the same versions recommended for `core`.
6. Decide whether the SDK should continue importing the entire Spring Boot BOM merely for Jackson/JUnit alignment. A cleaner later design may import only `tools.jackson:jackson-bom` and `org.junit:junit-bom`, but that decision must preserve exact version alignment with `core` and `infra-plane`.
7. If SDK is also being prepared for public open-source publication, it currently lacks the Central publishing, source, Javadoc, and GPG release-plugin arrangement present in `core`.
8. The SDK CI currently checks out `DP-3510/core` and installs it before building. A breaking core migration can therefore make downstream CI dependent on which core branch/version CI fetches; the later initiative must coordinate that contract explicitly.

### 3.6 Downstream implications for the later `infra-plane` initiative

Recommended downstream `infra-plane` direction, after `core` and preferably SDK migration evidence exists:

1. Upgrade the Spring Boot parent from `3.5.11` to `4.2.0`.
2. Replace `spring-boot-starter-web` with `spring-boot-starter-webmvc`.
3. Keep `spring-boot-starter-data-mongodb` initially; it still exists in Boot `4.2.0` and supplies Spring Data MongoDB plus the MongoDB driver.
4. Add an explicit direct dependency on `tools.jackson.core:jackson-databind`, because production source directly uses `JsonNode`. Do not rely on transitive core/web-starter leakage.
5. Migrate `AdditionalSecrets_Loader` to Jackson 3 imports and `asString()`.
6. Address the MongoDB driver version explicitly:
   - hard security floor: `5.16.0`
   - latest stable as of research date: `5.17.0`
   - Boot `4.2.0` managed version: vulnerable-range `5.13.0`
7. Because `infra-plane` uses the Spring Boot parent rather than an import-only BOM, a `<mongodb.version>5.17.0</mongodb.version>` property override is the normal Boot-supported mechanism, but it must be verified against Spring Data MongoDB `5.2.0`.
8. Verify MongoDB TLS, mutual-TLS, authentication, collection CRUD, startup ordering, and `MongoClient` bean behavior. The application uses the raw driver rather than Spring Data repositories/templates, so the Spring Data major migration risk is lower than the dependency numbers suggest, but runtime verification is still mandatory.
9. Do not override embedded Tomcat merely because `11.0.30` exists. Prefer Boot-managed Tomcat unless a concrete security advisory requires otherwise.
10. Add meaningful smoke/integration tests. `infra-plane` currently has no test dependencies and no discovered Java tests, so a Boot 4 migration would otherwise have weak automated verification.
11. Boot 4.2 parent management will automatically bring several plugin versions close to the target set: compiler `3.16.0`, resources `3.5.0`, surefire `3.6.1`, javadoc `3.12.0`, and source `3.4.0`.

An optional later dependency-hygiene question is whether `infra-plane` actually needs `spring-boot-starter-data-mongodb`. The application appears to use the raw MongoDB driver and manual beans rather than Spring Data MongoDB repositories or `MongoTemplate`; `spring-boot-starter-mongodb` may be a narrower Boot 4 dependency. That is outside the core initiative and should be proven by implementation review rather than assumed.

## 4. Contradictions, risks, and open questions

### 4.1 Jackson version-policy tension

There are three defensible Jackson targets:

1. Boot-managed `3.1.8` — best Spring Boot 4.2 alignment.
2. Latest LTS patch `3.1.9` — newest patch on the Jackson-designated LTS line.
3. Latest overall stable `3.3.0` — newest feature branch but not LTS.

This artifact recommends Boot-managed `3.1.8` for the initial controlled migration, with an implementation-time recheck for a security-patched `3.1.10+`. Planners should confirm this interpretation of “latest stable major versions are in scope”: the policy makes the Jackson 3 major migration permissible but does not necessarily require the newest non-LTS minor line.

### 4.2 Unresolved Jackson CVE timing

CVE-2026-142546 was published immediately before the research date, and official Jackson release notes placed fixes in not-yet-released patch lines. No fixed GA version was confirmed as available on 2026-12-09. This should be rechecked immediately before implementation and release. The exact affected-version range and whether the simple `readTree`/`JsonNode` usage in these repositories is exploitable were not established.

### 4.3 MongoDB driver freshness versus maturity

MongoDB driver `5.17.0` was released one day before the research date. It is the latest stable, but `5.16.0` is the security floor. The later infra-plane initiative should choose deliberately:

- `5.17.0` if latest-stable policy and verification pass;
- `5.16.0` if a slightly less fresh security-patched target is preferred.

Leaving Boot's managed `5.13.0` unoverridden is not recommended because it remains in the CVE-affected range.

### 4.4 Spring Boot 4.2.0 is very new

Spring Boot `4.2.0` was released on 2026-11-19, less than one month before the research date. `4.1.3` is a more mature supported patch line, but it is not the latest stable line and reaches OSS end earlier. The recommendation remains `4.2.0` because the user explicitly authorized latest stable majors and the relevant breaking surface is small, but planners should be aware of the short production burn-in period.

### 4.5 Optional dependency hides runtime incompatibility

The optional Spring dependency in `core` is appropriate for a library that can run outside Spring, but it also means Maven consumers receive no automatic Spring Boot version enforcement. Documentation and downstream verification must carry that compatibility contract.

### 4.6 No effective-POM verification

Because this research was read-only and no Maven commands were run, exact effective dependency trees, dependency convergence, and compile results were not verified locally. The implementation step should run at minimum:

- `mvn -f core/pom.xml help:effective-pom`
- `mvn -f core/pom.xml dependency:tree`
- `mvn -f core/pom.xml clean verify`

Equivalent downstream commands are needed in the later SDK and infra-plane initiatives.

### 4.7 Publishing verification is incomplete

The Central publishing plugin is already current, but actual publication requires credentials, GPG material, namespace verification, and release execution. None of those were inspected or tested, and secrets must not be read by research agents.

### 4.8 Infra-plane verification gap

`infra-plane` has no discovered tests. Even if compilation succeeds, Boot 4 migration risk remains meaningful because startup, component scanning, embedded Tomcat SSL/mTLS, MongoDB connectivity, and endpoint behavior need runtime verification.

### 4.9 Maven floor inconsistency

Core and SDK READMEs say Maven `3.8+`; latest stable Maven is `3.10.2`, while Maven 4 is still a preview. It is unresolved whether the OSS-ready build contract should merely test with `3.10.2` or raise the documented/enforced minimum. This is a small policy decision rather than a blocker.

## 5. Sources inspected

### 5.1 Local repository evidence

Target repository:

- `core/pom.xml`
- `README.md`
- `.github/workflows/ci.yml`
- `core/src/main/java/core/setters/SslSetter.java`
- `core/src/test/java/core/setters/SslSetterTest.java`
- `core/src/main/java/core/main/ModuleManager.java`
- `core/src/main/java/core/builders/ModuleBuilderController.java`
- `core/src/main/java/core/loaders/remote/secrets/NetworkSecretsLoader.java`
- `core/src/main/java/core/tools/adapters/VaultServerAdapter.java`

SDK evidence:

- `README.md`
- `.github/workflows/ci.yml`
- `infra-plane-integration-sdk/pom.xml`
- `infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/tools/infra_plane/main/InfraPlaneAdapter.java`
- `infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/tools/response_handlers/ResponseHandler.java`
- `infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/tools/infra_plane/request_builders/RequestBodyValidator.java`
- `infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/tools/infra_plane/recovery/DocumentsRecover.java`

Infra-plane evidence:

- `README.md`
- `infra-plane/pom.xml`
- `infra-plane/src/main/java/infra_plane/Main.java`
- `infra-plane/src/main/java/infra_plane/controllers/Base_Controller.java`
- `infra-plane/src/main/java/infra_plane/additional_modules/setters/MongoDBSetter.java`
- `infra-plane/src/main/java/infra_plane/repositories/implementations/Universal_RepositoryImpl.java`
- `infra-plane/src/main/java/infra_plane/additional_modules/loaders/remote/AdditionalSecrets_Loader.java`

Repository-wide source searches were also performed for Spring, Jackson, JUnit, MongoDB, Jakarta/javax annotation, `RestTemplate`, POJO-discriminator, and Jackson-method usage inside the three authorized roots.

### 5.2 External primary or near-primary sources

All URLs accessed 2026-12-09:

Spring Boot and Spring Framework:

- https://spring.io/blog/2026/11/19/spring-boot-4-2-0-available-now/
- https://central.sonatype.com/artifact/org.springframework.boot/spring-boot-starter-parent
- https://docs.spring.io/spring-boot/system-requirements.html
- https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide
- https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.2-Release-Notes
- https://spring.io/blog/2025/10/28/modularizing-spring-boot/
- https://spring.io/blog/2025/10/07/introducing-jackson-3-support-in-spring/
- https://docs.spring.io/spring-boot/reference/features/json.html
- https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/
- https://github.com/spring-projects/spring-framework/wiki/Spring-Framework-7.0-Release-Notes
- https://spring.io/blog/2025/11/13/spring-framework-7-0-general-availability/
- https://docs.spring.io/spring-boot/maven-plugin/using.html
- https://docs.spring.io/spring-boot/api/java/org/springframework/boot/tomcat/servlet/TomcatServletWebServerFactory.html
- https://docs.spring.io/spring-boot/api/java/org/springframework/boot/web/server/Ssl.html
- https://docs.spring.io/spring-boot/api/java/org/springframework/boot/SpringApplication.html
- https://docs.spring.io/spring-boot/api/java/org/springframework/boot/Banner.Mode.html
- https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-dependencies/4.2.0/spring-boot-dependencies-4.2.0.pom
- https://repo1.maven.org/maven2/org/springframework/boot/spring-boot-dependencies/3.5.11/spring-boot-dependencies-3.5.11.pom

Jackson:

- https://github.com/FasterXML/jackson/blob/main/jackson3/MIGRATING_TO_JACKSON_3.md
- https://github.com/FasterXML/jackson/wiki/Jackson-Releases
- https://github.com/FasterXML/jackson/wiki/Jackson-Release-2.21
- https://github.com/FasterXML/jackson/wiki/Jackson-Release-2.23
- https://github.com/FasterXML/jackson-databind/issues/4879
- https://github.com/FasterXML/jackson-databind/issues/4869
- https://github.com/FasterXML/jackson-databind/blob/3.x/README.md
- https://github.com/FasterXML/jackson-databind/blob/3.x/src/main/java/tools/jackson/databind/ObjectMapper.java
- https://mvnrepository.com/artifact/tools.jackson.core/jackson-databind
- https://mvnrepository.com/artifact/com.fasterxml.jackson.core/jackson-databind

JUnit:

- https://central.sonatype.com/artifact/org.junit.jupiter/junit-jupiter/6.1.3
- https://docs.junit.org/6.1.3/overview.html
- https://github.com/junit-team/junit-framework/wiki/Upgrading-to-JUnit-6.0

Spring Data and MongoDB:

- https://github.com/spring-projects/spring-data-bom/releases/tag/2026.1.0
- https://central.sonatype.com/artifact/org.springframework.data/spring-data-bom/2026.1.0
- https://docs.spring.io/spring-data/mongodb/reference/preface.html
- https://docs.spring.io/spring-data/mongodb/reference/migration-guide/migration-guide-4.x-to-5.x.html
- https://central.sonatype.com/artifact/org.mongodb/mongodb-driver-sync/5.17.0
- https://github.com/mongodb/mongo-java-driver/releases/tag/r5.17.0
- https://github.com/mongodb/mongo-java-driver/releases/tag/r5.16.0
- https://github.com/mongodb/mongo-java-driver/security/advisories/GHSA-gpjx-w425-mpvj

Maven and plugins:

- https://maven.apache.org/download.cgi
- https://maven.apache.org/docs/history.html
- https://maven.apache.org/plugins/index.html
- https://maven.apache.org/plugins-archives/maven-compiler-plugin-LATEST/download.cgi
- https://maven.apache.org/plugins/maven-resources-plugin/download.cgi
- https://maven.apache.org/surefire/maven-surefire-plugin/dependency-info.html
- https://maven.apache.org/enforcer/maven-enforcer-plugin/plugin-info.html
- https://maven.apache.org/plugins/maven-javadoc-plugin/download.cgi
- https://maven.apache.org/plugins-archives/maven-source-plugin-LATEST/plugin-info.html
- https://maven.apache.org/plugins/maven-gpg-plugin/download.cgi
- https://www.jacoco.org/jacoco/
- https://www.jacoco.org/jacoco/trunk/doc/changes.html
- https://central.sonatype.org/publish/publish-portal-maven/
- https://central.sonatype.com/artifact/org.sonatype.central/central-publishing-maven-plugin
- https://central.sonatype.com/artifact/org.springframework.boot/spring-boot-maven-plugin/4.2.0

Tomcat:

- https://tomcat.apache.org/download-11.cgi
- https://repo.maven.apache.org/maven2/org/apache/tomcat/embed/tomcat-embed-core/
