# Critic verdict — baseline-refresh amendment

- initiative: `oss-readiness-core`
- lens: focused consistency review of the strict-main baseline-refresh amendment
- reviewed plan version: current `PLAN.md`, `sections/migration-architecture.md`, `sections/docs-hygiene-style.md`, `sections/verification-publication-steps.md`, and `research/strict-main-baseline-refresh.md` as of 2026-12-09
- review date: 2026-12-09

## Verdict: CHANGES_REQUESTED

The amendment correctly introduces `eed7931cc889afc706bab2466c0042e1226e16a6` as the refreshed strict-main baseline in the controlling baseline gate, generally treats the former file-logging correction commits as baseline content, preserves the fresh-fetch stop-and-reanalyze gate, keeps the env-template layout decision blocked before `impl-03`, and keeps final push separately approval-gated. However, the concrete inconsistencies below are approval-blocking because they contradict the refreshed baseline or the approved execution/publication controls.

## Findings ordered by severity

1. **Blocking — the strict-main test-file migration count still contradicts the refreshed 22-file baseline.**

   - Affected locations: `PLAN.md:335`; `sections/migration-architecture.md:124`, `sections/migration-architecture.md:127`, `sections/migration-architecture.md:383`, `sections/migration-architecture.md:482`, and `sections/migration-architecture.md:485`.
   - Evidence: the refreshed inventory requires 22 test files and 109 `@Test` annotations (`research/strict-main-baseline-refresh.md:31-39`), and the master plan already states that count at `PLAN.md:50` and acceptance `PLAN.md:338`. Independent read-only verification against local `origin/main` `eed7931cc889afc706bab2466c0042e1226e16a6` found 83 production Java files, 22 test Java files, and 109 `@Test` annotations. `core/src/test/java/core/tools/debugging/` contains three strict-main tests: `ExceptionDiagnosticsTest.java`, `FileLoggingIntegrationTest.java`, and `FileLoggingRebuildIntegrationTest.java`.
   - Inconsistency: the plan and migration section still say “21 moved strict-main test files” or “move all 21 strict test files”; the package table still has `core.tools.debugging` at `7/2` and the total at `83/21`; MA-01 acceptance still expects a test-tree count of `21`. This directly conflicts with the corrected 22-file baseline and can make the mechanical rename either omit `FileLoggingRebuildIntegrationTest.java` or fail its own count evidence.
   - Precise correction required: update every current strict-main test migration count to 22, change the `core.tools.debugging` row to `7/3`, change the table total to `83/22`, and align the MA-01/impl-04 outputs and acceptance commands with `find core/src/test/java/io/github/dp3510/core -name '*.java' | wc -l` reporting `22`. Keep a reanalysis conditional only for a future fetch that advances `origin/main` again, not as justification for the already-refreshed 21-file count.

2. **Blocking — active requirements still repeat the pre-correction colon-time file-logging behavior.**

   - Affected locations: `PLAN.md:76`; `sections/docs-hygiene-style.md:551` and `sections/docs-hygiene-style.md:863`.
   - Evidence: the amended plan elsewhere correctly makes `MIXED`, literal `<run>` active folders, date/index archive names, the partial-rebuild correction, and `FileLoggingRebuildIntegrationTest` strict-main facts (`PLAN.md:49`, `PLAN.md:245`, `PLAN.md:495-498`; `sections/docs-hygiene-style.md:85`, `sections/docs-hygiene-style.md:400-411`, `sections/docs-hygiene-style.md:808-810`). Read-only inspection of strict-main `FileLoggingController` confirms `RUN_FOLDER_NAME = "<run>"` and `RUN_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy.MM.dd")`; strict-main `docs/1.5.0/components/FileLogging.md:50-72` likewise says hours/minutes/seconds/end time are not embedded in folder names.
   - Inconsistency: `PLAN.md:76` still says strict-main run-folder time text contains colons and is not Windows-friendly; the EXPL content requirement still asks for a warning about colon-containing strict-main run-folder names; the platform-docs acceptance still requires colon-containing run-folder time text. Those are pre-correction claims that the same plan explicitly forbids at `PLAN.md:498` and `sections/docs-hygiene-style.md:810`/`865`.
   - Precise correction required: remove every colon-containing/run-folder-time requirement and replace it with source-inspected refreshed strict-main language: literal `<run>` and `<run>-N` active collision names, date-plus-index normal archive names, `!` interrupted archive names, and no embedded colon time. Any Windows/platform warning must be conditional on fresh source inspection and must not assert the stale colon-time behavior.

3. **Blocking — publication controls still contain the old false premise that strict `origin/main` tracks no `plan/` files.**

   - Affected locations: `sections/verification-publication-steps.md:1208` and `sections/verification-publication-steps.md:1247`.
   - Evidence: refreshed strict main tracks exactly one legacy plan path, `plan/2026-12-08-file-logging-post-usage-corrections.md` (`research/strict-main-baseline-refresh.md:38-39`, `research/strict-main-baseline-refresh.md:56`; `PLAN.md:52`). Read-only `git ls-tree` verification against `origin/main` returned exactly that one path. The amended master plan and the detailed hygiene step correctly require exact path-specific removal by default (`PLAN.md:320`, `PLAN.md:724`; `sections/docs-hygiene-style.md:370-379`; `sections/verification-publication-steps.md:120`, `sections/verification-publication-steps.md:135`, `sections/verification-publication-steps.md:1258`, `sections/verification-publication-steps.md:1275`).
   - Inconsistency: section 6.2 still says baseline `origin/main` tracks no `plan/` files, then says no `plan/` path may appear in any commit. That contradicts the required publication commit containing the exact deletion of the tracked legacy file and conflicts with the same section's staged-file guard that deliberately permits only `D plan/2026-12-08-file-logging-post-usage-corrections.md` at `sections/verification-publication-steps.md:1230-1235`.
   - Precise correction required: rewrite section 6.2 so the refreshed baseline tracks exactly that one legacy file; distinguish it from the untracked initiative `plan/` tree; and state that no initiative/local-only `plan/` path may be committed while the single approved legacy-file deletion, or an explicitly approved single-file sanitization deviation, is the only permitted `plan/` publication change.

4. **Blocking — the approved incremental-local-commit execution policy is contradicted by remaining no-commit assumptions.**

   - Affected locations: `PLAN.md:250`; `sections/verification-publication-steps.md:1199` and `sections/verification-publication-steps.md:1436` (with related stale cumulative-uncommitted assumptions at `sections/verification-publication-steps.md:1443`).
   - Evidence: the master plan already records that the user approved incremental local commits and makes them the canonical execution default (`PLAN.md:85`, `PLAN.md:682-699`, `PLAN.md:756`). The verification section likewise says the user approved incremental local commits, that they supplement rather than replace step evidence, and that the canonical commit table supersedes no-early-commit ordering (`sections/verification-publication-steps.md:1131-1151`, `sections/verification-publication-steps.md:1251`, `sections/verification-publication-steps.md:1498`). Final push remains separately approval-gated at `PLAN.md:685` and `PLAN.md:738`.
   - Inconsistency: the master step decomposition still says serialization is needed “because commits are not created during implementation”; publication constraints still say no commit is created during implementation because commits are final-publication actions only; rollback before publication still starts from the false premise that no commits exist during implementation. These statements conflict with the approved local-incremental-commit workflow and can make operators either skip required stage-scoped commits or apply the wrong rollback model.
   - Precise correction required: rephrase the serialization rationale so it does not depend on the absence of commits; replace the stale no-commit publication constraint with the approved stage-scoped local-commit constraint while preserving the separate final-push approval gate; and rewrite rollback guidance to distinguish uncommitted work, already-created local incremental commits, and post-push state, with any commit-altering corrective action requiring explicit orchestrator/user approval.

## Focused checks with no additional blocking inconsistency found

1. The controlling refreshed baseline hash is consistently `eed7931cc889afc706bab2466c0042e1226e16a6` in the master plan and section-level baseline gates, and B1 correctly stops for any different fresh `origin/main` value (`sections/verification-publication-steps.md:47-70`; `PLAN.md:268`). Read-only local verification showed the same current `origin/main` hash and tree identity to `e41b8d527ad4e0484263bd65b245affe0763140d`.
2. The former file-logging corrections are generally treated as baseline rather than feature-only exclusions (`PLAN.md:24`, `PLAN.md:49`; `sections/verification-publication-steps.md:35`, `sections/verification-publication-steps.md:102`, `sections/verification-publication-steps.md:152-164`), subject to the stale colon-time remnants in finding 2.
3. The env-template rename/layout decision remains a hard pre-`impl-03` stop rather than an implementer choice (`PLAN.md:164`, `PLAN.md:317`, `PLAN.md:765`; `sections/verification-publication-steps.md:658`, `sections/verification-publication-steps.md:1384`).
4. Final push remains separately approval-gated, with no default pull request and a stop if `origin/main` advances (`PLAN.md:680-685`, `PLAN.md:726-738`; `sections/verification-publication-steps.md:1281-1339`).

## Open questions and unverified assumptions

1. I did not run `git fetch`, mutate refs or the worktree, read `.env`/`*.env` contents, or inspect secrets. Read-only local git inspection showed `origin/main` as `eed7931cc889afc706bab2466c0042e1226e16a6` at review time; any later advancement remains covered by the fresh-fetch reanalysis gate.
2. `STATUS.md` still operationally records `impl-00` as blocked pending reanalysis. This review does not update it; after the plan correction is accepted, the orchestrator must explicitly requeue/reopen `impl-00` with fresh evidence and independent review.

## Re-review requirement

Another focused critique round is required after planner revision because the blocking defects above are exact textual/count corrections in the baseline, hygiene, documentation, and execution contracts.
