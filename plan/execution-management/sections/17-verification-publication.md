# Section 17 — Verification strategy & publication plan

- Initiative: execution-management
- Scope: core repo (`/home/main/Projects/Repositories/own/sdks/core`) + infra-plane-integration-sdk repo
- Status: DRAFT (planning)

## 1. Verification commands (discovered, not assumed)

### Core repo
- Root pom: `core/pom.xml` (single-module; the repo's Maven project lives in the same-named subdir — confirmed `core/pom.xml` exists, root has no aggregator pom).
- Standard gate (recorded by RELEASING.md and prior initiatives):
  ```bash
  cd /home/main/Projects/Repositories/own/sdks/core
  mvn -B -ntp -f core/pom.xml clean verify
  ```
- Release-shape dry run (unsigned, no credentials — from RELEASING.md):
  ```bash
  mvn -B -ntp -f core/pom.xml -Prelease -Dgpg.skip=true clean verify
  ```
  Produces `core-<version>.jar`, `-sources.jar`, `-javadoc.jar` under `core/target/`. Run once before publication as artifact-shape validation; NOT a deploy.
- Java 21, Maven ≥3.8 (enforcer in pom); `-Xlint:all -Werror` on compiler — warnings fail the build.

### SDK repo
- Maven project: `infra-plane-integration-sdk/pom.xml` (same-named subdir; NO root aggregator pom — verified). Java 21, enforcer `[21,22)`, `-Xlint:all -Werror`, jacoco report bound to `test` phase.
  ```bash
  cd /home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk
  mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify
  ```
- Prerequisite: core `2.0.0-beta-01-SNAPSHOT` must be resolvable — run `mvn -B -ntp -f core/pom.xml clean install` (or `install -DskipTests` for iteration speed; final gate uses full verify+install) in the core repo first, OR rely on reactor/local repo snapshot already installed by the core publication step.

### Test conventions (both repos)
- JUnit 5 (`junit-jupiter`), surefire `useModulePath=false`.
- Class naming `XxxTest`, package-mirrored under `src/test/java`.
- `core/src/test/java/io/github/dp3510/core/TestSupport.java`: `installCaptureSink(StringBuilder)` via `LogOutput.setSink`, `countOccurrences`, `repeatChars`, `stripAnsiSequences`, reflective field injection helpers.
- Global-state discipline: `@AfterEach` restores `ModuleManager` typed/additional modules and `MainConfigurations` (see `ProcessingControllerTest`, `ModuleManagerRuntimeTest`, `ShutdownControllerTest` — evidence in `research/execution-lifecycle-current.md` §8). New registry/register state introduced by module-orientation MUST get the same restore treatment; tests that register modules must unregister them.
- No mocking framework, no DI — direct `new`, fakes implementing interfaces, raw `Thread`+`sleep`/`join` for async assertions.
- Per global rule: every observable action emits progress bars — implementation steps that add processing paths must wire `TerminalProgressSupport`/progress sessions; verification includes confirming bars appear in captured output where tests exercise them.

## 2. Per-step verification gates

Every implementation step's `acceptance` must include the narrowest applicable gate; the FULL gate runs at stage boundaries:

| Gate | When | Command |
|---|---|---|
| G-compile | every implementation step | `mvn -B -ntp -f core/pom.xml -DskipTests compile` (core) / `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml -DskipTests compile` (SDK, requires core snapshot installed) |
| G-test | steps touching tests or shared state | `mvn -B -ntp -f <repo pom> test` |
| G-verify | end of each stage wave / before review | `mvn -B -ntp -f <repo pom> clean verify` |
| G-install | before SDK steps begin / before publication | `mvn -B -ntp -f core/pom.xml clean install` (skip tests allowed mid-flight: `-DskipTests`; final install after green verify) |
| G-release-shape | once, before publication commit | `mvn -B -ntp -f core/pom.xml -Prelease -Dgpg.skip=true clean verify` + artifact existence checks per RELEASING.md |
| G-docs | DOC-10 | link-resolution check + grep sweeps per `16-docs.md` §5 acceptance |
| G-sdk-verify | SDK-07/SDK-09 | `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify` against installed core snapshot |

Rules:
- A step is not DONE until its gate command is recorded in core `STATUS.md` verification evidence log (command, date, result).
- `-Werror` means any new warning blocks; fix warnings in-step, don't suppress.
- Tests must be deterministic: no reliance on wall-clock sleeps beyond existing conventions; new async execution-framework tests follow the raw-Thread/join pattern and MUST restore `ModuleManager`/`IS_APP_ACTIVE` state.
- Progress-bar additions: verify via existing capture-sink tests (`TestSupport.installCaptureSink`) that bars render; follow `TerminalProgress*Test` conventions.

## 3. Step-level verification notes for this initiative's risk areas

- **Deep rename (REN-01..REN-08, FND-01..FND-10)**: after rename steps, `grep -rn "configs\.\|Configurations" core/src/main/java` must return only intended remnants; full `clean verify` is the gate. Package moves break imports silently only at compile — compile IS the check.
- **Module-orientation registers**: new builder/module registers need reconstruction tests — a test that builds the register twice / after reset, mirroring `ModuleManagerRuntimeTest` style.
- **Execution framework (EXE-01..EXE-17)**: cancellation tests must prove `IS_APP_ACTIVE=false` propagates; per-task progress tests must show nested bars; log-tree tests must assert `tasks/` files appear under the new session layout (via LOG-04..06 once they land).
- **perf-module (PERF-01..PERF-11)**: config enumeration test — every config field has a default and a parse path; env override test pattern exists (`Environment override tracking tests` in git log).
- **Logging restructure (LOG-01..LOG-07, AUD-01..AUD-03)**: FileLoggingController changes are global — regression gate is the full suite plus a manual/session smoke check that existing log files still land correctly; audit-list command tested against fixture run dirs.
- **Network adapter (NET-01..NET-04)**: typed-exception tests must cover each mapped exception type (connect timeout, read timeout, SSL, DNS, protocol, interrupt) — table-driven or per-type tests; no blanket `catch (Exception)` for network failures (grep check).

## 4. Publication plan

### 4.1 Branches (user-confirmed: version-named, NOT `dev`; base RESOLVED by critic B1)

- **Base correction (critic B1, BLOCKING):** `main` HEAD is `40ebac2`; `dev` HEAD `295d4cd` is **8 commits AHEAD** and contains the nested-progress-bars, current-run folder, strict output commands, and env-override tests that this entire plan builds on. Both branches MUST be cut from `dev` HEAD, not `main`.
- Core repo: branch `2.0.0-beta-01` created from `dev` HEAD (`295d4cd` at planning time — re-resolve HEAD at execution).
- SDK repo: branch `2.0.0-beta-01` created from SDK `dev` HEAD (`eeacbaa` at planning time). **OQ-VER-1 RESOLVED: base = `dev`, decided BEFORE SDK-01** — the SDK branch exists before any migration work starts.
- Never commit to `main`/`master`/`dev` directly; the version-named branch is the only write target.

### 4.2 Commit split — core repo (ordered so earlier commits provide APIs later ones use)

**Per-commit build policy (explicit):** every commit MUST keep the tree compiling — `mvn -B -ntp -f core/pom.xml -DskipTests compile` green at minimum; `clean verify` green preferred. Tests for a feature land INSIDE its commit (or the immediately following test commit before the next feature commit starts). A commit that cannot compile is not a valid split point — merge concerns rather than ship a broken intermediate state (record any merge as a deviation).

**Ordering constraint (critic B3, BLOCKING):** execution commits come BEFORE logging commits — `LOG-04..LOG-06` and `AUD-*` depend on `EXE-11`/`EXE-12`/`PERF-10` (task-log emission contract, metrics facade). Network (`NET-*`) is independent and lands early since `CNV-02` touches the sender.

1. `Rename configs to modules and bump version to 2.0.0-beta-01-SNAPSHOT.` — deep rename (packages, classes, env vars, command names per REN-01..REN-04) + `core/pom.xml` `<version>` bump (REN-05). **CORE_VERSION note (critic minor):** `MainConfigurations.CORE_VERSION` flows via filtered `core-version.properties` — only the pom version edit is needed, no source edit. *(REN-01..REN-06; REN-07 docs git mv may ride here or in the docs commit — see note below.)*
2. `Introduced module orientation: role interfaces, Module suffix, core root and registers.` — every-class interfaces, `core` root dir, builder/module factory registers, fixed root (FND-01..FND-10).
3. `Added universal network adapter under tools/network with typed exceptions.` — NET-01..NET-04.
4. `Added execution management framework.` — EXE-01..EXE-17 (contracts, engine, config modules, cancellation, lifecycle, EXE-14 integration tests).
5. `Added perf-module with app-level and per-workload performance configuration.` — PERF-01..PERF-11.
6. `Restructured logging into ordered session tree with per-task logs and audit command pair.` — LOG-01..LOG-07 + AUD-01..AUD-03 (now AFTER execution+perf per B3).
7. `Updated MESSAGE-to-progress reporting convention.` — CNV-01 docs + CNV-02 refactor.
8. `Added command-naming convention table and aligned registrations.` — NMT-01 + NMT-02.
9. `Rewrote docs for 2.0.0.` — DOC-01..DOC-10 content steps + REN-07's docs git mv if not already landed; docs/1.5.0 removal, migration guide.
10. `Updated tests for 2.0.0.` — cross-cutting test infrastructure only (TestSupport changes, REN-06/REN-08 sweep residue); per-feature tests already rode their commits.

Ordering rationale: 1–2 are the API foundation; 3–5 are independent feature areas ordered by dependency (execution before perf facade consumers where required, both before logging which consumes them); 6–8 close out operational surface; 9–10 docs/tests last so they document final names. REN-07's `docs/1.5.0`→`docs/2.0.0` git mv is a rename-only commit that may land with commit 1 or commit 9 — implementer picks the cleaner history and records it.

### 4.3 Commit split — SDK repo (on its own `2.0.0-beta-01` branch, base = SDK `dev` HEAD)

**Build constraint (critic B2, BLOCKING):** the SDK pom hardcodes the core dependency version (`infra-plane-integration-sdk/pom.xml:71-75`, no `core.version` property). Migration code using core 2.0.0 APIs CANNOT compile while the dep says `1.5.1-beta-01-SNAPSHOT`. Therefore the core-dependency bump is part of the FIRST SDK commit, bundled with the first migration step (SDK-02).

1. `Bumped core dependency to 2.0.0-beta-01-SNAPSHOT and migrated SDK bootstrap chain to core 2.0.0 module APIs.` — pom core-dep bump + SDK-02.
2. `Migrated SDK request builders, response handler and HTTP clients to core 2.0.0.` — SDK-03.
3. `Migrated SDK commands to core 2.0.0 command contracts.` — SDK-04.
4. `Renamed SDK configurations to modules.` — SDK-05 (if OQ-SDK-1 = Option A; otherwise skipped).
5. `Updated SDK tests for core 2.0.0.` — SDK-07.
6. `Updated SDK docs for 2.0.0.` — SDK-08.
7. `Bumped SDK to 2.0.0-beta-01-SNAPSHOT.` — SDK-06 (SDK's own `<version>` + CHANGELOG; LAST so earlier commits document the migration against the snapshot dep).

### 4.4 Push point and gates

- Push happens ONCE at the approved publication stage, after: all steps DONE, all reviews APPROVED, G-verify green on both repos, G-release-shape green on core, docs verified.
- Core push first (SDK depends on the snapshot); SDK push after its verify against the pushed/installed core snapshot.
- Record in each repo's STATUS.md publication record: branch, commit hashes, push result, verification evidence.
- CHANGELOG.md entries per repo in the version-bump commits.
- No Maven Central publication — RELEASING.md keeps release manual; this initiative ends at pushed snapshot branches.

### 4.5 Publication prerequisites checklist

- [ ] All core steps APPROVED in STATUS.md
- [ ] `mvn -B -ntp -f core/pom.xml clean verify` green on branch HEAD
- [ ] `mvn -B -ntp -f core/pom.xml -Prelease -Dgpg.skip=true clean verify` green; artifacts exist per RELEASING.md checklist
- [ ] `mvn -B -ntp -f core/pom.xml clean install` so SDK resolves snapshot
- [ ] SDK `mvn -B -ntp -f infra-plane-integration-sdk/pom.xml clean verify` green
- [ ] docs/2.0.0 complete, docs/1.5.0 gone, links verified
- [ ] User approval of publication stage (explicit)

## 5. Open questions

- **OQ-VER-1 RESOLVED (critic B1):** both repos branch from `dev` HEAD, decided before SDK-01. `dev` contains the baseline this plan depends on; `main` is stale.
- **OQ-VER-2**: Whether commit 1 (rename) and commit 2 (module-orientation) should merge — they are deeply intertwined; splitting may produce non-compiling intermediate commits. Per-commit build policy (§4.2) requires compile-green; if atomicity forces a merge, record as deviation.
- **OQ-VER-3**: Branch name exact form — proposed `2.0.0-beta-01`; alternative `release/2.0.0-beta-01` or `v2.0.0-beta-01`. Confirm at gate.
- **OQ-VER-4**: Whether `clean install` vs `clean verify`+manual install for SDK dependency resolution — install needed; verify doesn't install.
