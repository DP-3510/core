# Wave 4 external-dependency review — SDK layer (ext-sdk-*)

- initiative: `ecosystem-01-beta-alignment`
- stage: implementation (Wave 4 external deps)
- review round: 01
- date: 2026-12-12
- scope: ext-sdk-infra, ext-sdk-market-data, ext-sdk-quant, ext-sdk-custom-strategy, ext-sdk-silver-bullet, ext-sdk-hyperliquid, ext-sdk-core-test
- verdict: **CHANGES_REQUESTED** (6 of 7 steps approved; `ext-sdk-core-test` has one blocking finding)

## Evidence inspected

- Poms (full `git diff HEAD` + resolved `dependency:list`):
  - `sdks/infra-plane-integration-sdk/infra-plane-integration-sdk/pom.xml`
  - `sdks/market-data-sdk/market-data-sdk/pom.xml`
  - `sdks/quant-sdk/quant-sdk/pom.xml`
  - `sdks/custom-strategy-01-parser-sdk/custom-strategy-parser-01-sdk/pom.xml`
  - `sdks/silver-bullet-strategy-parser-sdk/silver-bullet-strategy-parser-sdk/pom.xml`
  - `sdks/hyperliquid-java-sdk/hyperliquid-java-sdk/pom.xml`
  - `sdks/core-test-layer/core-test-layer/pom.xml`
- `maven-latest-versions.md` target versions (plugins: compiler 3.16.0, surefire 3.6.1, jacoco 0.8.16, enforcer 3.7.0, resources 3.5.0, jar 3.5.1, versions 2.26.0, dependency-check 13.0.0; JUnit 6.1.3; Jackson 3.3.0; Boot 4.2.0).
- Source greps: zero `com.fasterxml` in hyperliquid-java-sdk src+pom; zero legacy `core.*`/`market_data_sdk.*`/`quant_sdk.*`/old groupId refs outside `target/`/`.git` in all 7 repos; every `.java` file under `io.github.dp3510.*`.
- `git diff --check`: clean in all 7 repos.

## Verification re-run by reviewer (not just implementer evidence)

| repo | command | result |
| --- | --- | --- |
| hyperliquid-java-sdk | `mvn -B -ntp -f hyperliquid-java-sdk/pom.xml clean install` | BUILD SUCCESS (47 sources compiled; web3j 6.1.0 API compat confirmed by compilation — `Sign.signMessage`, `Credentials`, `Bip32ECKeyPair`, `Hash.sha3`, `Web3j`/`HttpService` all resolve) |
| core-test-layer | `mvn -B -ntp -f core-test-layer/pom.xml clean verify -Ddependency-check.skip=true` | BUILD SUCCESS, Tests run: 189, 0 failures; `dependency-check:13.0.0:check` correctly skipped |
| quant-sdk | `mvn -B -ntp -f quant-sdk/pom.xml clean install` | BUILD SUCCESS, Tests run: 9, 0 failures; jar 3.5.1 |
| market-data-sdk | `mvn -B -ntp -f market-data-sdk/pom.xml clean install` | BUILD SUCCESS; jar 3.5.1 + Automatic-Module-Name |

Not re-run (implementer evidence + pom inspection accepted): infra-plane-integration-sdk, custom-strategy-01-parser-sdk, silver-bullet-strategy-parser-sdk.

## Jackson resolution spot-checks (`mvn dependency:list`)

- infra-plane-integration-sdk: `jackson-databind:3.3.0` + `jackson-core:3.3.0` — aligned (jackson-bom 3.3.0 correctly placed BEFORE `spring-boot-dependencies` import).
- quant-sdk: `jackson-databind:3.3.0` + `jackson-core:3.3.0` — aligned (explicit versions).
- hyperliquid-java-sdk: `jackson-databind:3.3.0` + `jackson-core:3.3.0` — aligned; `web3j {core,crypto,abi,rlp,utils,tuples}:6.1.0` unified; `msgpack-core:0.9.12`; `bcprov-jdk18on:1.87`; jsr310 dropped.
- core-test-layer: **`jackson-databind:3.3.0` but `jackson-core:3.1.8`** — see blocking finding.

## Per-step findings

### ext-sdk-infra — APPROVED
- jackson-bom 3.3.0 imported before Boot 4.2.0 BOM (correct precedence); enforcer 3.7.0, resources 3.5.0, compiler 3.16.0, surefire 3.6.1, jacoco 0.8.16, jar 3.5.1 + Automatic-Module-Name. No milestone/RC versions. Internal coords `io.github.dp-3510:infra-plane-integration-sdk:1.5.1-beta-01-SNAPSHOT`, core dep `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`. Wave-1 package migration intact.

### ext-sdk-market-data — APPROVED
- JUnit 5.12.2→6.1.3 (major, Boot-managed line), compiler 3.16.0, surefire 3.6.1, jar 3.5.1 + Automatic-Module-Name. Coords/versions correct; no other external deps to modernize.

### ext-sdk-quant — APPROVED
- `tools.jackson.core:jackson-databind:3.3.0` explicit (replaces Wave-1 3.1.8 pin — resolves reviewer non-blocking note from sdk-quant review); JUnit 6.1.3; plugins latest GA; jar AMN present.

### ext-sdk-custom-strategy — APPROVED
- JUnit 6.1.3, compiler 3.16.0, surefire 3.6.1; internal deps on `io.github.dp-3510:{market-data-sdk,core}:1.5.1-beta-01-SNAPSHOT`. No jackson/web3j deps present. Non-blocking: no maven-jar-plugin/Automatic-Module-Name (repo never had one; inconsistent with infra/market/quant but harmless for a leaf SDK).

### ext-sdk-silver-bullet — APPROVED
- Same shape as custom-strategy; 19 tests passed in Wave 1, pom-only Wave 4 delta. `target/` tracked in git is pre-existing (noted in Wave 1 review).

### ext-sdk-hyperliquid — APPROVED
- Jackson 2→3 migration complete: zero `com.fasterxml` refs in src/pom; `tools.jackson.databind` used in `HyperliquidExchangeAdapter`; web3j unified 4.12.x→6.1.0 across all five artifacts; msgpack 0.9.12; bcprov 1.87; unused `jackson-datatype-jsr310` dropped. Build re-run green — web3j 6.1.0 API surface (`Sign`, `Credentials`, `Bip32ECKeyPair`, `Hash.sha3`, `Web3j`, `HttpService`) compiles unchanged.
- Non-blocking observations: (a) transitive `com.fasterxml.jackson.core:jackson-core:2.21.5`/`jackson-annotations:2.23` remain on the classpath via web3j 6.1.0 and awssdk third-party-jackson — unavoidable web3j-internal Jackson 2 usage, no source references; (b) only `maven-compiler-plugin` is pinned — surefire 2.17/jar 3.1.2 ran at Maven defaults (no tests exist, so harmless; inconsistent with the "plugins → latest GA" claim for this repo); (c) `HyperliquidExchangeAdapter` keeps a pre-existing odd unused import `org.bouncycastle...SignatureSpi.ecNR` and deprecated-API warning — pre-existing, not introduced by Wave 4; (d) `target/` files tracked in git (3 files, pre-existing).

### ext-sdk-core-test — CHANGES_REQUESTED
- **Blocking:** `core-test-layer/pom.xml` imports `jackson-bom:3.3.0` AFTER `spring-boot-dependencies:4.2.0` in `dependencyManagement` (lines 21–35). Maven first-declaration-wins means Boot's managed Jackson 3.1.8 overrides the jackson-bom for unmanaged Jackson artifacts: `dependency:list` shows `jackson-databind:3.3.0` (explicit version) alongside `jackson-core:3.1.8` — a mixed Jackson 3 line. This defeats the stated goal ("all Jackson 3 modules stay aligned", research doc line 16) and leaves jackson-core below latest GA. Tests pass (189/189) so it is latent, not yet broken, but it is a real dependency-alignment defect.
  - Fix (implementer): move the `tools.jackson:jackson-bom:3.3.0` import BEFORE `spring-boot-dependencies` (as done correctly in infra-plane-integration-sdk), or drop the explicit databind version and let the reordered BOM manage it.
- Everything else verified good: stale properties cleaned, `spring-boot.version=4.2.0`, `spring-boot-maven-plugin` pinned 4.2.0 with no repackage (documented, harmless), `spring-boot-tomcat` test dep documented, JUnit via Boot BOM → 6.1.3, compiler 3.16.0, surefire 3.6.1, versions-maven-plugin 2.26.0, dependency-check-maven 13.0.0 with `-Ddependency-check.skip=true` honored (verified in my re-run), `io.github.dp-3510:core-test:1.5.1-beta-01-SNAPSHOT` + deps on core/infra SDK beta, package `io.github.dp3510.core_test` incl. default-package Main migration.

## Majors / pre-releases confirmed (for chat report)

- JUnit 5 → 6.1.3 (major) in market-data, quant, custom-strategy, silver-bullet; infra/core-test via Boot 4.2.0 BOM.
- Jackson 2 (`com.fasterxml`) → Jackson 3 (`tools.jackson`) 3.3.0 in quant (explicit) and hyperliquid (migration); infra/core-test via jackson-bom.
- web3j 4.12.x → 6.1.0 (major) in hyperliquid-java-sdk — all five artifacts unified.
- No milestone/RC versions applied anywhere; `6.2.0-M1` JUnit and plugin `4.0.0-beta-*` correctly left out per research doc.

## Verdict

**CHANGES_REQUESTED** — approve ext-sdk-infra, ext-sdk-market-data, ext-sdk-quant, ext-sdk-custom-strategy, ext-sdk-silver-bullet, ext-sdk-hyperliquid; return ext-sdk-core-test to the implementer for the jackson-bom ordering fix, then a focused re-review of that pom + `dependency:list` spot-check.
