# Review: log-core-status

**Verdict: APPROVED**

Independent review of the `log-core-status` step (new `LogStatus.CORE` severity + full
toggle surface + milestone call sites + WARNING→CORE boundary sweep + docs). Review-only;
no files edited, no commits. Verified against the live `dev` worktree, not just the
STATUS.md evidence entries.

## Verification performed

- `git status` / `git diff` of the full step footprint (main + test + docs + env examples).
- Grep sweep for every `LogStatus` enumeration site in `src/main` (switches on status/level,
  `EXCEPTION_OUT_PUT`/`FILE_LOGGING_*_OUT_PUT` references, `EnumMap`/`values()` consumers,
  log-line parser, audit statistics, status commands).
- `bash tools/docs/check-docs.sh` — **GREEN** (485 files, 0 lint issues, links OK,
  20 mermaid blocks OK, freshness 0 violations/0 warnings).
- `mvn -B -ntp -f core/pom.xml test` — **BUILD SUCCESS, Tests run: 1202, Failures: 0,
  Errors: 0, Skipped: 0** (~53 s), run by this reviewer on the current tree.

## Findings by claim

### 1. `LogStatus.CORE` enum + color — VERIFIED

`ProcessingResult.java:73-75` adds `CORE` **last** in the enum (ordinal-stable for any
ordinal consumers — none found anyway; `ExecutionFailurePolicy.ordinal()` usage is a
different enum). Javadoc matches the claimed "core milestone" semantics.

`BOLD_CYAN = "\u001B[1;36m"` prefix `"[CORE]     "` is an **11-char field** (6-char tag +
5 spaces), identical width to `[MESSAGE]  `, `[INFO]     `, `[WARNING]  `, `[ERROR]    `,
`[EXCEPTION]` — consistent column alignment. (STATUS.md says "10-char field, 6 spaces
pad" — a trivial misdescription in the evidence log; the code is correct.)

The prefix is duplicated in all three renderers and all three are updated:
`ProcessingResult.getColoredPrefix:276`, `LogEventRouterModule.getColoredPrefix:185`,
`TaskLogSessionControllerModule.fetchColoredPrefix:765`. No fourth renderer exists.

### 2. Toggle surface — VERIFIED, complete

- `DebuggingModule.CORE_OUT_PUT` (default `true` in no-arg ctor) + compat overload that
  inserts `true` at the correct position (`DebuggingModule.java:39-65`).
- `FileLoggingModule.FILE_LOGGING_CORE_OUT_PUT` (default `true`) + compat overload,
  correctly positioned after `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`
  (`FileLoggingModule.java:53-116`).
- `FileLoggingModule.hasSameSettings:149` includes the new flag.
- Builders: `DebuggingModuleBuilder` parses `DEBUGGING_MODULE_CORE_OUT_PUT` via
  `parseBoolean(..., true)`; `FileLoggingModuleBuilder` parses
  `FILE_LOGGING_CORE_OUT_PUT` via `parseBoolean(..., true)`; both checked in the
  all-success guard. Names/defaults match the new doc pages exactly.
- Routing switches all handle CORE: `LogEventProcessorModule.isConsoleOutputEnabled:60`
  and `isFileOutputEnabled:85`, `FileLogSinkModule.isEnabled:161`,
  `FileLogSinkModule.requiresImmediateFlush:134` (CORE flushes immediately like
  ERROR/EXCEPTION/SECURITY — correct for milestones),
  `TaskLogSessionControllerModule.requiresImmediateFlush:656`.
- File naming is automatic and correct: `FileLogSinkModule.fetchPerTypeFileName:198`
  → `logStatus.name().toLowerCase()` → `core.log`.
- `DebuggingStatusCommand` shows both new rows (`:34`, `:51`).
- **No missed enumeration site**: the only other `LogStatus` consumers are
  `LogAuditStatisticsModule` (`EnumMap`, auto-covers CORE), `LogsAuditCommand:611`
  (`LogStatus.values()` loop, auto-covers), and `LogLineParserModule` whose
  `HEADER_PATTERN` `[A-Z]+` + `LogStatus.valueOf` parses `[CORE]` lines correctly —
  audit tooling needs no changes and none were needed.
- `isErrorStream` (`LogEventRouterModule:201`) routes only ERROR/EXCEPTION to stderr;
  CORE goes to stdout — reasonable for a milestone status.

### 3. Milestone call sites — VERIFIED

- `CoreStarterModule`: `<=== L0 CORE STARTED ===>`, basic-bootstrap-complete,
  `<=== L0 CORE LAYER LOGS ENDS HERE ===>`, and "Core bootstrap completed successfully."
  all MESSAGE→CORE.
- `CoreBootstrapModule:42`: bootstrap-complete result → CORE.
- `RegistryManagerModule.completeBootstrap:199`: DeferredResult INFO→CORE.
- `ModuleManager.setCoreLifecycleStatus:316-318`: emits CORE on `FAILED`. Verified all
  `FAILED` call sites in `CoreStarterModule` are terminal failure returns, so "emitted
  once" holds in practice.
- `ShutdownControllerModule.markLifecycleStatus:209`: emits CORE unconditionally, but
  the method is only invoked with `SHUTTING_DOWN` (:93) and `TERMINATED` (:115) —
  verified, no over-emission.
- `RuntimeDegradedModeModule:74-82`: OOM degraded-mode entry emits CORE inside a
  `catch (Throwable)` guard — correct under heap exhaustion; emergency report remains
  authoritative.

### 4. WARNING keeps — VERIFIED defensible

Spot-checked the named keeps: `ShutdownControllerModule:91` re-entrant guard (a response
to a concurrent caller, WARNING-success feeding `isFailedStep` non-fatal semantics —
correct), `RegistryModule:751/832` root lock/unlock + mutation-batch (recurring
security-event channel on every root operation; comments document the WARNING gating —
CORE would spam every post-bootstrap root mutation; defensible, not a cop-out),
`RegistryManagerModule` bootstrap guards, `MemoryManagerModule:451` WARNING-state
transition. The sweep claim (zero conversions needed) is consistent with what I found —
all true one-shot boundaries were already CORE.

### 5. Tests — VERIFIED, 1202 is honest

`mvn test` re-run by reviewer: **1202/0/0**. The 1203-vs-1202 discrepancy vs mat-14's
evidence is **sibling interference, not a lost test**: mat-14 tagged 17 classes
(11 integration + 6 concurrency); the tree now has **12 integration + 8 concurrency**
@Tag files — a sibling (mat-13/mat-14 follow-on) tagged 3 more classes after mat-14's
count, shifting the default-profile total. `git status` shows **zero deleted test
files**; this step's test edits are assertion updates (`RegistryOperationEventTest:247`
INFO→CORE), one new CORE test (`ProcessingResultTest.testCoreStatusExistsWithColoredPrefix`),
default/negative-path coverage for both new vars (`ModulesDefaultsTest`,
`ModulesNegativePathsTest` "maybe"→parse-fail), and constructor-arity ripple fixes.
`core/pom.xml` modifications are mat-13's JCStress harness — unrelated to this step.

### 6. Docs — VERIFIED

- New per-var pages match builder parsing exactly (names, `true` defaults, descriptions).
- `docs/reference/configuration/README.md` says **114 variables** (112 + 2 new) —
  consistent with doc-08c's verified count.
- `variables/README.md`, both group READMEs, `result-statuses.md` (CORE section +
  WARNING-boundary clarification), `ProcessingResult.md`, `FileLogging.md`,
  `file-logging.md`, logging READMEs, `logging-and-diagnostics.md`, and the new
  `docs/core/logging/examples/` pages all describe CORE accurately, including
  `core.log` per-type naming and the immediate-flush behavior.
- `docker/java-21/core-env/debugging.env.example` + all four `expl/environment/*.env.example`
  files carry both new vars with `=true`.
- **`docs/2.0.0/` untouched** — `git status` shows no modifications under it.

## Minor observations (non-blocking)

- STATUS.md evidence says the prefix is a "10-char field, 6 spaces pad"; actual is 11
  chars / 5 spaces — cosmetic inaccuracy in the evidence log only.
- STATUS.md claims `hasSameSettings` comparisons were updated; only `FileLoggingModule`
  has that method (updated correctly); `DebuggingModule` has none — claim slightly
  over-broad but harmless.
- `ModuleManager.setCoreLifecycleStatus` emits CORE for FAILED without a once-guard;
  safe today because every FAILED site returns immediately, but a future non-terminal
  FAILED write would double-emit. Acceptable.

## Evidence-log honesty

All STATUS.md claims verified accurate: enum placement, color, toggle names/defaults,
file routing, call sites, kept-WARNING rationale, test count (1202 confirmed by
independent run), docs coverage, and the `docs/2.0.0/` freeze.
