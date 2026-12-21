# Review — sdk-hyperliquid (round 01)

- Step: `sdk-hyperliquid` — hyperliquid-java-sdk (Wave 1, SDK layer)
- Stage: implementation review
- Review round: 01
- Date: 2026-12-12
- Verdict: **APPROVED**

## Evidence inspected

- Target repo: `/home/main/Projects/Repositories/own/sdks/hyperliquid-java-sdk`, branch `impr`, staged uncommitted changes (48 index entries: 47 staged renames `R` + 1 staged `M` pom; zero unstaged entries before my build).
- `git status --short`: all entries staged (`R ` / `M `), consistent staged-vs-unstaged; no unrelated churn staged. Tracked `target/` files (`maven-archiver/pom.properties`, two `maven-status` lst files) are pre-existing repo quirk and show no staged diff.
- `hyperliquid-java-sdk/pom.xml` staged diff: only `groupId` `own-frameworks` → `io.github.dp-3510` and `version` `1.0-SNAPSHOT` → `1.5.1-beta-01-SNAPSHOT`. artifactId `hyperliquid-java-sdk` unchanged. Dependency block byte-identical to `origin/main` (Jackson 2.17.3 via `jackson.version`, web3j 4.12.2 + core 4.12.2 skew, msgpack 0.9.10, bouncycastle via property) — external deps untouched per Wave 4 deferral.
- Package declarations: all 47 `src/main/java` files declare packages under `io.github.dp3510.hyperliquid_java_sdk` (23 distinct packages incl. `tools.hyperliquid_l1_encoders{,.modify_orders}` — mixed-case `HyperliquidL1Encoders` segment normalized per approved lower_snake rule; class names preserved, e.g. `HyperliquidL1Encoders`-era class names like `OrdersEncoder` unchanged).
- Legacy-ref sweep: `grep -rn --exclude-dir=target --exclude-dir=.git -E 'hyperliquid_java_sdk|HyperliquidL1Encoders|own-frameworks|DP-3510'` filtered to exclude `io.github.dp3510.hyperliquid_java_sdk` → **zero hits** across the whole repo (src, pom, README). Import check: only `io.github.dp3510.*`, `java.*`, and declared external deps (`com.fasterxml.jackson`, `org.web3j`, `org.msgpack`, `org.bouncycastle`).
- Reviewer-run verification: `cd /home/main/Projects/Repositories/own/sdks/hyperliquid-java-sdk && mvn -B -ntp -f hyperliquid-java-sdk/pom.xml clean install` → **BUILD SUCCESS**, "Compiling 47 source files", no tests (repo has no `src/test`), installed `io.github.dp-3510:hyperliquid-java-sdk:1.5.1-beta-01-SNAPSHOT` to `~/.m2`. Jar `target/hyperliquid-java-sdk-1.5.1-beta-01-SNAPSHOT.jar` contains 80 entries all under `io/github/dp3510` (89 total incl. dirs; 47 top-level classes + inner classes), zero legacy-package classes.
- `git diff --check` and `git diff --cached --check` → both clean (empty output).
- Post-build housekeeping by reviewer: my `clean install` regenerated the 3 tracked `target/` files with new coords, leaving unstaged modifications; I restored them via `git checkout -- hyperliquid-java-sdk/target/` so the worktree matches the implementer's staged state (target files remain at HEAD content, same as before review). No implementation content was touched.

## Findings

No blocking findings. All acceptance criteria satisfied:

1. No unprefixed `hyperliquid_java_sdk` root, `HyperliquidL1Encoders`, `own-frameworks`, or `DP-3510-frameworks` refs remain in src/docs (target ignored); all package dirs lower_snake. ✔
2. Package dirs/declarations at `io/github/dp3510/hyperliquid_java_sdk`; class names preserved. ✔
3. pom groupId `io.github.dp-3510`, artifactId `hyperliquid-java-sdk`, version `1.5.1-beta-01-SNAPSHOT`; external dep versions unchanged vs `origin/main`. ✔
4. `mvn clean install` BUILD SUCCESS (independently re-run by reviewer); `git diff --check` / `git diff --cached --check` clean. ✔
5. Git status: staged renames consistent, no unrelated target/ churn staged. ✔

## Non-blocking observations

- Repo tracks 3 `target/` build files in git (pre-existing, same as other Wave 1 repos); they now contain stale `1.0-SNAPSHOT`/`own-frameworks` content on disk — cosmetic only, outside src/docs scope; flagged consistently in prior reviews.
- Jackson 2 (`com.fasterxml.jackson`) and web3j remain at current versions — explicitly deferred to Wave 4 `ext-sdk-hyperliquid` per plan.
- README is a one-line title with no coordinate/package refs; no doc update needed.

## Follow-up review

Not required unless the implementer makes further changes. Step may proceed to Wave 5 ecosystem verification.
