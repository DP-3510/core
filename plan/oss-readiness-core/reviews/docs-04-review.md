# docs-04 independent review

- step: `docs-04` — Write strict-main file-logging documentation
- stage: docs
- review round: 1
- date: 2026-12-10
- reviewer: devin-reviewer (independent)

## Verdict

CHANGES_REQUESTED

The ten required pages exist, all 178 checked Markdown targets resolve, the main rebuild/lifecycle structure is largely accurate, the targeted 15/15 file-logging tests pass, prior docs are preserved, and I found no commit or staging. Approval is nevertheless blocked by false exact-behavior statements in the new argument pages and by collision/rebuild edge wording in `components/FileLogging.md`. These are precisely the areas this step was required to document exactly. No implementation edit, commit, staging, push, or self-approval was performed by this reviewer.

## Evidence independently inspected or produced

- Approved requirements: `PLAN.md` step `docs-04`; `sections/docs-hygiene-style.md` DHS-DOCS-04A and platform/file-logging requirements; reviewer role; current `STATUS.md`.
- Implementation evidence: all files under `plan/oss-readiness-core/step-evidence/docs-04/`, including `step.diff`, before/after copies and manifests, `coverage-matrix.md`, `behavior-claims-matrix.md`, `source-inspection.md`, `source-excerpts.txt`, `acceptance-matrix.md`, link/static validation, preservation proof, porcelain evidence, and test log.
- Fresh source inspection: `FileLoggingController.java`, `FileLogSink.java`, `FileLoggingConfigurations.java`, `FileLoggingConfigurationsBuilder.java`, `BuildConfigurationsModulesCommand.java`, `ModuleBuilderController.java`, `ModuleManager.java`, `ProcessingResult.java`, `LogOutput.java`, `Output.java`, `Parse.java`, `CoreStarter.java`, `FileLoggingIntegrationTest.java`, and `FileLoggingRebuildIntegrationTest.java` under the current migrated `io.github.dp3510.core` tree.
- Reviewer-rerun link check: `python3 plan/oss-readiness-core/step-evidence/docs-04/link-check.py` exited 0 with `LINK_CHECK_FILES=92`, `LINK_CHECK_TARGETS=178`, `LINK_CHECK_FAILURES=0`, `LINK_CHECK_OK`.
- Reviewer-rerun coverage check: exactly the ten variables parsed in `FileLoggingConfigurationsBuilder.java:60-70` correspond one-to-one to exactly ten pages; the index has exactly ten file-logging link targets, each once.
- Reviewer-rerun targeted tests: `mvn -B -ntp -f core/pom.xml test -Dtest='FileLoggingIntegrationTest,FileLoggingRebuildIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false` exited 0 with `Tests run: 15, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`.
- Reviewer parsing probe through `jshell --class-path core/target/classes`: with `FILE_LOGGING_ENABLED=false` and explicit `FILE_LOGGING_MODE=MIXED`, the builder returned `DISABLED_MIXED_SUCCESS=true MODE=MIXED`; with an explicitly empty `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`, it returned `EMPTY_NAME_SUCCESS=true NAME=core.log`.
- Reviewer hygiene checks: `git diff --check` on the owned files exited 0; direct inspection of the twelve live docs-04 files found zero tabs, trailing whitespace, CR bytes, or missing final newlines. Safe scans found no private paths, ecosystem-private names, secret values, or Windows/macOS/Linux/platform-support claims in the new/changed docs-04 files.
- Evidence consistency checks: all 106 entries in `after-public-tree.sha256` hash-match the live public tree; all 12 after-evidence copies hash-match live files; `sha256sum --check evidence-files-manifest.sha256` validated 44/44 listed evidence files; the before/after public-tree hash comparison really is exactly two owned modified files plus ten added pages with zero removals or unexpected changes. Spot comparison against docs-01/docs-02 after evidence and docs-03 fix-round after evidence confirmed prior approved files are preserved.
- Git boundary at review time: branch `impr`, HEAD `c582cb1ffcea7b93abc83d92195cf5f7668a33a5`, `origin/main...HEAD` = `0 8`, zero staged files, no `origin/impr` ref, and no post-`tests-01` HEAD reflog entry.

## Confirmed accurate or satisfied areas

1. Exactly ten needed argument pages exist and cover exactly the ten parsed variables; no eleventh or missing page was found. Every index link resolves.
2. Documented defaults in the index and page `Default` fields match `FileLoggingConfigurations.java:26-40` and builder parsing: enabled `false`, base `not-set`, mode `ALL_IN_ONE`, combined name `core.log`, INFO `false`, the other five status toggles `true`.
3. The three modes, uppercasing, per-status gates, statusless routing, MIXED duplicate suppression, lazy UTF-8 append/flush writers, console-color stripping, command-output exclusion, literal `<run>` active folder, date-index normal archive names, `!` recovered names, shared normal/abnormal index sequence, cross-midnight start-date behavior, legacy `running-...` non-recovery, and both-builder/partial-rebuild ordering are mostly documented accurately against fresh source.
4. The central rebuild ordering is correct in the main document: previous configuration snapshot, both builders unconditionally, immediate per-module installation, `restartFileLoggingIfNeeded` before aggregate reporting, and aggregate failure determined by builder results rather than restart failure (`BuildConfigurationsModulesCommand.java:20-39`; `ModuleBuilderController.java:39-130`).
5. Disabled replacement behavior is correct: a disabled configuration is a successful no-op start (`FileLoggingController.java:63-64`), so the non-running replacement is installed after the prior active folder is stopped/archived.
6. Failed replacement behavior is mostly correct: the replacement is not installed on start failure, the previous reference is retained, and the unchanged-settings guard explains why an unchanged rebuild does not retry (`BuildConfigurationsModulesCommand.java:53-78`).
7. No docs-05 coordinate/package sweep, docs-06 migration/platform/release framing, Java/POM/test/CI/env edit, downstream edit, or secret exposure was found in the docs-04 delta.

## Blocking findings

### 1. Argument-page env parsing/requirement metadata is false for empty and disabled-mode inputs

`docs/1.5.0/arguments/file-logging/FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md:29-30` says the value “must be non-empty” and otherwise the build fails. That is not the implemented contract. `FileLoggingConfigurationsBuilder.java:63` parses it through `Environment.parseString(..., "core.log")`, and `Parse.java:151-155` uses the default when the variable is missing **or empty**. Validation at `FileLoggingConfigurationsBuilder.java:45-54` therefore never rejects an explicitly empty environment value. My independent probe confirmed `EMPTY_NAME_SUCCESS=true NAME=core.log`. The page must say that missing/empty falls back to `core.log`, while a non-empty value containing `/` or `\` or equal to `.`/`..` fails validation.

`docs/1.5.0/arguments/file-logging/FILE_LOGGING_MODE.md:37` similarly says “Any other value fails” without the empty-value default distinction. Empty is not validated as a mode; it falls back to `ALL_IN_ONE` through `FileLoggingConfigurationsBuilder.java:62` and `Parse.java:151-155`. This should be qualified as an invalid non-empty value.

`docs/1.5.0/arguments/file-logging/FILE_LOGGING_ENABLED.md:17-18` says that when the master switch is `false`, “all other file-logging variables use defaults and are not required.” Only the requiredness half is correct. `FileLoggingConfigurationsBuilder.java:60-70` parses all ten variables regardless of `FILE_LOGGING_ENABLED`; supplied non-default values are validated and stored even when file logging is disabled. My independent probe confirmed `DISABLED_MIXED_SUCCESS=true MODE=MIXED`. Invalid non-empty mode/file-name/boolean values can therefore still fail the build while logging is disabled. The page must not claim that disablement forces all other variables to defaults.

These are direct violations of the requirement that each page metadata match actual env parsing/defaults/requirements.

### 2. The regular-file collision statement is overbroad and false for the exact edge cases being documented

`docs/1.5.0/components/FileLogging.md:104-109` says that a regular file “with such a name” is left in place and “simply forces the collision fallback for the new active folder.” That is not exact:

- Recovery skips non-directories at `FileLoggingController.java:117-122`.
- Active-name recognition is separate from allocation at `FileLoggingController.java:135-165` and `FileLoggingController.java:293-306`.
- Allocation always tries `<run>` first, then `<run>-2`, then `<run>-3`. Consequently a regular file named `<run>-1` or `<run>-02` never forces anything because those names are never candidates. Even a regular file named canonical `<run>-2` does not force a fallback when `<run>` itself is free; it matters only if allocation reaches that exact candidate.

The correct statement is that non-directories are ignored by recovery, remain in place, and block allocation only when their exact path is the candidate currently being probed. The existing integration test proves only the narrower regular-file-`<run>` case (`FileLoggingIntegrationTest.java:247-269`), not the broad statement currently written.

### 3. “Exactly” canonical collision recognition omits the signed-`int` range limit

`docs/1.5.0/components/FileLogging.md:104-105` defines recognized names as exactly `<run>` or `<run>-N` where `N` is any digits-only integer of value 2 or greater without leading zeros. Implementation instead uses `Integer.parseInt` and rejects `NumberFormatException` (`FileLoggingController.java:159-164`). Thus a digits-only no-leading-zero name such as `<run>-2147483648` is not recognized even though it satisfies the documented mathematical description. `source-inspection.md:40` and behavior-matrix row 22 repeat the same overbroad “exactly” claim.

Because the step explicitly required exact collision semantics including edge cases, the public text must either state the Java signed-integer range accepted by the implementation (`2` through `2147483647`) or avoid claiming mathematically exact coverage for every digit string.

### 4. Replacement-branch wording does not state the unchanged-settings guard’s precedence and is not exact for missing/non-running controllers

The implementation evaluates the identical-settings no-op before every controller state or lifecycle branch (`BuildConfigurationsModulesCommand.java:51-68`). Therefore a missing/non-running controller does **not** by itself cause a restart when the rebuilt configuration is identical; the method returns at lines 53-54. The public bullet at `docs/1.5.0/components/FileLogging.md:169-173` lists “a missing/non-running controller” as if it were an independent sufficient lifecycle-restart condition. That overlaps and conflicts with the unchanged-settings bullet at `:161-163` and is not the exact branch logic. The later no-retry paragraph partially hints at this precedence, but the branch contract itself must state that replacement decisions after the no-op guard occur only when settings differ (or the defensive previous-module guard prevents comparison), with in-place update chosen only when its additional active/running/lifecycle/enabled conditions hold.

Related shorthand in the argument pages is also unconditional and inaccurate at the edges: `FILE_LOGGING_MODE.md:37-38`, `FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md:35-36`, and `FILE_LOGGING_BASE_DIRECTORY.md:35-36` say changing the variable restarts file logging in a new run folder/location. When file logging is disabled the replacement start is a no-op and no new run folder is created; when replacement startup fails no new run folder is usable either. These statements should be conditioned or linked to the exact rebuild branch behavior rather than stated absolutely.

### 5. The “legacy pre-1.5.0” label is an unverified migration/version claim

`docs/1.5.0/components/FileLogging.md:106` calls `running-<date>-<time>` folders “legacy pre-1.5.0” folders. I verified in git history that the old `running-` format existed in commit `6dca890` and was replaced in `18966c1`, but both are inside the current unreleased 1.5.0 development history; the current `CHANGELOG.md` introduces file logging itself under `[1.5.0] - Unreleased`. I found no evidence in the step artifacts proving a released pre-1.5.0 file-logging line or justifying the versioned label. Since this step must not add false or unverified migration claims, either remove the `pre-1.5.0` qualifier (the behavioral fact that such folders are not recovered is sufficient and test-backed) or provide authoritative evidence for the label.

## Non-blocking observations

1. `source-inspection.md:44` says non-canonical archive names are ignored for allocation “but still block a colliding candidate through the existence loop.” As written this is logically impossible for the cited one-digit/over-padded forms because generated candidates are always canonical (`01`, `02`, ..., `10`, `100`). A non-canonical archive-shaped name cannot become a generated candidate. This false evidentiary sentence does not appear in the public page and did not affect the main acceptance result, but it should not be repeated in fix-round evidence.
2. `acceptance-matrix.md:20` cites `git-verification.txt` for “no reflog entries in window,” but that file contains no reflog data. I independently verified the relevant HEAD/reflog boundary instead; this is an evidence-description mismatch, not evidence of a forbidden commit.
3. The auxiliary `evidence-files.txt` inventory omits itself and `evidence-files-manifest.sha256` (46 actual files versus 44 listed). The authoritative hash manifest validates every file it lists; this is the same self-inventory limitation previously observed in the initiative and is non-blocking.
4. The docs correctly avoid Windows/macOS/Linux/platform-support claims. I did not require symlink/dangling-symlink filesystem semantics to be documented in this step; the current text should nevertheless avoid broadening “exists” beyond the implementation’s `Files.exists` semantics in future edits.
5. Broad old coordinate/package references elsewhere in the repository are explicitly reserved for docs-05/docs-06 and were not treated as docs-04 regressions.

## Required changes

1. Correct the empty/default and disabled-master-switch parsing statements in the argument pages identified in blocking finding 1.
2. Rewrite the regular-file/collision edge sentence so it exactly distinguishes recovery recognition from candidate probing, as required by blocking finding 2.
3. Qualify canonical collision-index recognition by the implementation’s signed-`int` parse range or remove the overbroad “exactly” mathematical claim.
4. Rewrite the rebuild branch description to state the unchanged-settings guard precedence exactly, and make the lifecycle-change shorthand in the three affected argument pages conditional on enabled/successful restart behavior.
5. Remove or substantiate the unverified `legacy pre-1.5.0` label.
6. Record fix-round evidence without overwriting original docs-04 evidence, and do not repeat the non-canonical-archive collision falsehood or unsupported reflog-evidence claim.

## Next review pass

Required. Re-review may be narrow: verify the five blocking correction groups, rerun the cheap link/static checks, confirm preservation/git hygiene, and inspect the fix-round evidence chain. A full Maven rebuild is not necessary unless the fix round changes source or build inputs.
