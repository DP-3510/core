# docs-04 independent review round 3

- step: `docs-04` — Write strict-main file-logging documentation
- stage: docs
- review round: 3
- date: 2026-12-10
- reviewer: devin-reviewer (independent)

## Verdict

APPROVED

The round-2 collision blocker is fixed exactly, and I found no regression in the five round-1 correction groups, ten-page coverage, links, rebuild/mode facts, scope, evidence immutability, or git hygiene. No implementation edit, commit, staging, push, or self-approval was performed by this reviewer.

## Round-2 blocking-fix verification

PASS — `docs/1.5.0/components/FileLogging.md:110-117` now states the exact probed-candidate semantics: allocation probes the complete candidates in order (`<run>`, `<run>-2`, `<run>-3`, and so on), occupancy is file/directory-neutral, the first free candidate wins, `<run>-2` is the outcome only when that exact candidate is free, and `<run>-3` results when both `<run>` and `<run>-2` exist. The false unconditional wording "forces the active folder to become `<run>-2`" is absent.

This matches `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java:293-306`. My isolated allocation probe of `fetchUniquePath`, bypassing recovery so allocation itself was tested, produced `<run>-3` whether the occupants at `<run>` plus `<run>-2` were regular files or directories, `<run>-2` when only `<run>` existed, and `<run>` when only `<run>-2` or non-canonical `<run>-1`/`<run>-02` files existed. My end-to-end regular-file startup probe also produced `<run>-3` when the first two candidates were occupied.

## Regression verification of the five round-1 findings

| Round-1 blocker | Result |
| --- | --- |
| 1. Empty/default and disabled-master-switch parsing metadata | PASS — `FILE_LOGGING_ENABLED.md:17-19`, `FILE_LOGGING_MODE.md:37-42`, and `FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md:29-34` still state the correct missing/empty defaults and disabled-mode validation. This matches `FileLoggingConfigurationsBuilder.java:32-54` and `:60-70` plus `Parse.java:151-155` and `:179-184`. My compiled probe confirmed disabled `MIXED` is stored, empty name/mode fall back to `core.log`/`ALL_IN_ONE`, and invalid non-empty mode/name/boolean values fail while disabled. |
| 2. Exact regular-file/collision semantics | PASS — the final wording is narrower and exact, as above. Recovery still correctly skips non-directories (`FileLoggingController.java:117-122`) and allocation is exact-candidate probing (`:293-306`). |
| 3. Signed-`int` collision-index boundary | PASS — `FileLogging.md:104-106` keeps the Java signed-`int` qualification and `2147483647` overflow boundary, matching `FileLoggingController.java:151-165`. My recognition probe accepted `<run>-2147483647` and rejected `<run>-2147483648` and larger digit strings. |
| 4. Rebuild no-op precedence and conditional shorthand | PASS — `FileLogging.md:167-205` keeps the identical-settings guard before controller-state/lifecycle branches and exactly distinguishes unchanged, in-place, lifecycle-restart, disabling, and failed-replacement behavior, matching `BuildConfigurationsModulesCommand.java:51-78`. The shorthand in the mode/name/base argument pages remains conditional on enabled and successful replacement startup. |
| 5. Unverified `legacy pre-1.5.0` label | PASS — the unverified label remains absent; `FileLogging.md:107-109` uses only obsolete-historical wording. A fresh scan found zero `pre-1.5.0`/`legacy pre` remnants in the docs-04 files. |

## Ten pages, links, rebuild facts, and mode facts

- Exactly ten builder-parsed `FILE_LOGGING_*` variables correspond one-to-one to exactly ten pages; the index has exactly ten unique file-logging links, all resolving.
- Reviewer-rerun link check: `python3 plan/oss-readiness-core/step-evidence/docs-04/link-check.py` exited 0 with `LINK_CHECK_FILES=92`, `LINK_CHECK_TARGETS=181`, `LINK_CHECK_FAILURES=0`, `LINK_CHECK_OK`.
- The mode documentation remains accurate against `FileLoggingConfigurationsBuilder.java:85-92`, `FileLogSink.java:72-87` and `:109-156`, `ProcessingResult.java:225-255`, and `LogOutput.java:58-95`: three modes, uppercase validation/storage, per-status gates, statusless routing, `MIXED` duplicate suppression, lazy UTF-8 append/flush writers, color stripping, and console-only command output.
- The rebuild documentation remains accurate against `BuildConfigurationsModulesCommand.java:20-39` and `:46-83` plus `ModuleBuilderController.java:39-78` and `:89-130`: both builders run, successful modules install immediately, restart logic runs before aggregate reporting, partial-rebuild application occurs, and builder results alone govern the aggregate report.
- Reviewer-rerun canonical build `mvn -B -ntp -f core/pom.xml clean verify` exited 0 with `Compiling 83 source files`, `Compiling 24 source files`, `Tests run: 115, Failures: 0, Errors: 0, Skipped: 0`, and `BUILD SUCCESS`; this included 10/10 `FileLoggingIntegrationTest` and 5/5 `FileLoggingRebuildIntegrationTest` tests passing.

## Scope, preservation, and evidence immutability

- The fix-round-2 public-tree delta from the fix-round-1 after state is exactly one file, `docs/1.5.0/components/FileLogging.md`, with zero additions or removals. The cumulative delta from the original docs-04 after state remains exactly the five intended correction files. The live tree hash-matches the fix-round-2 106-path inventory with zero differences.
- Because only those docs-04 correction files differ from the original docs-04 after inventory, all other approved docs-01/docs-02/docs-03 public files remain byte-preserved.
- Evidence-chain validation passed: original manifest 44/44, fix-round-1 manifest 27/27, and fix-round-2 manifest 18/18. The original-after to fix-round-1-before copies, fix-round-1-after to fix-round-2-before copy, and fix-round-2-after to live file all hash-match as expected. Original evidence remains intact and fix evidence is additive.
- No Java source, test source, POM/build input, Docker input, env-like file, downstream file, docs-05 coordinate sweep, or docs-06 framing edit occurred in the docs-04 fix scope. Direct whitespace/private-path/ecosystem/platform scans over the twelve docs-04 files found zero issues; the broader public safe scan found zero private-path matches; `git diff --check` exited 0.

## Git boundary

- Branch remains `impr`; HEAD remains `c582cb1ffcea7b93abc83d92195cf5f7668a33a5` (`Added migration contract tests.`); `origin/main...HEAD` remains `0 8`; no `origin/impr` ref exists.
- Cached diff contains zero files. The newest HEAD reflog entry is still the `tests-01` commit; no docs-04 or fix-round commit exists. My review commands did not stage or commit anything.

## Non-blocking observations

1. The frozen original `static-validation.py` still fails exactly its disclosed stale signed-int collision needle, and the frozen fix-round-1 validator now fails exactly its superseded literal `allocation always probes` needle because round 2 correctly replaced that phrase with the exact ordered-candidate wording. These are immutable exact-text validation artifacts, not semantic regressions; `fix2-validation.py` exits 0 with `FIX2_VALIDATION_OK`.
2. The stored probe sources are named `parsing-probe.java`/`collision-probe.java` while their public classes are `probe`/`probe2`, so they require renaming before direct `javac` compilation. This does not affect the validated evidence chain or the independent probes rerun for this review.

## Required changes

None.

## Next review pass

Not required. The step is approved as implemented.
