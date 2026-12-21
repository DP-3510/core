# REN-05 review — version bump to 2.0.0-beta-01-SNAPSHOT

- Step: REN-05 (implementation, sections/02-rename-versioning.md §4/§6)
- Stage: review round 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected (all produced by reviewer)

1. `git status` / `git log` — HEAD unchanged at `295d4cd`, zero commits made by the step. Working tree contains expected uncommitted changes from REN-01..REN-04 plus REN-05's own edits.
2. `git diff core/pom.xml` — single-line change: `<version>1.5.1-beta-01-SNAPSHOT</version>` → `<version>2.0.0-beta-01-SNAPSHOT</version>` (pom.xml:10). No `<parent>` block exists; `<dependencyManagement>` (lines 52–69) manages only dependency versions, no second project-version element. Remaining `<version>` hits in the pom are plugin/dependency versions — correct.
3. `core/src/main/resources/core-version.properties` = `core.version=${project.version}`; `core/pom.xml:91-96` has `<filtering>true</filtering>` on `src/main/resources`. `CoreVersion.loadVersion()` (tools/CoreVersion.java:21-38) reads that classpath resource; `MainModule.CORE_VERSION = CoreVersion.get()` (modules/MainModule.java:9). No hardcoded version literal — mechanism confirmed.
4. Reviewer-run `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS**, Tests run: 594, Failures: 0, Errors: 0, Skipped: 0 (~20.5s). Jar produced: `core/target/core-2.0.0-beta-01-SNAPSHOT.jar`. `unzip -p ... core-version.properties` inside the built jar returns `core.version=2.0.0-beta-01-SNAPSHOT` — filtering verified end-to-end.
5. `git diff core/src/test/java/io/github/dp3510/core/tools/CoreVersionTest.java` — `EXPECTED_CORE_VERSION` literal → `2.0.0-beta-01-SNAPSHOT`; test method renamed `testCoreVersionIsExactlyOneFiveOneBetaOneSnapshot` → `testCoreVersionIsExactlyTwoZeroBetaOneSnapshot`; assertions now target `MainModule` instead of `MainConfigurations`.
6. Greps run by reviewer over `core/src` + `core/pom.xml`: `1\.5\.1-beta` and `1\.5\.0` → **zero matches** (also `1\.5` in `core/src/main/resources` and pom → zero). Acceptance grep satisfied. Residual `1.5.x`/`docs/1.5.0` references live in `docs/`, READMEs, `expl/` — REN-07 scope, untouched as required.
7. Scope check: REN-05 touched only `core/pom.xml`, `CoreVersionTest.java`, `STATUS.md` — all other working-tree modifications belong to REN-01..REN-04 (their review verdicts already APPROVED).

## Findings

### Blocking

None.

### Non-blocking observations

- `CoreVersionTest.java` additionally carries the `MainConfigurations`→`MainModule` import/type rename — technically REN-01's rename surface bleeding into this file. Justified: the test would not compile otherwise, and REN-01's boundary notes already cover import updates repo-wide. The class name `CoreVersionTest` itself was NOT renamed (no `*Configurations` in it), so REN-06 has nothing left here.
- Step acceptance `grep -rn "1\.5\.1-beta" core/src core/pom.xml` is satisfied; reviewer extended the check to `1\.5\.0` and `1\.5` broadly — also clean in the scoped paths.

## Another review pass required?

No. Step is complete and verified.
