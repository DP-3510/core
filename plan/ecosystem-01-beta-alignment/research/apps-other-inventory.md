# Apps and other repos inventory — ecosystem-01 beta alignment

Scope: `/home/main/Projects/Repositories/own/apps/*` and `/home/main/Projects/Repositories/own/other/*` listed in the request. Read-only inventory; no builds were run. `dirty` is the count of `git status --porcelain` entries at inventory time, so an untracked directory such as `plan/` counts as one entry. Secret-bearing `.env`/`secrets.env` files were not opened; deployment evidence below comes from READMEs, Compose files, poms, scripts, and plans.

Global findings:

- No Java source under `apps/` or `other/` imports `io.github.dp3510.*` or `core_test.*`.
- Java ecosystem apps still use legacy package roots (`core.*`, `infra_plane_integration_sdk.*`, `market_data_sdk.*`, `quant_sdk.*`, `custom_strategy_parser_01_sdk.*`) and old Maven coordinates (`DP-3510-frameworks:*` or `own-frameworks:*`). None points to `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`.
- Among SDK repos, the only already-migrated dependency evidence is in `sdks/infra-plane-integration-sdk` (`io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`); see `research/sdk-repos-inventory.md:137-143`. Apps consuming it still need coordinated package/coordinate migration.
- Several repos are docs/plans-only with no Maven module yet; their planned package roots and dependency lines are recorded below but are not current code facts.
- No uppercase/mixed-case Java package segments were found under `apps/` or `other/`; package deviations are root placement/scope issues (`additional_modules.*`, `com.example.*`, test-only `dev_tests`), not casing.

## Summary table

| repo | branch | dirty | build system | current package roots | proposed target package root | DP-3510 deps |
| --- | --- | ---: | --- | --- | --- | --- |
| apps/binance-data-collector | `main` | 2 | Maven, nested `binance-data-collector/pom.xml` | main `binance_data_collector.*`; no test packages | `io.github.dp3510.binance_data_collector` | `own-frameworks:core:1.0-SNAPSHOT` (old) |
| apps/console-controller | `main` | 3 | Maven, nested `console-controller/pom.xml` | main `com.example.*`; no test packages | N/A — generic Spring/Vault CLI, not DP-3510-style | none |
| apps/feature-engine | `impr/id-based-integrity-validation` | 4 | Maven, nested `feature-engine/pom.xml` | main `feature_engine.*`; test `feature_engine`, `feature_engine.fakes`, `dev_tests`, `dev_tests.fakes` | `io.github.dp3510.feature_engine` | `DP-3510-frameworks:{core 1.5.0, infra-plane-integration-sdk 1.5.0, market-data-sdk 1.1.0, custom-strategy-parser-01-sdk 1.0}-SNAPSHOT` (old) |
| apps/hyperliquid-order-execution | `fix/infra-plane-sdk-coordinates` | 0 | Maven, nested `hyperliquid-order-execution/pom.xml` | main `additional_modules.*` + default-package `Main`; no test packages | `io.github.dp3510.hyperliquid_order_execution` | `DP-3510-frameworks:infra-plane-integration-sdk:1.4.0-SNAPSHOT` (old/stale), `own-frameworks:hyperliquid-java-sdk:1.0-SNAPSHOT` (old) |
| apps/infra-plane | `impr` | 1 | Maven, nested `infra-plane/pom.xml` | main `infra_plane.*`; no test packages | `io.github.dp3510.infra_plane` (already planned) | `DP-3510-frameworks:core:1.3.0-SNAPSHOT` (old) |
| apps/market-data-collector | `feature/sdk-1.5.0` | 0 | Maven, nested `market-data-collector/pom.xml` | main `market_data_collector.*`; no test packages | `io.github.dp3510.market_data_collector` | `DP-3510-frameworks:{core 1.5.0, infra-plane-integration-sdk 1.5.0}-SNAPSHOT` (old) |
| apps/network-controller | `main` | 1 | none — docs/plans only | none | planned `io.github.dp3510.network_controller` | planned `DP-3510-frameworks:{core,infra-plane-integration-sdk}:1.5.0-SNAPSHOT` (old) |
| apps/order-execution-clients-messenger-tlg | `main` | 1 | none — docs/plans only | none | planned `io.github.dp3510.order_execution_clients_messenger_tlg` | planned `DP-3510-frameworks:{core,infra-plane-integration-sdk}:1.5.0-SNAPSHOT` (old) |
| apps/quant-research-engine | `impr/cli-output-and-sim-correctness` | 1 | Maven, nested `quant-research-engine/pom.xml` | main `quant_research_engine.*` incl. `dev_tests`; no `src/test` packages | `io.github.dp3510.quant_research_engine` | `DP-3510-frameworks:{core 1.5.0, infra-plane-integration-sdk 1.5.0, market-data-sdk 1.1.0}-SNAPSHOT` + `own-frameworks:quant-sdk:1.0-SNAPSHOT` (old) |
| apps/runtime-decision-engine | `main` | 1 | none — docs/plans only | none | planned `io.github.dp3510.runtime_decision_engine` | planned `DP-3510-frameworks:{core,infra-plane-integration-sdk}:1.5.0-SNAPSHOT`, `own-frameworks:quant-sdk:1.0-SNAPSHOT`, market-data-sdk (old) |
| apps/runtime-exchanges-order-messenger | `main` | 0 | none — only `.gitignore` | none | N/A until initialized | none |
| apps/runtime-feature-engine | `main` | 1 | none — docs/plans only | none | planned `io.github.dp3510.runtime_feature_engine` | planned `DP-3510-frameworks:{core,infra-plane-integration-sdk,market-data-sdk,custom-strategy-parser-01-sdk}` old snapshots |
| apps/runtime-market-data-collector | `early-impl` | 0 | Maven, nested `runtime-market-data-collector/pom.xml` | main `runtime_market_data_collector.*`; test `runtime_market_data_collector` | `io.github.dp3510.runtime_market_data_collector` | `DP-3510-frameworks:{core 1.4.6, infra-plane-integration-sdk 1.4.5, market-data-sdk 1.1.0}-SNAPSHOT` (old) |
| other/docker-images | `main` | 0 | Docker Compose/env template, no Java/Maven | N/A | N/A — deployment template | none |
| other/infr-test-repo | `feature/mtls-test-ecosystem` | 0 | two sibling Maven modules + shell scripts | main `mtls_client.*`, `mtls_server.*`; no test packages | `io.github.dp3510.mtls_client` and `io.github.dp3510.mtls_server` | `DP-3510-frameworks:core:1.4.6-SNAPSHOT` in both modules (old) |

---

## 1. apps/binance-data-collector

1. Git: branch `main`, dirty files `2` — `binance-data-collector/pom.xml` and `binance-data-collector/src/main/java/binance_data_collector/processing/ProcessingController.java` modified. The pom diff changes groupId from `own.frameworks` to `own-frameworks` and removes explicit Jackson deps in favor of the Spring Boot parent; `ProcessingController` only drops now-unused imports.
2. Build: Maven jar, Spring Boot parent `3.5.11`, Java 21 (`binance-data-collector/pom.xml:10-28`). Verify/install: `mvn -B -ntp -f binance-data-collector/pom.xml clean verify`; for install `mvn -B -ntp -f binance-data-collector/pom.xml clean install`. The OWASP `dependency-check-maven:9.0.9` `check` goal is bound (`pom.xml:70-88`) and can make `verify` slow/network-dependent; use `-Ddependency-check.skip=true` for routine local verification unless the CVE gate is required.
3. Package roots: `src/main/java` unique declarations — `binance_data_collector`, `binance_data_collector.additional_modules`, `binance_data_collector.additional_modules.commands`, `binance_data_collector.additional_modules.commands.configurations_secrets_managment`, `binance_data_collector.additional_modules.commands.main`, `binance_data_collector.additional_modules.commands.status`, `binance_data_collector.additional_modules.configs`, `binance_data_collector.additional_modules.configs.binance`, `binance_data_collector.additional_modules.tools`, `binance_data_collector.http_requests`, `binance_data_collector.models`, `binance_data_collector.processing`. No `src/test/java` packages. `Main.java:1,15` uses `package binance_data_collector` and scans `{"binance_data_collector","core"}`.
4. Target: `io.github.dp3510.binance_data_collector`.
5. Internal deps: `own-frameworks:core:1.0-SNAPSHOT` (`pom.xml:33-37`) — old coordinates; source still imports `core.*` (`Main.java:6-10`).
6. External deps: Spring Boot parent `3.5.11`; `spring-boot-starter-web`; `com.squareup.okhttp3:okhttp:4.12.0`; plugins spring-boot, versions `2.16.2`, OWASP dependency-check `9.0.9`. Properties pin Tomcat `10.1.44`, Logback `1.5.19`, Jackson `2.17.4` (`pom.xml:22-28`).
7. SDK imports: none of the requested SDK packages. It imports legacy `core.*` only.
8. Docs/deployment: `README.md` is a one-line title; no package/version docs beyond the pom.
9. Verification/issues: `mvn -B -ntp -f binance-data-collector/pom.xml clean test` is the safest cheap gate; `clean verify` includes dependency-check. Pre-existing risks: very old `core:1.0-SNAPSHOT` API (`CoreStarter.start()`, `Terminal::start`) will not match core `1.5.1-beta-01`; no tests; dirty pom/source need preservation.

## 2. apps/console-controller

1. Git: branch `main`, dirty files `3` — `console-controller/.idea/misc.xml`, `console-controller/pom.xml`, `console-controller/src/main/java/com/example/instruments/KeyTool.java`. The pom diff migrates Java `23 -> 21` and fixes the schema URL; `KeyTool.java:56` has trailing whitespace.
2. Build: Maven jar, no Spring Boot parent; explicit BOM imports Spring Boot `3.3.2` and Spring Cloud `2023.0.6` (`console-controller/pom.xml:13-43`). Verify/install: `mvn -B -ntp -f console-controller/pom.xml clean verify` / `clean install`.
3. Package roots: `src/main/java` unique declarations — `com.example`, `com.example.commands`, `com.example.configs`, `com.example.instruments`, `com.example.models`. No test packages.
4. Target: N/A — it is a generic Spring/Vault command console (`com.example`, `spring-cloud-starter-vault-config`, `projectTree.txt`), not a DP-3510 core/SDK module. If later adopted into the ecosystem, a candidate would be `io.github.dp3510.console_controller`, but that is not justified by current code.
5. Internal deps: none.
6. External deps: `spring-boot-starter`, `spring-cloud-starter-vault-config`, Jackson `2.16.0` (`databind`, `annotations`, `core`), `org.apache.httpcomponents.client5:httpclient5:5.2.1`; plugins compiler `3.11.0`, exec `3.1.0`, spring-boot `3.3.2` (`pom.xml:45-117`).
7. SDK imports: none.
8. Docs/deployment: no README/AGENTS; `console-controller/projectTree.txt` is stale (mentions absent `console-controller-configs/` and a different package tree); `src/main/resources/application.properties:1-14` configures Vault with `VAULT_TOKEN_CONSOLE_CONTROLLER` env placeholder.
9. Verification/issues: `mvn -B -ntp -f console-controller/pom.xml clean verify`. Cheap issues: `.idea` files are tracked/dirty, `projectTree.txt` does not match the real tree, Russian comments remain, `KeyTool.main` prints generated key material to stdout, and `application.properties` has no obvious Vault `spring.config.import`/bootstrap declaration.

## 3. apps/feature-engine

1. Git: branch `impr/id-based-integrity-validation`, dirty files `4` — modified `RawInputIntegrityTerminalRenderer.java`, `RawInputIntegrityTerminalRendererTest.java`, untracked `plan/core-sdk-150-transfer/`, untracked `plan/warmup-report-ranged-delete/`.
2. Build: Maven jar, Spring Boot parent `3.5.11`, Java 21 enforced `[21,22)` (`feature-engine/pom.xml:7-31`, `83-105`). Verify/install: `mvn -B -ntp -f feature-engine/pom.xml clean verify`; install `clean install`. Surefire excludes `**/dev_tests/**` (`pom.xml:107-122`). Heavyweight dev tests: `cd feature-engine && ./scripts/run-dev-tests.sh` (`feature-engine/scripts/run-dev-tests.sh:19-28,64-73`).
3. Package roots: `src/main/java` unique declarations — `feature_engine`, `feature_engine.additional_modules.commands.infrastructure.reload`, `feature_engine.additional_modules.commands.infrastructure.stats`, `feature_engine.additional_modules.commands.main`, `feature_engine.additional_modules.commands.processing`, `feature_engine.additional_modules.commands.tools`, `feature_engine.additional_modules.configs`, `feature_engine.additional_modules.loaders.raw_market_data`, `feature_engine.additional_modules.main`, `feature_engine.additional_modules.setters`, `feature_engine.interfaces`, `feature_engine.processing`, `feature_engine.processing.handlers`, `feature_engine.processing.models`, `feature_engine.processing.startup`, `feature_engine.processing.strategies`, `feature_engine.processing.validators`, `feature_engine.tools.gateways`, `feature_engine.tools.interruption`, `feature_engine.tools.parsers`, `feature_engine.tools.persistence`, `feature_engine.tools.rendering`, `feature_engine.tools.reports`, `feature_engine.tools.retry`, `feature_engine.tools.sorters`. `src/test/java` — `feature_engine`, `feature_engine.fakes`, `dev_tests`, `dev_tests.fakes`. Note test-only root `dev_tests` is not under `feature_engine` and will need an explicit package decision during rename.
4. Target: `io.github.dp3510.feature_engine` (with `dev_tests` mapped deliberately, e.g. under the service root or as a documented exception).
5. Internal deps (`feature-engine/pom.xml:24-27`, `33-66`): `DP-3510-frameworks:core:1.5.0-SNAPSHOT`, `DP-3510-frameworks:infra-plane-integration-sdk:1.5.0-SNAPSHOT`, `DP-3510-frameworks:market-data-sdk:1.1.0-SNAPSHOT`, `DP-3510-frameworks:custom-strategy-parser-01-sdk:1.0-SNAPSHOT` — all old coordinates; dependency management pins transitive core to `1.5.0-SNAPSHOT`.
6. External deps: Spring Boot parent `3.5.11`, `spring-boot-starter-web`, JUnit Jupiter `5.12.2` test; plugins enforcer `3.4.1`, surefire `3.2.5`, spring-boot.
7. SDK imports: `infra_plane_integration_sdk.{commands.main,configs,main,tools.infra_plane.main}`; `market_data_sdk.{interfaces,models.features,models.precise}`; `custom_strategy_parser_01_sdk.{configs,exec,modules.normalizations,schema}`. No `silver_bullet_strategy_parser_sdk`, `hyperliquid_java_sdk`, `core_test`, or `io.github.dp3510` imports.
8. Docs/deployment: `README.md:27-54` documents artifact/commands/dependency evidence; `README.md:50-54,80-88` warns that parser/market SDKs still declare core `1.3.0-SNAPSHOT` and that sibling checkouts may have drifted to `io.github.dp-3510` coordinates. `README.md:63-78` gives local install order. Plan docs repeat the same dependency line (`plan/core-sdk-150-transfer/PLAN.md:9`, `verification/01-dependency-transfer.md:10-12,76-92`).
9. Verification/issues: `mvn -B -ntp -f feature-engine/pom.xml clean verify` plus `./scripts/run-dev-tests.sh` for heavyweight evidence. Risks: largest consumer surface; uncommitted renderer/test changes; old groupId/packages throughout; test package `dev_tests` lacks service prefix; parser SDKs still pull old core transitively.

## 4. apps/hyperliquid-order-execution

1. Git: branch `fix/infra-plane-sdk-coordinates`, dirty files `0`.
2. Build: Maven jar, Spring Boot parent `3.5.11`, Java 21 (`hyperliquid-order-execution/pom.xml:9-26`). Verify/install: `mvn -B -ntp -f hyperliquid-order-execution/pom.xml clean verify` / `clean install`.
3. Package roots: `src/main/java` unique declarations — `additional_modules.adapters`, `additional_modules.builders`, `additional_modules.commands.exchange`, `additional_modules.configs`, `additional_modules.main`, `additional_modules.tools`; `Main.java` has **no package declaration** (`Main.java:11`), so the default package is also a source root. No test packages. This is the weakest package structure in the apps set.
4. Target: `io.github.dp3510.hyperliquid_order_execution`; implementation must move `additional_modules.*` under the service root and package `Main`.
5. Internal deps: `DP-3510-frameworks:infra-plane-integration-sdk:1.4.0-SNAPSHOT` (`pom.xml:30-34`) — old and stale versus current SDK source; `own-frameworks:hyperliquid-java-sdk:1.0-SNAPSHOT` (`pom.xml:36-40`) — old coordinates. No direct `core` dependency; `Main.java:4-7` imports `core.tools.debugging.*` and `infra_plane_integration_sdk.main.L1AppStarter` transitively.
6. External deps: Spring Boot parent `3.5.11`, `spring-boot-starter-web`; plugins spring-boot, versions `2.16.2`, compiler `3.11.0`.
7. SDK imports: `infra_plane_integration_sdk.main.L1AppStarter` only. `hyperliquid-java-sdk` is declared but no `import hyperliquid_java_sdk.*` was found; exchange calls are implemented by local `additional_modules.adapters.HyperliquidAdapter` over core HTTP.
8. Docs/deployment: `README.md` is a one-line title; no package/version docs.
9. Verification/issues: `mvn -B -ntp -f hyperliquid-order-execution/pom.xml clean verify`. Risks: branch name says SDK coordinates but pom still pins SDK `1.4.0-SNAPSHOT`; default-package `Main`; generic `additional_modules` root; unused-looking `hyperliquid-java-sdk` dependency; `Main.java:24` contains a long token-like comment that should be treated as a possible accidental secret and verified before publication.

## 5. apps/infra-plane

1. Git: branch `impr`, dirty files `1` — untracked `plan/` directory only; no tracked source changes.
2. Build: Maven jar, Spring Boot parent `3.5.11`, Java 21 (`infra-plane/pom.xml:8-23`). Verify/install: `mvn -B -ntp -f infra-plane/pom.xml clean verify` / `clean install`. The untracked `plan/core-alignment` initiative plans a much larger migration to Boot `4.2.0`, Jackson 3, BOM-import pom, `io.github.dp-3510:infra-plane:1.5.1-beta-01-SNAPSHOT`, and `io.github.dp3510.infra_plane.*` (`plan/core-alignment/PLAN.md:10,18-21,37-41,48`).
3. Package roots: `src/main/java` unique declarations — `infra_plane`, `infra_plane.additional_modules`, `infra_plane.additional_modules.command.additional.entities.list`, `infra_plane.additional_modules.command.additional.entities.purge`, `infra_plane.additional_modules.command.additional.entities.reload`, `infra_plane.additional_modules.command.main`, `infra_plane.additional_modules.configs`, `infra_plane.additional_modules.loaders.env`, `infra_plane.additional_modules.loaders.remote`, `infra_plane.additional_modules.setters`, `infra_plane.controllers`, `infra_plane.models.config`, `infra_plane.models.service`, `infra_plane.models.service_report`, `infra_plane.models.token`, `infra_plane.repositories.implementations`, `infra_plane.repositories.interfaces`, `infra_plane.security`, `infra_plane.services`, `infra_plane.tools`, `infra_plane.tools.saved_entities`. No test packages.
4. Target: `io.github.dp3510.infra_plane` — explicitly planned (`plan/core-alignment/PLAN.md:19`, `sections/05-docs-examples-deployment.md:160-163`).
5. Internal deps: `DP-3510-frameworks:core:1.3.0-SNAPSHOT` (`infra-plane/pom.xml:27-31`) — old coordinates. It does not consume infra-plane-integration-sdk by design (`PLAN.md:29`).
6. External deps: Spring Boot parent `3.5.11`, `spring-boot-starter-web`, `spring-boot-starter-data-mongodb`; spring-boot plugin.
7. SDK imports: none of the requested SDK packages; imports legacy `core.*` (`Main.java:9-13`).
8. Docs/deployment: `README.md` is a two-line description. `plan/core-alignment/*` is the main package/version evidence: target coordinates/packages at `PLAN.md:10,19,41`, pom migration at `sections/02-build-migration.md:13-27,43-51`, verification commands at `sections/06-verification.md:11-23,35-42,67-76`.
9. Verification/issues: current code `mvn -B -ntp -f infra-plane/pom.xml clean verify`; planned post-migration verification is documented in `plan/core-alignment/sections/06-verification.md`. Risks: no tests today; `@ComponentScan({"infra_plane","core"})` (`Main.java:17`) must become `{"io.github.dp3510.infra_plane","io.github.dp3510.core"}` or equivalent; Spring Data Mongo may be replaced by `mongodb-driver-sync` per plan; old core `1.3.0` and Boot `3.5.11` are far behind the beta target.

## 6. apps/market-data-collector

1. Git: branch `feature/sdk-1.5.0`, dirty files `0`.
2. Build: Maven jar, Spring Boot parent `3.5.11`, Java 21 (`market-data-collector/pom.xml:7-22`). Verify/install: `mvn -B -ntp -f market-data-collector/pom.xml clean verify` / `clean install`.
3. Package roots: `src/main/java` unique declarations — `market_data_collector`, `market_data_collector.additional_modules.commands.infrastructure.reload`, `market_data_collector.additional_modules.commands.infrastructure.stats`, `market_data_collector.additional_modules.commands.main`, `market_data_collector.additional_modules.commands.processing`, `market_data_collector.additional_modules.configs`, `market_data_collector.additional_modules.main`, `market_data_collector.additional_modules.setters`, `market_data_collector.configs`, `market_data_collector.controllers`, `market_data_collector.models`, `market_data_collector.processing`, `market_data_collector.processing.handlers`, `market_data_collector.services`, `market_data_collector.tools.adapters`, `market_data_collector.tools.parsers`. No test packages.
4. Target: `io.github.dp3510.market_data_collector`.
5. Internal deps: `DP-3510-frameworks:core:1.5.0-SNAPSHOT`, `DP-3510-frameworks:infra-plane-integration-sdk:1.5.0-SNAPSHOT` (`market-data-collector/pom.xml:25-36`) — old coordinates.
6. External deps: Spring Boot parent `3.5.11`, `spring-boot-starter-web`; spring-boot plugin.
7. SDK imports: `infra_plane_integration_sdk.{commands.main,main,tools.infra_plane.main}` (`L1HelpCommand`, `L1AppStarter`, `InfraPlaneAdapter`). No `market_data_sdk`, `quant_sdk`, parser SDKs, `core_test`, or `io.github.dp3510` imports.
8. Docs/deployment: `README.md` is a one-line title; no package/version docs beyond the pom.
9. Verification/issues: `mvn -B -ntp -f market-data-collector/pom.xml clean verify`. Notes: `Main.java:17-18,49` has Spring annotations/imports but Spring startup is commented out, so HTTP/Spring behavior may be intentionally disabled; `Main.java:21` hardcodes `APP_VERSION = "1.3.0-SNAPSHOT"` matching the pom version but not the dependency line; no tests.

## 7. apps/network-controller

1. Git: branch `main`, dirty files `1` — untracked `plan/` directory only.
2. Build: none — repository contains `.gitignore`, `README.md`, and `plan/network-controller-init/*`; no Java, pom, Gradle, scripts, or Docker files. Planned Maven module: `network-controller/network-controller/pom.xml` (`plan/network-controller-init/PLAN.md:49,185`; `sections/05-deployment-verification-and-publication.md:221-227`).
3. Package roots: none currently. Planned root `network_controller` (`PLAN.md:49`; `sections/01-architecture-and-project-structure.md:138`).
4. Target: planned `io.github.dp3510.network_controller`.
5. Internal deps: none currently. Plan selects `DP-3510-frameworks:core:1.5.0-SNAPSHOT` and `DP-3510-frameworks:infra-plane-integration-sdk:1.5.0-SNAPSHOT` (`sections/03-ecosystem-integration.md:11-18`; `sections/05-deployment-verification-and-publication.md:204-216`) — old coordinates, and now stale relative to the beta line.
6. External deps: planned Spring Boot `3.5.11` BOM, JUnit `5.12.2`, enforcer, `-Xlint:all -Werror`, surefire, repackage (`PLAN.md:185`; `sections/05-deployment-verification-and-publication.md:200-227`).
7. SDK imports: none currently; plan mentions core + infra-plane-integration-sdk only, explicitly no `market-data-sdk` (`PLAN.md:103`; `sections/05-deployment-verification-and-publication.md:204`).
8. Docs/deployment: `README.md` one-line title; all substantive docs are untracked `plan/` files. Key evidence: `PLAN.md:43-49`, `sections/01-architecture-and-project-structure.md:138-144`, `sections/03-ecosystem-integration.md:11-18`, `sections/05-deployment-verification-and-publication.md:202-239`.
9. Verification/issues: N/A until code exists; planned commands are `mvn -f network-controller/pom.xml clean compile|test|package` from repo root (`sections/05-deployment-verification-and-publication.md:223-227`) plus upstream core/SDK installs (`:204-209`). Risk: plan pins old `1.5.0-SNAPSHOT` coordinates and must be re-based to the beta initiative before implementation.

## 8. apps/order-execution-clients-messenger-tlg

1. Git: branch `main`, dirty files `1` — untracked `plan/` directory only.
2. Build: none — docs/plans only (`.gitignore`, `plan/README.md`, `plan/telegram-client-notifications/*`). Planned Maven module `order-execution-clients-messenger-tlg/pom.xml` (`sections/01-architecture-and-project-structure.md:116,266`; `sections/06-deployment-and-verification.md:371-384`).
3. Package roots: none currently. Planned root `order_execution_clients_messenger_tlg` (`sections/01-architecture-and-project-structure.md:162-170,482`).
4. Target: planned `io.github.dp3510.order_execution_clients_messenger_tlg`.
5. Internal deps: none currently. Plan baseline is `DP-3510-frameworks:core:1.5.0-SNAPSHOT` + `DP-3510-frameworks:infra-plane-integration-sdk:1.5.0-SNAPSHOT` (`sections/06-deployment-and-verification.md:365-369`; `sections/01-architecture-and-project-structure.md:113-116`) — old coordinates.
6. External deps: planned Spring Boot BOM `3.5.11`, Java 21 enforcer, `-Xlint:all -Werror`, surefire `useModulePath=false`, repackage, JUnit 5 (`sections/06-deployment-and-verification.md:373-384`; `research/target-and-service-patterns.md:34-37`).
7. SDK imports: none currently; planned L1 SDK usage per core/SDK research (`research/core-and-sdk-integration.md:25-55`).
8. Docs/deployment: `plan/README.md:5` shows initiative `telegram-client-notifications` status PLANNING. Key package/dependency evidence: `sections/01-architecture-and-project-structure.md:105-116,162-170,482`; `sections/06-deployment-and-verification.md:365-384,390-399`.
9. Verification/issues: N/A until code exists; planned commands `mvn -f order-execution-clients-messenger-tlg/pom.xml clean compile|test|package` (`sections/06-deployment-and-verification.md:373-382`). Risk: plan still uses old `1.5.0-SNAPSHOT` coordinates and must be updated for `io.github.dp-3510`/beta before implementation.

## 9. apps/quant-research-engine

1. Git: branch `impr/cli-output-and-sim-correctness`, dirty files `1` — untracked `simulation-to-validate/` data exports only; no tracked source changes.
2. Build: Maven jar in nested module `quant-research-engine/pom.xml`; repo root has no pom. Spring Boot parent `3.5.11`, Java 21 (`quant-research-engine/pom.xml:7-22`). Verify/install: `mvn -B -ntp -f quant-research-engine/pom.xml clean verify` / `clean install`. There is no JUnit test dependency or `src/test` tree; dev tests are static `processing()` methods under `src/main/java/quant_research_engine/dev_tests/` and run manually (`AGENTS.md:5-23`; `notes/docs/01-getting-started.md:101-117`).
3. Package roots: `src/main/java` unique declarations — `quant_research_engine`, `.additional_modules.commands.{analysis,common,infrastructure.{reload,stats},main,processing,research,simulations,workspaces}`, `.additional_modules.configs.remote.{feature_engine,market_data_collector,own}`, `.main`, `.setters`, `.dev_tests`, `.dev_tests.in_memory`, `.models`, `.research.analysis`, `.research.analysis.criteria`, `.research.comparison`, `.research.configs`, `.research.handlers`, `.research.models`, `.simulations`, `.simulations.{accounting,core,datasets,execution,interfaces,models,models.{account,orders,positions},runners,scripts,stats,stats.{calculators,models,renderers,tools},storage.{loaders,models,parsers,repositories,writers},strategies,tools,workspaces,workspaces.{factories,models}}`, `.simulations.configs`, `.simulations.configs.{costs,invest,run,simulation_types}`, `.tools.{handlers,loaders,parsers,validators}`. No `src/test/java` packages.
4. Target: `io.github.dp3510.quant_research_engine`.
5. Internal deps (`quant-research-engine/pom.xml:25-53`): `DP-3510-frameworks:core:1.5.0-SNAPSHOT`, `DP-3510-frameworks:infra-plane-integration-sdk:1.5.0-SNAPSHOT`, `DP-3510-frameworks:market-data-sdk:1.1.0-SNAPSHOT`, `own-frameworks:quant-sdk:1.0-SNAPSHOT` — all old coordinates. `AGENTS.md:3` incorrectly says groupId `own-frameworks`; the pom uses `DP-3510-frameworks` for core/SDK/market-data and `own-frameworks` only for quant-sdk.
6. External deps: Spring Boot parent `3.5.11`, `spring-boot-starter-web`; spring-boot plugin with `mainClass=quant_research_engine.Main` (`pom.xml:57-65`). No declared JUnit/test deps.
7. SDK imports: `infra_plane_integration_sdk.{commands.main,main,tools.infra_plane.main}`; `market_data_sdk.models.precise`; `quant_sdk.{models,models.features,tools}` (`Hypercube`, `FeatureDescriptor`, `FeatureSchema`, `FeatureSchemaParser`, `MaskedCompraisionEngine`). No parser SDKs, `core_test`, `hyperliquid_java_sdk`, or `io.github.dp3510` imports.
8. Docs/deployment: `AGENTS.md:3-23` gives build/dev-test commands but stale groupId text; `notes/docs/01-getting-started.md:7-14` still lists dependency versions `core/infra-plane-integration-sdk 1.4.5-SNAPSHOT`, `market-data-sdk 1.1.0`, `quant-sdk 1.0` — stale versus pom `1.5.0`; `notes/docs/02-architecture.md:31-56` documents the package map; `notes/next-gen-qre/` contains design docs.
9. Verification/issues: `mvn -B -ntp -f quant-research-engine/pom.xml clean verify` for compile/package; manual dev tests per `AGENTS.md:14-23` / `notes/docs/01-getting-started.md:105-115`. Risks: no surefire tests; docs/AGENTS stale coordinates; `quant-sdk` is `own-frameworks` and transitively pins core `1.3.0-SNAPSHOT`; untracked JSON exports should not be swept into commits.

## 10. apps/runtime-decision-engine

1. Git: branch `main`, dirty files `1` — untracked `plan/` directory only.
2. Build: none — docs/plans only (`.gitignore`, `plan/README.md`, `plan/decision-engine-impl/*`). Research recommends a nested Maven module `runtime-decision-engine` (`plan/decision-engine-impl/research/core-infra-plane-integration.md:161`).
3. Package roots: none currently. Planned package `runtime_decision_engine` (`research/core-infra-plane-integration.md:161`).
4. Target: planned `io.github.dp3510.runtime_decision_engine`.
5. Internal deps: none currently. Research selects `DP-3510-frameworks:core:1.5.0-SNAPSHOT`, `DP-3510-frameworks:infra-plane-integration-sdk:1.5.0-SNAPSHOT`, `own-frameworks:quant-sdk:1.0-SNAPSHOT`, market-data-sdk (`research/core-infra-plane-sdk.md:192-194`; `research/qre-quant-sdk.md:82-84,100`) — old coordinates.
6. External deps: planned Java 21/Maven/Spring Boot `3.5.11`/JUnit `5.12.2` ecosystem shape (`research/core-infra-plane-sdk.md:9,192-194`; `research/runtime-data-feature-pipeline.md:159-165`).
7. SDK imports: none currently. Research anticipates quant-sdk reuse: `quant_sdk.models.Hypercube`, `quant_sdk.tools.FeatureSchemaParser`, `MaskedCompraisionEngine` (`research/qre-quant-sdk.md:56,82-84,100`; `research/core-infra-plane-integration.md:19-22`).
8. Docs/deployment: `plan/README.md:5` status INTAKE. Key evidence: `research/core-infra-plane-integration.md:19-24,161-163`; `research/core-infra-plane-sdk.md:184-194,250-251`; `research/qre-quant-sdk.md:82-84,100,115-118`.
9. Verification/issues: N/A until code exists; once implemented, expected Maven verify from repo root with `-f runtime-decision-engine/pom.xml`. Risks: initiative is still intake/planning; dependency research predates the beta coordinate decision and must be re-based; quant-sdk/core version skew is already documented.

## 11. apps/runtime-exchanges-order-messenger

1. Git: branch `main`, dirty files `0`.
2. Build: none — repository contains only `.gitignore` (generic Java ignores); no pom, Gradle, scripts, docs, or sources.
3. Package roots: none.
4. Target: N/A until the repository is initialized. If it becomes a DP-3510 service, the likely root would be `io.github.dp3510.runtime_exchanges_order_messenger`, but there is no in-repo evidence for that yet.
5. Internal deps: none.
6. External deps: none.
7. SDK imports: none.
8. Docs/deployment: none.
9. Verification/issues: nothing to verify. Do not treat the name as evidence of an implemented runtime messenger; sibling plans still list missing messenger contracts (`order-execution-clients-messenger-tlg/plan/telegram-client-notifications/research/order-messenger-event-contract.md:42`).

## 12. apps/runtime-feature-engine

1. Git: branch `main`, dirty files `1` — untracked `plan/` directory only.
2. Build: none — docs/plans only (`.gitignore`, `plan/README.md`, `plan/runtime-feature-engine-init/*`). Planned nested Maven module `runtime-feature-engine/runtime-feature-engine/pom.xml` (`sections/06-deployment-verification.md:7-19`; `sections/01-architecture-project-structure.md:92-93,184`).
3. Package roots: none currently. Planned root `runtime_feature_engine` (`sections/01-architecture-project-structure.md:43,92-93,136,184,305`; `sections/05-control-operations.md:34`).
4. Target: planned `io.github.dp3510.runtime_feature_engine`.
5. Internal deps: none currently. Plan selects `DP-3510-frameworks:core:1.5.0-SNAPSHOT`, `infra-plane-integration-sdk:1.5.0-SNAPSHOT`, `market-data-sdk:1.1.0-SNAPSHOT`, `custom-strategy-parser-01-sdk:1.0-SNAPSHOT` (`sections/06-deployment-verification.md:21-33`; `sections/01-architecture-project-structure.md` dependency table around `:104-107`) — old coordinates.
6. External deps: planned Spring Boot BOM `3.5.11`, `spring-boot-starter-web`, `jackson-databind`, JUnit `5.12.2`; enforcer/compiler/surefire/repackage mirroring runtime-market-data-collector (`sections/06-deployment-verification.md:11-19,29-31`).
7. SDK imports: none currently. Plan expects infra-plane SDK, market-data-sdk models, and custom strategy parser SDK usage (`sections/06-deployment-verification.md:25-33`; `research/feature-engine-and-custom-strategy.md`).
8. Docs/deployment: `plan/README.md:5` status INTAKE. Key evidence: `sections/06-deployment-verification.md:7-66` (pom shape, install order, verify commands), `:98-101` (strategy compatibility test), `sections/01-architecture-project-structure.md:43,92-93,136,184` (package/spring scan).
9. Verification/issues: N/A until code exists; planned commands `mvn -f runtime-feature-engine/pom.xml clean test` and `mvn -f runtime-feature-engine/pom.xml package` from repo root (`sections/06-deployment-verification.md:57-66`). Risks: plan pins old `1.5.0-SNAPSHOT` line and must be re-based to beta; upstream `market-data-sdk`/parser SDK still pin core `1.3.0-SNAPSHOT` (`sections/06-deployment-verification.md:33,48-51`).

## 13. apps/runtime-market-data-collector

1. Git: branch `early-impl`, dirty files `0`.
2. Build: Maven jar in nested module `runtime-market-data-collector/pom.xml`; no parent, Spring Boot BOM `3.5.11` import, Java 21, strict compiler `-Xlint:all -Werror` (`runtime-market-data-collector/pom.xml:7-34`, `87-155`). Verify/install: `mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify` / `clean install`.
3. Package roots: `src/main/java` unique declarations — `runtime_market_data_collector`, `runtime_market_data_collector.additional_modules.commands.collection`, `runtime_market_data_collector.additional_modules.commands.infrastructure`, `runtime_market_data_collector.additional_modules.commands.main`, `runtime_market_data_collector.additional_modules.configs`, `runtime_market_data_collector.additional_modules.main`, `runtime_market_data_collector.additional_modules.setters`, `runtime_market_data_collector.configs`, `runtime_market_data_collector.controllers`, `runtime_market_data_collector.processing`, `runtime_market_data_collector.processing.handlers`, `runtime_market_data_collector.processing.models`, `runtime_market_data_collector.services`, `runtime_market_data_collector.tools.adapters`, `runtime_market_data_collector.tools.parsers`. `src/test/java` — `runtime_market_data_collector` only.
4. Target: `io.github.dp3510.runtime_market_data_collector`.
5. Internal deps (`pom.xml:36-77`): `DP-3510-frameworks:core:1.4.6-SNAPSHOT`, `DP-3510-frameworks:infra-plane-integration-sdk:1.4.5-SNAPSHOT`, `DP-3510-frameworks:market-data-sdk:1.1.0-SNAPSHOT` — old coordinates and older than feature-engine/market-data-collector.
6. External deps: Spring Boot BOM `3.5.11`, `spring-boot-starter-web`, `jackson-databind`, `com.squareup.okhttp3:okhttp:4.12.0`, JUnit Jupiter `5.12.2` test; plugins enforcer `3.4.1`, resources `3.3.1`, compiler `3.11.0 -Werror`, surefire `3.2.5`, spring-boot repackage.
7. SDK imports: `infra_plane_integration_sdk.{commands.main,main,tools.infra_plane.main}`; `market_data_sdk.models.precise`. No parser SDKs, `core_test`, `hyperliquid_java_sdk`, or `io.github.dp3510` imports.
8. Docs/deployment: no README; `plan/README.md:61-62` records verification and the `1.4.6/1.4.5` dependency line. `plan/02-ecosystem/02-build-and-dependencies.md:5-15` explains the explicit core pin to beat market-data-sdk's transitive `1.3.0`. Audit docs flag drift: `plan/audit-and-completion/research/ecosystem-conformance.md:56-58` and `verification-operations.md:31-32` note upstream moved to `1.5.0-SNAPSHOT` while this repo still pins `1.4.6/1.4.5`; `sections/verification-remediation.md:16-17,102` calls the pinned line non-reproducible from current upstream source.
9. Verification/issues: `mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify`. Risks: strict `-Werror`; old snapshot coordinates may not exist after beta migration; `@SpringBootApplication` at `Main.java:19` does not scan `core`, so core `SslSetter`/HTTP customization may not activate; plan documents already identify dependency reproducibility as a major issue.

## 14. other/docker-images

1. Git: branch `main`, dirty files `0`.
2. Build: none — reusable Docker Compose/env template under `java-21/`; no Java/Maven/pom. Verification is template validation, not compilation: copy/edit placeholders, then `docker compose --env-file .env config` or `up -d` (`java-21/README.md:28-42,67-79`; `java-21/docker-compose.yml:1-35`).
3. Package roots: N/A.
4. Target: N/A — deployment template for DP-3510 Java services, not an application/library.
5. Internal deps: none; it is consumed by services as a deployment example (`README.md:3-13`; `java-21/README.md:3-8`).
6. External deps: Docker image `eclipse-temurin:21-jdk`, Compose env_file/volume/port/network wiring (`java-21/docker-compose.yml:4-31`).
7. SDK imports: none.
8. Docs/deployment: `README.md:3-13`, `java-21/README.md:10-26,44-60,67-86`, `java-21/docker-compose.yml`. It references DP-3510 core framework generically but no artifact versions or package roots. Secret-bearing env files exist but were not opened.
9. Verification/issues: template is intentionally not runnable verbatim — placeholders include `app-name`, `${CONTAINER_NAME}`, `${JAR_NAME}`, external `docker_subnet`, absolute `/srv/docker-fs/.../shared.env`, and `core-env/secrets.env` (`docker-compose.yml:1,5,16,19,24,31-35`; `java-21/README.md:28-42,55`).

## 15. other/infr-test-repo

1. Git: branch `feature/mtls-test-ecosystem`, dirty files `0`.
2. Build: two sibling Maven modules, no aggregator pom: `mtls-server/pom.xml` and `mtls-client/pom.xml`. Server uses Spring Boot BOM `3.5.11`; client is plain Java 21 + shade. Verify/install: `mvn -B -ntp -f mtls-server/pom.xml clean verify`, `mvn -B -ntp -f mtls-client/pom.xml clean verify`; package via `mvn -q -f ... clean package` inside scripts. Full recommended verification: `./scripts/run-mtls-integration-test.sh` (`scripts/run-mtls-integration-test.sh:14-25,84-132`).
3. Package roots: `mtls_server`, `mtls_server.controllers`, `mtls_server.models`, `mtls_server.processing`, `mtls_server.services`; `mtls_client`, `mtls_client.handlers`, `mtls_client.processing`, `mtls_client.scenarios`. No `src/test` packages.
4. Target: `io.github.dp3510.mtls_server` and `io.github.dp3510.mtls_client` if these test apps are brought into the beta package convention.
5. Internal deps: both modules declare `DP-3510-frameworks:core:${core.version}` with `core.version=1.4.6-SNAPSHOT` (`mtls-client/pom.xml:20-28`; `mtls-server/pom.xml:20-41`) — old coordinates.
6. External deps: client — compiler `3.11.0`, shade `3.6.0`, core only; server — Spring Boot BOM `3.5.11`, `spring-boot-starter-web`, core, compiler `3.11.0`, spring-boot repackage (`mtls-client/pom.xml:31-63`; `mtls-server/pom.xml:24-72`).
7. SDK imports: none of the requested SDK packages; sources use `core.*` mTLS/HTTP APIs.
8. Docs/deployment: `README.md:3-12` states the repo tests `DP-3510-frameworks:core` and is built against `core-1.4.6-SNAPSHOT.jar`; `README.md:36-58` documents OpenSSL PKI generation; `README.md:85-156` documents the integration script and Docker deployment; `scripts/run-mtls-integration-test.sh:23-25` and `scripts/prepare-docker-images.sh:18-27` contain exact Maven package commands and jar names.
9. Verification/issues: `./scripts/run-mtls-integration-test.sh` is the highest-value check but requires OpenSSL/keytool and local ports/PKI generation. Risks: old core `1.4.6-SNAPSHOT` coordinate; no root pom; generated PKI/docker-image material is local/ignored; README warns test certs are not production identity (`README.md:158-163`).

---

## Cross-repo migration notes for planning

- **Coordinate gap:** every Java repo still declares `DP-3510-frameworks` or `own-frameworks`; none declares `io.github.dp-3510`. The nearest current consumers are on `1.5.0-SNAPSHOT` (feature-engine, market-data-collector, quant-research-engine), `1.4.x` (runtime-market-data-collector, hyperliquid-order-execution, infra-plane, infr-test-repo), or `1.0-SNAPSHOT` (binance-data-collector).
- **Package gap:** no app imports `io.github.dp3510.*`. Package roots are mostly snake_case service names already, but three structural exceptions need decisions: `hyperliquid-order-execution` (`additional_modules.*` + default-package `Main`), `console-controller` (`com.example.*`, likely non-ecosystem), and feature-engine's test-only `dev_tests` root.
- **SDK blast radius:** `infra_plane_integration_sdk` is imported by feature-engine, hyperliquid-order-execution, market-data-collector, quant-research-engine, and runtime-market-data-collector. `market_data_sdk` is imported by feature-engine, quant-research-engine, and runtime-market-data-collector. `quant_sdk` only by quant-research-engine. `custom_strategy_parser_01_sdk` only by feature-engine. `silver_bullet_strategy_parser_sdk` and `hyperliquid_java_sdk` have no imports in apps despite the latter being a declared dependency of hyperliquid-order-execution.
- **Version-skew risk:** market-data-sdk/custom parser SDK/quant-sdk still depend on old core `1.3.0-SNAPSHOT` in the SDK inventory; apps that move to `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` will mix old `core.*` types with new `io.github.dp3510.core.*` types unless SDK packages/coordinates are migrated first or compatibility is explicitly handled.
- **Docs-only initiatives:** network-controller, order-execution-clients-messenger-tlg, runtime-decision-engine, and runtime-feature-engine have substantial plans but no code; their planned dependency lines still cite `1.5.0-SNAPSHOT` and should be re-based before implementation. `runtime-exchanges-order-messenger` is effectively empty.
- **Verification posture:** Maven `-f <nested-module>/pom.xml` is required for all Java repos because none has a root pom. Feature-engine and quant-research-engine have non-surefire dev-test paths that must be run separately. Binance-data-collector's `verify` includes OWASP dependency-check. Infra-plane's migration plan is untracked and much larger than a package rename.
