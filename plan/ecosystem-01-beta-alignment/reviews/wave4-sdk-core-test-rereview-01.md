# Focused re-review — ext-sdk-core-test (Wave 4, round 02)

- initiative: `ecosystem-01-beta-alignment`
- stage: implementation (Wave 4 external deps)
- step: `ext-sdk-core-test`
- review round: 02 (re-review of the single blocking finding from `reviews/wave4-sdk-review-01.md`)
- date: 2026-12-12
- verdict: **APPROVED**

## Evidence inspected (produced by this reviewer)

- `sdks/core-test-layer/core-test-layer/pom.xml` — `dependencyManagement` ordering re-read: `tools.jackson:jackson-bom:${jackson.version}` (3.3.0) import now declared BEFORE `spring-boot-dependencies:4.2.0` (lines 19–36), matching the correct pattern used in infra-plane-integration-sdk. Comment documents why.
- `mvn -B -ntp -f core-test-layer/pom.xml dependency:list | grep -i jackson` —
  - `tools.jackson.core:jackson-databind:jar:3.3.0:test`
  - `tools.jackson.core:jackson-core:jar:3.3.0:test`
  - `com.fasterxml.jackson.core:jackson-annotations:jar:2.23:test`
  - All Jackson 3 modules now aligned on 3.3.0; annotations 2.23 is the correct companion version managed by jackson-bom 3.3.0. Mixed-line defect resolved.
- `mvn -B -ntp -f core-test-layer/pom.xml clean verify -Ddependency-check.skip=true` — BUILD SUCCESS; Tests run: 189, Failures: 0, Errors: 0, Skipped: 0; `dependency-check:13.0.0:check` correctly skipped.
- `git diff --check` — clean (no whitespace errors). `git status` shows only the expected Wave 1/4 changes (package migration `core_test` → `io.github.dp3510.core_test`, pom modifications) on the uncommitted `impr` worktree.

## Findings

- Blocking finding from round 01 (jackson-bom imported after spring-boot-dependencies → `jackson-core:3.1.8` vs `jackson-databind:3.3.0`): **RESOLVED**. BOM reorder verified in pom source and confirmed in resolved dependency list.
- No new findings.

## Non-blocking observations

- `jackson-databind` dependency still carries an explicit `<version>${jackson.version}</version>` (pom line 65). Harmless — the BOM now manages it and all transitive Jackson modules; the explicit pin is redundant but not incorrect. Left as-is (implementer's choice; consistent with quant-sdk explicit-version approach).
- Round-01 non-blocking notes on this step (none beyond the blocking item) remain unchanged.

## Verdict

**APPROVED** — all Wave 4 ext-sdk-* steps (7/7) are now approved. No further review pass required for this step. Uncommitted work remains on the per-repo `impr` branches pending Wave 5 / publication approval.
