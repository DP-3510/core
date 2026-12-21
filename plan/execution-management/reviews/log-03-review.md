# LOG-03 review — File-logging docs for the new tree

- Step: LOG-03 (docs)
- Stage: docs
- Review round: 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `plan/execution-management/sections/10-log-session-restructure.md` §2–§5 (LOG-03 block, naming rules, edge cases).
- `STATUS.md` LOG-03 row + scope-extension note; LOG-02 reviewer evidence (round 1, APPROVED).
- `git status` / `git log`: HEAD `295d4cd`, no commits by this step; all `docs/2.0.0/**` files are uncommitted renames/additions from the docs wave — nothing outside `docs/2.0.0/` touched by LOG-03 content.
- Implementation cross-check (read-only):
  - `core/.../tools/debugging/LogSessionDirectoryNaming.java` — `sanitizeAppSessionSlug` (lines 157-189): lowercase ASCII `[a-z0-9._-]` word chars, every other char a collapsing separator, edge trim, fallback `app` on null/empty/`not-set`/all-invalid. `formatAppSessionDirectoryName` = `<slug>-<yyyy.MM.dd-HHmmss>` (lines 192-197). `isAppSessionDirectoryName` = exclusion of active/archived date-session names (lines 82-89). `isActiveDateSessionName` covers `current-run[-N]` + legacy `<run>[-N]` (lines 39-44).
  - `core/.../tools/debugging/FileLoggingControllerModule.java` — `start()` (lines 92-148): base mkdir → `recoverInterruptedRuns` → app-session `fetchUniquePath` (`-2`,`-3`… suffix, lines 320-333) → level-2 `current-run` → `createTasksDirectory` (lines 352-370, gated by `FILE_LOGGING_TASK_LOGS_ENABLED`, best-effort WARNING on failure) → sink/capture. `recoverInterruptedRuns` (166-217) scans only level-1 dirs passing `isAppSessionDirectoryName`; flat `current-run`/`yyyy.MM.dd-NN`/`<run>` at base level are excluded → left in place, matching the documented non-recovery note.
  - `core/.../modules/FileLoggingModule.java` — defaults `"tasks"` / `true` (lines 38-39); both fields in `hasSameLifecycleSettings` (lines 98-99).
  - `core/.../builders/env/modules/FileLoggingModuleBuilder.java` — env names `FILE_LOGGING_TASK_LOGS_ENABLED`/`FILE_LOGGING_TASKS_DIRECTORY_NAME` (lines 93-94), unconditional `isValidFileName` validation even when disabled (lines 63-66) — matches the new arg page's "fails … even when file logging is disabled".
  - `MainModuleBuilder` env `MAIN_MODULE_APP_NAME` — docs correctly cite it (not `APP_NAME`).
- Docs read in full: `docs/2.0.0/components/FileLogging.md` (330 lines), `usage/logging-and-diagnostics.md`, `known-issues.md` §"Orphaned pre-change flat-layout log folders", `platform-support.md` §file-logging bullets, `getting-started.md` §9, `arguments/README.md` rows 103-104, `arguments/file-logging/FILE_LOGGING_TASK_LOGS_ENABLED.md`, `FILE_LOGGING_TASKS_DIRECTORY_NAME.md`, `FILE_LOGGING_ENABLED.md`, `FILE_LOGGING_BASE_DIRECTORY.md`.
- Link sweep: every relative link in touched pages resolves (`../../components/FileLogging.md` from `arguments/file-logging/`, `../arguments/README.md`, `../platform-support.md`, `components/FileLogging.md`, sibling arg pages); `#terminal-session-capture` anchor matches `## Terminal session capture`. `$ log-audit` mentions left unchanged (AUD-01 scope) — correct.
- Stale-claim sweep: `grep` across `docs/2.0.0` for `current-run`/flat-layout/run-folder wording — all remaining mentions are level-2-scoped, generic, or explicit non-recovery notes. No stale flat-layout claims in touched pages.

## Acceptance criteria check

- Every new env var has `arguments/file-logging/<VAR>.md`: PASS — both pages follow the existing template (Name/Type/Category/Required when/Default/Purpose/Example/Used by/Stored in/Related variables); defaults `true`/`"tasks"` correct; Used-by cites real classes/methods (`FileLoggingModuleBuilder.tryToBuild()`, `FileLoggingControllerModule.start()`/`createTasksDirectory()` — both verified to exist).
- Examples show real dir names: PASS — literal trees `<base>/<slug>-<ts>/current-run|yyyy.MM.dd-NN|!yyyy.MM.dd-NN` match `LogSessionDirectoryNaming` + controller.
- No stale flat-layout claims: PASS in touched pages; residual stale **class names** (see below) are pre-existing and outside acceptance.
- Scope: docs-only, no `mvn` needed; claimed extra files (getting-started §9, platform-support, ENABLED/BASE_DIRECTORY pages) are justified — they contained flat-layout wording that the "no stale claims" criterion required updating.

## Findings

Blocking: none.

Non-blocking observations:

1. **Pre-rename class names in "Used by" tables of the two touched arg pages.** `FILE_LOGGING_ENABLED.md` (lines 47-49) and `FILE_LOGGING_BASE_DIRECTORY.md` (line 57) still cite `FileLoggingController`/`FileLogSink`/`startWithResult()`; actual classes are `FileLoggingControllerModule`/`FileLogSinkModule` with entry `start()`. The two NEW pages correctly use the `*Module` names. Identical staleness exists in every untouched sibling arg page (`FILE_LOGGING_MODE.md`, `*_OUT_PUT.md`, `FILE_LOGGING_TERMINAL_*.md`, `components/ModuleManager.md`, `components/CoreStarter.md`, `architecture/README.md`) — this is a repo-wide rename-docs debt owned by the DOC wave, not a LOG-03 regression. Recommend the DOC wave sweep all `Used by` tables.
2. **Legacy `<run>` migration wording is now location-dependent.** `platform-support.md:82-84`, `FileLogging.md:151-153`, and `logging-and-diagnostics.md:41` say legacy `<run>`/`<run>-N` "are recognized … and migrated" — inherited verbatim from 1.5.0, when recovery scanned the base dir. Under the two-level scan this is true only for `<run>` children *inside* an app-session dir; a flat `<run>` left at base level is excluded by `isAppSessionDirectoryName` and left in place like other flat-layout folders. Implicitly covered by the non-recovery notes, but the wording could be tightened ("inside an app-session directory") in the DOC wave.
3. Cosmetic: in the `FileLogging.md` tree, the per-type/`tasks/` file list is indented under `!yyyy.MM.dd-NN/` only — mirrors section 10 §2 verbatim; acceptable.

## Verification commands run

- `git status --short`, `git log --oneline -3`, `git diff HEAD --stat` on touched docs.
- `grep`/`read` sweeps listed above; no build run (docs-only step).

## Post-fix review

Not required — no blocking findings.
