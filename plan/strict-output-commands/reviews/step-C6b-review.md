# Review — STEP C6b (LogsAuditCommand + LogAuditTargetResolver)

- Step: C6b (impl stage), review round 1
- Date: 2026-12-15
- Reviewer: independent reviewer subagent (did not write this code)
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/LogsAuditCommand.java` (new, 481 lines)
- `core/src/main/java/io/github/dp3510/core/tools/debugging/audit/LogAuditTargetResolver.java` (new, 380 lines)
- `core/src/main/java/io/github/dp3510/core/tools/debugging/audit/` engine (LogAuditStatistics, LogAuditVisitorInt, LogFileReader, LogEntry, LogLineParser — C6a, already approved)
- `core/src/test/java/io/github/dp3510/core/tools/debugging/audit/LogAuditTargetResolverTest.java` (new, 8 tests)
- `core/src/test/java/io/github/dp3510/core/terminal/available_commands/status/LogsAuditCommandTest.java` (new, 8 tests)
- `core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java` diff (+1 line: `$ log-audit` at line 71 inside `setStatusCommands`)
- Cross-checked matcher rules against `FileLoggingController.java` (RUN_FOLDER_NAME/LEGACY_RUN_FOLDER_NAME, isRunDirectoryName/isActiveRunCollisionIndex lines 179-219, fetchArchivedRunIndex/formatRunIndex lines 307-345, renameRunDirectoryForFinish 415-432)
- Cross-checked file modes against `FileLogSink.fetchFileNames` (lines 169-196) and `FileLoggingConfigurations` mode/file-name constants
- Spec: `plan/strict-output-commands/sections/commands-and-output.md` "$ log-audit" section

## Verification run (own evidence)

`mvn -B -ntp -f core/pom.xml test -Dtest='LogAuditTargetResolverTest,LogsAuditCommandTest,LogLineParserTest,LogFileReaderTest,LogAuditStatisticsTest'`
→ **BUILD SUCCESS, Tests run: 37, Failures: 0, Errors: 0, Skipped: 0** (single run, no flakes; jacoco "class files do not match" warnings are stale-exec noise from the dirty shared tree, not a failure).

## Findings per review question

1. **Target resolution — PASS.** `resolveRunDirectory` (LogAuditTargetResolver.java:45-74) prefers a live controller (`isRunning() && getRunDirectory() != null`, lines 56-59) before scanning `FILE_LOGGING_BASE_DIRECTORY`. `isRunDirectoryName` (148-161) = active (`current-run`, `current-run-N`, legacy `<run>`, `<run>-N`) + archived (`yyyy.MM.dd-NN`, `!yyyy.MM.dd-NN`) names. The active-name rules are line-for-line identical to `FileLoggingController.isRunDirectoryName`/`isActiveRunCollisionIndex` (digits-only, no leading zero for length>1, index >= 2). Archived rules mirror `fetchArchivedRunIndex`/`formatRunIndex`: >=2 digits, canonical zero-padding for <10, `!` prefix stripped. Newest pick = max lastModifiedTime with name-desc tiebreak (deterministic). Correct.
2. **File selection — PASS.** `selectLogFiles` (76-142): MIXED and ALL_IN_ONE audit only `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` when it exists as a regular file (dedupe vs FileLogSink's dual-write in MIXED, confirmed at FileLogSink.java:180-186); PER_TYPE takes all `*.log` minus `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`, name-sorted. Missing chosen file → empty list → command prints a clean "No log files to audit" section (LogsAuditCommand.java:71-75). `!isRegularFile` filtered in PER_TYPE branch.
3. **Output — PASS.** All five spec sections emitted via `Output.printTable`: Files (NAME,SIZE,RECORDS,UNPARSABLE), Levels (LEVEL,COUNT,SHARE% over all LogStatus values), Error intervals (EVENTS,GAPS,MIN/AVG/MAX_GAP,LONGEST_QUIET,LONGEST_BURST as HH:MM:SS, `-` when no gaps), Timeline (24 rows HOUR/COUNT/BAR; bar scaled to max bucket = 40 `#`, worst-case row ~58 visible cols ≤ 60), Top messages (COUNT,MESSAGE truncated to 60 via `AnsiText.truncate`). Top-messages table correctly passes `redactSensitiveCells=false` with an explanatory comment (arbitrary log text). Empty states covered: no files → section message; zero records → all-zero tables still render.
4. **C6a engine use — PASS.** `createSharedVisitor` (LogsAuditCommand.java:121-164) builds an anonymous `LogAuditVisitorInt` composite feeding both the per-file `LogAuditStatistics` (drives the Files table) and the shared `totalStatistics` (drives all aggregate sections); `visitUnparsable` is forwarded to both so the UNPARSABLE column is correct. Per-file loop logs and `continue`s on failure without aborting the audit.
5. **Reflection hack in tests — ACCEPTABLE (non-blocking).** `LogAuditTargetResolverTest.setRunDirectory` (lines 160-171) sets private `runDirectory`/`running` via `Field.setAccessible`. There is no existing seam: starting a real `FileLoggingController` in a unit test would write files, register the JVM shutdown hook and mutate `ACTIVE_CONTROLLER` static state — heavier and more fragile. Alternatives (package-private test hook or a resolver-facing interface) would add production surface for test-only needs, against the minimal-step rule. The hack is contained to one helper, the fields are simple, and the test also verifies the live-controller-wins branch end-to-end. Acceptable; a package-private seam could be considered if the fields churn.
6. **`isRunDirectoryName` static state — VERIFIED CORRECT.** Current source has `static boolean isRunDirectoryName(String)` (line 148) calling only static helpers (`isActiveRunDirectoryName`, `isArchivedRunDirectoryName`, both `private static`). The STATUS.md C3c note about de-staticizing is stale relative to the current file state (C6b evidently restored static or the note describes an intermediate state). Test calls it statically (LogAuditTargetResolverTest.java:24-45); compilation and all 37 targeted tests are green, so the current state is consistent and correct.
7. **Style conformance — PASS with minor nits.** `ProcessingResult<T>` throughout, boolean validators with own error logs, try/catch bodies, `for (int i…)` loops, anonymous classes instead of lambdas/streams, import-section comment headers, `// VARIABLES/CONSTRUCTORS/OTHER/TOOLS/VALIDATORS` layout, UPPER_SNAKE constants, English period-terminated messages with `[]` values. Nits (non-blocking): `fetchFileSize` returns a `-1` sentinel instead of `ProcessingResult` (it does log the failure itself — borderline vs the "almost every operational function" rule); `createSharedVisitor` returns `null` on failure rather than a `ProcessingResult`; per-file `LogAuditStatistics` also accumulates error/top-message state it never uses (harmless, small waste).
8. **Tests — PASS.** Reviewer-run targeted suite green (37/37, see above). Test coverage is meaningful: name-matcher matrix incl. negative cases, controller-preference, deterministic newest pick via explicit mtimes, all three mode selections, missing-file empty result, levels share%, error-interval durations incl. no-error dashes, timeline bar scaling/edge cases, 60-char truncation, duration/size formatters.

## Non-blocking observations

- `LocalDate.parse` with `DateTimeFormatter.ofPattern("yyyy.MM.dd")` uses SMART resolution, so a hypothetical `2026.02.30-01` directory would match although `FileLoggingController` never produces it. Over-match only affects which directory is picked as "newest"; harmless in practice.
- No progress-bar output during the per-file audit loop. The global progress-bars rule is strict, but the plan's `$ log-audit` spec does not require one and sibling status commands have no precedent; flagging for orchestrator awareness, not holding the step.
- `buildLevelsRows`/`buildErrorIntervalRows`/`buildTimelineRows`/`buildTopMessageRows`/`buildTimelineBar`/`formatDurationMillis`/`formatFileSize` are `static` package-private "for tests" — a slight deviation from the usual instance-method style, justified for pure formatters.
- CommandSetter diff also contains C5 env-command renames and remaining old-name aliases — those belong to C5/C7 scope, not C6b; C6b's own contribution is exactly the one `$ log-audit` line.
- HelpCommand does not yet list `$ log-audit`; C7 owns help tables per plan/STATUS.

## Verdict rationale

All spec acceptance points for `$ log-audit` are implemented and verified: correct target resolution with live-controller precedence and legacy-dir compatibility, correct MIXED/ALL_IN_ONE dedupe and PER_TYPE selection, all five strict-table output sections with durations and ≤60-col timeline, correct composite-visitor use of the C6a engine, and a green targeted test run. No blocking findings.

## Follow-up

No second review pass required for C6b. Non-blocking observations may be folded into C7/C8 cleanup or left as documented.
