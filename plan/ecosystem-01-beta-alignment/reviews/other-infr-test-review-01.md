# Review — other-infr-test (round 01)

- step id: `other-infr-test`
- stage: implementation (Wave 2, apps/consumers)
- review round: 01
- date: 2026-12-12
- repo: `/home/main/Projects/Repositories/own/other/infr-test-repo`, branch `impr`, changes uncommitted
- verdict: **APPROVED**

## Evidence inspected

Implementer report claimed: `mtls_server` → `io.github.dp3510.mtls_server` (7 files), `mtls_client` → `io.github.dp3510.mtls_client` (10 files) via `git mv`; `core.*` imports → `io.github.dp3510.core.*`; `@SpringBootApplication` `scanBasePackages` and shade `mainClass` updated; `appVersion` → `1.5.1-beta-01-SNAPSHOT`; both poms `groupId=io.github.dp-3510`, `version=1.5.1-beta-01-SNAPSHOT`, core dep `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`; README + scripts + docker `.env` `JAR_NAME` updated; no Jackson migration; both `clean verify` BUILD SUCCESS; `git diff --check` clean.

Independent verification performed by reviewer (all commands run by reviewer, not reused):

- `git status --short` / `git ls-files`: only expected `RM` renames (17 java files: 7 server + 10 client) and `M` edits (`README.md`, both poms, both `docker-image/.env`, `scripts/prepare-docker-images.sh`, `scripts/run-mtls-integration-test.sh`). No untracked leftovers. Branch `impr`, uncommitted.
- Package declarations: all 17 java files declare `package io.github.dp3510.mtls_server{,.controllers,.models,.processing,.services}` or `package io.github.dp3510.mtls_client{,.handlers,.processing,.scenarios}`; file paths match package dirs. Class names unchanged (e.g., `MtlsServerApplication`, `MtlsClientApplication`, `MtlsServerProcessing(Int)`, `ClientCertificateService(Int)`, scenario classes). Package subpath structure matches inventory (`research/apps-other-inventory.md` §15.3).
- Imports: every `core.*` import migrated to `io.github.dp3510.core.*` (`core.main.CoreBootstrap`, `core.main.ModuleManager`, `core.tools.Environment`, `core.tools.debugging.*`, `core.tools.other.HttpRequestSender`); no unprefixed legacy imports remain; remaining imports are `java.*`, `org.springframework.*`, `jakarta.*`, `io.github.dp3510.mtls_*`. No Jackson usage (`com.fasterxml`/`tools.jackson`) — "no Jackson migration needed" confirmed.
- `MtlsServerApplication.java`: `@SpringBootApplication(scanBasePackages = {"io.github.dp3510.mtls_server", "io.github.dp3510.core"})` — scan list correctly migrated from `{"mtls_server","core"}`.
- `mtls-client/pom.xml` shade transformer `mainClass` = `io.github.dp3510.mtls_client.MtlsClientApplication`; built shaded jar `META-INF/MANIFEST.MF` confirms `Main-Class: io.github.dp3510.mtls_client.MtlsClientApplication`; 170 `io/github/dp3510` entries in shaded jar; server repackaged jar contains 12 `io/github/dp3510/mtls_server` entries.
- Both poms: `groupId=io.github.dp-3510`, `artifactId` unchanged (`mtls-server`/`mtls-client`), `version=1.5.1-beta-01-SNAPSHOT`, `core.version=1.5.1-beta-01-SNAPSHOT`, dep `io.github.dp-3510:core:${core.version}`. Matches plan §4 uniform train.
- Legacy-ref grep (`mtls_server|mtls_client` unprefixed, `import core.`, `DP-3510-frameworks`, `own-frameworks`, `com.fasterxml`, `1.4.6`, `1.0.0-SNAPSHOT`, `1.0-SNAPSHOT`) excluding `target/`/`.git`: only hits are (a) gitignored untracked artifacts `docker-image/data/*.jar` and `test-output/server.log` (both covered by `.gitignore`: `*.jar`, `test-output/`, `docker-image/data/`) and (b) `pki/` certificate subject fields `O = DP-3510 Test Infrastructure` / `CN = DP-3510 Test Root CA` — organization/display names, not Maven coordinates; correctly left unchanged.
- Scripts/docker consistency: `scripts/prepare-docker-images.sh:26-27` installs `mtls-{server,client}-1.5.1-beta-01-SNAPSHOT.jar`; `scripts/run-mtls-integration-test.sh:72,106,123` runs the same jar names; `mtls-server/docker-image/.env:11` `JAR_NAME=mtls-server-1.5.1-beta-01-SNAPSHOT.jar`, `mtls-client/docker-image/.env:12` `JAR_NAME=mtls-client-1.5.1-beta-01-SNAPSHOT.jar`; both `docker-compose.yml` consume `${JAR_NAME}` — all consistent with produced artifact names (`target/mtls-{server,client}-1.5.1-beta-01-SNAPSHOT.jar` confirmed built).
- `README.md` updated to `io.github.dp-3510:core` / `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`; historical `1.4.x` mention intentionally retained as history.
- Reviewer ran `mvn -B -ntp -f mtls-server/pom.xml clean verify` → **BUILD SUCCESS** (jar + spring-boot repackage, ~1.9s); `mvn -B -ntp -f mtls-client/pom.xml clean verify` → **BUILD SUCCESS** (shade, ~2.0s; only benign shade duplicate-file warnings); `git diff --check` → clean (exit 0).

## Findings

None blocking.

## Non-blocking observations

- `mtls-server` keeps `spring-boot.version=3.5.11` BOM while core `1.5.1-beta-01` is built on Boot 4.2.0 (same pattern as other Wave 2 apps); compiles and repackages fine, runtime alignment is a Wave 4 (`ext-other-infr-test`) concern per approved plan.
- `mtls-client` has no Spring Boot parent (plain shade module) — unchanged, consistent with inventory.
- Stale gitignored artifacts remain on disk (`docker-image/data/mtls-*-1.0.0-SNAPSHOT.jar`, `test-output/*.log`); not tracked, regenerated by `scripts/prepare-docker-images.sh` / integration script. No action needed.
- `test-output/server.log` records old package name but is a gitignored runtime log, not a source artifact.

## Review pass requirement

No further review pass required; step may proceed to Wave 5 `eco-verify`.
