# Critic verdict — baseline-refresh amendment recheck

- initiative: `oss-readiness-core`
- lens: focused independent recheck of the four blockers from `reviews/baseline-refresh-amendment-review.md`
- reviewed plan version: current `PLAN.md`, `sections/migration-architecture.md`, `sections/docs-hygiene-style.md`, and `sections/verification-publication-steps.md` as of 2026-12-09
- review date: 2026-12-09

## Verdict: APPROVED

No concrete approval-blocking inconsistency remains in the four assigned blocker areas. The current master plan and three section files consistently use the refreshed 22-test-file strict-main baseline, describe the corrected `<run>`/date-index file-logging baseline without stale colon-time claims, distinguish the one tracked legacy plan file from local-only initiative plan artifacts while allowing only its exact deletion, and use the approved incremental-local-commit workflow while preserving the separate final-push approval gate.

## Findings ordered by severity

No blocking findings.

## Focused verification results

1. **22-test-file consistency — resolved.**

   - Current plan evidence: `PLAN.md:50` states 83 production Java files, 22 test Java files, and 109 `@Test` annotations; `PLAN.md:335-338` requires 22 moved strict-main test files and a test-tree count of 22. `sections/migration-architecture.md:24-29` states the same refreshed inventory, the package table now has `core.tools.debugging` at `7/3` and the total at `83/22` (`sections/migration-architecture.md:99-127`), the mechanical migration moves/rewrites 22 test files (`sections/migration-architecture.md:382-385`), and MA-01 expects 22 moved files plus a test count of 22 (`sections/migration-architecture.md:482-485`). `sections/verification-publication-steps.md:161-164` likewise expects 22 test files and 109 `@Test` annotations because `FileLoggingRebuildIntegrationTest` is baseline.
   - Repository evidence: read-only inspection of `eed7931cc889afc706bab2466c0042e1226e16a6` counted 83 production Java files, 22 test Java files, and 109 `@Test` annotations. `core/src/test/java/core/tools/debugging/` contains exactly `ExceptionDiagnosticsTest.java`, `FileLoggingIntegrationTest.java`, and `FileLoggingRebuildIntegrationTest.java`.
   - Focused scan result: no remaining `21` occurrence in the reviewed master plan or section files denotes the stale test-file count; remaining `21` references are Java 21 or the 21-step execution count.

2. **Corrected `<run>`/date-index file-logging baseline — resolved.**

   - Current plan evidence: `PLAN.md:49` and `PLAN.md:76` now treat `MIXED`, literal `<run>` active folders, and date-index archive/recovered names as refreshed strict-main facts; `PLAN.md:245`, `PLAN.md:495-498`, and `PLAN.md:533` carry the same requirement into documentation acceptance. `sections/docs-hygiene-style.md:85`, `sections/docs-hygiene-style.md:400-411`, `sections/docs-hygiene-style.md:549-551`, `sections/docs-hygiene-style.md:807-810`, and `sections/docs-hygiene-style.md:860-865` consistently require literal `<run>`/date-index behavior after fresh source inspection. `sections/verification-publication-steps.md:152-164` treats `MODE_MIXED` and `FileLoggingRebuildIntegrationTest` as corrected-baseline markers.
   - Repository evidence: read-only inspection of strict-main `core/src/main/java/core/tools/debugging/FileLoggingController.java` at the refreshed baseline shows `RUN_FOLDER_NAME = "<run>"` and `RUN_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy.MM.dd")`; strict-main `docs/1.5.0/components/FileLogging.md` states that hours/minutes/seconds/end time are not embedded in folder names and documents date/index archive names plus leading-`!` recovered names.
   - Focused scan result: `PLAN.md` and all three section files contain no matches for the stale colon-time claim patterns checked (`colon`, run-folder time text, Windows-friendly time text, `yyyy.MM.dd.HH`, or `HH.mm` style folder-time claims).

3. **Exact legacy plan deletion and publication controls — resolved.**

   - Current plan evidence: `PLAN.md:52` states that strict main tracks exactly one legacy plan path; `PLAN.md:163`, `PLAN.md:320`, and `PLAN.md:743` require exact path-specific deletion of only `plan/2026-12-08-file-logging-post-usage-corrections.md` in the hygiene commit. The staging guards in `PLAN.md:701-727` require an empty staged `plan/` surface for non-hygiene commits and exactly the single `D` entry for the hygiene commit.
   - Section evidence: `sections/docs-hygiene-style.md:370-378` and `sections/docs-hygiene-style.md:683` state the same exact deletion policy, with sanitization only as an explicit maintainer-approved deviation. `sections/verification-publication-steps.md:120-135` establishes the baseline expectation and post-removal index expectation; `sections/verification-publication-steps.md:1208-1215` correctly says the refreshed baseline tracks exactly that one legacy path; `sections/verification-publication-steps.md:1234-1252` implements the non-hygiene/hygiene staged-file guards; `sections/verification-publication-steps.md:1276-1278`, `sections/verification-publication-steps.md:1294`, and `sections/verification-publication-steps.md:1507` repeat the same single permitted deletion.
   - Repository evidence: read-only tree inspection of `eed7931cc889afc706bab2466c0042e1226e16a6` returned exactly one tracked path under `plan/`: `plan/2026-12-08-file-logging-post-usage-corrections.md`.
   - Focused scan result: the old false premise that strict `origin/main` tracks no `plan/` files no longer appears in the reviewed master plan or section files.

4. **Incremental-commit workflow with final-push gate — resolved.**

   - Current plan evidence: `PLAN.md:85-87` and `PLAN.md:250` now treat approved incremental local commits as part of serialized execution while preserving step-scoped evidence. `PLAN.md:680-699` defines the canonical stage-scoped local-commit sequence, states that commits are not permission to push, requires escalation for mixed/failed sequencing, and keeps user-level style-guide edits outside repository commits. `PLAN.md:745-757` makes the pre-push checks conditional on explicit final approval and permits `git push -u origin impr` only after that approval. `PLAN.md:775` confirms incremental local commits plus a separately approval-gated final push.
   - Section evidence: `sections/verification-publication-steps.md:1197-1204` states the same publication constraints; `sections/verification-publication-steps.md:1268-1299` provides the canonical incremental commit table and escalation path; `sections/verification-publication-steps.md:1300-1358` keeps push at the end after verification, review, privacy-decision evidence, and explicit approval; `sections/verification-publication-steps.md:1447-1470` separates rollback before a commit, after an approved local commit but before push, and after push; `sections/verification-publication-steps.md:1517` restates the same final-push gate.
   - Focused scan result: the reviewed master plan and section files contain no remaining claims that commits are not created during implementation, that no commits exist before publication, or that commits are final-publication-only actions.

## Open questions and unverified assumptions

1. This was a focused recheck only of the four assigned blockers, not a fresh full-plan critique outside that lens.
2. I did not fetch, mutate refs or the worktree, read `.env`/`*.env` contents, inspect secrets, implement code, or perform any publication action. The local `origin/main` ref equaled `eed7931cc889afc706bab2466c0042e1226e16a6` during read-only inspection; any later advancement remains covered by the plan's fresh-fetch reanalysis gate.
3. `STATUS.md` was intentionally not updated because this assignment permitted exactly one review-file write.

## Re-review requirement

No further critique round is required for the four assigned blockers. The plan may proceed through the orchestrator's normal approval/execution gates, including the existing requirement to revalidate any future `origin/main` advancement before retrying implementation.
