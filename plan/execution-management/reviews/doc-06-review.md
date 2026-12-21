# DOC-06 review — logging/ docs section

- Step: DOC-06 (docs) — logging tree + audit commands docs
- Stage: docs; review round 1; date 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

Artifacts (all read in full):

- `docs/2.0.0/logging/README.md` (NEW, 59 lines) — section index table + annotated two-level
  tree (`./logs/<app-session>-<ts>/current-run|yyyy.MM.dd-NN|!yyyy.MM.dd-NN` with all mode files,
  `terminal-session.log`, `tasks/` pair) + "Where the details live" link list.
- `docs/2.0.0/logging/file-logging.md` (NEW, 61 lines) — FILE_LOGGING_* surface grouped into
  enablement/layout/capture/per-status toggles, 3-mode summary, lifecycle/rebuild pointers.
- `docs/2.0.0/logging/per-task-logs.md` (NEW, 70 lines) — tasks/ contract summary: eager creation,
  slug sanitize + `#seq`, gating trio, marker/outcome/perf record shapes, audit interplay.
- `docs/2.0.0/logging/audit.md` (NEW, 70 lines) — `$ log-sessions`/`$ log-audit` pair: literal
  table example, column meanings, picker flow, audited-set rules.
- `docs/2.0.0/README.md` — doc map gained "Logging" row → `logging/` (verified in place).
- `docs/2.0.0/usage/logging-and-diagnostics.md` — "## File logging" gained the pointer paragraph
  → `../logging/` (verified in the working diff).

Source cross-checks (all verified directly against code, not reused from implementer notes):

- `LogSessionDirectoryNaming.java` (read in full): app-session = `<slug>-<yyyy.MM.dd-HHmmss>`;
  active names `current-run`/`current-run-N` (N ≥ 2, no leading zeros, `<run>` legacy recognized);
  archived `[!]yyyy.MM.dd-NN` with zero-padded index < 10; slug charset `[a-z0-9._-]` with
  collapse/trim/fallback — every tree/name claim in README.md and per-task-logs.md matches.
- `FileLoggingControllerModule.java`: `createTasksDirectory` is best-effort eager creation inside
  the run directory gated on `FILE_LOGGING_TASK_LOGS_ENABLED`, default name `"tasks"`, failure →
  WARNING + graceful degrade (lines ~363–390) — matches per-task-logs.md and FileLogging.md.
- `FileLoggingModule.java` + `FileLoggingModuleBuilder.java`: defaults ENABLED=false,
  BASE_DIRECTORY="not-set" (mandatory when enabled), MODE=ALL_IN_ONE, TASK_LOGS_ENABLED=true,
  TASKS_DIRECTORY_NAME="tasks"; mode uppercased before validation (case-insensitive claim ✓);
  invalid mode/file/dir names → build error (file-logging.md "fails the build" claim ✓); all 14
  parsed env vars have `arguments/file-logging/` pages (14 files verified).
- `TaskLogSessionControllerModule.java`: gating trio in `isWritableLocked` = active &&
  tasksDirectory != null && FILE_LOGGING_ENABLED && FILE_LOGGING_TASK_LOGS_ENABLED ✓;
  `buildTaskRunMarker` grammar `[task-run <id> #<seq> <event> <ISO> status=<STATUS>]`,
  `abandoned` carries `status=UNFINISHED`; `TaskLogFinishStatus` = COMPLETED/FAILED/CANCELLED/
  INTERRUPTED; writers opened `CREATE`+`APPEND` UTF-8 lazily; slug fallback `"task"` via
  `LogSessionDirectoryNaming.sanitizeSlug` — all per-task-logs.md claims match.
- `ExecutionTaskLogSupport.java`: `event=task-started`/`event=task-finished` key=value records
  with `outcome=`, `durationNanos=`, `itemsProcessed=` + `buildTaskPerfFields`
  (taskRunId/workloadRunId/workloadId/taskId) — matches per-task-logs.md field list.
- `LogSessionsCommand.java` + `LogsAuditCommand.java` + `LogAuditTargetResolverModule.java`
  (read in full): table headers NAME/STARTED/SESSIONS/ACTIVE/FILES/SIZE newest-first; SESSIONS
  counts archived `yyyy.MM.dd-NN`/`!`-prefixed only; ACTIVE = `current-run[-N]` present;
  FILES/SIZE recursive `*.log` capped at `MAX_SESSION_FILE_COUNT=10000` with WARNING; app-session
  candidates via `isAppSessionDirectoryName` exclusion → flat-layout `current-run`/`yyyy.MM.dd-NN`
  folders are date-session names and are never listed (audit.md claim ✓, consistent with
  FileLogging.md "flat-layout folders … never listed"); auto-select on single session; numbered
  pickers `Select log session|log date-session [1-N] or 'cancel':`; `cancel`/`quit` +
  `MAX_SELECTION_ATTEMPTS=3`; date-session order live-controller → in-progress → archived with
  second picker only for multiple archived; `log-audit` per-file progress; five report sections
  Files/Levels/Error intervals/Timeline/Top messages; `$ interrupt` → "Audit was interrupted
  after [N] of [M] file(s)." WARNING; `selectLogFiles` mode rules (ALL_IN_ONE/MIXED → all-in-one
  only, PER_TYPE → all root `*.log`), all subdirs recursive incl. `tasks/`, `terminal-session.log`
  excluded at any depth, NAME paths relative to date-session dir — every audit.md claim matches.
- Commands registered as `$ log-sessions`/`$ log-audit` in `CommandSetterModule.java:125-126`;
  `terminal/README.md` rows exist under `#built-in-commands`.
- Anchor resolution: every linked heading verified to exist —
  `FileLogging.md#session-directory-lifecycle`, `#per-task-logs-directory`,
  `#auditing-log-sessions`, `#rebuild-behavior-rb-modules`; `TaskLogging.md#audit-interplay`;
  `usage/logging-and-diagnostics.md#file-logging`/`#per-task-logs`/`#auditing-log-sessions`;
  `arguments/README.md#file-logging-configuration`; `terminal/README.md#built-in-commands`;
  `arguments/file-logging/` directory link resolves. Back-link direction (usage → logging/) and
  logging/ → canonical pages both present.
- Rebuild claims in file-logging.md/per-task-logs.md match `FileLogging.md` "Rebuild behavior"
  section: lifecycle var list includes `FILE_LOGGING_TASK_LOGS_ENABLED` +
  `FILE_LOGGING_TASKS_DIRECTORY_NAME`; output-toggle-only changes push into the live sink.

## Findings

No blocking findings. Acceptance criteria met:

- Documented tree matches implemented paths exactly (verified against
  `LogSessionDirectoryNaming` + `FileLoggingControllerModule` + `FileLoggingModule` constants).
- Both audit commands documented with a literal example session list.
- §4.4 content requirements satisfied: annotated real-shaped tree incl. in-progress name,
  per-task naming/append contract, two-command audit workflow with example output.
- Cross-link strategy correct: logging/ pages summarize and defer to canonical
  `components/FileLogging.md`, `components/TaskLogging.md`, `usage/logging-and-diagnostics.md`,
  `arguments/file-logging/`, `terminal/README.md` — no duplication of LOG-03/AUD-03/LOG-07
  content (audit.md is a condensed walkthrough pointing at the usage page as canonical).
- Scope clean: new files confined to `docs/2.0.0/logging/**`; README row + usage pointer are the
  claimed index links; `arguments/file-logging/**` needed no DOC-06 changes (LOG-07 already
  landed all 14 contract pages incl. the two new task vars); no commits, HEAD `295d4cd`.

## Non-blocking observations

1. `audit.md` says "File logging must be enabled with a configured base directory, or the
   command aborts with an error." Code (`LogSessionsCommand`/`LogsAuditCommand`) checks only
   module registration + `FILE_LOGGING_BASE_DIRECTORY` set — `FILE_LOGGING_ENABLED` is not
   consulted, so with logging disabled but a base dir configured the commands still scan. The
   wording mirrors the canonical usage page (AUD-03-owned), so it is consistent within the doc
   set; noted for awareness only.
2. The example header `=== Log sessions ===` omits the `=` padding `Output.printTable` emits
   (section line padded to 72 chars). Identical simplification exists in the canonical usage
   page — consistent, illustrative.
3. `per-task-logs.md` covers naming + append/`#seq` semantics but does not use the word
   "rotation"/"retention" from the §3 tree sketch; no such feature exists in the implementation,
   so nothing was omitted — the contract documented is the implemented one.

## Verification commands run

Docs-only step; no `mvn` required (nothing compiled). Evidence produced by this reviewer:
full reads of the 4 new files, `git status`/`git diff` scope inspection, direct source reads of
`LogSessionDirectoryNaming`, `FileLoggingControllerModule`, `FileLoggingModule`,
`FileLoggingModuleBuilder`, `TaskLogSessionControllerModule`, `TaskLogFinishStatus`,
`ExecutionTaskLogSupport`, `LogSessionsCommand`, `LogsAuditCommand`,
`LogAuditTargetResolverModule`, `CommandSetterModule`, `Output`, plus heading/anchor grep
verification across all link targets.

## Next pass

No further review pass required. Unblocks DOC-08 sweep (which reconciles remaining doc areas).
