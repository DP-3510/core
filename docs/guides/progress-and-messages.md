# Progress bars vs `LogStatus.MESSAGE`

Canonical reporting convention for every module that emits operational output in core and in the
layers above it. This page is the **single owner** of the progress-vs-message rule: when work is
long-running, report it with (nested) terminal progress bars; reserve `LogStatus.MESSAGE` for
genuine one-time milestones. Component mechanics live in
[core/terminal/TerminalProgress.md](../core/terminal/TerminalProgress.md) and
[api/components/ProcessingResult.md](../api/components/ProcessingResult.md) — this page only decides
**which channel** a call site must use.

## The decision table

Every reporting call site classifies as exactly one of these rows:

| Situation | Channel | Example |
|-----------|---------|---------|
| Milestone / lifecycle transition (started, stopped, completed, enabled, installed, banner) | `LogStatus.MESSAGE` | `"<=== L0 CORE STARTED ===>"`, `"File logging was started in directory [...]"` |
| Progress that ADVANCES (per step, per item, per file, per retry-with-count inside a bounded loop) | nested progress bar via `LxProgressControllerInt` | per-task bars, per-file audit scan, per-day download |
| Expected-but-notable anomaly (not found, retrying, degraded mode) | `LogStatus.WARNING` | `"Retrying the HTTP request; attempts left [N]."` |
| Routine detail | `LogStatus.INFO` | module built, value parsed |
| Failure | `LogStatus.ERROR` / `EXCEPTION` / `SECURITY` | unchanged |

## The five rules

1. **Never emit one MESSAGE line per loop iteration.** If a loop reports progress, it MUST own a
   progress session (`startProgress` / `startStepProgress`, with an explicit parent where a parent
   session exists). A bar replaces the line spam; it does not accompany it.
2. **A progress session MUST be finalized exactly once** (`complete()` /
   `completeInterrupted()` / `completeFailed()`). Leaked `RUNNING` sessions corrupt
   `fetchActiveStates()` and the rendered footer. Prefer the owners that encode this discipline —
   `TerminalProgressRunnerModule` for synchronous compositions and `TerminalProgressCommandAdapter`
   for `$` commands — over driving `LxProgressSessionInt` by hand.
3. **MESSAGE remains the channel for ONE-TIME semantic events** even inside progressed work:
   `"<=== Lx ... STARTED ===>"` banners, layer-completion lines, state-change confirmations. A
   banner is a milestone, not progress — do not "fix" it into a bar.
4. **High-frequency / bulk paths use `successWithoutOutput` / `errorWithoutOutput`** and NEVER
   `MESSAGE`. One result per scanned line must not reach the sinks at all; see
   [api/components/ProcessingResult.md](../api/components/ProcessingResult.md) quiet factories.
5. **Terminal bar and file record are independent channels.** When both are wanted, the bar is
   terminal-facing and the file record goes through the normal `ProcessingResult` → sink path or
   the task-log API — a progress bar does not replace persisted records, and a file record does not
   need a bar.

## Nested bars

Sessions form a stack rendered as stacked rows in one footer block (root → leaf). Bars nest by
attaching a child session to the innermost live session — the `startProgress` / `startStepProgress`
overloads without an explicit parent do this implicitly; pass an explicit `LxProgressSessionInt`
parent when the nesting must be pinned regardless of what else is live. A parent stays live and
keeps re-rendering while children run; finalization is per-session and never cascades. Full
semantics: [core/terminal/TerminalProgress.md](../core/terminal/TerminalProgress.md#nested-sessions).

## Example — the wrong way

One `MESSAGE` per iteration floods the log and tells the operator nothing about remaining work:

```java
// BAD — one MESSAGE line per file, no progress session
for (int i = 0; i < files.length; i++) {
    auditFile(files[i]);
    return; // per-item ProcessingResult(... MESSAGE, "Audited file [" + name + "].") ...
}
```

## Example — the right way

One `STEPS` session owned by a runner, one step advance per item, zero per-item MESSAGE lines:

```java
// GOOD — per-item progress as a nested bar, milestones stay MESSAGE
TerminalProgressRunnerModule runner =
    new TerminalProgressRunnerModule(ModuleManager.getTerminalProgressController());

ProcessingResult<Boolean> result = runner.processing(
    "log-audit",
    files.length,
    "Auditing [" + sessionName + "]",
    new LxProgressTaskInt() {
        @Override
        public ProcessingResult<Boolean> processing(LxProgressSessionInt progress) {
            for (int i = 0; i < files.length; i++) {
                ProcessingResult<Boolean> fileResult = auditFile(files[i]);
                if (!fileResult.getSuccess())
                    return fileResult; // runner finalizes the session as FAILED

                progress.advanceStep(); // bar advances; nothing is logged per file
                if (Thread.currentThread().isInterrupted())
                    return ProcessingResult.error(LogStatus.WARNING, "Audit interrupted.");
            }
            return ProcessingResult.success(LogStatus.INFO, "Audit finished.", true);
        }
    });

// One-time milestone outside the loop is still fine:
// ProcessingResult.success(LogStatus.MESSAGE, "<=== L2 MY LAYER STARTED ===>");
```

For `$` commands that must honor `$ interrupt`, swap the runner for
`TerminalProgressCommandAdapter` (same session ownership, interrupt-aware).
The adapter implements the reworked `LxCommandInt` contract —
`processing(TerminalCommandInvocation)` returns a truthful
`ProcessingResult<Boolean>` (`data=true` only on clean completion) so `&&`
chain segments see real success/failure, and `interrupt()` handles `$
interrupt`. Both shapes are shown
in [core/terminal/TerminalProgress.md](../core/terminal/TerminalProgress.md#recommended-usage-patterns).

## Scope

This convention is written for core and is consumable by the SDK and service layers built on top of
it; their own `LogStatus.MESSAGE` call sites are refactored under their own initiatives. Core's
own audit outcome is tracked by step CNV-02 of the execution-management initiative — the original
audit (24 `MESSAGE` sites kept as milestones, the HTTP-retry message downgraded to `WARNING`) was
taken before the execution and perf modules landed, so CNV-02 re-audits the current tree; every
new module MUST classify its reporting call sites against the decision table above.
**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
