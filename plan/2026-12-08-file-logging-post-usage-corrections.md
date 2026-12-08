# File logging post-usage corrections (core 1.5.0)

Plan created: 2026-12-08
Target repository: `core` (`/home/main/Projects/Repositories/own/sdks/core`)
Target module: `core.tools.debugging` file logging subsystem and its configuration/builder/docs/tests.

## 1. Goal and one-sentence outcome

Apply the first batch of post-usage corrections to the 1.5.0 file logging feature: terminal-friendly run-folder naming, a new `MIXED` output mode, and a verified fix for file output not reflecting rebuilt output toggles — so that operators can navigate log folders easily and trust runtime configuration rebuilds.

## 2. Confirmed scope

Four corrections, all confirmed by the user (DP-3510):

1. **Active run folder name** — while the application is running, the run folder must be named literally `<run>` (including the angle brackets; explicitly confirmed by the user) instead of `running-<start-time>`.
2. **Archived folder naming** — folder names must stop embedding hours/minutes/seconds. Archived folders use only the date plus a two-digit sequence index: `yyyy.MM.dd-01`, `yyyy.MM.dd-02`, etc. Interrupted runs keep the leading `!` marker: `!yyyy.MM.dd-01`. Times are removed because they are hard to type in a terminal; the index distinguishes multiple runs on the same day.
3. **New `MIXED` file logging mode** — a third `FILE_LOGGING_MODE` value. In `MIXED` mode every enabled status is written both to its per-type file (as in `PER_TYPE`) and to the combined all-in-one file (as in `ALL_IN_ONE`). The mode configuration stays a multi-value string setting (the user explicitly dropped the boolean idea because a third value now exists).
4. **Rebuild bug** — user report: boot with `INFO_OUT_PUT=false`; at runtime set the toggle to `true` with `$ edit-env-var`; run `$ rebuild-conf`; the app then reports INFO entries (console) but no INFO appears in the log files and no `info.log` file is created (mode is `PER_TYPE`). This must be reproduced with failing tests first, root-caused, and fixed.

## 3. Explicit non-goals

- No commits, pushes, branches, or pull requests (the user has not requested publication).
- No version bump of core (`1.5.0-SNAPSHOT` stays).
- No changes in downstream applications (infra-plane, market-data-collector). They consume core as a Maven SNAPSHOT; `mvn install` of core is enough.
- No redesign of the console/file toggle independence semantics without explicit user confirmation (see open questions, section 10).
- No changes to the log entry format inside files.

## 4. Current-state architecture and constraints

### Run-folder lifecycle (`core/tools/debugging/FileLoggingController.java`)

- `start()` flow: create base directory → `recoverInterruptedRuns(baseDirectory)` → create run folder `running-<yyyy.MM.dd-HH:mm:ss>` (unique-ified with `-2`, `-3` suffixes via `fetchUniquePath`) → create `FileLogSink` → `LogOutput.setFileSink(...)`.
- Graceful stop: `renameRunDirectoryForFinish()` parses the start time out of the folder name and renames to `<start-time>-<end-time>`.
- Crash recovery: on next startup, leftover `running-*` folders are renamed to `!<start-time>-unknown`. The start time is parsed from the folder name; the end time is never guessed.
- Constants: `RUNNING_PREFIX = "running-"`, `UNKNOWN_END_TIME = "unknown"`, `RUN_TIME_FORMATTER = yyyy.MM.dd-HH:mm:ss`.
- A shutdown hook finishes the active run on JVM shutdown.

### Output pipeline

- `ProcessingResult` construction emits output in `tryOutPut()` / `tryOutPutWithStackTrace()`. Emission gate: skip only when BOTH the console toggle (`ModuleManager.getDebuggingConfigurations()`) AND the file toggle (`ModuleManager.getFileLoggingConfigurations()`, method `isFileOutPutEnabled()`) are disabled for the status.
- `LogOutput.print(output, errorStream, logStatus, consoleOutput)` fans out synchronized: console sink only when `consoleOutput` is true; the file sink always receives the entry with its `LogStatus` and self-gates per status.
- `FileLogSink.write(...)`: skips when closed/null/disabled or when the status toggle is off in ITS OWN configurations copy; file name selection in `fetchFileName(...)`: `PER_TYPE` + non-null status → `<lowercase-status>.log`; otherwise the all-in-one file name. Writers are lazy, flush after every entry, ANSI colors stripped.

### Configuration and rebuild

- `FileLoggingConfigurations` — immutable, public final fields, `MODE_ALL_IN_ONE`/`MODE_PER_TYPE` string constants, `hasSameLifecycleSettings(...)` (enabled/base-dir/mode/file-name), `hasSameSettings(...)` (lifecycle + all six toggles).
- `FileLoggingConfigurationsBuilder` — parses `FILE_LOGGING_*` variables from `ModuleManager.getEnvironment()` (runtime environment, so `$ edit-env-var` edits are observed); validation requires the base directory when enabled and rejects unknown modes with `"Variable [FILE_LOGGING_MODE] must be [ALL_IN_ONE] or [PER_TYPE]."`.
- `$ rebuild-conf` (`BuildConfigurationsModulesCommand`): captures previous file logging configurations, rebuilds basic + additional configuration modules (setters write them into `ModuleManager`), then `restartFileLoggingIfNeeded(...)`:
  - same settings → no-op;
  - same lifecycle + running controller + still enabled → `activeController.updateConfigurations(current)` — in-place sink update, same run folder;
  - otherwise → stop old controller, start replacement controller, `ModuleManager.setFileLoggingController(replacement)`.
- IMPORTANT rebuild-chain observation from static analysis: the in-place update path LOOKS correct, so the bug is not obvious. Also note: if the ADDITIONAL configuration build fails, the file-logging restart/update is skipped entirely while `ModuleManager` may already hold the new file logging configurations — an inconsistent state where the emission gate and the sink gate disagree. Reproduction must consider this.

### Consumers/validators of the naming scheme

- Nothing parses finished/interrupted folder names. `recoverInterruptedRuns` and `renameRunDirectoryForFinish` are the only name-dependent logic. `DebuggingStatusCommand` only prints `getRunDirectory()`.

### Tests

- `core/core/src/test/java/core/tools/debugging/FileLoggingIntegrationTest.java` — asserts `running-` prefix, finish rename, interrupted recovery name `!2026.12.08-10:00:00-unknown`, per-type separation, toggle independence. MUST be updated to the new scheme.
- `core/core/src/test/java/core/builders/env/configurations/ConfigurationsDefaultsTest.java` — line ~69 feeds `FILE_LOGGING_MODE=wrong`; check whether valid-mode coverage needs the new value.
- Build/verify: `mvn clean package` in `core/core` runs the test suite; `mvn install` in `core/core` publishes the SNAPSHOT locally for downstream apps.

## 5. Ecosystem conventions the implementation must follow

Follow the dmitrij-java-style rules exactly (see the always-on rule; key points):

- 4 spaces, opening brace on same line, `catch`/`else` on NEW line after `}`.
- No streams, lambdas, `var`, `Optional`, enhanced-for (use indexed loops), no Lombok/records/Javadoc.
- Methods wrapped in try/catch returning `ProcessingResult<T>`; validators return boolean and log their own failure; messages are English sentences ending with a period, values in `[brackets]`.
- Import sections `// java`, `// mvn`, `// own`; UPPER CASE section comments (`// VARIABLES`, `// VALIDATORS`, ...); getters/setters as paired one-liners with `this.`.
- Keep existing identifiers, including misspellings.
- JUnit 5 tests exist under `core/core/src/test/java` and follow the existing integration-test style (see `FileLoggingIntegrationTest`).

## 6. Design of the corrections

### Correction 1+2 — run-folder naming (confirmed decisions)

Constants in `FileLoggingController`:

- Active run folder base name: literal `<run>` (with angle brackets). Replace `RUNNING_PREFIX` semantics: introduce `RUN_FOLDER_NAME = "<run>"` (exact naming of the constant is the implementer's choice, but keep the `<run>` literal).
- Date formatter for archived folders: `yyyy.MM.dd` (new `RUN_DATE_FORMATTER`); the time-of-day formatter and `UNKNOWN_END_TIME` become obsolete and are removed.
- Sequence index: two digits minimum, `01`, `02`, ... (`99` then `100` naturally), formatted with `%02d` style.

Startup flow:

1. `recoverInterruptedRuns(baseDirectory)` — matches directories named exactly `<run>` or `<run>-<number>` (the active-folder collision variants). Do NOT match unrelated names.
2. For each interrupted folder: derive its start date from the folder creation time (`Files.readAttributes(..., BasicFileAttributes.class).creationTime()`); if creation time is unsupported/equals fallback behavior, use `lastModifiedTime()`; if that fails, use the current date. Do not parse file content. Rename to `!<startDate>-<NN>` where NN is the next free index for that date (see index allocation below).
3. Create the new active folder as `<run>`; if it still exists after recovery (e.g. a second live instance against the same base directory — unsupported but possible), fall back to `<run>-2`, `<run>-3` via the existing `fetchUniquePath` mechanism.

In-memory state: the controller stores the run start date (or start `ZonedDateTime`) in a field at startup, because the folder name no longer carries it.

Graceful finish (`renameRunDirectoryForFinish`): rename the active folder (`<run>` or `<run>-N`) to `<startDate>-<NN>` using the stored start date and the next free index for that date. The guard that previously checked the `running-` prefix is adapted to the `<run>` name family.

Index allocation (shared helper, e.g. `fetchNextRunIndex(baseDirectory, dateString)` or integrated into a `fetchUniqueArchivedPath` helper):

- Scan base-directory entries whose names match `<date>-<NN>` or `!<date>-<NN>` for the same date — normal and abnormal runs SHARE one index sequence per date (avoids two folders differing only by `!`).
- Next index = max found + 1, or `01` when none exist. After computing the candidate, still verify non-existence and increment on collision (race-safe enough for the documented single-instance-per-base-directory constraint).
- Interrupted (`!`) and finished folders therefore never reuse the same `<date>-<NN>` pair.

Resulting lifecycle example for two runs on 2026-12-08, first one crashes:

```text
<run>                        active run
2026.12.08-01                graceful shutdown of a run started on 2026.12.08
!2026.12.08-02               recovered interrupted run (started on 2026.12.08)
```

Midnight crossing: a run is archived under its START date (consistent with recovery, which uses folder creation time).

### Correction 3 — `MIXED` mode (confirmed decisions)

- New constant `FileLoggingConfigurations.MODE_MIXED = "MIXED"`. Default mode stays `ALL_IN_ONE`.
- Builder validation accepts `ALL_IN_ONE`, `PER_TYPE`, `MIXED` (update the error message accordingly).
- `FileLogSink` write behavior in `MIXED`:
  - entry WITH a status that is file-enabled → written BOTH to `<lowercase-status>.log` AND to `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`;
  - entry WITHOUT a status (null) → written only to the all-in-one file (same rule as `PER_TYPE` today);
  - colors stripped and flush-after-write behavior unchanged.
- Implementation must not use streams/lambdas; restructure `write(...)`/`fetchFileName(...)` to compute one or two target file names (e.g. small helper filling a two-element array or an `ArrayList`, indexed loop) and write to each.
- `hasSameLifecycleSettings` already compares mode strings — no change needed.

### Correction 4 — rebuild bug (reproduction-first)

Phase A — write failing integration tests BEFORE touching production logic, in `FileLoggingIntegrationTest` (or a new `FileLoggingRebuildIntegrationTest` if cleaner):

1. **In-place toggle activation test**: boot configuration `PER_TYPE`, file logging enabled, `FILE_LOGGING_INFO_OUT_PUT=false`, console toggles default. Start controller. Simulate the operator flow exactly: `ModuleManager.setEnvironmentVariable("FILE_LOGGING_INFO_OUT_PUT", "true")` then execute the real `BuildConfigurationsModulesCommand.processing()`. Emit an INFO `ProcessingResult`. Assert `info.log` exists in the SAME run folder and contains the entry. This is the primary reproduction — static analysis suggests it SHOULD pass; if it passes, the bug is elsewhere and the next tests narrow it down.
2. **Console-toggle independence control test**: same setup, but edit `INFO_OUT_PUT` (console) instead. Assert current documented behavior: info does NOT reach the file (this pins the as-designed baseline for the user report; see open question 10.1).
3. **Continuity test**: rebuild after ANY env edit (even unrelated or console-only) must not interrupt existing file output — assert a MESSAGE entry written after the rebuild still lands in `message.log` (the user hinted output may have stopped completely; their follow-up answers were inconclusive).
4. **Restart-path test**: force a lifecycle change (e.g. change `FILE_LOGGING_MODE` or the all-in-one file name) and assert the replacement controller keeps writing with the new settings.

Phase B — root-cause whatever fails. Prime suspects to investigate, in order:

1. `BuildConfigurationsModulesCommand.restartFileLoggingIfNeeded` short-circuit/in-place branching — verify with debugger/logging which branch executes.
2. Partial-failure inconsistency: when the additional-modules build fails, `ModuleManager` already holds new file logging configurations but the sink keeps the old copy (emission gate and sink gate disagree). Even if this is not THE reported bug, the inconsistency must be fixed so that either the whole rebuild applies or nothing does (choose the simpler correct behavior: apply file logging update whenever the new file logging configurations were actually built and stored, independent of unrelated module failures — and surface the failure log as today).
3. `FileLogSink.setConfigurations` propagation timing/volatility.
4. Runtime environment overlay (`ModuleManager.setEnvironmentVariable` / `Environment.with`) not observed by the builder (verify with an assertion on the rebuilt configuration inside the repro test).

Phase C — implement the minimal correct fix, keeping the pipeline contract: console toggle gates console sink only; file toggles gate file output; emission happens when EITHER destination is enabled.

## 7. Documentation and template updates (same phase as the code they describe)

- `docs/1.5.0/components/FileLogging.md` — run-folder lifecycle section rewritten for `<run>` / `yyyy.MM.dd-NN` / `!yyyy.MM.dd-NN`; creation-time-based date derivation for interrupted runs documented; `MIXED` mode documented; note that angle brackets need quoting/escaping in shells (e.g. `cd '<run>'`).
- `docs/1.5.0/getting-started.md` — lines ~209-219: mode examples and lifecycle sentence.
- `docs/1.5.0/arguments/README.md` — line ~83: `FILE_LOGGING_MODE` row lists all three modes.
- `docs/1.5.0/usage/logging-and-diagnostics.md` — file logging section and lifecycle diagram (lines ~28-37).
- `docker/java-21/core-env/debugging.env` — `FILE_LOGGING_MODE=ALL_IN_ONE / PER_TYPE / MIXED`.
- `CHANGELOG.md` — update the 1.5.0 entry lines that describe run-specific folders (`running-<start-time>` etc.) and add the `MIXED` mode to the file-logging bullet; add a fixed-note for the rebuild correction.
- If `docs/1.5.0/components/README.md` or `CoreRuntimeStatus.md` mention the old naming, sync them too.

## 8. Phased implementation steps

1. **Phase 1 — reproduction tests for the rebuild bug** (correction 4, phase A only). Tests must FAIL or PASS as evidence; commit nothing. Report which scenario reproduces.
2. **Phase 2 — rebuild bug fix** based on evidence + regression tests green.
3. **Phase 3 — run-folder naming** (corrections 1+2) in `FileLoggingController` + update `FileLoggingIntegrationTest` expectations + new test coverage: index increments across multiple finishes in one day, interrupted recovery name format, `<run>-2` collision fallback, creation-time date derivation.
4. **Phase 4 — `MIXED` mode** in configurations/builder/sink + tests (both files receive the entry; null-status entries only in all-in-one; validation accepts `MIXED`, rejects garbage).
5. **Phase 5 — docs/env-template/CHANGELOG sync** as listed in section 7.
6. **Phase 6 — full verification** (section 9).

Rationale for ordering: the bug fix is behaviorally independent and is the only correctness defect; naming and MIXED are independent of each other but both touch the same test file, so they are sequenced to avoid conflicts.

## 9. Verification plan

- `mvn clean package` in `core/core` — full suite must pass (including updated/new file logging tests).
- Targeted: `mvn test -Dtest=FileLoggingIntegrationTest` (and the rebuild test class if separate).
- `git diff --check` clean.
- Manual smoke evidence (can be a small temporary harness, removed afterwards): start a controller in a temp dir with file logging enabled, write entries, stop — verify `<run>` exists during the run and the archived name matches `yyyy.MM.dd-NN` afterwards; verify shell interaction note (`cd '<run>'` needs quotes) matches documentation.
- `mvn install` in `core/core` at the end so downstream apps (infra-plane, market-data-collector) pick up the corrected SNAPSHOT locally. Report this clearly; do not build downstream apps unless asked.

## 10. Open questions and assumptions

1. **Toggle semantics expectation (OPEN — do not change semantics without user confirmation)**: the user edited `INFO_OUT_PUT` (console toggle) and expected INFO in the file. The documented design says file toggles are independent (`FILE_LOGGING_INFO_OUT_PUT` stays false). If the reproduction shows the file-toggle path (editing `FILE_LOGGING_INFO_OUT_PUT`) works correctly, then the reported behavior is by-design and the orchestrator must report the evidence back to the user and ask whether they want a semantic change (candidates: file toggles follow console toggles when unset; console toggles act as master switches; documentation/`$ edit-env-var` hint only). If reproduction shows the file-toggle path broken, the fix resolves the report and no semantic question arises.
2. **Assumption (confirmed)**: `<run>` includes literal angle brackets — confirmed by the user explicitly.
3. **Assumption**: interrupted runs use the folder creation time as their start date; the previous "never guess" documentation referred to the END time, which no longer exists in folder names at all.
4. **Assumption**: index sequences are per-date and shared between normal and abnormal folders.
5. **Assumption**: `TOGGLE_TIME_HOURS` time shifting is unrelated to folder naming; folder dates use real wall-clock time as today.

## 11. Implementation readiness summary

- Ready: full design for corrections 1-3, reproduction strategy for correction 4, file-by-file touch list, verification commands.
- Not blocked: no external dependencies.
- The implementation agent must NOT: commit/push/create PRs; bump versions; change toggle semantics beyond the confirmed scope; use streams/lambdas/var/Optional/enhanced-for; rename existing public identifiers; edit downstream repositories.
