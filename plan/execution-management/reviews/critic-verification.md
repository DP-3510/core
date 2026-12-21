# Critic verdict — VERIFICATION + PUBLICATION REALISM

- Lens: verification commands exist/work; publication plan executable (branch feasibility, per-commit build ordering, install gating).
- Reviewed: `PLAN.md`, `STATUS.md`, `sections/15-sdk-integration.md`, `sections/16-docs.md`, `sections/17-verification-publication.md` (all dated 2026-12-15, STATUS: IN_REVIEW / PLANNING).
- Verdict: **CHANGES**

## Findings (severity order)

### F1 — BLOCKING: core branch base mislabeled; "latest main" does not contain the planned baseline

- Location: `sections/17-verification-publication.md` §4.1 (line 72); `PLAN.md` §12.
- Evidence: `git -C .../core rev-parse` → `main`/`origin/main` = `40ebac2`, `dev`/`origin/dev` = `295d4cd`. `git rev-list --count main..dev` = **8**, `dev..main` = **0** — `dev` is strictly 8 commits ahead of `main`. The plan claims "current `main` HEAD `295d4cd`" — that hash is actually the **dev** HEAD. The 8 dev-only commits are exactly the baseline the plan's current-state section relies on: nested progress bars (`2616d3c`, `9cf0164`, `70931af`), `current-run` folder (`9b88f11`), strict commands/env-override tests (`51261c0`, `4659cae`), terminal input EOF fix (`b173391`). `plan/execution-management/` itself is already committed on `dev` (`git ls-files plan` confirms) and would not exist on a `main`-based branch.
- Correction required: create `2.0.0-beta-01` from `dev` HEAD `295d4cd` (or obtain explicit user confirmation for a `main` base and re-baseline all "current state" claims). The "branch from latest main" default is impractical here; record the deviation. Note the repo working tree is currently on `dev`, clean except untracked `orch/` (correctly excluded from commits per PLAN §2 non-goals).

### F2 — BLOCKING: SDK commit ordering is self-contradictory — intermediate commits cannot compile with the version bump last

- Location: `sections/17-verification-publication.md` §4.3 item 5 (line 97); `sections/15-sdk-integration.md` SDK-02 acceptance (line 91) and SDK-09 acceptance ("Each commit builds", line 190).
- Evidence: SDK pom hardcodes `<version>1.5.1-beta-01-SNAPSHOT</version>` for both the artifact and the `io.github.dp-3510:core` dependency (`infra-plane-integration-sdk/pom.xml:9,71-75`) — there is **no** `core.version` property, so the `-Dcore.version` override suggested in SDK-02 acceptance does not exist. Migrated SDK code (SDK-02..05) uses core 2.0.0 APIs that do not exist in the 1.5.1 snapshot. Therefore commits 1–4 of §4.3 cannot `compile`/`verify` while the core dependency still points at 1.5.1. §4.3's recommendation to bump "LAST so `mvn verify` on each commit uses a locally-built snapshot" is backwards: verify on intermediate commits *requires* the new dependency version.
- Correction required: put the core-dependency bump (`<artifactId>core</artifactId>` version → `2.0.0-beta-01-SNAPSHOT`) in the first SDK commit (or a dedicated prerequisite commit before SDK-02). The SDK's own `<version>` bump may still go last if desired. Fix SDK-02 acceptance to say "temporary pom edit of the core dependency version (folded into the first publication commit)" instead of a nonexistent `-Dcore.version` property.

### F3 — MAJOR: core commit order places logging before execution, but LOG steps depend on EXE steps

- Location: `sections/17-verification-publication.md` §4.2 commits 4–6 (lines 81–83) vs `STATUS.md` step table (`LOG-06 ... depends EXE-11/EXE-12/PERF-10`, `AUD-01/02` build on LOG output; `PERF-10` reconciled with `EXE-12`).
- Evidence: commit 4 "Restructured logging … per-task logs and audit command pair" precedes commit 5 "Added execution management framework". LOG-04/05/06 (per-task `.log`/`.perf.log` writers, engine emission contract) and the audit pair consume execution-framework APIs (`TaskLogSessionController` wired to task lifecycle, metrics facade). If commit 4 is assembled from the finished LOG-* work, its tree references EXE classes that only land in commit 5 → non-compiling intermediate commit. §4.2's claim "ordered so earlier commits provide APIs later ones use" is violated in this pair. OQ-VER-2 only contemplates merging commits 1–2; it does not cover this inversion.
- Correction required: reorder so execution (and its contract prerequisites) precede the logging commit — e.g. network → execution contracts/engine → perf facade → logging/audit → docs — or explicitly scope commit 4 to the execution-independent parts (LOG-01/02 session tree) and move LOG-04..06/AUD into a later commit after EXE. Record the chosen atomicity policy (per-commit `compile` green vs. buildable-only-at-wave-boundaries) in §4.2, mirroring the SDK-09 "each commit builds" standard.

### F4 — MINOR: version-bump wording implies a `MainConfigurations` edit that must not happen

- Location: `sections/17-verification-publication.md` §4.2 commit 1 (line 78) says "`MainConfigurations.CORE_VERSION` source"; `PLAN.md` §8 correctly says "CORE_VERSION flows via filtered core-version.properties (no code edit)".
- Evidence: `core/src/main/resources/core-version.properties` contains `core.version=${project.version}` with `<filtering>true</filtering>` (`core/pom.xml:90-98`); `MainConfigurations.CORE_VERSION = CoreVersion.get()` (`configs/MainConfigurations.java:9`, `tools/CoreVersion.java`). Only the pom `<version>` (`core/pom.xml:10`) needs editing.
- Correction required: reword commit-1 description to "pom version bump (CORE_VERSION resolves via filtered core-version.properties — no source edit)" to prevent an implementer "fixing" `MainConfigurations`.

### F5 — MINOR: SDK branch-base open question has a concrete, decision-relevant fact

- Location: `sections/17-verification-publication.md` §4.1/§5 OQ-VER-1; `PLAN.md` §13 OQ-VER-1.
- Evidence: SDK `main`=`021621a`, `dev`=`eeacbaa`; `dev` is ahead by exactly one commit — `eeacbaa "Renamed infrastructure commands to unified short names"`, which touches command names, CHANGELOG, and docs that SDK-04 (command migration) must target. Basing SDK-01..09 on `main` means migrating against pre-rename command names and guarantees a later conflict when `dev`'s rename is merged.
- Correction required: resolve OQ-VER-1 to `dev` base before SDK steps start (recommended), or explicitly record the `main`-base deviation and add a re-sync step. This is already an open question, so not blocking the plan as a whole — but it must be answered before SDK-01, not at publication.

## Verified-as-correct claims (no action needed)

- **Maven commands**: core project is `core/pom.xml` (no root aggregator; only other pom is `expl/consumer-maven/pom.xml`); SDK project is `infra-plane-integration-sdk/pom.xml` (no root pom). `mvn -B -ntp -f <path> clean verify|test|compile|install` forms are correct for both.
- **Release profile**: `<id>release</id>` exists in `core/pom.xml:201` with source/javadoc plugins → `-Prelease -Dgpg.skip=true` dry run is executable.
- **Toolchain pins**: Java 21 enforcer `[21,22)`, Maven `[3.8,)`, `-Xlint:all -Werror`, surefire `useModulePath=false`, `junit-jupiter` — all confirmed in both poms (SDK jacoco bound as claimed).
- **Test conventions**: JUnit5, package-mirrored tests, `core/src/test/java/io/github/dp3510/core/TestSupport.java` exists, **84** test files under `core/src/test` — matches PLAN §3 / §17 §1.
- **Version-bump touch points**: pom `<version>` + filtered `core-version.properties` (no `MainConfigurations` edit) + `docs/1.5.0`→`docs/2.0.0` rename (`docs/` currently contains only `1.5.0`) + docker env examples (`docker/java-21/core-env/debugging.env.example` exists; section 06 line 114 assigns new `EXECUTION_*` vars there — coverage exists, though PLAN §8's "(REN-07 covers)" attribution is loose: REN-07 touches `docs/**` only, docker updates ride with the execution-config step).
- **Install gating**: SDK resolves `io.github.dp-3510:core` from the local repo; `mvn -f core/pom.xml clean install` before SDK verify is realistic and correctly ordered in §4.4/§4.5.
- **Push point**: single push after all gates + explicit user approval; core before SDK; no `main`/`dev` commits — sound.

## Open questions / unverified assumptions

- "540 tests" recorded-green baseline (PLAN §11) not independently verified (would require a full `clean verify` run); plausible given 84 test files but should be confirmed at first G-verify.
- SDK `plan/` tree is entirely untracked (`git status`: `?? plan/`); publication plan does not state whether SDK plan artifacts are committed — decide at SDK-09.
- Whether per-commit `compile`-green is required for core commits is unstated (only SDK-09 asserts it); F3's correction should make the policy explicit for both repos.
