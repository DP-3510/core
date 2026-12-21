# AUD-03 review — two-command audit docs (round 1)

- Step: AUD-03 (docs, sections/12-audit-commands.md §5 AUD-03)
- Repo: `/home/main/Projects/Repositories/own/sdks/core`, branch `2.0.0-beta-01`, HEAD `295d4cd` (no commits by this step)
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `docs/2.0.0/usage/logging-and-diagnostics.md` — full `git diff` vs HEAD; new "## Auditing log sessions" section read in final form.
- `docs/2.0.0/components/FileLogging.md` — full diff; new "## Auditing log sessions" section + "Pre-change flat layout is not recovered" paragraph read in final form.
- `docs/2.0.0/terminal/README.md` diff — Status table gained `$ log-sessions` row (line 102) and `$ log-audit` row updated to interactive pick-and-audit (line 103).
- `docs/2.0.0/components/CommandSetter.md` diff — `setStatusCommands` row gained `$ log-sessions` before `$ log-audit` (line 10).
- `docs/2.0.0/getting-started.md` diff — §10 command block gained `$ log-sessions` line and updated `$ log-audit` line (lines 252-253).
- Implementation spot-checks (literal strings):
  - `LogSessionsCommand.java:107-112` headers `NAME/STARTED/SESSIONS/ACTIVE/FILES/SIZE`; `:181` `startProgress("log-sessions-scan", ...)`; `:75` empty-base `Output.printSection("Log sessions", "No auditable log sessions found in [...]")`.
  - `LogsAuditCommand.java:44` `MAX_SELECTION_ATTEMPTS = 3`; `:282` prompt `"Select " + selectionLabel + " [1-N] or 'cancel': "` with labels `"log session"` (:164) / `"log date-session"` (:248); `:289-290` cancel/quit abort; `:246` `Output.printTable("Log date-sessions", ...)`; `:162` shared numbered session table via `buildSessionHeaders(true)` adding `#`; `:323` header `Output.printSection("Log audit — <app>/<date>", ...)`; `:372-373` interrupt notice `"Audit was interrupted after [N] of [M] file(s)."` + WARNING result; `:404-406` `startStepProgress("log-audit", fileCount, "Auditing [<target>]")`.
  - `LogAuditTargetResolverModule.java:36` `MAX_SESSION_FILE_COUNT = 10000` + WARNING cap log (:380-381); `:102-167` root-mode rules + recursive `collectNestedLogFiles` (all subdirs, `terminal-session.log`/`FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` excluded by name at any depth :462, deterministic relative-path sort :159-167); `:351-397` `SESSIONS` counts archived only, `ACTIVE` = `current-run[-N]` present; `:283-322` live-controller-wins → active → archived resolution order.
- Link/anchor check: `usage/logging-and-diagnostics.md` → `../components/FileLogging.md#session-directory-lifecycle` resolves to the renamed "## Session directory lifecycle" heading; `components/FileLogging.md` → `../usage/logging-and-diagnostics.md#auditing-log-sessions` resolves to the new "## Auditing log sessions" heading. `ProcessingResult.md:37` / `Output.md:69` `$ log-audit` mentions remain accurate (engine/renderer references, no flow claims).
- Ownership boundaries: `find docs/2.0.0 -name "*command-naming*"` → none (NMT-01 owns the registry); `HelpCommand.java:45` still has the stale single-run `$ log-audit` help line and no `$ log-sessions` — NMT-02 debt, correctly untouched; `CommandSetter.md:3-4` still references `io.github.dp3510.core.setters.CommandSetter` / "legacy `Command_Setter`" — pre-existing renamed-class staleness left for FND-10/DOC-03, only the command-list row touched.
- `git status`/`git log`: HEAD `295d4cd`, branch `2.0.0-beta-01`, no commits; the large uncommitted wave is sibling-step work — AUD-03's footprint is docs/2.0.0/** + STATUS.md only, consistent with the implementer report.

## Acceptance criteria check (sections/12 §5 AUD-03)

- Docs show literal `$ log-sessions` table output — **met**: fenced example with `=== Log sessions ===`, `NAME/STARTED/SESSIONS/ACTIVE/FILES/SIZE` columns matching `buildSessionHeaders(false)` exactly, per-column meanings documented (incl. `-` STARTED fallback, SESSIONS = finalized-only count, ACTIVE = in-progress present, 10 000-file cap + warning note, empty/unset-base behavior).
- Docs show `$ log-audit` picker transcript — **met**: full interactive flow documented — session auto-select on 1, numbered `#` table + `Select log session [1-N] or 'cancel':` prompt, date-session resolution order (live controller → in-progress `current-run[-N]` → archived), second `Log date-sessions` picker for the multi-archived crash-recovery edge with `Select log date-session [1-N] or 'cancel':`, cancel/quit + 3-attempt abort, `log-audit` per-file progress bar, `$ interrupt` partial-results + warning behavior, five report sections, relative-path `NAME` column.
- Command reference lists both commands — **met**: `terminal/README.md` Status table has both rows; `getting-started.md` §10 and `CommandSetter.md` `setStatusCommands` list both.
- What-gets-audited documented — **met**: root-mode rules (`ALL_IN_ONE`/`MIXED` → all-in-one only, `PER_TYPE` → root `*.log`), "every subdirectory is scanned recursively" incl. `tasks/<slug>.log`/`.perf.log` (AUD-01 reviewer non-blocking #2 wording — docs correctly describe the actual all-subdirs recursion, broader than plan §3.3's literal "under tasks/"), `terminal-session.log` exclusion at any depth, deterministic relative-path sort, per-file failure skip.
- Flat-layout non-recovery — **met**: consistent wording across both files ("neither listed nor audited" / "Pre-change flat layout is not recovered… left in place") matching LOG-03's FileLogging.md paragraph.

## Findings

None blocking.

## Non-blocking observations

1. Docs describe the `$ log-sessions` scan as running "under a `log-sessions-scan` progress session" — accurate, and correctly notes it is best-effort/indeterminate per implementation; the AUD-02 deviation (progress session added beyond §3.1's "decide by measurement") is already accepted there.
2. The example table shows `SESSIONS 2` with `ACTIVE yes` — consistent with the implementation counting only archived date-sessions in SESSIONS; docs' per-column meanings make this unambiguous. No change needed.
3. `docs/2.0.0/components/CommandSetter.md` retains stale class/package references (`io.github.dp3510.core.setters.CommandSetter`, "legacy `Command_Setter` subclass", `setConfigurationsAndSecretsManagmentCommands`→corrected to `setModulesAndSecretsManagementCommands` in the same diff — that hunk predates/comes from sibling doc steps, not AUD-03). Correctly deferred to FND-10/DOC-03.

## Verification evidence produced

- Read full git diffs of all five touched docs; read the new sections in final form.
- Spot-checked ~20 literal strings/prompts/headers/constants against `LogSessionsCommand.java`, `LogsAuditCommand.java`, `LogAuditTargetResolverModule.java` — all match.
- Verified anchors resolve, ownership boundaries respected (no `command-naming.md`, `$ help` untouched), no commits.

## Follow-up

No further review pass required. NMT-02 must still update `HelpCommand` `$ help` text (stale `$ log-audit` line + missing `$ log-sessions`) — tracked debt, not AUD-03 scope.
