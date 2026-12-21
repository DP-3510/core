# FND-06a review — tools/debugging core logging pipeline orientation

- Step: FND-06a (implementation, section 01-foundation-module-orientation.md §Step FND-06a)
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent (independent)

## Verdict: APPROVED

## Evidence inspected

- `git status` / `git log`: no commits; worktree holds staged `git mv` renames + modifications consistent with the multi-step wave. FND-06a footprint: 5 `git mv` renames in `tools/debugging/` top level, `ProcessingResult.java` repoint diff, 2 `audit/` files, 8 test files (6 modified + 2 renamed), `ModuleManager.java` accessors, mechanical repoints in sibling-owned call sites.
- `LogOutputModule.java` (new, 208 lines): `private static volatile INSTANCE` + `getInstance()` double-checked locking is correct (volatile read, class-lock recheck, safe publication via volatile write). All former static state moved to instance fields; constructor private. Implements `LxLoggerInt` + `LxLogSinkInt`; every interface method present with `@Override`. Inner `LogOutput.Sink` interface fully deleted — repo-wide grep for `LogOutput.Sink`/`interface Sink` returns zero.
- `LxLoggerInt`/`LxLogSinkInt`/`LxStartableInt`/`LxStoppableInt` signatures verified against implementations — exact match (`ProcessingResult<Boolean> start()/stop()`, `print` overloads, sink setters). interfaces/ needed zero changes (FND-01 contracts already fit) — confirmed no FND-06a-attributable interface diffs.
- `FileLoggingControllerModule.java`: `implements LxStartableInt, LxStoppableInt, AutoCloseable`; `start()`/`stop()` return `ProcessingResult<Boolean>`; `startWithResult`/`stopWithResult` fully gone (zero repo refs).
- `FileLogSinkModule`/`ConsoleLogSinkModule`: implement `LxLogSinkInt` correctly (`print(String,boolean)` + 3-arg override where needed).
- `TerminalSessionCaptureControllerModule.java`: `implements LxStoppableInt` only — justified: its `start(FileLoggingModule, Path)`/`start(Path, String)` overloads take args, so no-arg `LxStartableInt.start()` does not apply. Flagged interpretation accepted.
- `ProcessingResult.java`, `CallerUtil.java`, `ExceptionDiagnostics.java`: kept concrete per OQ-1; ProcessingResult diff is pure repoint (`DebuggingConfigurations`→`DebuggingModule`, `FileLoggingConfigurations`→`FileLoggingModule`, `ModuleManager` new package) — compile-required fallout of REN-01/FND-02a, not orientation.
- CAPTURE_LOCK invariant (T-0002): diffed old `TerminalSessionCaptureController.java` vs new module — only identifier/type repoints and `configurations`→`module` param rename; outcome still computed inside `synchronized (CAPTURE_LOCK)`, every `ProcessingResult` constructed after release (verified lines ~186-242, ~258-318). No `ProcessingResult` introduced into the capture path.
- `ModuleManager.java`: `getFileLoggingControllerModule()`/`setFileLoggingControllerModule(...)` renamed consistently; store key `FileLoggingControllerModule.class` via `getModule`/`storeModule`. All call sites (`CoreStarterModule`, `ShutdownController`, `TerminalModule`, status commands, `BuildModulesCommand`, `LogsAuditCommand`, `PerformanceMonitorModule`) use the new accessor — zero old-name refs.
- audit/ boundary: only `LogAuditTargetResolver.java` + `LogLineParser.java` (+ test) touched — pure compile-required repoints (`FileLoggingController`→`...Module`, `FileLoggingConfigurations`→`FileLoggingModule`, `FileLogSink.ANSI_COLOR_PATTERN`→`FileLogSinkModule.`). No audit orientation performed (FND-06b scope respected).
- Old-name greps (word-boundary, `core/src`): zero code references to bare `LogOutput`, `FileLogSink`, `ConsoleLogSink`, `FileLoggingController`, `TerminalSessionCaptureController` outside `*Module` names. Remaining bare hits are comment prose only (see observations).
- Build (evidence produced by reviewer): `mvn -B -ntp -f core/pom.xml clean verify` — first run red with 74 `NoClassDefFound`/`ClassNotFoundException` errors exclusively in sibling-owned test classes (terminal commands/tools, `PerformanceMonitorModuleTest`, `SecretManagerModuleTest`, builders, bootstrap); the missing `$N` anonymous-class files existed in `target/test-classes`, indicating concurrent sibling build turbulence. Re-run after turbulence settled: **BUILD SUCCESS, Tests run: 604, Failures: 0, Errors: 0** (~21s). All 66 `tools/debugging` tests green incl. `FileLoggingIntegrationTest` (18), `FileLoggingRebuildIntegrationTest` (5), `FileLogSinkModuleTest` (5), `TerminalSessionCaptureControllerModuleTest` (9), `TerminalSessionCaptureDeadlockTest` (1), audit tests (29).

## Findings

None blocking.

## Non-blocking observations

1. Stale class-name prose in comments: ~16 bare `LogOutput` mentions remain in comments inside FND-06a files (`TerminalSessionCaptureControllerModule.java` lock-ordering comments, `FileLogSinkModule.java:244`) plus sibling files (`TransientProgressFooterControllerModule`, `ConsoleController`). Comments still describe the machinery accurately (OUTPUT_LOCK, reporter thread); a comment sweep can ride FND-10 docs/orientation audit. Not an acceptance-criteria violation.
2. `audit/LogAuditTargetResolver.java` parameter renamed `configurations`→`module` alongside the type repoint — slightly beyond a pure import/type swap but a direct mechanical consequence of `FileLoggingConfigurations`→`FileLoggingModule`; no audit logic changed. Acceptable; FND-06b will do the real orientation.
3. `TerminalSessionCaptureControllerModule` implements only `LxStoppableInt` (no `LxStartableInt`) because its start overloads take arguments — implementer flagged this; reviewer concurs it is the correct minimal contract choice.

## Follow-up

No further review pass required for FND-06a. Build turbulence observed during review was sibling-owned and resolved on re-run; no action needed from this step.
