# SDK repos inventory — ecosystem-01 beta alignment

Scope: all SDK repos under `/home/main/Projects/Repositories/own/sdks`, plus consumer
detection across `/home/main/Projects/Repositories/own/apps` (read-only).
Reference repo `core` is already migrated: `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`,
package root `io.github.dp3510.core.*` (e.g. `core/core/src/main/java/io/github/dp3510/core/...`).

Global context discovered during inventory:

- **Two core package roots coexist.** Every app repo and most SDKs still import the legacy
  root `core.*` (e.g. `import core.tools.debugging.ProcessingResult;`,
  `apps/feature-engine/.../L2AppStarter.java`, `apps/market-data-collector/...`,
  `apps/quant-research-engine/...` — 162/28/234/82 files respectively) and depend on the old
  coordinates `DP-3510-frameworks:core:*-SNAPSHOT`. Only `infra-plane-integration-sdk` has been
  migrated to `io.github.dp3510.core.*` + `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`.
- **Two Maven groupIds in use:** `DP-3510-frameworks` (most SDKs and all consuming apps),
  `own-frameworks` (hyperliquid-java-sdk, quant-sdk), `io.github.dp-3510` (core, and the
  core dependency inside infra-plane-integration-sdk).
- All SDK repos are single-module Maven projects: one `pom.xml` at
  `<repo>/<repo>/<pom>`; no aggregator/parent pom.
- All repos are clean (`git status --porcelain` = 0 dirty files).

---

## 1. core-test-layer

- Path: `sdks/core-test-layer/core-test-layer`
- Git: branch `fix/single-id-request-tests`, 0 dirty files.
- Build: Maven, single pom `core-test-layer/pom.xml`. No `<packaging>` (default jar).
  Plugins: maven-compiler-plugin 3.11.0 (`source/target` = `${java.version}` = 21),
  surefire 3.2.5, **spring-boot-maven-plugin** (no repackage config — suspicious for a
  non-boot jar), versions-maven-plugin 2.16.2, **owasp dependency-check-maven 9.0.9 bound
  to `check` goal** (will run on `verify`/`install` lifecycle? — `check` binds to `verify`
  by default; it downloads the NVD DB and can be very slow/fail offline).
  Verify command: `mvn -B -ntp -f core-test-layer/pom.xml clean verify`
  (run from repo root `sdks/core-test-layer/`; pom is one level down).
  Note: `dependency-check` may need `-Ddependency-check.skip=true` for fast local runs.
- Packages:
  - `src/main/java`: single file `Main.java` in the **default package** (no `package`
    declaration). It imports `core.tools.debugging.*`, `core.main.*` (legacy core root).
  - `src/test/java`: `core_test`, `core_test.tools` (30 test files).
- Proposed target root: `io.github.dp3510.core_test` (artifactId `core-test`; keep
  `core_test` spelling per snake_case convention; the default-package `Main.java` needs a
  package decision — likely `io.github.dp3510.core_test` or drop it).
- Internal DP-3510 deps (pom lines ~31-46):
  - `DP-3510-frameworks:core:1.3.0-SNAPSHOT` — OLD coordinates, legacy `core.*` packages.
  - `DP-3510-frameworks:infra-plane-integration-sdk:1.4.0-SNAPSHOT` — OLD coordinates;
    note the SDK repo's own pom is already `1.5.1-beta-01-SNAPSHOT` on branch `impr`, so
    this pinned version does not match the current source.
- External deps: none declared directly; transitively uses `com.fasterxml.jackson.databind`
  (Jackson 2) and `org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory`
  in tests via the old core artifact; BOM `spring-boot-dependencies:3.5.11` imported in
  dependencyManagement; properties pin tomcat 10.1.44, logback 1.5.19, jackson 2.17.4
  (properties unused by explicit deps). JUnit Jupiter (version from Boot BOM) test-scoped.
- Consumers: none outside itself. No app pom references `core-test`. Only self-imports of
  `core_test`/`infra_plane_integration_sdk` (10 files import `infra_plane_integration_sdk.*`).
- Docs: `README.md` (one line: "For test of core"), no workflows/docs/examples.
- Verification: `mvn -B -ntp -f core-test-layer/pom.xml clean verify -Ddependency-check.skip=true`.
  Pre-existing issues: default-package `Main.java`; dependency on a stale
  `infra-plane-integration-sdk:1.4.0-SNAPSHOT` while the source repo is at
  `1.5.1-beta-01-SNAPSHOT` already migrated to `io.github.dp3510.core.*` — **the test layer
  cannot compile against both old `core.*` imports and the migrated SDK** without a
  coordinated migration; spring-boot-maven-plugin on a jar module.

## 2. custom-strategy-01-parser-sdk

- Path: `sdks/custom-strategy-01-parser-sdk/custom-strategy-01-parser-sdk`
- Git: branch `fix/custom-strategy-integrity-validation`, 0 dirty files.
- Build: Maven, `custom-strategy-01-parser-sdk/pom.xml`. compiler 3.11.0, surefire 3.2.5,
  `maven.compiler.release=21`. Verify: `mvn -B -ntp -f custom-strategy-01-parser-sdk/pom.xml clean verify`.
- Packages (main): `custom_strategy_parser_01_sdk` + subpackages
  `.configs .exec .interfaces .models .modules.{changes,context_features,families,
  integrity_checks,magnitudes,normalizations} .processing{.handlers} .schema .tools`
  (~66 files). Test: `custom_strategy_parser_01_sdk` (11 files).
- Proposed target root: `io.github.dp3510.custom_strategy_parser_01_sdk`
  (artifactId is `custom-strategy-parser-01-sdk`; note repo name has extra `ategy` vs
  artifactId — artifact root derived from artifactId: `custom_strategy_parser_01_sdk`).
- Internal deps: `DP-3510-frameworks:market-data-sdk:1.1.0-SNAPSHOT` (OLD),
  `DP-3510-frameworks:core:1.3.0-SNAPSHOT` (OLD). Imports `market_data_sdk.*` and `core.*`.
- External deps: only JUnit Jupiter 5.12.2 (test). No other third-party imports found.
- Consumers: `apps/feature-engine/feature-engine` — pom depends on
  `DP-3510-frameworks:custom-strategy-parser-01-sdk:${dp3510.custom-strategy-parser-01-sdk.version}`
  (pom.xml:63-66); 8 java files import `custom_strategy_parser_01_sdk.*`
  (L2AppStarter, StrategiesSetter, CustomStrategy01Module, CustomStrategy01SchemaCapability,
  FeatureSchemaDocumentParser, test fakes).
- Docs: none (no README/docs/workflows).
- Verification: as above. Pre-existing issues: none obvious; pure Java + JUnit.

## 3. hyperliquid-java-sdk

- Path: `sdks/hyperliquid-java-sdk/hyperliquid-java-sdk`
- Git: branch `main`, 0 dirty files.
- Build: Maven, `hyperliquid-java-sdk/pom.xml`. compiler 3.11.0, source/target 21.
  **No surefire plugin, no src/test at all** (`src/` contains only `main`).
  Verify: `mvn -B -ntp -f hyperliquid-java-sdk/pom.xml clean verify` (compile only in practice).
- Packages (main, ~47 files): `hyperliquid_java_sdk` + `.adapters .configs .models.<op>.{internal_models,wire_models}
  .tools .tools.HyperliquidL1Encoders{.modify_orders} .wallets`.
  **Mixed-case package segment:** `hyperliquid_java_sdk.tools.HyperliquidL1Encoders` and
  `...HyperliquidL1Encoders.modify_orders` — directory names contain uppercase; Java allows
  it but it violates snake_case convention and will need a rename decision
  (e.g. `hyperliquid_l1_encoders`).
- Proposed target root: `io.github.dp3510.hyperliquid_java_sdk`.
- Internal DP-3510 deps: **none** — does not depend on core at all.
- External deps (pom): `com.fasterxml.jackson.core:jackson-databind:2.17.3` +
  `jackson-datatype-jsr310:2.17.3` (Jackson 2 — note core/infra-plane moved to Jackson 3
  `tools.jackson`), `org.web3j:crypto:4.12.3`, `org.web3j:utils:4.12.3`,
  `org.web3j:core:4.12.2` (version skew crypto/utils 4.12.3 vs core 4.12.2),
  `org.msgpack:msgpack-core:0.9.10`, `org.bouncycastle:bcprov-jdk18on:1.78.1`.
- Consumers: `apps/hyperliquid-order-execution/hyperliquid-order-execution` — pom depends on
  `own-frameworks:hyperliquid-java-sdk:1.0-SNAPSHOT` (pom.xml:37-40); however grep found **no
  `import hyperliquid_java_sdk.*` in that app** — only files mentioning "hyperliquid"
  (HyperliquidAdapter etc. in package `additional_modules.*`). Possible unused dep or
  reflection/config-based usage; verify before migration.
- Docs: `README.md` is a one-line title only.
- Verification: `mvn -B -ntp -f hyperliquid-java-sdk/pom.xml clean verify`.
  Pre-existing issues: web3j version skew; Jackson 2 vs ecosystem Jackson 3; no tests;
  mixed-case package dirs.

## 4. infra-plane-integration-sdk  (user-fixed target root)

- Path: `sdks/infra-plane-integration-sdk/infra-plane-integration-sdk`
- Git: branch `impr`, 0 dirty files.
- Build: Maven, `infra-plane-integration-sdk/pom.xml`. Modern setup mirroring core:
  `io.github`-style metadata (name/description/url/licenses/scm), spring-boot-dependencies
  **4.2.0** BOM import, enforcer (Java [21,22), Maven [3.8,)), compiler 3.11.0 with
  `-Xlint:all -Werror`, surefire 3.6.1 `useModulePath=false`, jacoco 0.8.12.
  Verify: `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify`.
  CI: `.github/workflows/ci.yml` checks out `DP-3510/core` and runs
  `mvn -f core-repo/core/pom.xml clean install -DskipTests` then
  `mvn -f infra-plane-integration-sdk/pom.xml clean verify` — i.e., CI already builds
  against source core, not a released artifact.
- Packages (main, 22 files): `infra_plane_integration_sdk` + `.builders{.env.configurations}
  .commands.{configurations_secrets_managment,main,status} .configs .loaders{.env.secrets,
  .remote.secrets} .main .setters .tools.{clients,infra_plane.{main,recovery,
  request_builders},response_handlers}`. Test: `infra_plane_integration_sdk` (9 files).
  Note misspelled-but-kept segment `configurations_secrets_managment`.
- Current groupId/artifactId/version: `DP-3510-frameworks:infra-plane-integration-sdk:1.5.1-beta-01-SNAPSHOT`
  — **groupId still old**; version already aligned to beta line.
- Proposed target root (user-fixed): `io.github.dp3510.infra_plane_integration_sdk`
  (groupId presumably `io.github.dp-3510`).
- Internal deps: `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` — **already NEW
  coordinates** (pom.xml ~line 60). Sources import `io.github.dp3510.core.*` (29 files) and
  `tools.jackson.databind.*` (Jackson 3). Only SDK already migrated.
- External deps: `tools.jackson.core:jackson-databind` (version from Boot 4.2.0 BOM),
  JUnit Jupiter test. No spring-web etc. declared.
- Consumers (import `infra_plane_integration_sdk.*`):
  - `apps/feature-engine/feature-engine` (10 files; pom uses `${dp3510.infra-plane-integration-sdk.version}`)
  - `apps/hyperliquid-order-execution/hyperliquid-order-execution` (1 file `Main.java`; pom pins `DP-3510-frameworks:infra-plane-integration-sdk:1.4.0-SNAPSHOT` — stale)
  - `apps/market-data-collector/market-data-collector` (10 files; pom `1.5.0-SNAPSHOT`)
  - `apps/quant-research-engine/quant-research-engine` (17 files; pom `1.5.0-SNAPSHOT`)
  - `apps/runtime-market-data-collector/runtime-market-data-collector` (10 files; pom `1.4.5-SNAPSHOT`)
  - `sdks/core-test-layer` (10 files; pom `1.4.0-SNAPSHOT`)
- Docs: extensive — `README.md`, `CHANGELOG.md`, `docs/1.5.0/{README,getting-started,known-issues}.md`,
  `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, `SECURITY.md`, `.github/` (dependabot, issue
  templates, PR template, ci.yml). README/docs already document `io.github.dp-3510:core`
  and `io.github.dp3510.core.*` imports; getting-started.md:41 still shows consumers
  depending on `DP-3510-frameworks:infra-plane-integration-sdk` — will need groupId update.
- Verification: as above. Pre-existing issues: **highest blast radius of all SDKs** —
  5 apps + core-test-layer consume it; apps still compile against legacy `core.*` packages,
  so swapping in a beta SDK built on `io.github.dp3510.core` will break them until apps
  migrate core imports too (or until core publishes a compatibility artifact).

## 5. market-data-sdk

- Path: `sdks/market-data-sdk/market-data-sdk`
- Git: branch `main`, 0 dirty files.
- Build: Maven, `market-data-sdk/pom.xml`. compiler 3.11.0, surefire 3.2.5, release 21.
  Verify: `mvn -B -ntp -f market-data-sdk/pom.xml clean verify`.
- Packages (main, 19 files): `market_data_sdk` + `.interfaces .models.{features,
  not_precise,precise} .tools`. Test: `market_data_sdk` (12 files).
- Proposed target root: `io.github.dp3510.market_data_sdk`.
- Internal deps: `DP-3510-frameworks:core:1.3.0-SNAPSHOT` (OLD). Imports `core.*` (1 file).
- External deps: none beyond JUnit 5.12.2 test; no third-party imports in main sources.
- Consumers:
  - `apps/feature-engine/feature-engine` (52 files; pom `${dp3510.market-data-sdk.version}`)
  - `apps/quant-research-engine/quant-research-engine` (43 files; pom `1.1.0-SNAPSHOT`)
  - `apps/runtime-market-data-collector/runtime-market-data-collector` (24 files; pom `1.1.0-SNAPSHOT`)
  - `sdks/custom-strategy-01-parser-sdk` (26 files; pom `1.1.0-SNAPSHOT`)
  - `sdks/silver-bullet-strategy-parser-sdk` (5 files; pom `1.1.0-SNAPSHOT`)
- Docs: none.
- Verification: as above. Pre-existing issues: none obvious; foundational SDK — must be
  migrated before the two parser SDKs that depend on it.

## 6. quant-sdk

- Path: `sdks/quant-sdk/quant-sdk`
- Git: branch `feature/masked-comparison-details`, 0 dirty files.
- Build: Maven, `quant-sdk/pom.xml`. compiler 3.11.0, surefire 3.2.5, release 21.
  Verify: `mvn -B -ntp -f quant-sdk/pom.xml clean verify`.
- Packages (main, 19 files): `quant_sdk` + `.dev_tests .interfaces .models{.features,
  .stats{.metrices}} .tools`. Note `dev_tests` and runnable `Test01-03` classes live under
  **src/main** (dev-test pattern), and package `.models.stats.metrices` is a misspelling
  kept as-is. Test: `quant_sdk` (3 files).
- Proposed target root: `io.github.dp3510.quant_sdk`.
- Internal deps: `DP-3510-frameworks:core:1.3.0-SNAPSHOT` (OLD; groupId of the artifact
  itself is `own-frameworks`). Imports `core.*` (2 files).
- External deps: `com.fasterxml.jackson.databind.JsonNode` (Jackson 2) used in main
  sources — **but jackson is not declared in the pom**; it must arrive transitively via
  old `DP-3510-frameworks:core`. Fragile: will break when core moves to Jackson 3
  (`tools.jackson`). Needs an explicit dep decision.
- Consumers: `apps/quant-research-engine/quant-research-engine` (11 files;
  pom `own-frameworks:quant-sdk:1.0-SNAPSHOT`).
- Docs: `README.md` — describes engine; references `quant_sdk.tests.Test03/Test02` but the
  actual package is `quant_sdk.dev_tests` — **stale doc** (pre-existing).
- Verification: as above. Pre-existing issues: undeclared Jackson dependency; dev tests in
  main sources; misspelled `metrices` package.

## 7. silver-bullet-strategy-parser-sdk

- Path: `sdks/silver-bullet-strategy-parser-sdk/silver-bullet-strategy-parser-sdk`
- Git: branch `fix-vector-lower-bound`, 0 dirty files.
- Build: Maven, `silver-bullet-strategy-parser-sdk/pom.xml`. compiler 3.11.0, surefire
  3.2.5, release 21. Verify: `mvn -B -ntp -f silver-bullet-strategy-parser-sdk/pom.xml clean verify`.
- Packages (main, 33 files): `silver_bullet_strategy_parser_sdk` + `.configs .exec
  .models .processing{.handlers} .schema .tools`. Test: same root (2 files).
- Proposed target root: `io.github.dp3510.silver_bullet_strategy_parser_sdk`.
- Internal deps: `DP-3510-frameworks:market-data-sdk:1.1.0-SNAPSHOT` (OLD),
  `DP-3510-frameworks:core:1.3.0-SNAPSHOT` (OLD). Imports `market_data_sdk.*` and `core.*`.
- External deps: none beyond JUnit 5.12.2 test; no third-party imports.
- Consumers: **none found** — no app pom depends on
  `silver-bullet-strategy-parser-sdk` and no java file outside the repo imports
  `silver_bullet_strategy_parser_sdk.*`. Possibly consumed indirectly or not yet wired.
- Docs: none.
- Verification: as above. Pre-existing issues: none obvious; depends on market-data-sdk so
  ordering: migrate market-data-sdk first.

---

## Cross-repo dependency order (for planning)

1. `core` — done (`io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`, `io.github.dp3510.core.*`).
2. `infra-plane-integration-sdk` — already on new core coords; remaining work is its own
   groupId (`DP-3510-frameworks` → `io.github.dp-3510`?) and package root
   `infra_plane_integration_sdk` → `io.github.dp3510.infra_plane_integration_sdk`.
3. `market-data-sdk` — leaf-ish; consumed by feature-engine, quant-research-engine,
   runtime-market-data-collector, custom-strategy-01, silver-bullet.
4. `custom-strategy-01-parser-sdk`, `silver-bullet-strategy-parser-sdk` — depend on
   market-data-sdk + core.
5. `quant-sdk` — depends on core only; consumed by quant-research-engine.
6. `hyperliquid-java-sdk` — no DP-3510 deps; independent.
7. `core-test-layer` — test harness depending on core + infra-plane-integration-sdk;
   migrate last, after SDK coordinates settle.

## Biggest risks (summary)

1. **App/SDK package-root split**: all apps still import legacy `core.*` while migrated
   infra-plane-integration-sdk exposes `io.github.dp3510.core.*` types — mixing old-core
   and new-core artifacts on one classpath will produce `NoClassDefFoundError`/type
   mismatches; apps must migrate in lockstep.
2. **Stale pinned versions**: consumers pin old SNAPSHOTs
   (`infra-plane-integration-sdk:1.4.0/1.4.5/1.5.0-SNAPSHOT`, `market-data-sdk:1.1.0-SNAPSHOT`,
   `core:1.3.0–1.5.0-SNAPSHOT`) that don't match current repo versions — version
   coordination is required, not just package renames.
3. **Jackson generation split**: quant-sdk (undeclared Jackson 2), hyperliquid-java-sdk
   (Jackson 2.17.3), core-test-layer (Jackson 2 via old core) vs infra-plane/core on
   Jackson 3 (`tools.jackson`) — dependency declarations must be added/fixed per repo.
4. **core-test-layer hazards**: default-package `Main.java`, OWASP dependency-check bound
   to build (slow/network-dependent), spring-boot plugin on a jar, and it pins an SDK
   version older than the SDK's current source.
5. **Package rename edge cases**: mixed-case `HyperliquidL1Encoders` package dirs in
   hyperliquid-java-sdk, misspelled-but-kept segments (`metrices`,
   `configurations_secrets_managment`, `Compraision`/`Mextric` class names in quant-sdk),
   and dev_tests living under `src/main` — all need explicit keep-vs-fix decisions.
