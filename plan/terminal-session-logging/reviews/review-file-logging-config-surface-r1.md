# Review — file-logging-config-surface (round 1)

- Step id: `file-logging-config-surface`
- Stage: implementation
- Review round: 1
- Date: 2026-12-12
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` of the three declared touches:
  - `core/src/main/java/io/github/dp3510/core/configs/FileLoggingConfigurations.java`
  - `core/src/main/java/io/github/dp3510/core/builders/env/configurations/FileLoggingConfigurationsBuilder.java`
  - `core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingIntegrationTest.java`
- Full reads of both production files and the three test call sites (lines 104, 301, 344).
- `core/src/main/java/io/github/dp3510/core/tools/Environment.java` — confirmed
  `parseBoolean(String, boolean)` (line 113) and `parseString(String, String)` (line 55)
  signatures used correctly.
- `grep -rn "new FileLoggingConfigurations("` across `core/src` — only the builder and
  the three updated test call sites use the full constructor; all other usages are the
  no-arg constructor (`ModuleManager`, `FileLoggingRebuildIntegrationTest`).
- `find core/src -name "TerminalSessionCaptureController*"` → no file; correctly deferred
  to `terminal-session-capture-controller`.
- Reviewer-run verification (own evidence): `cd core && mvn -q compile` → exit 0;
  `cd core && mvn -q test-compile` → exit 0 (both quiet, no output).
- `git status --porcelain` / `git diff --stat`: other modified files in the worktree
  belong to sibling steps (`progress-full-width-line`, `docker-env-template-sync`,
  tests/docs work); this step introduced no files outside its declared touches and no
  untracked files.

## Acceptance check (sections/steps-core.md §file-logging-config-surface)

- Both `public final` fields present: `FILE_LOGGING_TERMINAL_CAPTURE` (line 16) and
  `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` (line 17). No-arg defaults `true` /
  `"terminal-session.log"` (lines 33-34); `ARE_SET=false` unchanged. Full constructor
  extended with both params at the end (lines 57-58) and assigns them (lines 64-65);
  `ARE_SET=true` unchanged. PASS.
- Both fields included in `hasSameLifecycleSettings` (lines 87-88) → lifecycle changes
  trigger the existing stop/start restart path. PASS.
- Builder parses `FILE_LOGGING_TERMINAL_CAPTURE` via `environment.parseBoolean(..., true)`
  (line 84) and `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` via
  `environment.parseString(..., "terminal-session.log")` (line 85). PASS.
- Session file name validated with the same rules as `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`
  via shared `isValidFileName` helper (lines 46-54, 64-77) — null/empty, `/`, `\`,
  `.`/`..` rejected identically. PASS.
- `sessionFileName.equals(allInOneFileName)` rejected with
  `ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_TERMINAL_SESSION_FILE_NAME] must differ from [FILE_LOGGING_ALL_IN_ONE_FILE_NAME].")`
  (lines 56-59) — matches the plan's exact message. Null-safe: `isValidFileName` rejects
  null before the equality check. PASS.
- Both `getSuccess()` checks wired into the aggregate `if` (lines 98-99) and values
  passed into the constructor (lines 125-126). PASS.
- All three `FileLoggingIntegrationTest` full-constructor call sites updated; argument
  order verified correct (6 out-put booleans + capture boolean + session name string).
  PASS.
- `cd core && mvn -q compile` and `cd core && mvn -q test-compile` both exit 0
  (reviewer-produced). PASS.
- No `TerminalSessionCaptureController` implemented; no files outside declared touches
  modified by this step. PASS.

## Findings

None blocking.

## Non-blocking observations

- `isValidFileName` is a pure predicate that does not self-log; the concrete failure is
  logged by `validateInputArgs` immediately after — consistent with the file's existing
  validator pattern and the "small pure internal helpers" exception.
- `hasSameLifecycleSettings` dereferences `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`
  without a null check — same exposure as the pre-existing `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`
  field; consistent, no action needed.
- File-name validation runs even when `FILE_LOGGING_ENABLED=false` — identical to the
  pre-existing `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` behavior; consistent.

## Another review pass required?

No. Step may proceed to `terminal-session-capture-controller`.
