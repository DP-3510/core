# Output and terminal-progress conventions (mechanics)

**Source:** `io.github.dp3510.core.tools`, `io.github.dp3510.core.tools.debugging`, `io.github.dp3510.core.tools.progress`, `io.github.dp3510.core.tools.security`, `io.github.dp3510.core.terminal` — `Output`, `ProcessingResult`, `Parse`, `Sensitive`, `TerminalProgressControllerModule`, `TerminalProgressModule`, renderer modules
**API surface:** `ProcessingResult`/`LogStatus` (de-facto contract used by every `ProcessingResult`-returning API), `LxProgressControllerInt`/`LxProgressSessionInt` (`io.github.dp3510.core.interfaces.progress`)
**Audience:** consumers, contributors

## Purpose

This page covers the **mechanics** of core's two operator-facing channels —
the `Output`/`ProcessingResult` log pipeline and the terminal progress-session
machinery — that sit *behind* the reporting decisions. The **which-channel**
rule (progress bar vs `LogStatus.MESSAGE`, nesting etiquette, quiet factories
in bulk paths) is owned by
[guides/progress-and-messages.md](../guides/progress-and-messages.md)
(CNV-01) — read that first; this page documents how the machinery actually
behaves so call sites can use it correctly. Per-class pages:
[api/components/Output.md](../api/components/Output.md),
[api/components/ProcessingResult.md](../api/components/ProcessingResult.md),
[terminal/TerminalProgress.md](terminal/TerminalProgress.md).

## Configuration

N/A — no configuration surface of its own. Output gating reads
`DebuggingModule.*_OUT_PUT` and `FileLoggingModule.FILE_LOGGING_*_OUT_PUT`
(see [environment-and-module-builders.md](environment-and-module-builders.md));
progress rendering is selected internally by
`TerminalProgressRendererResolverModule`.

## Usage

The two channels are used differently:

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// 1. Results: construct and return — emission is automatic; check getSuccess()
ProcessingResult<String> result = doWork();
if (!result.getSuccess())
    return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed.");

// 2. Progress: open a session, advance, finalize exactly once (best-effort)
LxProgressControllerInt controller = ModuleManager.getTerminalProgressController();
ProcessingResult<LxProgressSessionInt> start =
    controller.startStepProgress("my-task", totalSteps, "description");
LxProgressSessionInt session = start.getData();
session.advanceStep();
session.complete(); // or completeInterrupted()/completeFailed()
```

Bulk/loop call sites must use the quiet `...WithoutOutput` factories so
per-item results do not flood the sinks — see the `ProcessingResult<T>` and
`Progress sessions — mechanics` sections below for the full mechanics.

## `ProcessingResult<T>` — the universal return type

`tools/debugging/ProcessingResult.java`:

- **Factories:** `success(...)`/`error(...)` families in four output modes —
  plain, `WithDataOutput` (appends formatted `data` to the emitted line),
  `WithoutOutput` (**quiet**: payload carried, nothing emitted), and
  `error(logStatus, message, throwable[, data])` which captures the stack trace
  via `ExceptionDiagnostics`.
- **Emission happens in the constructor** (`tryOutPut` /
  `tryOutPutWithStackTrace`): a result prints itself unless it is a quiet
  variant. This is why the house rule is "constructing one prints the log" —
  and why per-line bulk processors must use the `WithoutOutput` factories.
- **Gating:** console output is filtered per `LogStatus` by
  `DebuggingModule.*_OUT_PUT`; file output by
  `FileLoggingModule.FILE_LOGGING_*_OUT_PUT` when file logging is enabled. A
  status enabled in neither sink produces no output but still returns the
  result. `LogEventCategory.CORE` events bypass the all-channels-off
  suppression and reach the dedicated file channel, but on the console they
  still honor the per-status toggle: a CORE-category line prints only when
  `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` **and** the matching `*_OUT_PUT` are
  both enabled (file side stays gated only by `FILE_LOGGING_CORE_EVENT_OUT_PUT`
  / `FILE_LOGGING_CORE_EVENT_FILE_NAME`).
  A `CoreOperationEvent`'s `kind` is a `CoreOperationKind`
  (`MODULE_REGISTERED`/`MODULE_REPLACED`/`MODULE_REMOVED`/`FIXED_ROOT_STORED`/
  `LIFECYCLE_STATE_CHANGED`/`SHUTDOWN_STEP`/`ROOT_PROTECTION_DENIED`);
  registry and token audit events carry `RegistryOperationKind` /
  `TokenOperationKind` instead — see
  [reference/conventions/result-statuses.md](../reference/conventions/result-statuses.md).
- **Line format:** `[yyyy-MM-dd] [HH:mm:ss.SSS]\t[STATUS]\tmessage` with ANSI
  colors per status; `TOGGLE_TIME_HOURS` shifts displayed timestamps.
- `LogStatus` order of severity-ish use: `INFO` routine, `MESSAGE` milestones,
  `WARNING` expected-but-unusual, `ERROR` failed precondition/step,
  `SECURITY` auth/permission (also used for insecure-fallback notices),
  `EXCEPTION` caught exceptions (always with the throwable), `CORE` rare
  core-milestone lifecycle events (bootstrap, shutdown, degraded mode —
  deliberately rare, see the result-statuses convention).

## `Output` — formatting and redaction

`tools/Output.java` is the static formatting toolkit behind status commands and
`dataOutput` payloads:

- `print`/`printSection`/`printTable` emit; `format`/`formatSection`/
  `formatTable` return strings (used inside `ProcessingResult` data output).
- Bounds: `DEFAULT_MAX_DEPTH = 6`, `DEFAULT_MAX_ITEMS = 100`,
  `DEFAULT_MAX_TEXT_LENGTH = 500`, `TABLE_MAX_COLUMN_LENGTH = 60` — deep or
  wide structures are truncated, never dumped raw.
- `OutputStatus` enum renders colored `[LOADED]`/`[ACTIVE]`/`[FAILED]`/… tags.
- **Redaction:** `isSensitiveName` heuristics (password/pwd/token/secret/
  credential/privatekey/apikey/accesskey; names ending "count" ignored) mask
  values in sections, maps, and table cells; fields annotated
  `@Sensitive` (`tools/security/Sensitive.java`, runtime field annotation)
  are masked in object dumps. Name-heuristic limitation: a secret under a
  non-matching name prints in full (known-issues POTENTIAL RISK).

## Progress sessions — mechanics

`LxProgressControllerInt` is a **fixed-root** module
(`terminal-progress-controller`), lazily installed by
`ModuleManager.initTerminalProgressController()` — called early in bootstrap
and defensively by emitters like `NetworkRequestSenderModule`, so progress
works even before the terminal starts.

```java
LxProgressControllerInt controller = ModuleManager.getTerminalProgressController();

ProcessingResult<LxProgressSessionInt> start =
    controller.startStepProgress("my-task", totalSteps, "description");
// or: startProgress(name[, description][, parent])  → PERCENT mode

LxProgressSessionInt session = start.getData();
session.advanceStep();            // STEPS mode
// session.updatePercent(p) / updateSteps(n) / advanceSteps(n) / advanceSkippedSteps(n)
session.complete();               // exactly once — see finalization below
// or completeInterrupted() / completeFailed()
```

- **Modes:** `TerminalProgressMode.PERCENT` (`startProgress`) vs `STEPS`
  (`startStepProgress`); state snapshots are `TerminalProgressState`.
- **Nesting:** the 3- and 4-arg overloads accept an explicit
  `LxProgressSessionInt` parent; the 2-arg overloads attach to the **innermost
  live session** implicitly. Bars render as stacked rows root→leaf in one
  footer block; parent finalization never cascades to children.
- **Session implementation:** `TerminalProgressModule` (one per session)
  owns state locks and delegates frame rendering to an
  `LxTerminalProgressRendererInt` resolved by
  `TerminalProgressRendererResolverModule` (implementations:
  `Simple`/`Interactive`/`Nested`/`PreTerminal` renderers —
  `tools/progress/`). The frontier-cell blink is driven by ONE shared
  process-wide clock, `TerminalProgressBlinkClockModule` — sessions
  subscribe/unsubscribe; there are no per-session blink threads, and every
  live session flips its frontier cell in the same phase.
- **Finalization is mandatory exactly once** — `fetchActiveStates()` /
  `hasActiveProgress()` on the controller expose leaked `RUNNING` sessions,
  which corrupt the rendered footer. Prefer the owning helpers
  (`TerminalProgressRunnerModule` for synchronous compositions,
  `TerminalProgressCommandAdapter` for `$` commands) over hand-driving
  sessions.
- **Interruption:** `markInterrupted()`/`completeInterrupted()` preserve the
  interrupted state; `TerminalProgressModule` also detects the thread
  interrupt flag at finalize time (used by the HTTP sender).
- Headless safety: every progress call site is best-effort — a missing or
  failing controller logs and continues, never fails the operation.

## `Parse` and `Sensitive`

- `Parse.to*` (`tools/Parse.java`) is the typed env parser behind
  `EnvironmentModule.parse*`: `toString`, `toCharArray`, `toInt`, `toPort`,
  `toLong`, `toBoolean`, plus `toSha256(String|char[])`. Default-value
  overloads distinguish unset from unparseable.
- `@Sensitive` is a `RetentionPolicy.RUNTIME` field annotation — purely a
  marker consumed by `Output`'s redaction; it stores nothing itself.

## Behavior notes

- `ProcessingResult` emission is synchronous in the constructor — constructing
  a result inside a lock or hot loop has real I/O cost; use quiet factories.
- `getLog()` lazily builds the formatted line; `getStackTrace()` is non-null
  only for throwable-carrying `error(...)` variants.
- `LogOutputModule` is the sink fan-out point (`print(message, isError,
  logStatus, consoleEnabled)`) routing to console/file sinks — file-logging
  mechanics are owned by the `logging/` docs.

## Related

- [guides/progress-and-messages.md](../guides/progress-and-messages.md) —
  **canonical owner** of the progress-vs-MESSAGE decision table (CNV-01)
- [api/components/Output.md](../api/components/Output.md),
  [api/components/ProcessingResult.md](../api/components/ProcessingResult.md),
  [terminal/TerminalProgress.md](terminal/TerminalProgress.md),
  [api/components/Parse.md](../api/components/Parse.md),
  [api/components/Sensitive.md](../api/components/Sensitive.md),
  [LogOutputModule.md](LogOutputModule.md)
- [network-request-sender.md](network-request-sender.md) (sender's progress +
  quiet-factory usage), [environment-and-module-builders.md](environment-and-module-builders.md)
- [reference/conventions/result-statuses.md](../reference/conventions/result-statuses.md),
  [logging/](logging/) (sink side)

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
