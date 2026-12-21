# Reproducible-builds evidence (mat-12b, D28 scope)

Date of capture: 2026-12-16 (UTC). Branch: `dev`. Scope per
`research/mat-12-decomposition.md` §mat-12b and §3: **evidence collection only —
no new plugins, enforcers, or build machinery**. This document records what the
build already guarantees, captures a dated dependency-tree snapshot, and
escalates the mat-10 convergence/API-compat gap found at gate time.

## 1. What "reproducible" means here

Per the decomposition's minimal-honest-artifact definition, reproducibility in
this repository means:

1. **Pinned inputs** — every dependency and plugin version is a literal in
   `core/pom.xml` (no version ranges, no floating versions, no external
   SNAPSHOT dependencies; the project's own `2.0.0-beta-01-SNAPSHOT` is the only
   SNAPSHOT and it is the artifact being built).
2. **Converged dependency tree** — a dated `dependency:tree` capture (§3) shows
   single-version resolution for the whole graph.
3. **SBOM provenance** — CycloneDX SBOM generated on every `package`/`verify`
   (§4).
4. **Honest caveat** — Maven jar bytes are **NOT bit-reproducible by default**:
   jars embed timestamps and plugin output ordering is not guaranteed identical
   across environments. This document does not claim byte-identical builds.
   `project.build.outputTimestamp` (Maven's standard reproducible-builds knob)
   is recorded in §6 as a possible future hardening — it is a build change and
   therefore a **separately gated decision, NOT done here**.

## 2. Pinned-version inventory (`core/pom.xml`, verified by inspection 2026-12-16)

### Properties

| Property | Value | pom.xml line |
|---|---|---|
| `maven.compiler.release` | `21` | :46 |
| `spring-boot.version` | `4.2.0` | :49 |
| `jmh.version` | `1.37` | :59 |
| `test.excluded.groups` | `slow,concurrency,integration` | :53 |

### Direct dependencies (`<dependencies>`, :85–118)

| GroupId:ArtifactId | Version source | Scope |
|---|---|---|
| `org.springframework.boot:spring-boot-starter-webmvc` | BOM `spring-boot-dependencies:4.2.0` | compile, optional |
| `tools.jackson.core:jackson-databind` | BOM `jackson-bom:3.3.0` | compile |
| `org.junit.jupiter:junit-jupiter` | BOM `spring-boot-dependencies:4.2.0` | test |
| `org.openjdk.jmh:jmh-core` | `${jmh.version}` = 1.37 | test |
| `org.openjdk.jmh:jmh-generator-annprocess` | `${jmh.version}` = 1.37 | test |

`<dependencyManagement>` (:66–83) imports exactly two BOMs — `tools.jackson:jackson-bom:3.3.0`
and `org.springframework.boot:spring-boot-dependencies:${spring-boot.version}` —
both literal-pinned. No version ranges anywhere in `<dependencies>`; the only
`[…]` version expressions in the pom are the **enforcer build-toolchain rules**
`requireJavaVersion [21,22)` and `requireMavenVersion [3.8,)` (:142, :145),
which constrain the build environment, not resolved artifacts.

### Plugins (`<build><plugins>` :128–355, profiles :357–595)

| Plugin | Version | Binding / notes |
|---|---|---|
| `maven-enforcer-plugin` | 3.7.0 | `enforce` — Java [21,22), Maven [3.8,) |
| `maven-resources-plugin` | 3.5.0 | UTF-8 properties encoding |
| `maven-compiler-plugin` | 3.16.0 | `-Xlint:all -Werror`; testCompile adds `-Xlint:-processing` for JMH AP |
| `maven-surefire-plugin` | 3.6.1 | `excludedGroups=${test.excluded.groups}` |
| `maven-jar-plugin` | 3.5.1 | Automatic-Module-Name manifest |
| `jacoco-maven-plugin` | 0.8.16 | prepare-agent + report (HTML/XML/CSV, advisory, no thresholds — D21) |
| `exec-maven-plugin` | 3.8.0 | `japicmp-baseline` @ post-integration-test |
| `japicmp-maven-plugin` | 0.28.0 | `cmp` @ verify — advisory API-compat report (ki-06/D17), all breakBuild* flags false |
| `build-helper-maven-plugin` | 3.6.1 | adds `src/jmh/java` test source |
| `central-publishing-maven-plugin` | 0.12.0 | extensions=true, publishingServerId=central |
| `cyclonedx-maven-plugin` | 2.9.3 | `makeAggregateBom` @ package — SBOM (§4) |

Profile-only plugins: `maven-source-plugin` 3.4.0, `maven-javadoc-plugin` 3.12.0,
`maven-gpg-plugin` 3.2.8 (all under `release` profile); `pitest-maven` 1.30.2 +
`pitest-junit5-plugin` 1.2.3 (`mutation` profile, mat-08/D23);
`dependency-check-maven` 13.0.0 (`security-scan` profile, mat-10/D27).
`exec-maven-plugin` 3.8.0 also runs JMH under the `benchmarks` profile (mat-11/D26).

**Result: every plugin version is a literal; no version ranges, no `LATEST`/
`RELEASE`, no external SNAPSHOTs.**

## 3. Dependency-convergence snapshot

Command run 2026-12-16 (offline, against the resolved local repo — identical to
the graph CI resolves since all versions are pinned):

```
$ mvn -o -B -ntp -f core/pom.xml dependency:tree
[INFO] --- dependency:3.7.0:tree (default-cli) @ core ---
[INFO] io.github.dp-3510:core:jar:2.0.0-beta-01-SNAPSHOT
[INFO] +- org.springframework.boot:spring-boot-starter-webmvc:jar:4.2.0:compile (optional)
[INFO] |  +- org.springframework.boot:spring-boot-starter:jar:4.2.0:compile (optional)
[INFO] |  |  +- org.springframework.boot:spring-boot-starter-logging:jar:4.2.0:compile (optional)
[INFO] |  |  |  +- ch.qos.logback:logback-classic:jar:1.6.6:compile (optional)
[INFO] |  |  |  |  +- ch.qos.logback:logback-core:jar:1.6.6:compile (optional)
[INFO] |  |  |  |  \- org.slf4j:slf4j-api:jar:2.0.20:compile (optional)
[INFO] |  |  |  +- org.apache.logging.log4j:log4j-to-slf4j:jar:2.26.1:compile (optional)
[INFO] |  |  |  |  \- org.apache.logging.log4j:log4j-api:jar:2.26.1:compile (optional)
[INFO] |  |  |  \- org.slf4j:jul-to-slf4j:jar:2.0.20:compile (optional)
[INFO] |  |  +- org.springframework.boot:spring-boot-autoconfigure:jar:4.2.0:compile (optional)
[INFO] |  |  +- jakarta.annotation:jakarta.annotation-api:jar:3.0.0:compile (optional)
[INFO] |  |  \- org.yaml:snakeyaml:jar:2.7:compile (optional)
[INFO] |  +- org.springframework.boot:spring-boot-starter-jackson:jar:4.2.0:compile (optional)
[INFO] |  |  \- org.springframework.boot:spring-boot-jackson:jar:4.2.0:compile (optional)
[INFO] |  +- org.springframework.boot:spring-boot-starter-tomcat:jar:4.2.0:compile (optional)
[INFO] |  |  +- org.springframework.boot:spring-boot-starter-tomcat-runtime:jar:4.2.0:compile (optional)
[INFO] |  |  |  +- org.springframework.boot:spring-boot-web-server:jar:4.2.0:compile (optional)
[INFO] |  |  |  +- org.apache.tomcat.embed:tomcat-embed-core:jar:11.0.27:compile (optional)
[INFO] |  |  |  +- org.apache.tomcat.embed:tomcat-embed-el:jar:11.0.27:compile (optional)
[INFO] |  |  |  \- org.apache.tomcat.embed:tomcat-embed-websocket:jar:11.0.27:compile (optional)
[INFO] |  |  \- org.springframework.boot:spring-boot-tomcat:jar:4.2.0:compile (optional)
[INFO] |  +- org.springframework.boot:spring-boot-http-converter:jar:4.2.0:compile (optional)
[INFO] |  |  +- org.springframework.boot:spring-boot:jar:4.2.0:compile (optional)
[INFO] |  |  |  +- org.springframework:spring-core:jar:7.1.0:compile (optional)
[INFO] |  |  |  |  \- commons-logging:commons-logging:jar:1.4.0:compile (optional)
[INFO] |  |  |  \- org.springframework:spring-context:jar:7.1.0:compile (optional)
[INFO] |  |  \- org.springframework:spring-web:jar:7.1.0:compile (optional)
[INFO] |  |     +- org.springframework:spring-beans:jar:7.1.0:compile (optional)
[INFO] |  |     \- io.micrometer:micrometer-observation:jar:1.18.0:compile (optional)
[INFO] |  |        \- io.micrometer:micrometer-commons:jar:1.18.0:compile (optional)
[INFO] |  \- org.springframework.boot:spring-boot-webmvc:jar:4.2.0:compile (optional)
[INFO] |     +- org.springframework.boot:spring-boot-servlet:jar:4.2.0:compile (optional)
[INFO] |     \- org.springframework:spring-webmvc:jar:7.1.0:compile (optional)
[INFO] |        +- org.springframework:spring-aop:jar:7.1.0:compile (optional)
[INFO] |        \- org.springframework:spring-expression:jar:7.1.0:compile (optional)
[INFO] +- tools.jackson.core:jackson-databind:jar:3.3.0:compile
[INFO] |  +- com.fasterxml.jackson.core:jackson-annotations:jar:2.23:compile
[INFO] |  \- tools.jackson.core:jackson-core:jar:3.3.0:compile
[INFO] +- org.junit.jupiter:junit-jupiter:jar:6.1.3:test
[INFO] |  +- org.junit.jupiter:junit-jupiter-api:jar:6.1.3:test
[INFO] |  |  +- org.opentest4j:opentest4j:jar:1.3.0:test
[INFO] |  |  +- org.junit.platform:junit-platform-commons:jar:6.1.3:test
[INFO] |  |  +- org.apiguardian:apiguardian-api:jar:1.1.2:test
[INFO] |  |  \- org.jspecify:jspecify:jar:1.0.1:compile
[INFO] |  +- org.junit.jupiter:junit-jupiter-params:jar:6.1.3:test
[INFO] |  \- org.junit.jupiter:junit-jupiter-engine:jar:6.1.3:test
[INFO] |     \- org.junit.platform:junit-platform-engine:jar:6.1.3:test
[INFO] +- org.openjdk.jmh:jmh-core:jar:1.37:test
[INFO] |  +- net.sf.jopt-simple:jopt-simple:jar:5.0.4:test
[INFO] |  \- org.apache.commons:commons-math3:jar:3.6.1:test
[INFO] \- org.openjdk.jmh:jmh-generator-annprocess:jar:1.37:test
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] ------------------------------------------------------------------------
[INFO] Total time:  1.108 s
[INFO] Finished at: 2026-12-16T19:52:53+01:00
```

**Convergence reading:** every artifact in the tree resolves to exactly one
version — no `omitted for conflict` lines, no duplicate-version forks, no
version-range resolution. This is a *snapshot* of current convergence, not an
enforced invariant: nothing in the build fails if a future BOM or transitive
bump introduces a second version (see §5, gap G-1).

## 4. SBOM and scan-artifact pointers

| Artifact | Producer | Location / trigger | Status evidence |
|---|---|---|---|
| CycloneDX SBOM (JSON + XML, spec 1.6) | `cyclonedx-maven-plugin:2.9.3` `makeAggregateBom` @ `package` | `core/target/bom.json`, `core/target/bom.xml`; attached as `core-<version>-cyclonedx.{json,xml}` | **Exists now**: `core/target/bom.json` verified present, `"bomFormat":"CycloneDX","specVersion":"1.6"`, metadata timestamp `2026-12-16T18:40:55Z`, 39 components per `maturity-baseline.md` §9 |
| OWASP dependency-check | `dependency-check-maven:13.0.0` under `-Psecurity-scan` | `verify` phase, `failBuildOnCVSS=7`, needs `NVD_API_KEY` | Wired by mat-10; report-only w/o key (fails `NvdApiException` — documented) |
| Trivy vuln scan | `aquasecurity/trivy-action@v0.36.0` in `vulnerability-scan` CI job | `.github/workflows/ci.yml` `vulnerability-scan` job (:91–155); HIGH/CRITICAL, weekly `schedule` cron + push/dispatch | Wired by mat-10b; PR runs report-only (exit-code 0) |
| API-compat report (advisory) | `japicmp-maven-plugin:0.28.0` `cmp` @ `verify` vs `HEAD~1` baseline jar built by `japicmp-baseline.sh` | `core/target/japicmp/japicmp-compat-report.{diff,md,xml,html}` | **Exists now**: report files verified present; all `breakBuild*` flags false → never fails build (ki-06, D17 option a) |
| Public-API signature test | `core/src/test/java/io/github/dp3510/core/BackwardCompatibilityTest.java` | default surefire run | Exists; asserts legacy class names + `ProcessingResult` signatures via reflection |

## 5. ESCALATION — mat-10 spec items not fully delivered

The mat-10 EPIC spec (`sections/04-maturity-program.md:153–170`) listed four
sub-items. Verified status of each against the current tree, STATUS.md, and
research artifacts:

| mat-10 sub-item | Status | Evidence |
|---|---|---|
| Vulnerability scanning + SBOM (D27) | **DELIVERED** | mat-10 + mat-10b APPROVED rows; §4 table above |
| japicmp/revapi API-compat gate (D17) | **DELIVERED AS ADVISORY, NOT A GATE** | ki-06 APPROVED: japicmp 0.28.0 wired, all break flags false, baseline = `HEAD~1` worktree build. D17 was resolved as option (a) "non-blocking japicmp" (`known-issues-closure-assessment.md:27`), and the spec's own acceptance says the gate "starts non-blocking … only becomes required after a baseline is established" — **the flip-to-required step has no owner and no scheduled step**. Additionally the mat-10 `touches` listed `plan/external-audit/research/compat-matrix.md` — **that file does not exist** (searched `plan/` + `docs/`). The public-API surface inventory lives in `research/concurrency-contracts-time.md` claim V instead. |
| SDK compat matrix | **DELEGATED, not duplicated** — per spec note, owned by execution-management `sections/15-sdk-integration.md` (SDK-01..). No core-side artifact expected; recorded here for completeness. | `sections/04-maturity-program.md:159` |
| **Dependency convergence (Maven versions alignment)** | **NOT DELIVERED — GAP** | mat-10's spec called it "a small audit step at gate." No `versions-maven-plugin`, no `maven-enforcer` `requireUpperBoundDeps`/`dependencyConvergence` rule, no convergence audit doc exists anywhere in `plan/` or `docs/` (searched 2026-12-16). The enforcer plugin is present but only enforces Java/Maven toolchain versions (:140–147). §3 of this document is the first dated convergence snapshot, produced under mat-12b — it is evidence, not enforcement. |

### Escalation (recorded, not silently absorbed)

- **G-1 (dependency convergence enforcement):** the convergence *snapshot* now
  exists (this doc §3), but there is no mechanism that keeps the tree converged
  as dependencies evolve. Closing this needs either (a) a dedicated gated
  sub-step adding `versions-maven-plugin:display-dependency-updates` /
  `dependency:analyze` reporting or an enforcer `requireUpperBoundDeps` /
  `banDuplicatePomDependencyVersions` rule — all build-behavior changes per the
  decomposition §3 "do NOT add" list — or (b) an explicit deferral decision by
  the orchestrator/user. **mat-12b acceptance does not require it; flagged for
  orchestrator decision.**
- **G-2 (API-compat gate promotion + compat matrix):** japicmp runs advisory-only
  by resolved decision D17(a); promoting it to a failing gate "after a baseline
  is established" (mat-10 acceptance) has no scheduled step, and the
  `research/compat-matrix.md` artifact named in mat-10 touches was never
  produced (the API surface inventory in `concurrency-contracts-time.md` claim V
  is the de-facto substitute — 78 `Lx*Int` interfaces per the feature-test
  matrix). **Flagged for orchestrator: either schedule the baseline/promotion
  step or record an explicit deferral.**

Deviation logged in `plan/external-audit/STATUS.md` dated evidence log per
sub-step instructions.

## 6. Honest reproducibility statement + non-bit-reproducibility caveat

- Builds are **reproducible in inputs**: pinned literal versions (§2), BOM-managed
  transitive alignment (§3), SBOM provenance on every package (§4), toolchain
  floor enforced by enforcer (Java [21,22), Maven [3.8,)).
- Builds are **NOT bit-reproducible**: Maven does not set
  `project.build.outputTimestamp`, jar entry timestamps and plugin report
  ordering vary across environments, and `central-publishing`/`gpg` steps are
  release-profile only. Two builds of the same commit on different machines can
  produce different jar bytes with identical dependency inputs. This is stated
  plainly rather than claiming byte-identical output.
- **Possible future hardening (NOT implemented — separate gated decision):**
  `<project.build.outputTimestamp>` in `core/pom.xml` is the standard Maven
  reproducible-builds knob; adding it changes build output and requires its own
  reviewed commit per the mat-12 acceptance rule.

## 7. Verification commands run for this evidence

```
$ mvn -o -B -ntp -f core/pom.xml dependency:tree   # → BUILD SUCCESS, 1.108 s, tree in §3
$ head core/target/bom.json                        # → CycloneDX 1.6, timestamp 2026-12-16T18:40:55Z
$ ls core/target/japicmp/                          # → japicmp-compat-report.{diff,md,xml,html} + japicmp.xsd
$ grep -nE '<version>|\[' core/pom.xml             # → literal pins only; [21,22)/[3.8,) are enforcer rules
```

No production code, pom, or workflow files were modified. `mvn clean verify`
green state is unchanged from the mat-08 baseline (Surefire 1176/0/0 at last
full run; this step adds no code).
