# AUD-02 review — `$ log-sessions` + interactive `$ log-audit` (round 1)

- Step: AUD-02 (implementation, sections/12-audit-commands.md §3.1–3.4, §5 AUD-02, OQ-12.2)
- Repo: `/home/main/Projects/Repositories/own/sdks/core`, branch `2.0.0-beta-01`, HEAD `295d4cd` (no commits by this step)
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/LogSessionsCommand.java` (new, 218 lines) — read in full.
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/LogsAuditCommand.java` (reworked, 866 lines) — read in full.
- `core/src/main/java/io/github/dp3510/core/setters/CommandSetterModule.java:124-126` — registration block.
- `core/src/main/java/io/github/dp3510/core/interfaces/LxCommandInt.java`, `LxNonInteractiveCommandInt.java`, `LxProgressControllerInt.java` — contract check.
- `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandControllerModule.java:97-115` — interactive-command scanner/dispatch semantics.
- `core/src/main/java/io/github/dp3510/core/tools/debugging/audit/LogAuditTargetResolverModule.java` (`listDateSessionDirectories` sort, `listAuditableSessions` ordering) — dependency API check.
- Tests: `LogSessionsCommandTest.java` (5 @Test, read in full), `LogsAuditCommandTest.java` (21 @Test, read in full incl. fake progress oracle).
- `EnvVarInspectCommand.java` — scanner precedent; `HelpCommand.java:45` — stale `$ log-audit` line confirmed.
- `git status`/`git log` — HEAD `295d4cd`, no commits; step files are part of the uncommitted wave (LOG-06 sibling in flight — turbulence acknowledged).

## Reviewer-produced verification

- `mvn -B -ntp -f core/pom.xml test -Dtest='LogSessionsCommandTest,LogsAuditCommandTest'` → **Tests run: 26, Failures: 0** (claim reproduced exactly).
- `mvn -B -ntp -f core/pom.xml clean verify` → BUILD FAILURE on **one** test: `LifecycleControllerModuleTest.testConcurrentTransitionsHaveExactlyOneWinner` (concurrent-transition race, "expected 1 but was 2"). Tests run: 943, Failures: 1. Re-ran `mvn -B -ntp -f core/pom.xml test -Dtest='LifecycleControllerModuleTest'` → **8/8 green** — confirmed known flake (same class flagged in prior wave reviews), unrelated to AUD-02 scope. 943 vs claimed 940 = sibling LOG-06 test additions in flight.

## Acceptance criteria check

1. `$ log-sessions` on empty base prints info, no exception; fixture tree prints one row per app-session newest-first — **met**: `processing()` guards null module + unset/"not-set" base (lines 43-54), delegates the whole scan to `LogAuditTargetResolverModule.listAuditableSessions` (single scan shared with `$ log-audit`, no duplicated walking), prints one strict `Output.printTable("Log sessions", NAME/STARTED/SESSIONS/ACTIVE/FILES/SIZE)`; empty → `Output.printSection` info + success(INFO); ordering comes from the resolver's timestamp-desc sort (AUD-01 verified). Tests `testProcessingPrintsSessionTableOnFixtureTree` (incl. flat-layout exclusion, ACTIVE=yes, newest-first index assertion) and `testProcessingPrintsInfoOnEmptyBase`/`testProcessingHandlesUnsetBaseDirectory` prove it.
2. `$ log-audit` with 2+ sessions prompts and audits only the selected date-session; `cancel` aborts cleanly; `tasks/*.log` + `*.perf.log` appear as relative paths — **met**: `selectLogSession` auto-selects single candidate, prints shared numbered table (`#` column via `buildSessionHeaders(true)`), `promptSelection` does up to `MAX_SELECTION_ATTEMPTS=3` with cancel/quit abort → success(null) → "Log audit aborted by the user." INFO. Date-session resolution order matches OQ-12.2 exactly: live controller run-dir wins **only** when `isSamePath(runDir.getParent(), appSessionDir)` (normalized absolute compare, sibling live dirs ignored) → any in-progress `current-run[-N]` auto-wins (newest via mtime-desc sort) → single archived auto-selects → multiple archived get the second numbered picker. Files table NAME = `dateSessionDir.relativize(logFile)` → `tasks/x.log`, `tasks/x.perf.log`.
3. Progress `log-audit` completes/fails exactly once per run — **met**: `startStepProgress("log-audit", fileCount, ...)`; `advanceStep()` on every per-file path (success + both `continue` failure branches); interrupt → `markInterrupted()` + break → WARNING result; `finally { finalizeAuditProgress(...) }` → `completeInterrupted`/`completeFailed`/`complete` exactly once. Fake-oracle tests prove `complete×1`/`advanceStep×3` on a 3-file fixture and `completeFailed×1` on a missing file.
4. `mvn clean verify` green — **met modulo known flake**: AUD-02's own 26 tests green; full-suite failure is the pre-existing `LifecycleControllerModuleTest` concurrency flake (green in isolation), sibling-wave turbulence acknowledged by orchestrator.

## Conventions check

- `LxNonInteractiveCommandInt` for `$ log-sessions`, `LxCommandInt` for `$ log-audit` — correct: `TerminalCommandControllerModule` grants interactive commands a fresh per-command `Scanner` over `COMMAND_INPUT_STREAM` and serializes input commands; `ModuleManager.getScanner()` usage matches `EnvVarInspectCommand` precedent.
- Output style: `Output.printTable`/`printSection` only; `System.out.print` restricted to the interactive prompt; `ProcessingResult` returns everywhere with `errorWithoutOutput` on bulk per-file failures (spam rule); final result is `success(MESSAGE, ...)` milestone per §3.4.
- Import-section layout (`// own` for `io.github.dp3510.core.*`) matches terminal-command precedent; 4-space, same-line braces, parameter-per-line, try/catch wrapping, UPPER_CASE section comments — conforms.
- Registration: `$ log-sessions` placed adjacent to unchanged `$ log-audit` under `// logs audit` in `CommandSetterModule` — correct post-FND-04b location.
- Scope: only the two command files, one setter line, two test files, STATUS.md — no scope creep; `resolveRunDirectory` left on the resolver for API stability (unused by the command, acceptable).

## Deviations — all accepted

1. **Progress session on `$ log-sessions`** (`log-sessions-scan`, indeterminate `startProgress`): §3.1 left it to implementer judgment; global always-on progress rule takes precedence. Best-effort confirmed: `startScanProgress`/`finalizeScanProgress` swallow `RuntimeException` and return null — a progress failure cannot break the command; finalization is exactly-once in `finally`.
2. **Multiple active date-sessions auto-pick newest**: §3.2/OQ-12.2 mandates the second picker only for multiple *archived* sessions; `activeDateSessions.get(0)` relies on `listDateSessionDirectories`' mtime-desc sort — sound.
3. **`quit` alias** alongside `cancel`: consistent with `EnvVarInspectCommand` abort vocabulary.
4. **Interrupted audit → partial-results section + WARNING result** instead of the five tables: reasonable, keeps partial evidence visible; progress still finalizes `completeInterrupted`.
5. **`HelpCommand` NOT updated**: stale `$ log-audit` help line ("audits the core log files of the current or latest run.") and missing `$ log-sessions` entry are **NMT-02 scope** (STATUS row: "Align `$ log-sessions`/`$ log-audit`/EXE-18 command registrations + help + table statuses"). Confirmed debt only — NMT-02 must not be skipped.

## Non-blocking observations

- `selectDateSession` returns the live controller run-dir without re-validating its directory name (relies on controller invariant; same posture accepted in AUD-01 review).
- If an unexpected exception escapes mid-file-loop (e.g., `relativize` failure), that file's `advanceStep` is skipped — progress total may be off by one in that edge case; finalization remains exactly-once.
- `promptSelection` exhausted-attempts path logs WARNING then returns success(null) → caller prints generic "aborted by the user" INFO; message could distinguish "too many attempts" but behavior is correct.
- `buildSessionRows`/`buildSessionHeaders`/`formatFileSize` shared package-private between the two commands — intentional single-source for the picker table.

## Verdict rationale

All four acceptance criteria verified independently against code and reproduced test runs; OQ-12.2 resolution order is exact; progress finalization is provably exactly-once; deviations are documented, justified, and within plan latitude. The single full-suite failure is a known unrelated flake. **APPROVED.**

## Follow-up

- No re-review required for AUD-02.
- NMT-02 remains the owner of `$ help` text alignment for both commands (stale line + missing `$ log-sessions` entry) — do not close NMT-02 without it.
