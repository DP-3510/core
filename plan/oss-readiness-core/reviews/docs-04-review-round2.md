# docs-04 independent review round 2

- step: `docs-04` — Write strict-main file-logging documentation
- stage: docs
- review round: 2
- date: 2026-12-10
- reviewer: devin-reviewer (independent)

## Verdict

CHANGES_REQUESTED

The parsing/default corrections, signed-`int` boundary, rebuild no-op precedence, conditional shorthand in the three argument pages, and obsolete-label correction are accurate; links, scope, prior-document preservation, evidence chain, tests, and git hygiene re-checks are clean. Approval remains blocked by one exact-collision defect introduced in the fix-round wording: the public example still says a regular-file `<run>` forces the final active folder to become `<run>-2` without requiring `<run>-2` to be free. No implementation edit, commit, staging, push, or self-approval was performed by this reviewer.

## Evidence independently inspected or produced

- Approved requirements: `PLAN.md` step `docs-04`; `sections/docs-hygiene-style.md` DHS-DOCS-04A and exact file-logging lifecycle/collision requirements; round-1 verdict `reviews/docs-04-review.md`; current `STATUS.md`.
- Fix evidence: all files under `plan/oss-readiness-core/step-evidence/docs-04/fix-round-1/`, including before/after copies, hash inventories, `fix-round-1.patch`, citations, parsing probe, validation output, scope and preservation proofs.
- Fresh source inspection: `FileLoggingConfigurationsBuilder.java:26-70`, `Parse.java:151-155` and `:179-184`, `FileLoggingController.java:58-91`, `:109-165`, `:293-306`, and `BuildConfigurationsModulesCommand.java:20-39`, `:46-83` under the current migrated `io.github.dp3510.core` tree.
- Reviewer parsing probe compiled in `/tmp` against `core/target/classes`, exit 0: disabled `MIXED` was stored (`success=true mode=MIXED`); empty file name fell back to `core.log`; empty mode fell back to `ALL_IN_ONE`; invalid non-empty mode, slash-containing file name, and invalid non-empty boolean all failed even while disabled; an empty boolean fell back successfully.
- Reviewer collision probe through the compiled implementation, exit 0: collision indexes `1`/`02`/`2147483648`/very large digit strings were rejected, while `2` and `2147483647` were accepted. Allocation probes returned `<run>` when free, still `<run>` when only regular files `<run>-1` and `<run>-02` existed, `<run>-2` when only `<run>` existed, and `<run>-3` when both `<run>` and `<run>-2` existed.
- Reviewer-rerun targeted tests: `mvn -B -ntp -f core/pom.xml test -Dtest='FileLoggingIntegrationTest,FileLoggingRebuildIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false` exited 0 with `Tests run: 15, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`.
- Reviewer-rerun link check: `python3 plan/oss-readiness-core/step-evidence/docs-04/link-check.py` exited 0 with `LINK_CHECK_FILES=92`, `LINK_CHECK_TARGETS=181`, `LINK_CHECK_FAILURES=0`, `LINK_CHECK_OK`.
- Reviewer-rerun fix validation: `python3 plan/oss-readiness-core/step-evidence/docs-04/fix-round-1/fix-validation.py` exited 0 with `FIX_VALIDATION_OK`. The frozen original `static-validation.py` now fails exactly one disclosed stale needle (`canonical collision recognition`) and no other needle, consistent with `citations.md:31-34`.
- Coverage re-check: exactly ten builder-parsed file-logging variables, exactly ten pages, exactly ten unique index links, all resolving.

## Round-1 blocking-fix verification

| Round-1 blocker | Result |
| --- | --- |
| 1. Empty/default and disabled-master-switch parsing metadata | PASS — `FILE_LOGGING_ENABLED.md:17-19` now correctly says supplied values are still parsed, validated, and stored while disabled; `FILE_LOGGING_MODE.md:37-42` and `FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md:29-34` correctly distinguish missing/empty defaults from invalid non-empty values. This matches unconditional parsing in `FileLoggingConfigurationsBuilder.java:60-70`, empty-default behavior in `Parse.java:151-155` and `:179-184`, validation in `FileLoggingConfigurationsBuilder.java:32-54`, and my independent probe results. |
| 2. Exact regular-file/collision semantics | FAIL — the general correction at `components/FileLogging.md:110-113` is right as far as recovery and probe order go, but the example at `:113-114` remains overbroad; see blocking finding 1 below. |
| 3. Signed-`int` collision-index boundary | PASS — `components/FileLogging.md:104-106` now requires a digits-only, no-leading-zero integer of value at least `2` that is parseable as a Java signed `int`, and correctly states that values exceeding `2147483647` are not recognized. This matches `FileLoggingController.java:151-165`; my probe confirmed acceptance of `2147483647` and rejection of `2147483648`. |
| 4. Rebuild no-op precedence and conditional shorthand | PASS — `components/FileLogging.md:164-172` now states that the identical-settings guard runs before controller-state/lifecycle branches and that a missing or stopped controller is never restarted by an unchanged rebuild. `components/FileLogging.md:173-197` then correctly distinguishes in-place update, lifecycle restart, disabling, and failed replacement against `BuildConfigurationsModulesCommand.java:51-78`. The shorthand in `FILE_LOGGING_MODE.md:37-42`, `FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md:36-40`, and `FILE_LOGGING_BASE_DIRECTORY.md:35-39` is now conditioned on enabled/successful replacement startup and no longer claims that disabled/failed starts produce a new usable run folder. |
| 5. Unverified `legacy pre-1.5.0` label | PASS — the unverified versioned label is gone. `components/FileLogging.md:107-109` now says only the obsolete historical `running-<date>-<time>` folder format, and a fresh scan found zero `pre-1.5.0`/`legacy pre` remnants in the docs-04 files. |

## Links, hygiene, scope, and preservation

- Links: 181/181 Markdown targets resolve; no new missing link was introduced.
- Whitespace/scans: direct inspection of the five edited files found zero tabs, trailing whitespace, CR bytes, or missing final newlines. Fresh scans found zero private paths, ecosystem-private names, Windows/macOS/Linux platform claims, or secret-shaped content in those files. `git diff --check` exited 0.
- Scope: the live public tree still has exactly the same 106 inventoried paths; compared with the original docs-04 after state, exactly the five intended files changed, with zero additions, removals, or unexpected changes. `docs/1.5.0/arguments/README.md` is byte-unchanged by the fix round. No Java source, test source, POM/build input, Docker input, CI input, env-like file, downstream file, docs-05 coordinate sweep, or docs-06 framing edit occurred.
- Prior docs preservation: because exactly those five files differ from the round-1-reviewed 106-file public tree and all other live hashes match the original docs-04 after inventory, all prior approved docs-01/docs-02/docs-03 public files remain byte-preserved.
- Evidence consistency/immutability: the original evidence inventory validates 44/44; manual hash comparison validates all 3 original before-copy entries and all 12 original after-copy entries; the fix evidence inventory validates 27/27. For all five corrected files, fix-round `before/` copies hash-match the original docs-04 `after/` copies, and live files hash-match fix-round `after/` copies. The fix-round patch contains exactly the five expected file diffs. Original evidence files outside `fix-round-1/` retain pre-fix timestamps and the original after-chain is intact; no original evidence overwrite was found.
- Original-evidence caveat correctly disclosed: rerunning the frozen original static validator produces exactly the one expected stale-collision-needle failure caused by the approved signed-int correction; all other original needles still pass.

## Git boundary

- Branch remains `impr`; HEAD remains `c582cb1ffcea7b93abc83d92195cf5f7668a33a5` (`Added migration contract tests.`); `origin/main...HEAD` remains `0 8`; no `origin/impr` ref exists.
- Cached diff contains zero files. HEAD reflog still shows the `tests-01` commit as the newest commit; no docs-04 or fix-round commit exists.
- The visible uncommitted public documentation/hygiene changes are the expected cumulative docs-01/docs-02/docs-03/docs-04 worktree state; docs-01/docs-02/docs-03 are approved, while docs-04 remains under review. My review commands did not stage or commit anything.

## Blocking finding

### 1. The corrected regular-file example still states a false final collision outcome

`docs/1.5.0/components/FileLogging.md:110-114` correctly says that recovery ignores regular files and that allocation probes `<run>`, then `<run>-2`, then `<run>-3`. It then says:

> a regular file named `<run>` forces the active folder to become `<run>-2`

That final-outcome claim is not exact. It is true only when `<run>-2` is free. `FileLoggingController.java:293-306` continues probing while each complete candidate exists. My independent filesystem probe confirmed that with regular files at both `<run>` and `<run>-2`, allocation returns `<run>-3`, not `<run>-2`.

Because this step explicitly requires exact unique-collision behavior, the example must be rewritten as a probing consequence rather than an unconditional final result — for example, a regular-file `<run>` causes probing to continue at `<run>-2`, which becomes the active folder only if that exact candidate is free. The existing correct statement that `<run>-2` matters only when allocation reaches/probes that exact candidate should be retained.

## Non-blocking observations

1. `fix-round-1/README.md:15` literally says there were no edits outside the five documentation files and the evidence directory, although `STATUS.md` was also operationally updated as required. That operational update is transparently captured by `before/plan/STATUS.md` and the STATUS evidence log, so this is only an evidence-description wording mismatch, not a hidden-scope or immutability violation.
2. The auxiliary original `evidence-files.txt` self-inventory limitation noted in round 1 remains unchanged in immutable original evidence; the authoritative listed hashes still validate. No new inventory inconsistency beyond the expected self-referential manifest omission was found in fix-round evidence.

## Required changes

1. Correct the collision example at `docs/1.5.0/components/FileLogging.md:111-114` so it states the exact probed-candidate consequence and does not unconditionally promise `<run>-2` as the final active folder.
2. Record any further correction as additive fix-round evidence without overwriting original docs-04 or fix-round-1 evidence. Do not commit or stage.

## Next review pass

Required, narrow: verify the corrected collision sentence against the probe semantics, rerun the cheap link/static checks, confirm preservation/evidence immutability, and re-check the git boundary.
