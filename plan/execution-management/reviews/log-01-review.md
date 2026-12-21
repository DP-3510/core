# LOG-01 review — Shared LogSessionDirectoryNaming rules helper

- Step: LOG-01 (implementation, sections/10-log-session-restructure.md §3.3, Step LOG-01 block)
- Review round: 1 (fresh independent review; previous reviewer crashed mid-review)
- Date: 2026-12-15
- Reviewer evidence: own inspection + own `mvn -B -ntp -f core/pom.xml clean verify` run

## Verdict: APPROVED

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/tools/debugging/LogSessionDirectoryNaming.java` (259 lines, new, untracked)
- `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingControllerModule.java` (delegation diff vs `git show :<path>` index version and vs `HEAD:.../FileLoggingController.java`)
- `core/src/main/java/io/github/dp3510/core/tools/debugging/audit/LogAuditTargetResolverModule.java` (full file + removed-helper diff)
- `core/src/test/java/io/github/dp3510/core/tools/debugging/LogSessionDirectoryNamingTest.java` (11 tests)
- `core/src/test/java/io/github/dp3510/core/tools/debugging/audit/LogAuditTargetResolverModuleTest.java` (negative corpus preserved via package-visible `isRunDirectoryName`)
- `git status` / `git diff` / `git show HEAD:` / `git show :` — no commits by this step (HEAD still `295d4cd`); worktree carries cumulative uncommitted approved-step state
- `plan/execution-management/STATUS.md` LOG-01 row + implementer notes/deviations (line 344)
- `plan/execution-management/sections/10-log-session-restructure.md` §2–§3.5, §4, Step LOG-01
- Own verification: `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 894, Failures: 0, Errors: 0, Skipped: 0** (~35s). Matches the claimed 894 exactly; the known `LifecycleControllerModuleTest.testConcurrentTransitionsHaveExactlyOneWinner` flake did not appear this run. Per-suite: LogSessionDirectoryNamingTest 11/11, LogAuditTargetResolverModuleTest 8/8, FileLoggingIntegrationTest 18/18, FileLoggingRebuildIntegrationTest 5/5, FileLogSinkModuleTest 5/5 — all green.

## Findings by severity

No blocking findings.

## Verification detail

1. **Scope/git**: LOG-01 touched exactly the claimed domain — new `tools/debugging/LogSessionDirectoryNaming.java`, delegations in `FileLoggingControllerModule` + `audit/LogAuditTargetResolverModule`, new `LogSessionDirectoryNamingTest`, updated resolver test (rename-adjusted), STATUS.md. No commits. Flat layout untouched (tree restructure is LOG-02's job; `start()` still creates `current-run` directly under base — confirmed at FileLoggingControllerModule:106).
2. **Naming rules vs §3**: `isActiveDateSessionName` = `current-run`/`current-run-N` + legacy `<run>`/`<run>-N` via shared `isFolderNameWithCollisionIndex` — byte-for-byte semantics of the removed `isRunDirectoryName(dir, folder)` helpers in both old classes. `isArchivedDateSessionName` = optional single `!` prefix + `lastIndexOf('-')` split + `LocalDate.parse(yyyy.MM.dd)` + `parseCanonicalArchivedIndex > 0` — identical to old `isArchivedRunDirectoryName`/`isCanonicalArchivedIndex` logic. `parseCanonicalArchivedIndex` drops the old explicit `length() < 2` precheck but `formatRunIndex(runIndex).equals(indexPart)` enforces the same canonical set ("1"→"01"≠"1" → 0; "007"→"07"≠"007" → 0; "00"/"0" → runIndex<1 → 0; overflow → NumberFormatException → 0). Verified equivalent on every edge, including `99999999999`.
3. **Delegation correctness**: `fetchUniqueArchivedPath` → `formatArchivedDateSessionName(startDate, runIndex, interrupted)` produces identical `!`-prefix + `startDate-NN` strings; `fetchArchivedRunIndex` → `parseCanonicalArchivedIndex` equivalent; all `RUN_DATE_FORMATTER`/`ARCHIVED_RUN_DATE_FORMATTER` uses → `DATE_SESSION_DATE_FORMATTER` (same `yyyy.MM.dd` pattern); `ACTIVE_RUN_FOLDER_NAME`/`LEGACY_RUN_FOLDER_NAME` constants centralized. `isRunDirectoryName` kept package-visible static in the resolver delegating to `isDateSessionDirectoryName` inside its existing try/catch — test contract preserved, negative corpus (lines 34–45) intact. Unused `DateTimeFormatter`/`LocalDate`/`DateTimeParseException` imports dropped in both files (grep-verified clean).
4. **Public visibility deviation — ACCEPTED**: §3.3 sketched "package-visible", but `LogAuditTargetResolverModule` lives in the `tools.debugging.audit` SUBPACKAGE — package-private would not compile. `public` is the minimal correct widening. Plain-class name (no `Module` suffix) matches same-package utility precedent: `CallerUtil`, `ExceptionDiagnostics`, `ProcessingResult`.
5. **Slug sanitization**: null/empty/`"not-set"`/all-invalid → `"app"`; ASCII-lowercase; word chars `[a-z0-9._]`; `-` and every invalid char act as one collapsing separator; edges trimmed. Tested matrix covers spaces, doubles, slashes, unicode-adjacent cases, all-invalid. The `"-"`-collapses-like-invalid choice is a defensible reading of spec's "collapsed, trimmed" and yields a strict subset of the spec charset `[a-z0-9._-]` — non-blocking.
6. **Guard test**: `testFormattedAppSessionNameIsNotMisclassifiedAsDateSession` uses a numeric-looking slug (`"2026.12.15"` → `2026.12.15-2026.12.15-143052`). I additionally reasoned the general case: for any formatted app-session name, `isArchivedDateSessionName`'s `datePart` is always `<non-empty-slug>-<yyyy.MM.dd>` which can never parse as a pure date, and `isActiveDateSessionName` requires a pure-digit collision suffix while the timestamp suffix contains `.`/`-` — misclassification is impossible for ALL slugs, not just the tested one.
7. **Style**: section comments (`VARIABLES`/`CONSTRUCTORS`/`VALIDATORS`/`TOOLS`), one-param-per-line signatures, private ctor, no streams/lambdas/`var`/enhanced-for, plain `boolean` helpers justified under the cannot-fail pure-helper exception; `isRunDirectoryName` correctly retains `ProcessingResult.error` logging inside its catch.

## Non-blocking observations

- `FileLoggingControllerModule.isActiveRunDirectoryName` is now a trivial private one-line wrapper over `isActiveDateSessionName` (2 call sites) — harmless; keeps the diff small.
- `isAppSessionDirectoryName("")` returns `false` although §3.3's exclusion wording would technically include empty — empty is not a valid directory name and this matches the resolver wrapper's prior null/empty guard. Defensible.
- Private helpers at the bottom of `LogSessionDirectoryNaming` sit after the `// TOOLS` public section without their own section comment — cosmetic.
- `"not-set"` fallback match is case-sensitive exact — matches the literal config default; documented behavior.

## Follow-up

None required for LOG-01. LOG-02 can consume `formatAppSessionDirectoryName`, `isAppSessionDirectoryName`, `isDateSessionDirectoryName`, and the public constants/formatters directly.
