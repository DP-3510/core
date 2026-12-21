# Review — wave4-other-review-01

- Steps reviewed: `ext-other-infr-test` (Wave 4, other/infr-test-repo mtls-server + mtls-client) and the cross-repo Jackson 3.3.0 unification across the listed poms (core, feature-engine worktree, market-data-collector, quant-research-engine, runtime-market-data-collector, infra-plane, mtls-server; mtls-client deliberately without depMgmt).
- Stage: implementation / Wave 4 external dependency modernization
- Review round: 01
- Date: 2026-12-12
- Verdict: **APPROVED**

## Evidence inspected (all produced by this reviewer)

### infr-test-repo (ext-other-infr-test)

- `mtls-server/pom.xml` diff vs `origin/main`: groupId `DP-3510-frameworks`→`io.github.dp-3510`, version→`1.5.1-beta-01-SNAPSHOT`, `core.version`→`1.5.1-beta-01-SNAPSHOT`, `spring-boot.version` `3.5.11`→`4.2.0`, `tools.jackson:jackson-bom:3.3.0` import added BEFORE `spring-boot-dependencies`, `spring-boot-starter-web`→`spring-boot-starter-webmvc` (correct Boot 4 rename; resolves `spring-boot-starter-webmvc:4.2.0`), compiler `3.11.0`→`3.16.0`. spring-boot-maven-plugin `repackage` retained.
- `mtls-client/pom.xml` diff: same coords/version bumps, compiler `3.16.0`, shade `3.6.0`→`3.6.2`, shade `mainClass`→`io.github.dp3510.mtls_client.MtlsClientApplication`. No `dependencyManagement` exists — correctly no jackson-bom added.
- Reviewer re-ran both verifies:
  - `mvn -B -ntp -f mtls-server/pom.xml clean verify` → BUILD SUCCESS (7 sources, spring-boot:4.2.0:repackage produced `mtls-server-1.5.1-beta-01-SNAPSHOT.jar`).
  - `mvn -B -ntp -f mtls-client/pom.xml clean verify` → BUILD SUCCESS (10 sources, shade:3.6.2 ran; shaded-jar log shows `jackson-databind-3.3.0.jar`, `jackson-core-3.3.0.jar`, `jackson-annotations-2.23.jar` bundled transitively via core — proves the client picks up unified Jackson without its own depMgmt).
- `mtls-server` `dependency:list`: `tools.jackson.core:jackson-databind:3.3.0`, `com.fasterxml.jackson.core:jackson-annotations:2.23`, `tools.jackson.core:jackson-core:3.3.0`, `spring-boot-starter-webmvc:4.2.0` — matches claims.
- `.env` files: `JAR_NAME=mtls-server-1.5.1-beta-01-SNAPSHOT.jar` / `mtls-client-1.5.1-beta-01-SNAPSHOT.jar`; `scripts/prepare-docker-images.sh` and `scripts/run-mtls-integration-test.sh` reference the same jar names and `-f mtls-{server,client}/pom.xml` — consistent.
- `git diff --check` clean; work uncommitted on `impr`.

### Jackson 3.3.0 unification (per-pom check)

`tools.jackson:jackson-bom:3.3.0` import present in every pom that has `dependencyManagement`:

| pom | jackson-bom 3.3.0 | ordering vs Boot BOM | notes |
| --- | --- | --- | --- |
| sdks/core/core/pom.xml | yes (lines 54-60) | before `spring-boot-dependencies` | `git diff core/pom.xml` = ONLY the 7-line jackson-bom import — nothing else touched |
| apps/runtime-market-data-collector | yes (lines 25-31) | before `spring-boot-dependencies:4.2.0` | removed `${jackson.version}=3.1.8` property + explicit databind version; okhttp 4.12.0→5.5.1 (`okhttp`→`okhttp-jvm`), junit version prop removed (Boot-managed), enforcer/resources/compiler/surefire bumps |
| other/infr-test-repo/mtls-server | yes (lines 26-32) | before `spring-boot-dependencies:4.2.0` | as above |
| apps/feature-engine-eco-impr (worktree) | yes | parent `spring-boot-starter-parent:4.2.0`; explicit `jackson-databind` pin `3.1.8` removed | parent bump 3.5.11→4.2.0 |
| apps/market-data-collector | yes | parent 4.2.0 | explicit `3.1.8` pin removed, `jackson-databind` dep added |
| apps/quant-research-engine | yes | parent 4.2.0 | `jackson-databind` + unversioned `com.fasterxml.jackson.core:jackson-annotations` added; `mainClass`→`io.github.dp3510.quant_research_engine.Main` |
| apps/infra-plane | yes | parent 4.2.0 | explicit `jackson-databind` dep added |
| other/infr-test-repo/mtls-client | n/a | no depMgmt — deliberately unchanged | correct |

- Resolved-version spot checks (`mvn dependency:list`): core → databind 3.3.0 / annotations 2.23 / core 3.3.0; runtime-market-data-collector → same; mtls-server → same; infra-plane → same; quant-research-engine → same (incl. annotations 2.23); feature-engine-eco-impr → same. Child `jackson-bom` imports correctly override the Boot parent BOM's managed Jackson (Boot 4.2.0 manages 3.1.8 per core-test-layer comment; effective resolution is 3.3.0 everywhere checked).
- No pom in scope still pins Jackson `3.1.8` explicitly (grep over all in-scope poms: only historical comments in core-test-layer remain; sibling `sdks/quant-sdk` now pins explicit `3.3.0` — belongs to `ext-sdk-quant`, outside this review).
- Core claim verified: `mvn -B -ntp -f core/pom.xml clean install` re-run by reviewer → BUILD SUCCESS, **Tests run: 256, Failures: 0, Errors: 0**, SNAPSHOT re-installed to `~/.m2`.
- Extra verify evidence: `mvn -B -ntp -f market-data-collector/pom.xml clean verify` re-run → BUILD SUCCESS under Boot 4.2.0 parent + jackson-bom (35 sources, repackage ok) — confirms the parent-based pattern compiles end-to-end, not just resolves.
- `git diff --check` clean in all 7 touched repos (core, feature-engine-eco-impr, market-data-collector, quant-research-engine, runtime-market-data-collector, infra-plane, infr-test-repo).
- No `3.5.11`/`jackson.version` property remnants in the touched poms.

## Findings

Blocking: none.

Non-blocking observations:

1. Starter naming inconsistency: mtls-server uses `spring-boot-starter-webmvc` while the four parent-based apps keep `spring-boot-starter-web`. Both resolve under Boot 4.2.0 (verified `spring-boot-starter-web:4.2.0` in infra-plane dep list), so this is cosmetic; `webmvc` is arguably the more precise servlet starter. No action required.
2. `quant-research-engine` keeps an explicit unversioned `com.fasterxml.jackson.core:jackson-annotations` dep (managed → 2.23). Consistent with the cross-repo resolution and addresses the earlier `JsonSerializeAs` flag; fine.
3. `runtime-market-data-collector` also bumped `okhttp` 4.12.0→5.5.1 (`okhttp`→`okhttp-jvm` artifact rename) — a major external bump inside Wave-4 scope; verify it was included in the implementer's "majors reported" chat report (orchestrator to confirm reporting, not a code defect).
4. Sibling Wave-4 SDK poms already show changes beyond this review's scope (`sdks/quant-sdk` explicit jackson-databind 3.3.0, `sdks/core-test-layer` jackson-bom 3.3.0 + `jackson.version` prop, `sdks/infra-plane-integration-sdk` jackson-bom 3.3.0, `sdks/hyperliquid-java-sdk` jackson 3.3.0 + web3j 4.x→6.1.0 major). `ext-sdk-hyperliquid`'s web3j major should be confirmed as reported in chat per PLAN §10.
5. mtls-client bundles Jackson transitively via core into the shaded jar — acceptable for a test client; noted only for completeness.

## Verdict rationale

All acceptance criteria for `ext-other-infr-test` (both module verifies green — independently re-run; poms correct; scripts/env/jar names consistent) and for the Jackson unification subset (jackson-bom:3.3.0 in every depMgmt-bearing pom, correctly ordered; no lingering 3.1.8 pins; resolutions verified at 3.3.0/2.23 across 6 repos; core diff minimal; core install 256/256 green) are satisfied with reviewer-produced evidence.

## Follow-up

No re-review required for these two items. Remaining `ext-*` steps each need their own review; `eco-verify` (Wave 5) remains the final ecosystem gate.
