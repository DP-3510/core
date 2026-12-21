# Critique 01 — pom-latest-stable-refresh

- Lens: completeness against the user's task + verification realism + ecosystem correctness
- Reviewed plan: `PLAN.md` dated 2026-12-11, `STATUS.md` IN_REVIEW, `research/maven-latest-versions.md`
- Verdict: **CHANGES**

## Findings

### HIGH — jackson-bom import order likely cannot override Boot-managed Jackson version

- Plan location: `PLAN.md` §5 (lines 49, 53), step acceptance in dep-01/dep-02 (`PLAN.md` lines 87–89, 103–105).
- Evidence: The plan adds `tools.jackson.core:jackson-bom:3.3.0` **after** `spring-boot-dependencies` in `<dependencyManagement>` and claims this aligns Jackson modules at `3.3.0`. Under Maven's "first declaration wins" rule for `dependencyManagement`, entries from earlier-imported BOMs take precedence over later ones, so `spring-boot-dependencies:4.2.0` (which manages `jackson-bom.version=3.1.8`, `research/maven-latest-versions.md:10`) will win and `jackson-databind` will remain `3.1.8`. The textual acceptance criterion ("jackson-bom 3.3.0 is imported after spring-boot-dependencies") would pass while the effective version silently stays old.
- Correction: Change the proposed mechanism in §5 and both step acceptances. Either (a) import `jackson-bom` **before** `spring-boot-dependencies` so its entries win, or (b) override the property the Boot BOM exposes (`jackson-bom.version`) only after verifying it actually propagates (prefer the explicit BOM-first ordering as the primary proposal). Add an acceptance criterion that checks the **effective** version, e.g. `mvn -f core/pom.xml dependency:list | grep jackson-databind` shows `3.3.0`, and mirror it for the SDK.

### MEDIUM — "include milestones if latest on line" requirement is defaulted away

- Plan location: `PLAN.md` §2 line 20, §5, §13 (open question); `STATUS.md` deviation log line 29.
- Evidence: The user requirement states milestones should be included when they are latest on the line. `research/maven-latest-versions.md:19` records `junit-jupiter` newest non-snapshot as `6.2.0-M1`, newer than the GA `6.1.3` on the same 6.x line — a literal match for the requirement. The plan instead proposes GA-only and parks the question for the approval gate. This is defensible as a stability choice and is honestly logged as a deviation, but the PLAN's default proposal still contradicts the stated requirement.
- Correction: Either (a) include `junit-jupiter` `6.2.0-M1` (and any milestone that is latest on its line) in the proposed version set, or (b) keep the GA proposal but make the deviation explicit in `PLAN.md` §2 confirmed scope — "milestones excluded pending explicit user approval" — rather than only in `STATUS.md`, and ensure the approval-gate question resolves it before implementation. Do not let an implementer treat the open question as optional.

### LOW — major-version reporting requirement has no concrete deliverable

- Plan location: `PLAN.md` §1 line 12, §12.
- Evidence: Requirement: "report majors in chat". The plan allows major upgrades but no step or acceptance criterion produces the report of major/pre-release decisions; it relies on the open-questions gate. If no majors are needed (current proposal: none — all targets stay on existing major lines), the plan should say so explicitly.
- Correction: Add one line to §12 (or a dep-04-adjacent step) requiring the final chat report to enumerate every version where the major or pre-release line changed versus the old pom, including "none" when applicable.

### LOW — verification command ordering is correct but implicit

- Plan location: `PLAN.md` §11 lines 142–148.
- Evidence: Verified against the filesystem: neither repo has a root aggregator `pom.xml` (`find` shows only `core/core/pom.xml`, `core/expl/consumer-maven/pom.xml`, and the single SDK pom), so `-f` paths are correct. SDK depends on `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` (`infra-plane-integration-sdk/pom.xml:65-68`), and §11 correctly orders `core clean install` before SDK `clean verify`. This is sound; no change required — noted so the implementer does not reorder.

## Verified claims (no defect)

- Current versions match the poms: core `spring-boot.version=4.2.0` at `core/pom.xml:49`, all core plugins already at research-claimed latest GA; SDK lags at `enforcer 3.4.1` (`pom.xml:94`), `resources 3.3.1` (`:118`), `compiler 3.11.0` (`:127`), `jacoco 0.8.12` (`:149`).
- Both repos on `impr`, clean, matching plan §4.
- `jackson-bom` exists under `tools.jackson.core` on Maven Central (Sonatype Central artifact page resolves); research's existence claim is plausible.
- `expl/consumer-maven/pom.xml` exists in the core repo and is already on latest GA plugin/JUnit versions, so dep-03's `clean verify` there is realistic and needs no pom changes.

## Open questions

1. Does the user want the GA-only default (with milestones reported but not applied), or literal milestone inclusion per the original requirement? This must be resolved at the approval gate — it is currently the only user-facing decision point.
2. If BOM-first ordering is adopted for Jackson `3.3.0`, confirm `tools.jackson.core:jackson-bom:3.3.0` manages `jackson-databind` (and transitives `jackson-core`, `jackson-annotations`) at `3.3.0` — a one-time `dependency:list` check during dep-03 will confirm.

## Round requirement

Another critique round is required after the planner revises: the HIGH finding changes the proposed pom structure in both files, and the MEDIUM finding changes scope semantics that the user must approve.
