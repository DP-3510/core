# Review — Wave 3 docs-only steps (round 01)

- date: 2026-12-12
- stage: docs
- review round: 01
- reviewer: independent reviewer subagent
- scope: `docs-network-controller`, `docs-order-execution-clients-messenger-tlg`, `docs-runtime-decision-engine`, `docs-runtime-feature-engine`, `docs-runtime-exchanges-order-messenger`, `docs-docker-images`; `console-controller` exclusion verification

## Verdict: APPROVED

All six Wave 3 steps verified independently. Four docs-only repos have forward-looking plan docs aligned to the ecosystem-01 beta coordinates; the two empty/generic repos are correctly N/A; `console-controller` was not touched.

## Evidence inspected

Commands run by the reviewer (all read-only):

- `git status --short --branch` + `git log`/`git branch` in all seven repos — all docs repos on `impr...origin/main` with only untracked `plan/`; `runtime-exchanges-order-messenger` has only `.gitignore` (no docs, N/A confirmed); `docker-images` clean on `impr`; `console-controller` on `main` (no `impr` branch, no `plan/`) with only pre-existing dirty files (`.idea/misc.xml`, `pom.xml`, `KeyTool.java`; mtimes Mar/Sep 2026, predating this initiative).
- `git diff --check` + `git diff --cached --check` in every repo — clean everywhere except `console-controller` `KeyTool.java:56` trailing whitespace, which is pre-existing user work, not initiative output.
- File-mtime audit of every `plan/` tree: forward-looking docs (`PLAN.md`, `STATUS.md`, `sections/`) show 2026-12-11 edit timestamps on the files the implementer touched; `research/`, `reviews/`, and untouched sections retain 2026-12-08 timestamps — consistent with the claim that research/reviews were left as point-in-time.
- Greps over all non-`research/`/`reviews/` plan files for: `DP-3510-frameworks`, `own-frameworks`, stale versions (`1.0.0-SNAPSHOT`, `1.0-SNAPSHOT`, `1.2.1-SNAPSHOT`, `1.3.0-SNAPSHOT`, `1.4.x`, `1.5.0-SNAPSHOT`), `com.fasterxml`, unprefixed package roots (`core.`, `infra_plane*`, `market_data_sdk.`, `quant_sdk.`, `feature_engine.`), and all `io.github.dp-3510` / `io.github.dp3510` / `tools.jackson` occurrences.
- `docker-images` full tree grep for `DP-3510|own-frameworks|SNAPSHOT|io.github|com.fasterxml|tools.jackson|groupId|artifactId|version` — only generic `name-version-SNAPSHOT.jar` placeholders and TLS/env keys; no concrete coordinates.

## Per-repo findings

### docs-network-controller — APPROVED

Forward docs (`plan/network-controller-init/{PLAN.md,STATUS.md,sections/01-06}`) consistently specify `io.github.dp-3510` groupId, `1.5.1-beta-01-SNAPSHOT` version, `io.github.dp3510.network_controller` package root (`sections/01:138,144-146`, `sections/03:11-16,172`, `sections/05:211`), `tools.jackson.core:jackson-databind` (Jackson 3), deps `io.github.dp-3510:core` + `io.github.dp-3510:infra-plane-integration-sdk` `:1.5.1-beta-01-SNAPSHOT`. All `own-frameworks`/`DP-3510-frameworks` mentions are explicit "superseded by ecosystem-01" resolutions (`sections/01:144`, `sections/03:16,172`, `PLAN.md:43`). `research/` retains stale `DP-3510-frameworks:core:1.5.0-SNAPSHOT` etc. as intended point-in-time evidence.

### docs-order-execution-clients-messenger-tlg — APPROVED

Forward docs (`plan/telegram-client-notifications/{PLAN.md,sections/01,02,05,06}`) specify `io.github.dp-3510:order-execution-clients-messenger-tlg:1.5.1-beta-01-SNAPSHOT` (`sections/01:105-115`), root package `io.github.dp3510.order_execution_clients_messenger_tlg` (`sections/01:308,330,388,481-482`), `@SpringBootApplication(scanBasePackages = {"io.github.dp3510.order_execution_clients_messenger_tlg", "io.github.dp3510.core"})`, deps `io.github.dp-3510:core` + `io.github.dp-3510:infra-plane-integration-sdk` `:1.5.1-beta-01-SNAPSHOT`, `tools.jackson.core:jackson-databind` (`sections/01:131-140`, `PLAN.md:61`). OQ-A1 explicitly RESOLVED to `io.github.dp-3510`. Remaining `1.4.5`/`1.5.0`/`1.5.0-SNAPSHOT` strings are historical citations (`@Deprecated(since="1.4.5")`, `core/docs/1.5.0/` paths, STATUS.md research log). `sections/07-publication-plan.md` and `STATUS.md` untouched but contain no coordinate refs.

### docs-runtime-decision-engine — APPROVED

Plan is still in group-planning stage; forward guidance lives in `sections/00-planning-brief.md:74-75`: uniform `io.github.dp-3510` / `1.5.1-beta-01-SNAPSHOT` baseline for all listed DP-3510 artifacts, `io.github.dp3510.<service_root>` package rule (`io.github.dp3510.runtime_decision_engine`, `io.github.dp3510.quant_sdk`), Jackson 3 `tools.jackson`. `PLAN.md`/`STATUS.md` contain no stale coords. `research/` untouched.

### docs-runtime-feature-engine — APPROVED

Forward docs (`PLAN.md`, `sections/01,05,06`) specify `io.github.dp-3510` groupId, `1.5.1-beta-01-SNAPSHOT`, `io.github.dp3510.runtime_feature_engine` root, deps core/infra-SDK/market-data-sdk/custom-strategy-parser-01-sdk all `io.github.dp-3510:*:1.5.1-beta-01-SNAPSHOT`, `tools.jackson.core:jackson-databind` (`sections/01:98-109,136`, `sections/06:13-33,175,187`, `PLAN.md:51`). `1.3.0/1.4.5/1.4.6/1.5.0-SNAPSHOT` strings at `sections/06:50` are explicitly labeled "point-in-time evidence" `.m2` archaeology; `1.5.0` elsewhere refers to released core doc paths/behavior, not dependency pins. Untouched sections 02-04 contain no coordinate refs.

### docs-runtime-exchanges-order-messenger — N/A (confirmed)

Repo contains only `.gitignore` ("Initial commit" `316ca28`); no docs, no sources, nothing to align.

### docs-docker-images — N/A (confirmed)

`other/docker-images` (java-21 env templates, docker-compose, READMEs) cites only generic placeholders (`name-version-SNAPSHOT.jar`, `TLS_VERSION`, `JAR_NAME`); no artifact coordinates or versions to update. `git status` clean.

### console-controller — verified UNTOUCHED

On `main` (no `impr` branch), no `plan/` dir; dirty files `.idea/misc.xml`, `pom.xml`, `KeyTool.java` have Mar/Sep 2026 mtimes — pre-existing user work. `git diff --check` trailing-whitespace flag on `KeyTool.java:56` is pre-existing, not initiative output.

## Findings

Blocking: none.

Non-blocking observations:

1. Forward docs cite sibling-repo file paths in pre-migration layout (e.g., `CORE/core/src/main/java/core/setters/SslSetter.java`, `SDK/...`, `RMDC/...`) inside evidence citations. These are point-in-time research citations, not live package guidance — all live package/coordinate guidance uses the new roots. Acceptable; no change required.
2. `order-execution-clients-messenger-tlg` `sections/07-publication-plan.md`, `STATUS.md`, and `runtime-feature-engine` sections 02-04 were not touched by the docs pass but verified to contain no stale coordinate refs — consistent, not a gap.
3. `runtime-decision-engine` is earlier in its own plan lifecycle (group planning); its only coordinate guidance is the planning brief, which is correctly updated. Wave 4 `ext-*` docs review is not applicable (docs-only repos have no poms).

## Follow-up review

None required. Steps may be marked IMPLEMENTED/APPROVED; the two N/A repos recorded as such.
