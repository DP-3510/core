# AUD-01 review — round 1

- Step: AUD-01 — two-level audit listing/resolution (`LogAuditSessionInfo` + `LogAuditTargetResolverModule` rewrite + recursive `selectLogFiles` + `LxLogAuditTargetResolverInt` extension)
- Stage: implementation
- Review round: 1
- Date: 2026-12-15
- Reviewer: independent subagent review

## Verdict: APPROVED

## Evidence inspected (own verification)

- Read `plan/execution-management/sections/12-audit-commands.md` in full (AUD-01 block §5, §3.1–§3.3 design, OQ-12.2) and `STATUS.md` AUD-01 row + implementer notes.
- Read in full: `tools/debugging/audit/LogAuditTargetResolverModule.java` (635 lines), `LogAuditSessionInfo.java`, `interfaces/LxLogAuditTargetResolverInt.java`, `LogAuditTargetResolverModuleTest.java` (354 lines), `tools/debugging/LogSessionDirectoryNaming.java`.
- Compared old `selectLogFiles`/`resolveRunDirectory` semantics vs `git show HEAD:.../LogAuditTargetResolver.java` — mode rules and exclusions preserved at root; recursion added per spec.
- Grep-verified `LxLogAuditTargetResolverInt` has exactly one implementer (`LogAuditTargetResolverModule`); `LogsAuditCommand` uses only the two kept old signatures (`resolveRunDirectory`, `selectLogFiles`) — compiles untouched.
- Git state: HEAD `295d4cd`, no commits by this step; scope = `tools/debugging/audit/**` + `interfaces/LxLogAuditTargetResolverInt.java` (new) + resolver test + STATUS.md. `LogsAuditCommand.java` modification predates AUD-01 (rename wave); AUD-02 owns its rework.
- Reviewer-run verification:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='LogAudit*Test'` → Tests run: 24, Failures: 0 (resolver suite alone: 17).
  - `mvn -B -ntp -f core/pom.xml clean verify` → BUILD SUCCESS, Tests run: 920, Failures: 0, Errors: 0, Skipped: 0 (~37s) — reproduces the implementer's 920 claim exactly; no sibling turbulence this run.

## Acceptance criteria check

- Two-level listing: `listAuditableSessions` scans level-1 via `LogSessionDirectoryNaming.isAppSessionDirectoryName` (exclusion semantics — flat `yyyy.MM.dd-NN`/`current-run` under base never listed; test asserts flat dirs excluded). Per-session stats: archived count via `isArchivedDateSessionName`, `activeRun` via `isActiveDateSessionName`, bounded recursive `*.log` count+size capped at `MAX_SESSION_FILE_COUNT=10000` with `ProcessingResult.error(LogStatus.WARNING, ...)` note (established codebase warning pattern). Sorted timestamp-desc/name-desc; unparseable → `startedAtMillis=-1` sorts last. PASS.
- `listDateSessionDirectories`: active+archived union via `isDateSessionDirectoryName`, mtime-desc/name-desc. PASS.
- `resolveDateSessionDirectory` preference order: live controller run dir wins ONLY when `isSamePath(runDir.getParent(), appSessionDir)` — `toAbsolutePath().normalize()` equality, so a live `current-run` under a sibling app-session is correctly ignored (test `testResolveDateSessionDirectoryIgnoresLiveControllerOfOtherAppSession` proves no leakage). Then in-progress `current-run[-N]`/legacy `<run>` preferred over archived, else newest archived incl. `!`-prefixed by mtime+name. PASS.
- Deviation #2 reconciliation (§3.2 "prefer in-progress current-run" vs §3.3 "else newest archived"): implementation prefers in-progress — matches §3.2 literally and keeps crashed-session logs auditable before next-start recovery renames them to `!`-archived; archived remains the fallback. Sound; stale `current-run` cannot hide finalized sessions because a finished run is always renamed out of the active namespace. ACCEPTED.
- `selectLogFiles` recursive: root `*.log` keeps mode rules (MIXED/ALL_IN_ONE → only configured all-in-one; PER_TYPE → all root `*.log` minus session name); ALL subdirectories walked recursively collecting `*.log` — `tasks/<slug>.log`/`.perf.log` and deeper nesting always included regardless of mode (never double-written per §3.3/OQ-12.3); `terminal-session.log` excluded by configured name at ANY depth; deterministic sort by path relative to date-session dir. PASS.
- `resolveRunDirectory` reimplemented on the new pipeline (live → its run dir; else newest app-session → resolved date-session) so `$ log-audit` keeps working until AUD-02. PASS.
- Contract: interface gained exactly the 3 new methods; both old signatures kept; sole implementer is the module. PASS.
- Tests: 17 real tests covering flat-layout exclusion, listing order/tiebreak/empty, live-wins scoping, in-progress-over-archived, newest-archived incl. `!`-prefix + mtime, empty→error, `listDateSessionDirectories`, `resolveRunDirectory` paths, and recursive `selectLogFiles` incl. depth exclusion + relative-path ordering + all three modes. PASS.
- Style: ProcessingResult-everywhere, validators log-then-false, no lambdas/streams/var, anonymous `Comparator`s, import sections, member hierarchy mirrors the pre-existing file layout (READ → TOOLS → VALIDATORS last — same as HEAD version). PASS.

## Findings

No blocking findings.

## Non-blocking observations

1. STATUS/implementer claim says "12 rewritten tests"; the file actually contains 17 `@Test` methods (surefire confirms 17). Reporting inaccuracy only — coverage is a superset.
2. `selectLogFiles` recursion is unrestricted: it walks EVERY subdirectory of the date-session dir, not only `tasks/` as literally worded in §3.3 ("under `tasks/`"). This is a superset consistent with the "recursive" goal and deterministic sort; flagging so the planner/AUD-02 docs describe "all subdirs" rather than "tasks/ only" if precision matters.
3. `resolveRunDirectory` picks the single newest app-session (name timestamp) and fails if it contains zero date-session dirs instead of falling back to the next-newest session. Empty app-session dirs are abnormal (controller always creates `current-run` inside), so this is an acceptable stop-gap until AUD-02 replaces the flow.
4. The 10000-file cap WARNING fires when `fileStats[0] >= MAX` — i.e. also at exactly 10000 legitimately counted files (cap==count ambiguity). Cosmetic.
5. Live-wins check compares parent-path equality only; it does not re-validate that the controller's run dir name is a date-session name. Safe under the controller invariant (run dir is always `current-run[-N]`/legacy `<run>`).
6. `startedAtMillis` parse takes the trailing 17 chars and requires a preceding `-`; any app-session dir lacking the `<slug>-<yyyy.MM.dd-HHmmss>` suffix (possible under exclusion semantics, e.g. manually created dirs) gets `-1` and sorts last — matches the spec's "- if unparseable" fallback.

## Re-review requirement

None — step approved as implemented.
