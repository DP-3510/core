# Section 10 — Global log-session directory restructure (ALL apps)

Scope owner: planner for observability/logging sections (10–14). Applies to **every** application
session, not only execution-framework runs — `FileLoggingController.startWithResult()` is the single
global entry point (`core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java:92-135`),
so one change covers core, SDK L1/L2 apps, and all consumers.

## 1. Current state (evidence)

- `FileLoggingController` (`tools/debugging/FileLoggingController.java`):
  - `RUN_FOLDER_NAME = "current-run"`, `LEGACY_RUN_FOLDER_NAME = "<run>"` (lines 21-22).
  - `startWithResult()` creates `<FILE_LOGGING_BASE_DIRECTORY>/current-run[-N]/` (lines 102-109),
    installs `FileLogSink` via `LogOutput.setFileSink` (line 112), registers `ACTIVE_CONTROLLER`
    and a JVM shutdown hook `file-logging-shutdown-hook` (lines 362-376).
  - `stopInternal()` (lines 390-413): stops `TerminalSessionCaptureController` FIRST, then
    `LogOutput.clearFileSink` + `fileLogSink.close()`, then `renameRunDirectoryForFinish()`.
  - `renameRunDirectoryForFinish()` (lines 415-432) renames `current-run` → `yyyy.MM.dd-NN`
    (`!yyyy.MM.dd-NN` when recovered from an interrupted run).
  - `recoverInterruptedRuns()` (lines 153-177) scans ONLY the base directory one level deep for
    `current-run`/`<run>` names (`isActiveRunDirectoryName`, `isRunDirectoryName`,
    `isActiveRunCollisionIndex`, `fetchInterruptedRunStartDate`, `fetchUniqueArchivedPath`,
    `fetchNextRunIndex`, `fetchArchivedRunIndex`, `formatRunIndex` — lines 153-345).
- `FileLogSink` (`tools/debugging/FileLogSink.java`) receives `runDirectory` in its constructor
  (line 33-43) and resolves every log file directly inside it (`fetchWriter`, lines 198-210).
  It knows nothing about directory naming — it is already agnostic to WHERE the session dir lives.
- `TerminalSessionCaptureController.start(runDirectory, sessionFileName)` writes
  `terminal-session.log` inside the passed directory (lines 171-246); default file name from
  `FileLoggingConfigurations.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` (default `terminal-session.log`).
- `LogAuditTargetResolver` (`tools/debugging/audit/LogAuditTargetResolver.java`) duplicates the
  naming rules (`ACTIVE_RUN_FOLDER_NAME`, `LEGACY_RUN_FOLDER_NAME`, archived `yyyy.MM.dd-NN` /
  `!`-prefixed matchers, lines 33-35, 148-332) — a known rule-drift hazard that this restructure
  must fix by SHARING one naming-rules class (see §4).
- `FileLoggingConfigurations` (`configs/FileLoggingConfigurations.java`): modes
  `MODE_ALL_IN_ONE` / `MODE_PER_TYPE` / `MODE_MIXED` (lines 8-10); fields incl.
  `FILE_LOGGING_BASE_DIRECTORY`, `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` (default `core.log`),
  per-status output toggles, `FILE_LOGGING_TERMINAL_CAPTURE`,
  `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`. Env vars parsed in
  `builders/env/configurations/FileLoggingConfigurationsBuilder.java:80-92`.
- `MainConfigurations.APP_NAME` exists (`configs/MainConfigurations.java:14`, env `APP_NAME`,
  docs `docs/1.5.0/arguments/main/APP_NAME.md`) and is built BEFORE file logging starts
  (`ModuleBuilderController.buildBasicConfigModules` order: Debugging → FileLogging → Main →
  Performance; `CoreStarter` starts file logging after that, `CoreStarter.java:71-91`). It is the
  natural app-identity source for the level-1 directory name.

## 2. Target directory tree (proposed — see Open questions)

```
<FILE_LOGGING_BASE_DIRECTORY>/
    <run-app-session>/                     # level 1 — one per application run
        current-run/                       # level 2 IN-PROGRESS date-session (fixed name)
        2026.12.15-01/                      # level 2 finalized date-session(s)
        !2026.12.15-01/                     # interrupted/recovered date-session
            info.log                        # per-type files (PER_TYPE / MIXED modes)
            message.log
            warning.log
            error.log
            exception.log
            security.log
            core.log                        # ALL_IN_ONE file (ALL_IN_ONE / MIXED modes)
            terminal-session.log            # full terminal transcript (capture)
            tasks/                          # NEW — per-task logs (Section 11)
                <task-slug>.log
                <task-slug>.perf.log
```

Naming rules (exact):

| Element | Pattern | Example | Notes |
|---|---|---|---|
| Level 1 `run-app-session` | `<app-slug>-<yyyy.MM.dd-HHmmss>` | `market-data-collector-2026.12.15-143052` | Created once at `startWithResult`, NEVER renamed. `app-slug` = sanitized `MainConfigurations.APP_NAME` (fallback `app` when null/`not-set`), lowercase `[a-z0-9._-]`, other chars → `-`, collapsed, trimmed. Collision suffix `-2`, `-3`… via existing `fetchUniquePath` semantics. |
| Level 2 in-progress | `current-run` (+ `-N` collision suffixes `current-run-2`…) | `current-run` | IDENTICAL to today's active name — all `isActiveRunDirectoryName`/`isRunDirectoryName`/`isActiveRunCollisionIndex` logic is reused verbatim, just scoped one level deeper. |
| Level 2 finalized | `yyyy.MM.dd-NN` | `2026.12.15-01` | IDENTICAL to today's archived format — matches the user's example exactly. `NN` computed by scanning date-session siblings INSIDE the run-app-session dir (port of `fetchNextRunIndex`/`fetchArchivedRunIndex`/`formatRunIndex`/`isCanonicalArchivedIndex`, scoped to level 2). Interrupted: `!` prefix preserved. |
| `tasks/` | fixed literal `tasks` | `tasks/` | Created lazily/eagerly at session start (see Section 11). |

Why this split: the level-1 name carries app identity + full start timestamp (self-describing,
chronologically ordered, unique per run); the level-2 name keeps the EXISTING
`current-run` → `yyyy.MM.dd-NN` lifecycle untouched, so run-recovery, interrupted-run marking,
and archive indexing machinery ports with minimal change. The user's example `2026.12.15-01`
is literally the existing `yyyy.MM.dd-NN` format.

Alternative considered and REJECTED for v1: auto-rotating `current-run` into a new date-session
when the calendar date changes mid-run (multi-day runs). It complicates writer rebinding in
`FileLogSink`/`TerminalSessionCaptureController`/`TaskLogSessionController` for a rare case.
The date-session name uses the run START date (existing `runStartDate` behavior). Recorded as
open question OQ-10.3.

## 3. Required changes

### 3.1 `FileLoggingController` — core restructure

- `startWithResult()`:
  1. Resolve `baseDirectory` as today; `Files.createDirectories(baseDirectory)`.
  2. `recoverInterruptedRuns(baseDirectory)` — NEW two-level scan (see 3.2).
  3. Build `appSessionName` = `fetchAppSessionDirectoryName()` (new private helper):
     `appSlug` from `ModuleManager.getMainConfigurations()` → `APP_NAME` (null/`not-set`/empty →
     `"app"`), sanitized per §2; timestamp `yyyy.MM.dd-HHmmss` via new `DateTimeFormatter`;
     `appSessionDirectory = fetchUniquePath(baseDirectory, appSessionName)`;
     `Files.createDirectories(appSessionDirectory)`.
  4. `runDirectory = fetchUniquePath(appSessionDirectory, RUN_FOLDER_NAME)`;
     `Files.createDirectories(runDirectory)` — this is the level-2 `current-run` dir and remains
     the directory handed to `FileLogSink` and `TerminalSessionCaptureController` (their APIs are
     unchanged — they only ever saw "the session dir").
  5. Create `tasks/` subdirectory inside `runDirectory` (eager, best-effort — failure logs
     WARNING and continues; task logging degrades gracefully).
  6. Rest unchanged: sink install, `ACTIVE_CONTROLLER`, shutdown hook, capture start.
- `stopInternal()`: order becomes
  `terminalSessionCaptureController.stop()` → **`taskLogSessionController.stop()`** (Section 11;
  flush+close all task writers while the dir still has its in-progress path) →
  `LogOutput.clearFileSink` + `fileLogSink.close()` → `renameRunDirectoryForFinish()`.
  `closePartiallyStartedResources()` mirrors the same order.
- `renameRunDirectoryForFinish()`: `fetchUniqueArchivedPath(runDirectory.getParent(), …)` —
  `getParent()` is now the app-session dir, so `NN` indexing is automatically scoped to level 2.
  `isActiveRunDirectoryName(directoryName)` check unchanged (name is still `current-run[-N]`).
- `runStartDate` semantics unchanged (`yyyy.MM.dd` of run start → archive name date part).

### 3.2 Interrupted-run recovery — two levels deep

- `recoverInterruptedRuns(baseDirectory)` iterates level-1 children (directories only). For each
  level-1 dir, iterate ITS children; a child matching `isActiveRunDirectoryName`
  (`current-run`/`current-run-N`, plus legacy `<run>`/`<run>-N` — keep for safety) is an
  interrupted date-session → move to `fetchUniqueArchivedPath(level1Dir, startDate, true)`
  producing `!yyyy.MM.dd-NN` inside the SAME app-session dir.
- Level-1 dirs that contain NO date-session children (e.g. crashed between level-1 creation and
  `current-run` creation — a microsecond window) are left in place; audit listing tolerates empty
  app-session dirs (Section 12).
- `fetchInterruptedRunStartDate`, `fetchUniqueArchivedPath`, `fetchNextRunIndex`,
  `fetchArchivedRunIndex`, `formatRunIndex`, `isArchivedRunDirectoryName` logic ports unchanged —
  only the scan root moves from `baseDirectory` to each level-1 directory.
- Old flat-layout runs (`current-run`, `yyyy.MM.dd-NN` directly under base) are NOT recovered —
  backward compatibility is explicitly not required (STATUS item 24). Document in docs.

### 3.3 Shared naming-rules class (rule-drift fix)

Today `FileLoggingController` and `LogAuditTargetResolver` each privately implement the same
naming rules. Extract ONE package-visible helper, e.g.
`tools/debugging/LogSessionDirectoryNaming` (static methods, no state):

```java
static boolean isAppSessionDirectoryName(String name);        // level-1: NOT a date-session/active name
static boolean isActiveDateSessionName(String name);          // current-run / current-run-N (+ legacy <run>)
static boolean isArchivedDateSessionName(String name);        // [!]yyyy.MM.dd-NN canonical
static String sanitizeAppSessionSlug(String appName);         // APP_NAME → dir slug
```

`isAppSessionDirectoryName` returns true for any directory name that is neither an active nor an
archived date-session name (level-1 names are free-form `<slug>-<timestamp>`; strict pattern
matching is unnecessary — exclusion is sufficient and robust). Both `FileLoggingController` and
`LogAuditTargetResolver` delegate to it. This is a deliberate consolidation, not scope creep:
the audit commands (Section 12) cannot work on the new tree without shared rules.

### 3.4 `FileLoggingConfigurations` / builder

New fields (both constructors + `hasSameLifecycleSettings`/`hasSameSettings` updated):

- `FILE_LOGGING_TASKS_DIRECTORY_NAME` — `String`, default `"tasks"`. Env
  `FILE_LOGGING_TASKS_DIRECTORY_NAME`. (Section 11 consumes it.)
- `FILE_LOGGING_TASK_LOGS_ENABLED` — `boolean`, default `true`. Env
  `FILE_LOGGING_TASK_LOGS_ENABLED`. Gates per-task file creation entirely.

No other config changes: mode/file-name/session-file env vars keep working unchanged inside the
date-session dir. Post-rename world note: these classes move to `modules/` with `Module`-suffixed
names per the module-orientation mandate — steps must use whatever names exist at implementation
time (open question OQ-10.4).

### 3.5 What does NOT change

- `FileLogSink` — receives the date-session dir as `runDirectory`; file naming/modes untouched.
- `TerminalSessionCaptureController` — same; `terminal-session.log` stays at date-session root.
- `LogOutput` sink slots (`SINK`/`FILE_SINK`), `OUTPUT_LOCK`, failure-queue machinery — untouched.
- `ProcessingResult` line format — audit parser compatibility preserved.
- `ModuleManager.getFileLoggingController()` accessor — unchanged.

## 4. Edge cases & invariants

- **Shutdown-hook ordering**: `finishFromShutdownHook` → `stopInternal` under `LIFECYCLE_LOCK`;
  the new `tasks/` writers must be stopped inside `stopInternal` BEFORE `fileLogSink.close()` and
  before the rename, exactly like the capture controller (its writers hold open files inside the
  dir being renamed — on Linux rename is safe for open files, but Windows-unsafe; keep the
  established ordering regardless).
- **T-0002 lock rule**: no `ProcessingResult` construction inside `CAPTURE_LOCK`, sink monitor,
  `LIFECYCLE_LOCK`-adjacent write paths, or the new task-writer lock. Task-log writes must compute
  under their lock and log results after release (same pattern as `TerminalSessionCaptureController`).
- **Collision safety**: two apps with same `APP_NAME` starting in the same second →
  `fetchUniquePath` `-2` suffix; two runs of the same app → different `HHmmss` or suffix. Ordering
  by name stays chronological.
- **`APP_NAME = "not-set"`** → slug `app`; document that consumers should set `APP_NAME`.
- **Base dir missing/!dir**: unchanged error path.
- **`FILE_LOGGING_ENABLED=false`**: nothing created at all (early return before any mkdir).

## 5. Steps

### Step LOG-01 — Shared log-session directory naming rules
- id: LOG-01
- stage: implementation
- title: Extract `LogSessionDirectoryNaming` shared naming-rules helper
- goal: One package-visible static class owns level-1/level-2 date-session name matching and app-slug sanitization, used by both `FileLoggingController` and `LogAuditTargetResolver`.
- depends_on: [REN-08, FND-06a, FND-02b]  (rename-phase verification done; debugging-core orientation `tools/debugging/` via FND-06a — FileLoggingController lives there, NOT audit subpackage FND-06b; `core/` root + ModuleManagerModule via FND-02b)
- touches: `core/src/main/java/io/github/dp3510/core/tools/debugging/LogSessionDirectoryNaming.java` (new), `tools/debugging/audit/LogAuditTargetResolver.java` (delegate name matchers), `tools/debugging/FileLoggingController.java` (delegate name matchers — behavior-preserving refactor ONLY, tree unchanged yet)
- inputs: Section 10 §2-§3.3; `FileLoggingController.java:153-360`; `LogAuditTargetResolver.java:144-332`
- outputs: `LogSessionDirectoryNaming` with `isAppSessionDirectoryName`, `isActiveDateSessionName`, `isArchivedDateSessionName`, `isActiveRunCollisionIndex`-equivalent helpers, `sanitizeAppSessionSlug`; resolver/controller delegate without behavior change
- acceptance:
  - Existing `LogAuditTargetResolverTest`, `FileLoggingIntegrationTest`, `FileLoggingRebuildIntegrationTest`, `FileLogSinkTest` pass unchanged (flat layout still works at this step)
  - `mvn -B -ntp -f core/pom.xml -pl . test -Dtest='LogAuditTargetResolverTest,FileLogging*Test,FileLogSinkTest'` green (run from repo root per repo layout `core/pom.xml`)
- size: one class group (one new helper + two delegations)

### Step LOG-02 — Two-level run directory tree in `FileLoggingController`
- id: LOG-02
- stage: implementation
- title: Create `<base>/<app-session>/current-run/` tree, scoped recovery and rename
- goal: File logging writes into the new two-level tree for every app; interrupted runs recovered two levels deep; graceful stop renames `current-run` → `yyyy.MM.dd-NN` inside the app-session dir.
- depends_on: [LOG-01]
- touches: `tools/debugging/FileLoggingController.java`, `configs/FileLoggingConfigurations.java`, `builders/env/configurations/FileLoggingConfigurationsBuilder.java`, `core/src/test/java/.../FileLogging*Test.java` (update + new cases)
- inputs: Section 10 §3.1-§3.4; LOG-01 output
- outputs: two-level tree creation, `fetchAppSessionDirectoryName`, two-level `recoverInterruptedRuns`, scoped `renameRunDirectoryForFinish`, new config fields `FILE_LOGGING_TASKS_DIRECTORY_NAME`/`FILE_LOGGING_TASK_LOGS_ENABLED` + env parsing + `tasks/` dir creation, updated tests
- acceptance:
  - Start/stop produces `<base>/<slug>-<ts>/current-run/` during run and `<slug>-<ts>/yyyy.MM.dd-01/` after stop, containing the configured log files + `terminal-session.log` + `tasks/`
  - Simulated crash (no stop) → next start recovers `current-run` to `!yyyy.MM.dd-NN` inside the same app-session dir
  - Two sequential runs produce two distinct app-session dirs; same-second collision gets `-2`
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one class group (controller + its config)

### Step LOG-03 — File-logging docs for the new tree
- id: LOG-03
- stage: docs
- title: Document the two-level session tree, naming rules, recovery semantics, and new env vars
- goal: `docs/<version>/` reflects the new layout with examples (exact paths, in-progress vs finalized names, `tasks/` pointer to Section 11 docs).
- depends_on: [LOG-02]
- touches: `docs/<version>/components/FileLogging.md`, `docs/<version>/usage/logging-and-diagnostics.md`, `docs/<version>/arguments/file-logging/*` (new entries for the two new env vars), `docs/<version>/known-issues.md` (orphaned pre-change runs note)
- inputs: Section 10; LOG-02 behavior
- outputs: updated/new markdown docs with literal example trees
- acceptance: every new env var has an `arguments/file-logging/<VAR>.md` page; examples show real dir names; review confirms no stale flat-layout claims remain
- size: one docs concern

## 6. Open questions

- OQ-10.1 — Level-1 naming source: proposed `<sanitized APP_NAME>-<yyyy.MM.dd-HHmmss>`. Alternative:
  dedicated env override (e.g. `FILE_LOGGING_APP_SESSION_NAME`) for apps that want a custom slug.
  Default = derive from `APP_NAME`; override = optional env. Needs user confirm at review.
- OQ-10.2 — Should level-1 dirs for DIFFERENT apps coexist under one base dir (yes, by design —
  `FILE_LOGGING_BASE_DIRECTORY` is shared)? Confirm multi-app deployments point at the same base.
- OQ-10.3 — Multi-day run date-session rollover: deferred (documented limitation). If required
  later, it is a `FileLogSink`+capture+task-writer rebinding feature, not a rename.
- OQ-10.4 — Post-rename package/class names (`modules/`, `*Module` suffix) are owned by the
  rename planner; this section references current names. Implementer must map to final names.
- OQ-10.5 — `LOG_SESSION` audit-list granularity (Section 12): list level-1 dirs only, or
  level-1 × their date-sessions? Proposal in Section 12 lists level-1 dirs ("root auditable
  session dirs" per user clarification).
