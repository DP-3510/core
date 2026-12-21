# Section 12 — Audit split into two commands for the new log tree

Scope owner: planner for observability/logging sections (10–14). Extends the existing audit
engine (`tools/debugging/audit/`) and the `$ log-audit` command
(`terminal/available_commands/status/LogsAuditCommand.java`) for the Section-10 two-level tree.

## 1. Requirements (confirmed)

- Split audit into TWO commands:
  - (a) **list** auditable ROOT log session dirs only;
  - (b) **audit** a selected session.
- Audit-list shows only root auditable session dirs — NOT sessions×types×tasks enumeration
  (STATUS clarification 3).
- Command names follow the unified-command-surface vocabulary + strict-output-commands short-name
  style; final naming table lives in Section 14.

## 2. Current state (evidence)

- `$ log-audit` → `LogsAuditCommand` (`terminal/available_commands/status/LogsAuditCommand.java`),
  registered in `setters/CommandSetter.java:66` via `terminal.placeCommand`. It is a
  `LxNonInteractiveCommandInt` — single `void processing()`, runs on its own
  `terminal-command-<name>` thread (`terminal/TerminalCommandController.java:97-120`). Commands
  take NO arguments; interactive input uses `ModuleManager.getScanner()`
  (precedent: `EnvVarInspectCommand`, `EditEnvironmentVariableCommand`).
- Flow today: `LogAuditTargetResolver.resolveRunDirectory(controller, configs)` → newest run dir
  (live controller's dir wins, else newest by mtime among name-matching dirs,
  `LogAuditTargetResolver.java:45-74`, `163-210`) → `selectLogFiles(runDir, configs)` picks
  `*.log` at run-dir root (all-in-one only for ALL_IN_ONE/MIXED; per-type otherwise;
  `terminal-session.log` excluded by name, `:76-142`) → per file `LogFileReader.processing(path,
  visitor)` streams lines → `LogLineParser` → `LogEntry` → `LogAuditVisitorInt`
  (`visit`/`visitUnparsable`) → `LogAuditStatistics` accumulates → `Output.printTable` sections
  (Files / Levels / Error intervals / Timeline / Top messages).
- Engine classes are already tree-agnostic EXCEPT `LogAuditTargetResolver` (dir naming + file
  selection): `LogFileReader` (path-in, lines-out), `LogLineParser` (line→`LogEntry`),
  `LogAuditVisitorInt`, `LogAuditStatistics`, `LogEntry` need no changes for the new layout —
  PROVIDED task/perf files keep the standard `[date] [time] [LEVEL] msg` header (Section 11 §3.1
  guarantees this).
- Naming rules duplicated in resolver (`:33-35`, `:148-332`) — Section 10 LOG-01 extracts shared
  `LogSessionDirectoryNaming`; resolver delegates.

## 3. Command pair design

### 3.1 Command (a) — list auditable sessions: `$ log-sessions`

- Class `LogSessionsCommand` (`LxNonInteractiveCommandInt`), registered
  `terminal.placeCommand("$ log-sessions", new LogSessionsCommand())`.
- Behavior: resolve `FILE_LOGGING_BASE_DIRECTORY` from `ModuleManager.getFileLoggingConfigurations()`
  (null → ERROR "module not registered", same guard as `LogsAuditCommand.java:49-52`); scan
  level-1 dirs matching `LogSessionDirectoryNaming.isAppSessionDirectoryName`; for each, count
  finalized date-session dirs (`isArchivedDateSessionName`) + detect in-progress `current-run`;
  aggregate file count + total size (bounded walk — count `*.log` recursively, cap traversal at
  e.g. 10 000 files with a WARNING note).
- Output: ONE strict `Output.printTable("Log sessions", headers, rows)` — columns:
  `NAME` (app-session dir name), `STARTED` (parsed from name timestamp; `-` if unparseable),
  `SESSIONS` (date-session count), `ACTIVE` (`yes` if `current-run` present), `FILES`, `SIZE`.
  Sorted newest-first (name timestamp desc, name tiebreak). Empty → `Output.printSection` info
  line "No auditable log sessions found in [<base>]." plus `ProcessingResult.success(INFO, ...)`.
- Non-interactive, fast, read-only. No progress bar needed (single fast scan); IF traversal is
  slow on huge trees, wrap in `startStepProgress("log-sessions-scan", dirCount)` — implementer
  decides by measurement, document choice.

### 3.2 Command (b) — audit selected session: `$ log-audit`

- `LogsAuditCommand` reworked into an INTERACTIVE command implementing `LxCommandInt` (NOT
  `LxNonInteractiveCommandInt`) so it can use `ModuleManager.getScanner()` for selection —
  precedent `EnvVarInspectCommand`. (Post-rename: implements the renamed command interface per
  module-orientation planner — open question OQ-12.4.)
- Selection flow:
  1. Build candidate list = level-1 app-session dirs (same scan as `$ log-sessions`, reuse a
     shared `LogAuditSessionLister`-style helper or resolver method — do NOT duplicate scanning).
  2. Candidates empty → print info + return.
  3. Candidates == 1 → auto-select, print "Auditing session [name]." and proceed.
  4. Candidates > 1 → print numbered table (same columns as `$ log-sessions` plus `#`), then
     prompt `Select log session [1-N] or 'cancel': ` via `ModuleManager.getScanner()`; validate
     integer in range; `cancel`/invalid-after-reprompt → abort with INFO. (Match
     `EnvVarInspectCommand` prompt/validation style; allow up to 3 attempts then abort.)
  5. Inside the selected app-session dir, resolve date-session(s): prefer in-progress
     `current-run` if present (live run — same "live wins" rule as today,
     `LogAuditTargetResolver.java:53-59`), else newest archived `yyyy.MM.dd-NN`/`!`-name by the
     existing mtime+name ordering. If MULTIPLE archived date-sessions exist (rare — crash
     recovery edge), list them numbered and prompt once more (same picker helper).
  6. Run the EXISTING audit pipeline on the resolved date-session dir, extended per §3.3.
- Audit execution gets a progress bar: `startStepProgress("log-audit", fileCount, "Auditing
  <session>/<date-session>")` with `advanceStep()` per file — satisfies the global progress
  rule for a potentially long scan; final `complete()`/`completeFailed()`.
- All per-file `ProcessingResult`s inside the loop use `successWithoutOutput`/`errorWithoutOutput`
  where they would spam (bulk path), consistent with strict-output-commands conventions.

### 3.3 Resolver + file-selection changes (`LogAuditTargetResolver`)

New/changed methods (keep `resolveRunDirectory`/`selectLogFiles` signatures working where
sensible — no backward-compat constraint, redesign freely):

- `listAuditableSessions(Path baseDirectory)` → `ProcessingResult<List<LogAuditSessionInfo>>`
  where `LogAuditSessionInfo` (new small model in `tools/debugging/audit/`) carries
  `appSessionDir`, `displayName`, `startedAtMillis`, `dateSessionCount`, `hasActiveRun`,
  `fileCount`, `totalSizeBytes`. Used by BOTH commands (single scan implementation).
- `resolveDateSessionDirectory(Path appSessionDir, FileLoggingController)` →
  `ProcessingResult<Path>`: live controller's `getRunDirectory()` when it equals a child of the
  selected app-session (live wins); else newest archived date-session; `current-run` children of
  OTHER app-session dirs are ignored.
- `selectLogFiles(Path dateSessionDir, FileLoggingConfigurations)` → now RECURSIVE:
  `Files.walk`/`newDirectoryStream` recursion collecting `*.log` at session root AND under
  `tasks/` (per-type, all-in-one per mode rules unchanged at root level; MIXED/ALL_IN_ONE still
  audit only the all-in-one file at root to avoid double counting — task `.log`/`.perf.log`
  files are NEVER double-written so they are always included). `terminal-session.log` excluded
  by configured name at ANY depth. Deterministic sort by relative path string.
- Name matching delegates to `LogSessionDirectoryNaming` (LOG-01): level-1 =
  `isAppSessionDirectoryName`, level-2 active = `isActiveDateSessionName`, archived =
  `isArchivedDateSessionName`. Legacy flat-layout dirs (`yyyy.MM.dd-NN` directly under base)
  are simply not app-session dirs → not listed, not audited (no backward compatibility).
- `LogFileReader`, `LogLineParser`, `LogAuditVisitorInt`, `LogAuditStatistics`, `LogEntry`:
  UNCHANGED (line-format contract preserved by Section 11 §3.1).

### 3.4 Output of audit command

Existing five sections (Files / Levels / Error intervals / Timeline / Top messages) unchanged,
plus:
- Files table `NAME` column shows path RELATIVE to the date-session dir (e.g.
  `info.log`, `tasks/fetch-klines.log`, `tasks/fetch-klines.perf.log`) so task files are
  distinguishable; add `DIR`-style grouping only if table gets wide — prefer relative path in
  NAME (simplest, strict-table safe).
- Header line before tables: `Output.printSection("Log audit — <app-session>/<date-session>", …)`
  so the audited target is explicit.
- Final `ProcessingResult.success(MESSAGE, "Log audit finished for session [...]/[...] with
  [N] file(s).", total)` — MESSAGE stays (genuine milestone, Section 13).

## 4. Command naming proposal (final names decided in Section 14 table)

| Command | Class | Type | Purpose |
|---|---|---|---|
| `$ log-sessions` | `LogSessionsCommand` | `LxNonInteractiveCommandInt` | List auditable root log-session dirs |
| `$ log-audit` | `LogsAuditCommand` (reworked) | interactive `LxCommandInt` | Pick + audit one session |

Rationale: keeps the established `log-` verb-noun family; `log-sessions` follows the
`list-<noun>`-outside-groups spirit while staying short per strict-output style; `$ log-audit`
keeps its name (already canonical, registered, documented) — only its internals change.
Hidden-alias policy: none needed (no rename). Alternatives rejected: `$ audit-logs` (inverts
verb-noun), `$ ls-logs`/`$ lg-audit` (cryptic, breaks `log-` family), single `$ log-audit`
with sub-selection (violates the confirmed two-command requirement).

## 5. Steps

### Step AUD-01 — `LogAuditSessionInfo` model + session listing/resolution in resolver
- id: AUD-01
- stage: implementation
- title: Two-level-aware audit target resolution and session listing
- goal: `LogAuditTargetResolver` (via `LogSessionDirectoryNaming`) lists app-session dirs with stats and resolves a date-session dir inside a selected app-session; `selectLogFiles` recurses into `tasks/`.
- depends_on: [LOG-03]  (full LOG chain incl. REN-08/FND-06a/FND-02b foundations and the new tree + docs)
- touches: `tools/debugging/audit/LogAuditTargetResolver.java`, `tools/debugging/audit/LogAuditSessionInfo.java` (new), `tools/debugging/audit/LogAuditTargetResolverTest.java`, new `LogAuditSessionInfoTest` if warranted
- inputs: Section 12 §3.1, §3.3; LOG-01 naming helper; LOG-02 tree
- outputs: `listAuditableSessions`, `resolveDateSessionDirectory`, recursive `selectLogFiles`, model class, updated tests (two-level fixtures, tasks/ inclusion, terminal-session exclusion at depth, empty/active-only edge cases)
- acceptance:
  - Unit tests build fixture trees `<base>/<app>/<current-run|yyyy.MM.dd-NN>/…` and assert listing contents/order and date-session resolution (live-wins, newest-archived, `!`-prefixed)
  - `mvn -B -ntp -f core/pom.xml test -Dtest='LogAudit*Test'` green
- size: one class group (resolver + model)

### Step AUD-02 — `$ log-sessions` command + `$ log-audit` interactive rework
- id: AUD-02
- stage: implementation
- title: Two-command audit surface with session picker
- goal: `LogSessionsCommand` prints the strict sessions table; `LogsAuditCommand` becomes interactive (scanner picker), resolves via AUD-01, audits with per-file progress bar and relative-path Files table.
- depends_on: [AUD-01, FND-04b]  (FND-04b lands the post-orientation `setters/`→command-wiring location before CommandSetter is edited — FND-08 owns SslSetter, not command setters)
- touches: `terminal/available_commands/status/LogSessionsCommand.java` (new), `terminal/available_commands/status/LogsAuditCommand.java` (rework), `setters/CommandSetter.java` (register `$ log-sessions`; `$ log-audit` registration unchanged), `terminal/available_commands/status/LogsAuditCommandTest.java` (update), new `LogSessionsCommandTest.java`
- inputs: Section 12 §3.2, §3.4, §4; AUD-01 API; `EnvVarInspectCommand` scanner precedent
- outputs: both commands + registration + tests (single-session auto-select, multi-session picker incl. cancel/invalid, live-run preference, progress finalization)
- acceptance:
  - `$ log-sessions` on empty base prints info, no exception; on fixture tree prints one row per app-session dir sorted newest-first
  - `$ log-audit` with 2+ sessions prompts and audits only the selected date-session; `cancel` aborts cleanly; audit of a session containing `tasks/*.log` + `*.perf.log` includes them in the Files table as relative paths
  - Progress bar `log-audit` completes/fails exactly once per run
  - `mvn -B -ntp -f core/pom.xml clean verify` green
- size: one class group (two commands + setter line)

### Step AUD-03 — Audit docs for two commands and new tree
- id: AUD-03
- stage: docs
- title: Document `$ log-sessions` / `$ log-audit` interaction model and audited file set
- goal: Docs explain the two-step flow, picker behavior, what gets audited (root `*.log` per mode + `tasks/**.log`, exclusions), with example session trees and sample output.
- depends_on: [AUD-02]
- touches: `docs/<version>/usage/logging-and-diagnostics.md`, `docs/<version>/terminal/README.md` (command list), possibly `docs/<version>/components/` audit section
- inputs: Section 12; AUD-02 behavior
- outputs: doc updates with examples
- acceptance: docs show literal `$ log-sessions` table output and `$ log-audit` picker transcript; command reference lists both commands
- size: one docs concern

## 6. Open questions

- OQ-12.1 — Picker UX: numbered-list + `ModuleManager.getScanner()` (chosen — only input channel
  commands have; no args support exists). Alternative: audit always targets newest session and
  `$ log-sessions` is informational only — REJECTED (user explicitly wants select-then-audit).
- OQ-12.2 — When a selected app-session has multiple archived date-sessions (crash-recovery
  edge), second-level picker (chosen) vs audit-all-merged vs newest-only. Chosen: picker —
  consistent with session selection, avoids surprising merged stats.
- OQ-12.3 — Include `tasks/*.perf.log` in audit? Chosen YES (same line format → parses; perf
  anomalies surface in Levels/Top-messages). If perf lines prove noisy, a per-file-type filter
  is a later option — not in v1.
- OQ-12.4 — Post-rename interface names (`LxCommandInt` redesign per module-orientation) —
  implementer maps at build time.
- OQ-12.5 — Command names `$ log-sessions` / `$ log-audit` are proposals pending Section-14 table
  approval; rename planner owns renames of EXISTING commands — these are NEW names owned here.
