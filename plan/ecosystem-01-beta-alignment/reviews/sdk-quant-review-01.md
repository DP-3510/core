# Review — sdk-quant (round 01)

- step id: `sdk-quant`
- stage: implementation (Wave 1 — SDK layer)
- review round: 01
- date: 2026-12-12
- verdict: **APPROVED**

## Evidence inspected

Target repo: `/home/main/Projects/Repositories/own/sdks/quant-sdk` (uncommitted changes on `impr`).

- `git status --short`: 22 java files renamed via `git mv` from `quant_sdk/**` to `io/github/dp3510/quant_sdk/**` (19 main incl. `dev_tests` under `src/main`, 3 test), plus modified `README.md` and `quant-sdk/pom.xml`.
- Package declarations: `grep -rh '^package '` across all src → only `io.github.dp3510.quant_sdk` and its subpackages (`dev_tests`, `interfaces`, `models`, `models.features`, `models.stats`, `models.stats.metrices`, `tools`).
- Legacy-ref sweep (src + pom + README): zero matches for `quant_sdk.` outside the new package prefix, `package quant_sdk`, `import core.`, `own-frameworks`, `DP-3510-frameworks`, `com.fasterxml`/`fasterxml` outside `target/`.
- Jackson usage: `tools.jackson.databind` imports only (`JsonNode` in `FeatureSchemaParser.java:5`; `JsonNode`/`ObjectMapper`/`node.ArrayNode`/`node.ObjectNode` in `FeatureSchemaParserTest.java:5-8`). No `com.fasterxml` anywhere.
- Core imports migrated to `io.github.dp3510.core.*` (`FeatureSchemaParser.java:7-8` ProcessingResult/LogStatus; `FeatureVectorTools.java` same pattern).
- `quant-sdk/pom.xml`: groupId `io.github.dp-3510`, artifactId `quant-sdk`, version `1.5.1-beta-01-SNAPSHOT`, core dep `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT`, explicit `tools.jackson.core:jackson-databind:3.1.8`, junit-jupiter test-scoped.
- `README.md:10-11`: dev-test refs updated to `io.github.dp3510.quant_sdk.dev_tests.Test03/Test02`; no stale refs.
- Jar inspection: `quant-sdk-1.5.1-beta-01-SNAPSHOT.jar` contains only `io/github/dp3510/quant_sdk` classes (37 entries), no `com/fasterxml`.
- Misspellings/class names preserved: `metrices`, `CompraisionEngine`, `MaskedCompraisionEngine`, `PercentileMextric`, `dev_tests` under `src/main` — unchanged paths relative to package root.
- Core pom check: `core/core/pom.xml` uses Spring Boot `4.2.0` BOM with managed `tools.jackson.core:jackson-databind`; `~/.m2` holds resolved `jackson-databind:3.1.8`, matching the pinned version.

Commands run by reviewer (independent evidence):

- `mvn -B -ntp -f quant-sdk/pom.xml clean install` → BUILD SUCCESS, Tests run: 9, Failures: 0, Errors: 0, Skipped: 0; installed `io.github.dp-3510:quant-sdk:1.5.1-beta-01-SNAPSHOT` to `~/.m2`.
- `git diff --check` → clean.
- `unzip -l` on built jar → only `io/github/dp3510/quant_sdk` classes.

## Findings

None blocking.

## Non-blocking observations

- `tools.jackson.core:jackson-databind` is pinned explicitly to `3.1.8` rather than a newer patch (e.g., 3.3.x). This is acceptable for Wave 1: the version matches what core's Spring Boot 4.2.0 BOM resolves (confirmed 3.1.8 in `~/.m2`), quant-sdk's pom has no dependencyManagement so an explicit version is required, and external-dependency modernization is explicitly deferred to Wave 4 (`ext-*` steps). Revisit in Wave 4 if a newer Jackson is adopted ecosystem-wide.
- README is minimal (two dev-test lines); no other docs existed to update — consistent with implementer report.

## Review pass requirement

No further review pass required; step is complete pending orchestrator acceptance.
