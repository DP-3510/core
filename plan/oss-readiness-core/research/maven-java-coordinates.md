# Maven/Java coordinates research — oss-readiness-core

- created: 2026-12-09
- research status: COMPLETE
- target repository: `/home/main/Projects/Repositories/own/sdks/core`

## 1. Mandate and scope

Mandate: verify the correct public Maven and Java coordinate strategy for open-sourcing the DP-3510 infrastructure libraries, evaluating the confirmed user direction of a GitHub-standard hybrid:

- Maven groupId: `io.github.dp-3510`
- Java package root: `io.github.dp3510.*`

Research questions:

1. Whether `io.github.dp-3510` is valid and conventional for GitHub user `DP-3510`, especially for Maven Central publishing, and whether case or hyphen rules matter.
2. Whether Java package names may contain hyphens or uppercase letters, and how `dp-3510` should be converted for package segments.
3. Whether Maven groupId must match Java package names.
4. Exact recommended coordinates and package roots for `core`, `infra-plane-integration-sdk`, and `infra-plane`.
5. Maven Central/modern publishing requirements relevant to portfolio-quality open source, distinguishing required from optional metadata and artifacts.
6. Whether package rename is source/binary incompatible and what migration, versioning, and relocation guidance applies.

Authorized read-only evidence roots:

- `/home/main/Projects/Repositories/own/sdks/core`
- `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk`
- `/home/main/Projects/Repositories/own/apps/infra-plane`

No files were written or edited by the researcher. No secrets, `.env` files, private keys, foreign mailboxes, controller-side state, or sideways repositories were accessed.

## 2. Confirmed facts with evidence references

### 2.1 Current repository coordinate and package state

1. All three current Maven projects use the non-reverse-DNS groupId `DP-3510-frameworks`:
   - `core`: `/home/main/Projects/Repositories/own/sdks/core/core/pom.xml:8`
   - `infra-plane-integration-sdk`: `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk/infra-plane-integration-sdk/pom.xml:7`
   - `infra-plane`: `/home/main/Projects/Repositories/own/apps/infra-plane/infra-plane/pom.xml:15`
2. All three are currently development snapshots, not publishable release versions:
   - `core` is `1.5.0-SNAPSHOT`: `core/pom.xml:10`
   - `infra-plane-integration-sdk` is `1.5.0-SNAPSHOT`: SDK `pom.xml:9`
   - `infra-plane` is `1.3.0-SNAPSHOT`: infra-plane `pom.xml:17`
3. Current artifact IDs are already conventional lowercase/hyphenated Maven artifact IDs: `core`, `infra-plane-integration-sdk`, and `infra-plane`.
4. `core` currently uses the non-unique, non-reverse-DNS Java package root `core.*`. A repository scan found 83 main-source package declarations and 22 test-source package declarations starting with `core`; example: `core/src/main/java/core/configs/MainConfigurations.java:1`.
5. `infra-plane-integration-sdk` currently uses `infra_plane_integration_sdk.*`; example: `infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/main/L1AppStarter.java:1`.
6. `infra-plane` currently uses `infra_plane.*`; example: `infra-plane/src/main/java/infra_plane/Main.java:1`.
7. Existing core documentation deliberately kept the old package and coordinate line for compatibility:
   - README says existing `1.3.0` consumers keep `core.*` packages and Maven coordinates: `README.md:10-12`
   - README says packages remain under `core.*` and reverse-DNS migration is reserved for a future breaking line: `README.md:21-24`
   - CHANGELOG repeats that `DP-3510-frameworks` and `core.*` were retained and reverse-DNS migration remains a future breaking-release decision: `CHANGELOG.md:67-75`
8. Downstream source coupling to `core.*` is substantial:
   - scan found 101 `import core.` matches in `infra-plane-integration-sdk`;
   - scan found 164 `import core.` matches in `infra-plane`;
   - representative SDK imports: `infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/main/L1AppStarter.java:5-10`;
   - representative infra-plane imports: `infra-plane/src/main/java/infra_plane/Main.java:9-16`.
9. `infra-plane` currently depends directly on `core`, not on `infra-plane-integration-sdk`: `infra-plane/pom.xml:27-31`. No `import infra_plane_integration_sdk.` matches were found in infra-plane. The core migration therefore affects infra-plane immediately.
10. Package renames cannot be handled by import-only mechanical replacement everywhere because fully qualified package names also occur in strings:
    - `CallerUtil` compares literal class names `core.tools.debugging.CallerUtil`, `core.tools.debugging.ProcessingResult`, and `core.tools.debugging.ExceptionDiagnostics`: `core/src/main/java/core/tools/debugging/CallerUtil.java:15-23`
    - infra-plane Spring component scanning uses string package names `{"infra_plane", "core"}`: `infra-plane/src/main/java/infra_plane/Main.java:20`
11. `ModuleManager` is static shared state. If old and new copies of core both appear on a classpath after migration, they will be different runtime types with independent static state.

### 2.2 Maven groupId validity for `io.github.dp-3510`

1. Maven's general naming convention recommends lowercase letters, digits, and hyphens for artifact identifiers and reverse-domain-style group IDs:
   - https://maven.apache.org/guides/mini/guide-naming-conventions.html
   - https://maven.apache.org/maven-conventions.html
2. Sonatype's Maven Central coordinate guide explicitly says GitHub-based coordinates use `github.com/yourusername -> io.github.yourusername`. It also says hyphenated domains reverse exactly and hyphens are acceptable in groupIds even when invalid in Java package names: https://central.sonatype.org/publish/requirements/coordinates/.
3. Sonatype Central therefore does **not** require removing the hyphen from the Maven groupId. For GitHub user `DP-3510`, the canonical lowercase reverse-GitHub-host form is `io.github.dp-3510`, not `io.github.dp3510`.
4. Sonatype stopped accepting new `com.github.*` coordinates in 2021; new GitHub-based projects should use `io.github.*`: https://central.sonatype.org/changelog/.
5. Sonatype Central namespace registration maps GitHub personal accounts to `io.github.myusername` and can often provision the namespace automatically when signing up through GitHub. If automatic provisioning does not happen, source-host verification can require creating a public repository named after a verification key:
   - https://central.sonatype.org/register/namespace/
   - https://central.sonatype.org/faq/verify-ownership/
6. GitHub Pages documentation says user/organization site repositories are `<owner>.github.io` and uppercase letters in the user or organization name must be lowercased.
7. Case matters operationally even though DNS itself is case-insensitive. Maven coordinates are transformed literally into repository paths; the layout only replaces dots in groupId with slashes and otherwise uses coordinate strings as path components: https://maven.apache.org/repositories/layout.html.
8. There are live Maven Central precedents for hyphenated GitHub groupIds, for example `io.github.java-diff-utils:java-diff-utils`: https://central.sonatype.com/artifact/io.github.java-diff-utils/java-diff-utils/4.18.

Conclusion: `io.github.dp-3510` is the valid, conventional, lowercase Maven Central namespace form for a GitHub account whose canonical lowercase GitHub Pages host is `dp-3510.github.io`. `io.github.DP-3510` should not be used. Final confirmation still requires checking the actual verified namespace in the Central Portal account.

### 2.3 Java package-name validity and conversion of `dp-3510`

1. Java identifiers are sequences of Java letters and digits. Hyphen-minus `-` is not a Java letter or digit, so `dp-3510` cannot be a Java package segment. Uppercase ASCII letters are valid identifier characters, so uppercase package segments can compile, but they violate package naming conventions. Reference: JLS §3.8, https://docs.oracle.com/javase/specs/jls/se21/html/jls-3.html.
2. Oracle's package tutorial says package names are written in all lowercase and use reversed Internet domain names: https://docs.oracle.com/javase/tutorial/java/package/namingpkgs.html.
3. JLS §6.1 recommends unique package names for widely distributed code and gives domain-legalization conventions: convert hyphens or other special characters to underscores; append an underscore if a component is a Java keyword; prefix an underscore if a component starts with a digit or another invalid initial character: https://docs.oracle.com/javase/specs/jls/se21/html/jls-6.html.
4. Therefore the strict Oracle mechanical conversion of the `dp-3510` account segment is `dp_3510`, producing `io.github.dp_3510.*`.
5. `dp3510` is nevertheless a valid Java package segment: it starts with a letter, is lowercase, and contains only letters/digits. Using it is not a Java-language error. It is a pragmatic lossy normalization that removes the hyphen.
6. Real-world practice is mixed. A current decentralized-identity Java project explicitly uses Maven groupId `io.github.decentralized-identity` while keeping source packages under `io.github.decentralizedidentity.*`, the same hyphen-removal hybrid the user selected. This is evidence of practice, not a normative specification.
7. The tradeoff is uniqueness. `dp-3510` and `dp3510` are different GitHub account spellings; removing the hyphen no longer preserves the distinction. The underscore form `dp_3510` is uglier but closer to the JLS uniqueness-preserving convention.

Conclusion: the user's `io.github.dp3510.*` package direction is valid Java and has practical precedent, but it should be documented as a deliberate chosen package namespace, not as the strict JLS mechanical conversion. The strict spec-conventional alternative is `io.github.dp_3510.*`.

### 2.4 Maven groupId does not have to match Java package names

1. Sonatype explicitly says a hyphenated groupId need not be a valid Java package name and that the Java package name does not need to be changed to match it: https://central.sonatype.org/publish/requirements/coordinates/.
2. Maven's POM model describes groupId as a project identifier commonly resembling a package or reverse-DNS name, not as a required package declaration.
3. Mismatch is common in mature ecosystems. Example: `io.github.java-diff-utils:java-diff-utils` is published under a hyphenated `io.github` groupId while its Javadoc package list is still `com.github.difflib.*`.
4. There is one documentation tension: Maven's generic naming guide says a groupId “should follow Java's package name rules,” while Sonatype's Central-specific guide explicitly permits hyphens in groupIds even when invalid in Java packages. For Maven Central publishing, Sonatype's Central requirement and namespace documentation is the controlling operational evidence.

### 2.5 Maven Central publishing requirements and current readiness

Required for Maven Central publication:

1. Correct coordinates: verified/controlled `groupId` namespace, `artifactId`, release `version`, non-`-SNAPSHOT` version, and packaging.
2. Required POM metadata: `name`, `description`, `url`, license information, developer information, and SCM information.
3. Source and Javadoc JARs for non-`pom` packaging.
4. File checksums: `.md5` and `.sha1`; `.sha256` and `.sha512` are supported but not mandatory.
5. GPG/PGP signatures as `.asc` files; the publisher must create a key pair and distribute the public key to a supported key server.

References:

- https://central.sonatype.org/publish/requirements/
- https://central.sonatype.org/publish/requirements/gpg/
- https://central.sonatype.org/publish/publish-portal-maven/

Important plugin fact: `central-publishing-maven-plugin` does not generate all prerequisites. It does not create correct POM metadata, source/Javadoc JARs, or GPG signatures by itself, but it does generate required checksums by default.

Optional or portfolio-quality, but not hard Maven Central requirements:

1. `issueManagement` metadata.
2. README, LICENSE, NOTICE, CONTRIBUTING, SECURITY, CODE_OF_CONDUCT, issue templates, CI, and coverage reporting.
3. `Automatic-Module-Name` or explicit JPMS module metadata.
4. `inceptionYear`, organization metadata, reproducible-build metadata, and richer project URLs.

Current readiness comparison:

| Project | Required POM metadata now | Release artifact/signature setup now | Main blockers |
| --- | --- | --- | --- |
| `core` | Mostly present: name/description/url, licenses, developers, SCM | Central plugin present; source/Javadoc/GPG in release profile | wrong groupId; snapshot version; namespace not verified; package migration not done; release profile must actually be used |
| `infra-plane-integration-sdk` | Mostly present | No central-publishing, source, Javadoc, GPG, or release-profile entries found | wrong groupId; snapshot version; missing release artifact/signing build setup; package migration not done |
| `infra-plane` | Only minimal `name`; no description/url/license/developer/SCM entries found | No central-publishing, source, Javadoc, GPG, or release-profile entries found | wrong groupId; snapshot version; most required metadata missing; no LICENSE file or license text found by repository scan; package migration not done |

### 2.6 Binary/source compatibility and Maven relocation facts

1. In Java, the fully qualified name of a top-level class in a named package consists of the package name plus the simple class name. Reference: JLS §6.7.
2. The binary name of a top-level class is its canonical name. Reference: JLS §13.1.
3. Therefore `core.main.CoreStarter` and `io.github.dp3510.core.main.CoreStarter` are different types at source and binary levels. Renaming the package means:
   - old source imports no longer compile against the new artifact alone;
   - already compiled downstream bytecode references the old binary names and cannot link against the new artifact alone;
   - the change is both source incompatible and binary incompatible for consumers replacing the old artifact with the new artifact.
4. Maven groupId change is a coordinate identity change even without a package rename. `DP-3510-frameworks` and `io.github.dp-3510` map to different repository paths, so Maven treats them as different artifacts rather than versions of one artifact.
5. Semantic Versioning says incompatible API changes increment the major version: https://semver.org/spec/v2.0.0.html.
6. Maven supports relocation metadata through `<distributionManagement><relocation>...`, including relocated coordinates and explanatory message:
   - https://maven.apache.org/guides/mini/guide-relocation.html
   - https://maven.apache.org/pom.html#relocation
7. Relocation only redirects Maven coordinate resolution. It does not preserve Java source or binary compatibility across renamed packages.
8. Maven Central immutability means already-published artifacts cannot be edited to add relocation metadata. A final new release under old coordinates could carry relocation metadata only if those old coordinates are publishable. If the old artifacts were never publicly released, relocation is unnecessary.

## 3. Implementation implications for planners

### 3.1 Recommended coordinates and package roots

Proceed with the user-confirmed hybrid consistently:

| Project | Recommended Maven coordinate | Recommended Java package root | Example type mapping |
| --- | --- | --- | --- |
| `core` | `io.github.dp-3510:core:<release>` | `io.github.dp3510.core.*` | `core.main.CoreStarter` -> `io.github.dp3510.core.main.CoreStarter` |
| `infra-plane-integration-sdk` | `io.github.dp-3510:infra-plane-integration-sdk:<release>` | `io.github.dp3510.infra_plane_integration_sdk.*` | `infra_plane_integration_sdk.main.L1AppStarter` -> `io.github.dp3510.infra_plane_integration_sdk.main.L1AppStarter` |
| `infra-plane` | `io.github.dp-3510:infra-plane:<release>` | `io.github.dp3510.infra_plane.*` | `infra_plane.Main` -> `io.github.dp3510.infra_plane.Main` |

Rationale:

1. `io.github.dp-3510` is the correct lowercase GitHub-based Maven namespace.
2. Existing artifact IDs already satisfy lowercase/hyphen Maven conventions; changing them would add migration cost without technical benefit.
3. `io.github.dp3510` is valid Java and matches the confirmed user direction.
4. Keeping the existing artifact-specific package segment (`core`, `infra_plane_integration_sdk`, `infra_plane`) minimizes structural churn and prevents different artifacts from sharing generic subpackages such as `main`, `tools`, or `configs`.
5. Artifact-specific package roots are important for JPMS hygiene because Java module resolution rejects split packages when two modules contain types in the same package.
6. Existing underscore-containing project package segments are valid Java and match the repositories' established snake_case package style.

Important caveat: `dp3510` is the pragmatic user-selected normalization, not the strict JLS hyphen-to-underscore conversion. Do not mix `dp3510` and `dp_3510` across artifacts.

### 3.2 Versioning recommendation

1. Do not publish any `-SNAPSHOT` version to Maven Central.
2. Treat the coordinate/package migration as a breaking line. The clean default is:
   - development version: `2.0.0-SNAPSHOT`;
   - first public breaking release: `2.0.0`.
3. Existing documentation says `1.4.x`/`1.5.x` preserve compatibility and reverse-DNS migration is reserved for a future breaking line.
4. If the user proves that no `1.x` artifact was ever distributed outside local development and wants to reset public numbering, that is a product/branding decision, but the safe semantic interpretation of repository documentation is still a major-version break.
5. The version must be changed consistently in POMs, documentation, examples, changelogs, and runtime version resources/constants. Core currently filters `core.version` from `${project.version}` in `core/src/main/resources/core-version.properties:1`.

### 3.3 Migration order

Recommended migration order:

1. **Core first**
   - Change `core/pom.xml` groupId.
   - Move `core.*` sources/tests to `io.github.dp3510.core.*`.
   - Update internal imports, package declarations, documentation, examples, and literal fully qualified class-name strings.
   - Specifically update `CallerUtil` literals at `core/tools/debugging/CallerUtil.java:17-21`.
   - Decide whether the breaking line removes deprecated legacy APIs; `BackwardCompatibilityTest` currently intentionally verifies legacy class names and signatures.
   - Build, test, and install locally.
2. **SDK second**
   - Change its own groupId and package root.
   - Update the core dependency to `io.github.dp-3510:core`.
   - Update all `core.*` imports and all self-package imports.
   - Build against the migrated locally installed core first.
3. **Infra-plane third**
   - Change its own groupId and package root.
   - Update the core dependency.
   - Update all imports.
   - Update Spring component-scan string packages. A mechanical migration would turn `{"infra_plane", "core"}` into `{"io.github.dp3510.infra_plane", "io.github.dp3510.core"}` if both scan entries are still needed.
   - Separately evaluate whether scanning core is needed at all: a scan of core main sources found no Spring stereotype annotations such as `@Component`, `@Service`, `@Repository`, or `@RestController` outside the optional `SslSetter` configuration.
4. **Downstream verification**
   - Verify there are no remaining `import core.`, `package core`, `"core.` package literals, or `DP-3510-frameworks` references except in explicit migration/compatibility notes.
   - Verify no mixed old/new core copies enter the same runtime classpath. Because `ModuleManager` is static state, mixed copies would create split-brain runtime state rather than harmless duplication.

### 3.4 Publishing implementation implications

For `core`:

1. Keep the existing required metadata and release-profile structure.
2. Change only the groupId/coordinates and package metadata after namespace verification.
3. Add optional `Automatic-Module-Name: io.github.dp3510.core` through jar manifest configuration if planners want JPMS-friendly portfolio quality.
4. Ensure release publication invokes the release profile; otherwise source/Javadoc/GPG artifacts will not be produced.

For `infra-plane-integration-sdk` later:

1. Copy/adapt the established core publishing pattern rather than inventing a second one.
2. Add central publishing, source, Javadoc, and GPG release configuration.
3. Use `Automatic-Module-Name: io.github.dp3510.infra_plane_integration_sdk` if automatic-module metadata is adopted.

For `infra-plane` later:

1. First decide whether it should be published to Maven Central at all. It is a Spring Boot service/application, not obviously a library.
2. The Spring Boot parent preconfigures the `repackage` goal when the Spring Boot Maven plugin is declared. The default behavior replaces the thin library-like jar with an executable fat jar and renames the original artifact to `.original` unless a classifier is configured.
3. An executable application may be better distributed through GitHub Releases/container images than Maven Central. If it is still published to Central, planners must deliberately choose whether the main artifact is the executable jar, a thin jar with classifier separation, or a separate library artifact.
4. Add license file and all required POM metadata before considering publication.

Cross-repository publishing operations:

1. Verify/register `io.github.dp-3510` in the Central Portal before merging final coordinate metadata.
2. Create and protect a GPG signing key; distribute the public key to a supported key server.
3. Create a Central Portal user token and store credentials only in approved secret locations, never in the repository.
4. Prefer manual portal publication for the first release so validation results can be inspected before final publication.
5. Remember that publication is immutable. Do not use real Central publication as a test of coordinates.

### 3.5 Relocation and consumer migration guidance

If old artifacts were never publicly distributed:

- no relocation is needed;
- document the coordinates as new public coordinates from the first public release.

If old artifacts were distributed publicly somewhere:

1. Publish/retain a final old-coordinate version whose POM contains relocation metadata conceptually like:

```xml
<distributionManagement>
    <relocation>
        <groupId>io.github.dp-3510</groupId>
        <message>DP-3510 artifacts moved to the verified GitHub-based Maven Central namespace.</message>
    </relocation>
</distributionManagement>
```

2. Do not expect relocation to help pinned old versions or preserve binary compatibility.
3. Publish migration notes telling consumers to update both Maven coordinates and Java imports/package references.

Example consumer migration for core:

```xml
<dependency>
    <groupId>io.github.dp-3510</groupId>
    <artifactId>core</artifactId>
    <version>2.0.0</version>
</dependency>
```

```java
import io.github.dp3510.core.main.CoreBootstrap;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
```

4. Do not attempt a long-lived dual-package compatibility layer unless there is proven external adoption. A complete compatibility layer would be costly and imperfect because static methods, type identity in signatures, and singleton/static module state cannot be transparently bridged by simple subclasses.

## 4. Contradictions, risks, and open questions

### Contradictions or tensions

1. Maven's generic coordinate guide says groupIds should follow Java package-name rules, but Sonatype's Central guide explicitly permits hyphens in groupIds even when invalid in Java packages. Resolution: for Maven Central, follow Sonatype's Central-specific rule.
2. The strict JLS domain-to-package conversion would use `dp_3510`, while the confirmed user direction uses `dp3510`. Resolution: `dp3510` is valid and has practical precedent, but it is a chosen lossy normalization rather than the strict mechanical conversion.
3. Existing docs describe existing `1.3.0` consumers and compatibility guarantees, yet no public Maven Central artifact under `DP-3510-frameworks` was found through web evidence. It is unknown whether these consumers are real external users, private/local users, or forward-looking documentation.
4. The intended layered architecture suggests L2 services should sit on the SDK, but current `infra-plane` directly depends on and imports core and has no dependency on `infra-plane-integration-sdk`.
5. Core documentation and artifacts are relatively modernized, while `infra-plane` is not yet open-source ready.

### Risks

1. Publishing before verifying the exact Central namespace can produce immutable wrong coordinates.
2. Using uppercase in coordinates would create a different literal repository path and violates Maven lowercase conventions.
3. Accidentally mixing old and new core artifacts can produce independent static `ModuleManager` states and confusing runtime behavior.
4. Package rename without a major-version signal would violate semantic-versioning expectations for any real consumer.
5. `dp3510` is a lossy normalization and could conceptually collide with a different hyphenless GitHub account's package namespace. This is a uniqueness/convention risk, not a compiler or Central validation failure.
6. The first `infra-plane` artifact produced by the current Spring Boot build is likely an executable repackaged jar, which may not be the desired Maven Central artifact shape.
7. Since DP-3510 style avoids Javadoc comments in production code, generated Javadoc may be structurally valid but sparse. Central permits this, but portfolio-quality documentation should continue to live in README/versioned docs.

### Open questions requiring user/orchestrator verification

1. Is `io.github.dp-3510` already verified in the Central Portal, and does Central display it in lowercase exactly as expected?
2. Is `DP-3510` a personal GitHub user account as assumed, or an organization?
3. Are `github.com/DP-3510/core`, `github.com/DP-3510/infra-plane-integration-sdk`, and `github.com/DP-3510/infra-plane` the final public repository locations?
4. Were `core`, SDK, or infra-plane artifacts under `DP-3510-frameworks` ever publicly distributed outside local development? This determines whether relocation and external migration notices are actually needed.
5. Should the first breaking public line be `2.0.0`, or does the user want a different first-public-version policy after confirming no external `1.x` consumers exist?
6. Should `infra-plane` be a Maven Central artifact at all, or should only `core` and `infra-plane-integration-sdk` be libraries while infra-plane is published as an application/container?
7. Does the user accept the small namespace-uniqueness tradeoff of `dp3510`, or prefer the strict JLS `dp_3510` package form despite the confirmed current direction?

## 5. Sources inspected

### Local repository evidence

Core:

- `core/pom.xml`
- `README.md`
- `CHANGELOG.md`
- `LICENSE`
- `NOTICE`
- `.github/workflows/ci.yml`
- `docs/1.5.0/getting-started.md`
- `core/src/main/java/core/configs/MainConfigurations.java`
- `core/src/main/java/core/main/ModuleManager.java`
- `core/src/main/java/core/tools/debugging/CallerUtil.java`
- `core/src/main/resources/core-version.properties`
- `core/src/test/java/core/BackwardCompatibilityTest.java`

Infra-plane-integration-sdk:

- `infra-plane-integration-sdk/pom.xml`
- `README.md`
- `CHANGELOG.md`
- `LICENSE`
- `infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/main/L1AppStarter.java`

Infra-plane:

- `README.md`
- `infra-plane/pom.xml`
- `infra-plane/src/main/java/infra_plane/Main.java`

### Official external documentation

Maven Central/Sonatype:

- Choosing coordinates: https://central.sonatype.org/publish/requirements/coordinates/
- Registering a namespace: https://central.sonatype.org/register/namespace/
- Namespace/groupId distinction: https://central.sonatype.org/faq/namespaces-vs-groupids/
- Ownership verification: https://central.sonatype.org/faq/verify-ownership/
- Publishing requirements: https://central.sonatype.org/publish/requirements/
- Publishing with the Maven plugin: https://central.sonatype.org/publish/publish-portal-maven/
- PGP signatures: https://central.sonatype.org/publish/requirements/gpg/
- Immutability: https://central.sonatype.org/publish/requirements/immutability/
- Component modification FAQ: https://central.sonatype.org/faq/can-i-change-a-component/
- Central changelog: https://central.sonatype.org/changelog/

Apache Maven:

- Coordinate naming conventions: https://maven.apache.org/guides/mini/guide-naming-conventions.html
- Maven conventions: https://maven.apache.org/maven-conventions.html
- Repository layout: https://maven.apache.org/repositories/layout.html
- Relocation guide: https://maven.apache.org/guides/mini/guide-relocation.html
- POM reference: https://maven.apache.org/pom.html
- Consumer POM relocation study: https://maven.apache.org/studies/consumer-pom/maven.html

Oracle/Java/OpenJDK:

- JLS §3.8 identifiers: https://docs.oracle.com/javase/specs/jls/se21/html/jls-3.html
- JLS §6 names and package naming conventions: https://docs.oracle.com/javase/specs/jls/se21/html/jls-6.html
- JLS §13 binary compatibility: https://docs.oracle.com/javase/specs/jls/se21/html/jls-13.html
- Oracle package naming tutorial: https://docs.oracle.com/javase/tutorial/java/package/namingpkgs.html
- Oracle JAR specification: https://docs.oracle.com/en/java/javase/25/docs/specs/jar/jar.html
- Dev.java automatic modules: https://dev.java/learn/modules/automatic-module/
- Dev.java module introduction/split packages: https://dev.java/learn/modules/intro/

GitHub:

- Creating a GitHub Pages site: https://docs.github.com/en/pages/getting-started-with-github-pages/creating-a-github-pages-site
- What is GitHub Pages: https://docs.github.com/en/pages/getting-started-with-github-pages/what-is-github-pages

Other normative or ecosystem evidence:

- Semantic Versioning: https://semver.org/spec/v2.0.0.html
- Spring Boot Maven plugin usage: https://docs.spring.io/spring-boot/maven-plugin/using.html
- Spring Boot executable archive packaging: https://docs.spring.io/spring-boot/maven-plugin/packaging.html
- Central example of hyphenated GitHub groupId: https://central.sonatype.com/artifact/io.github.java-diff-utils/java-diff-utils/4.18
- java-diff-utils Javadoc package mismatch example: https://javadoc.io/doc/io.github.java-diff-utils/java-diff-utils/4.15/package-list
- decentralized-identity hyphenated-groupId/hyphenless-package example: https://github.com/decentralized-identity/didwebvh-java/commit/1df52347b88562bc26e7880be949b9582acf92db
