# REN-07 review — round 1

- Step: REN-07 (docs mechanical rename/prose sweep)
- Stage: docs
- Review round: 2 (re-review after fix cycle)
- Date: 2026-12-15
- Verdict: **APPROVED** (round 1 was CHANGES_REQUESTED — `RELEASING.md` miss; fixed and re-verified)

## Evidence inspected (produced independently by reviewer)

- `git status --porcelain` (217 entries): all docs moves staged as `R`/`RM` via `git mv` semantics (`docs/1.5.0/**` → `docs/2.0.0/**`, 99 files). No commits; HEAD unchanged at `295d4cd`. Scope matches: docs/, root README.md, expl/** md+env examples, .github issue templates, docker/** env examples, plus `?? orch/` (untracked builder mailbox, not repo content).
- `find docs -type f` → 99 files, all `.md`, all under `docs/2.0.0/`; `docs/1.5.0/` gone; no stale non-doc files survived the purge requirement (req. 8 satisfied trivially — tree was all markdown).
- Own greps:
  - `grep -rn 'Configurations' docs/ README.md expl/ docker/ .github/ RELEASING.md` → **empty**.
  - `grep -rn 'rb-config'` same scope → **empty**.
  - Boundary-aware grep for bare old env literals `(INFO_OUT_PUT|CORE_AUTO_START|IS_APP_ACTIVE|APP_NAME|APP_PORT|PERF_STATS_LOG_*|TOGGLE_TIME_HOURS|*_OUT_PUT)` over docs/, expl/, docker/, README, RELEASING.md, .github → only hits are POJO **field-name** table rows in `docs/2.0.0/components/Modules.md:14-20` — intentional per REN-03 precedent (field names unchanged) and implementer note (4). All docker/expl env examples carry new `MAIN_MODULE_*` / `DEBUGGING_MODULE_*` names; `FILE_LOGGING_*` compounds untouched. Correct.
  - `grep -rn 'docs/1\.5\.0'` outside `plan/` → `CHANGELOG.md:131` (documented historical exception), `docs/2.0.0/README.md:17` (documented provenance line), `orch/**` (untracked mailbox), and **`RELEASING.md:30` — NOT documented** (see finding).
  - Repo-wide `1.5.1-beta-01-SNAPSHOT` / `docs/1.5.0` grep over md/xml/yml → only CHANGELOG (exception), docs/2.0.0/README provenance (exception), expl/consumer-maven/pom.xml (FND-11 exception), orch/** (mailbox), and **RELEASING.md (missed)**.
- Internal link check: script-verified every relative `.md` link (and extension-less links) in `docs/2.0.0/**` resolves — zero broken. Inbound index links spot-checked: `arguments/README.md` rows 57-77, 119-120, 138 point at renamed `main/`/`debugging/`/`performance/` pages; `components/README.md:11` links `Modules.md`.
- Env-var page renames verified against REN-03 literal mapping: 7× `DEBUGGING_MODULE_*` (debugging/), `MAIN_MODULE_APP_NAME`/`CORE_AUTO_START`/`IS_APP_ACTIVE` in main/ + `network/APP_PORT.md`→`main/MAIN_MODULE_APP_PORT.md` (MainModule owner per §2 table), 2× `PERFORMANCE_MODULE_STATS_LOG_*` (performance/) = 13 pages, all with updated in-page `#` titles and `## Name` literals. Exact match to REN-03 renames.
- `CHANGELOG.md` and `expl/consumer-maven/pom.xml` confirmed unmodified in git status — correct exceptions (history / FND-11).
- No `core/src` changes attributable to this step; all `core/src` modifications predate REN-07 and were covered by ren-01..06 reviews.
- Build (run by reviewer): `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS**, Tests run: 594, Failures: 0, Errors: 0, Skipped: 0 (~21s).

## Findings

### Blocking — RESOLVED in round 2

1. **`RELEASING.md` missed by the sweep — dead link + stale current-version literals.** (Round-1 finding; fixed.)
   REN-07 `touches` includes "any md referencing docs/1.5.0 or old names" and §5 mandates "Update every `docs/1.5.0` reference repo-wide". `RELEASING.md` is a tracked, live ops doc that still contains:
   - line 30: `[docs/1.5.0/migration.md](docs/1.5.0/migration.md)` — now a **dead relative link** (tree moved to `docs/2.0.0/`);
   - lines 9-10, 67-68, 72, 102-104: `1.5.1-beta-01-SNAPSHOT` / `1.5.x` literals describing the artifact as the *current* version — factually stale after REN-05 bumped `core/pom.xml` to `2.0.0-beta-01-SNAPSHOT`.
   The implementer notes document every intentional exception (CHANGELOG, consumer-maven pom, plan/ dirs, `since 1.5.0` history tags) but never mention `RELEASING.md`, so this is an undocumented miss, not a judgment call. Required fix: update the `docs/1.5.0`→`docs/2.0.0` link and the current-version literals in `RELEASING.md` (keeping genuinely historical release-line discussion intact where applicable), and record the file in the implementer notes.

### Non-blocking observations

- `docs/2.0.0/components/Modules.md` retains old field-name literals (`CORE_AUTO_START`, `APP_PORT`, `PERF_STATS_LOG_*`, `*_OUT_PUT`) — verified these are Java POJO field names, intentionally preserved per REN-03 field-name precedent; correct.
- `docs/1.5.0` string survives only in the documented provenance sentence in `docs/2.0.0/README.md:17` and CHANGELOG history — both documented exceptions.
- `orch/` untracked mailbox directory present in worktree — infrastructure, not repo content; no action.

## Re-review (round 2) — evidence produced independently by reviewer

- `git diff RELEASING.md`: all edits are current-line literal swaps only — `1.5.1-beta-01-SNAPSHOT`→`2.0.0-beta-01-SNAPSHOT` (lines 9-10, 67-68, 72), release-line examples `1.5.1-beta-01`/`1.5.1`→`2.0.0-beta-01`/`2.0.0` (67-68), `1.5.x`→`2.0.x` (72), expected jar names `core-1.5.1-beta-01-SNAPSHOT-*.jar`→`core-2.0.0-beta-01-SNAPSHOT-*.jar` (102-104), and link `docs/1.5.0/migration.md`→`docs/2.0.0/migration.md` (30). Historical discussion (old `DP-3510-frameworks:core`/`core.*` artifacts, "not a release promise" caveats) correctly left intact — nothing historical was wrongly rewritten.
- `ls docs/2.0.0/migration.md` → exists; link target resolves.
- `grep -n '1\.5\|docs/1' RELEASING.md` → empty (exit 1).
- `git status --porcelain` delta vs round 1: only `M RELEASING.md` added (218 vs 217 entries); nothing else changed.
- Jar names in the doc match the artifact actually produced by the round-1 build (`core-2.0.0-beta-01-SNAPSHOT.jar` in `core/target/`).

## Final verdict

**APPROVED.** All acceptance criteria independently verified: docs tree moved via staged git-mv renames with zero commits, `Configurations`/`rb-config`/bare-old-env-literal greps clean (only documented field-name table rows remain), all internal doc links resolve, 13 env-var page renames match REN-03 exactly, documented exceptions (CHANGELOG, consumer-maven pom, `since 1.5.0` history tags, provenance line, plan/ dirs) confirmed, `mvn clean verify` green with 594 tests, and the single round-1 blocking finding (`RELEASING.md`) is fixed with no collateral changes. No further review pass required.
