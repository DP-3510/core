# PUB-01 review — core publication

- Step: PUB-01 (core publication, post-fact review of pushed branch `2.0.0-beta-01`)
- Stage: implementation / publication
- Review round: 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected (independently produced unless noted)

- `git log --oneline 295d4cd..HEAD` → exactly 5 commits: `35b245b` Relicensed under MIT License. / `4d3e154` Implemented the 2.0.0 module-oriented core rewrite. / `e443ef8` Rewrote docs for 2.0.0. / `e295a03` Updated tests for 2.0.0. / `0458bb9` Migrated expl examples to the 2.0.0 module APIs.
- `git status --short` → clean except untracked `orch/` (builder mailbox, intentionally never committed); `git status --ignored` shows `plan/` ignored, `target/`/`.m2/` ignored, no hidden source files.
- `git ls-files | grep -c "^plan/\|^orch/"` → 0.
- `git rev-parse HEAD origin/2.0.0-beta-01` → both `0458bb90506d8c24136c22d3c0f675c37367bd82` (single push, HEAD == origin).
- `git show 35b245b --stat` + full diff → ONLY: `LICENSE` (Apache 2.0 full text → MIT full text, 21 lines), `core/pom.xml` `<licenses>` hunk only (name + url), `README.md` single license line (`Apache License, Version 2.0` → `MIT License`). No stray hunks; pom `<version>` correctly deferred to `4d3e154` (`1.5.1-beta-01-SNAPSHOT` → `2.0.0-beta-01-SNAPSHOT`, confirmed in that diff).
- Per-commit file distribution:
  - `4d3e154`: 308 files — 300 under `core/` (all `core/src/main`, zero `src/test`), 4 `docker/`, 3 `.github/`, `CHANGELOG.md`, `core/pom.xml` version bump. Rename detection preserved (e.g. `ModuleBuilderController` → `ModuleBuilderControllerModule`).
  - `e443ef8`: 214 files — all under `docs/` plus `README.md`, `RELEASING.md`, `STYLE_GUIDE.md`; 84 rename detections `docs/{1.5.0 => 2.0.0}/...`; `git ls-files | grep docs/1.5.0` → 0 (old docs fully removed). README/RELEASING/STYLE_GUIDE hunks are version/link/command-name updates consistent with the docs commit scope.
  - `e295a03`: 121 files, all `core/src/test/**`, zero `src/main`.
  - `0458bb9`: 14 files, all under `expl/`.
- Merge-deviation adjudication: `git diff 4d3e154..HEAD -- core/src/main` → empty (0 lines), so the merged implementation commit contains the complete final main tree and later commits cannot regress it. Atomicity claim substantiated: `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` imports ~20 concrete `io.github.dp3510.core.execution.*` classes plus network/perf modules — intermediate per-step trees are not reconstructable and any commit with final main files requires essentially all of `src/main`. Spec §4.2 per-commit build policy explicitly sanctions merging over broken intermediate states and recording the deviation; STATUS.md deviation log (2026-12-15 PUB-01 implementer notes) records cause, result, and per-commit gates. Deviation is defensible and properly documented.
- CHANGELOG `[2.0.0-beta-01] - Unreleased` spot-checks: `docs/2.0.0/migration.md` exists; commands `$ rb-modules`, `$ log-sessions`, `$ log-audit`, `$ exe-stats` exist in `core/src/main` (`CommandSetterModule`, `LogSessionsCommand`, `LogsAuditCommand`, `ExecutionStatsCommand`); `modules_secrets_management` package exists; `DEBUGGING_MODULE_*`/`MAIN_MODULE_*`/`PERFORMANCE_MODULE_STATS_LOG_*` env prefixes referenced by builders; license-change line present. Claims accurate.
- Reviewer-produced gate: `mvn -B -ntp -f core/pom.xml -DskipTests clean compile` → BUILD SUCCESS, 311 source files compiled, ~5s (reproduces implementer's per-commit compile claim on HEAD).
- Reused (not re-run): implementer's full `clean verify` 953/0, release-shape verify 953/0 + 3 artifacts + `core-version.properties=2.0.0-beta-01-SNAPSHOT`, `clean install` — recorded in STATUS.md evidence log 2026-12-15 PUB-01 entries; release-shape artifacts consistent with pom version `2.0.0-beta-01-SNAPSHOT` now on disk.
- Stale-license sweep: remaining "Apache" hits are Maven namespace URIs/plugin groupIds and the intentional CHANGELOG re-license note; `NOTICE` has no license clause needing update; README license section correct.

## Findings

Blocking: none.

Non-blocking observations:

1. `4d3e154` commit message cites "EXE-01..18" while spec §4.2 item 4 lists "EXE-01..17"; `reviews/exe-18-review.md` exists so the range is plausibly correct — cosmetic only.
2. `e443ef8` bundles `README.md`/`RELEASING.md`/`STYLE_GUIDE.md` alongside `docs/` — within spec commit-9 "docs" scope; license-related README hunk correctly stayed in `35b245b`.
3. Full `clean verify` (953 tests) not re-run by reviewer — compile gate reproduced; test evidence reused from implementer's recorded run on the same HEAD.

## Recommendation

Approve PUB-01. Publication state is consistent with spec §4.1/§4.2/§4.4: version-named branch from `dev` HEAD `295d4cd`, single push, HEAD == origin, compile-green tree, documented deviation per OQ-VER-2 policy. Unblocks SDK-09/PUB-02 (core snapshot `2.0.0-beta-01-SNAPSHOT` installed).
