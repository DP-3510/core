# Progress contracts

**Source:** `io.github.dp3510.core.interfaces.progress`
**Audience:** consumers reporting long-running work (downloads, batch loops,
HTTP requests)
**Built-in implementations:** `TerminalProgressControllerModule` (controller),
`TerminalProgressModule` (session facade, also implements
`LxProgressContextualCompletionInt`)

Progress sessions render live footer bars in the terminal. Sessions **nest**:
`startProgress`/`startStepProgress` without an explicit parent attach to the
innermost live session automatically.

## `LxProgressControllerInt`

```java
public interface LxProgressControllerInt {
    public ProcessingResult<LxProgressSessionInt> startProgress(String progressName);
    public ProcessingResult<LxProgressSessionInt> startProgress(String progressName, String progressDescription);
    public ProcessingResult<LxProgressSessionInt> startStepProgress(String progressName, long totalSteps);
    public ProcessingResult<LxProgressSessionInt> startStepProgress(String progressName, long totalSteps, String progressDescription);
    public ProcessingResult<LxProgressSessionInt> startProgress(String progressName, String progressDescription, LxProgressSessionInt parentProgress);
    public ProcessingResult<LxProgressSessionInt> startStepProgress(String progressName, long totalSteps, String progressDescription, LxProgressSessionInt parentProgress);
    public boolean hasActiveProgress();
    public TerminalProgressState fetchActiveState();          // innermost non-final session, else null
    public List<TerminalProgressState> fetchActiveStates();  // root -> leaf snapshot
}
```

Session factory + stack inspector. `parentProgress == null` attaches to the
innermost live session — the implicit nesting rule. Obtain via
`ModuleManager.getTerminalProgressController()`; it may return `null` when no
progress controller is registered, so consumers must null-check (the HTTP
sender does exactly this).

**Usage** — the real request-scoped pattern in
`tools/network/NetworkRequestSenderModule.java`:

```java
ModuleManager.initTerminalProgressController();
LxProgressControllerInt progressController = ModuleManager.getTerminalProgressController();
if (progressController == null)
    return null;   // progress is best-effort, never fails the request

ProcessingResult<LxProgressSessionInt> startResult = progressController.startStepProgress(
    "http-request-" + host,
    maxAttempts,
    "HTTP request to [" + target + "];");
LxProgressSessionInt progress = startResult.getData();
// ... progress.advanceStep() per attempt ...
```

## `LxProgressSessionInt`

```java
public interface LxProgressSessionInt {
    public ProcessingResult<TerminalProgressState> updatePercent(int percent);
    public ProcessingResult<TerminalProgressState> updateSteps(long completedSteps);
    public ProcessingResult<TerminalProgressState> advanceStep();
    public ProcessingResult<TerminalProgressState> advanceSteps(long steps);
    public ProcessingResult<TerminalProgressState> advanceSkippedSteps(long steps);
    public ProcessingResult<TerminalProgressState> markInterrupted();
    public ProcessingResult<TerminalProgressState> complete();
    public ProcessingResult<TerminalProgressState> completeInterrupted();
    public ProcessingResult<TerminalProgressState> completeFailed();
    public TerminalProgressState fetchState();
}
```

Live session handle. Update methods return the new `TerminalProgressState`;
always end a session with one of the `complete*` variants —
`completeInterrupted`/`completeFailed` carry the terminal classification into
the final footer message. `advanceSkippedSteps` counts steps bypassed without
work (e.g. cached items).

**Usage** — the runner pattern in
`tools/progress/TerminalProgressRunnerModule.java` wraps a task and
guarantees finalization:

```java
ProcessingResult<LxProgressSessionInt> startResult =
    PROGRESS_CONTROLLER.startStepProgress(progressName, totalSteps, progressDescription);
LxProgressSessionInt progress = startResult.getData();

try {
    taskResult = task.processing(progress);   // LxProgressTaskInt
}
finally {
    // finalizeProgress picks complete/completeInterrupted/completeFailed
    // from the task result and the interrupt flag
}
```

## `LxProgressTaskInt`

```java
public interface LxProgressTaskInt {
    public ProcessingResult<Boolean> processing(LxProgressSessionInt progress);
}
```

Consumer role for work executed inside a progress session — receives the live
session and must return its `ProcessingResult` so the runner can pick the
matching `complete*` finalizer.

## `LxProgressContextualCompletionInt`

```java
public interface LxProgressContextualCompletionInt {
    public ProcessingResult<TerminalProgressState> complete(TerminalProgressFinalMessageContext finalMessageContext);
    public ProcessingResult<TerminalProgressState> completeInterrupted(TerminalProgressFinalMessageContext finalMessageContext);
    public ProcessingResult<TerminalProgressState> completeFailed(TerminalProgressFinalMessageContext finalMessageContext);
}
```

Context-carrying completion variants: the caller supplies a
`TerminalProgressFinalMessageContext` so the final footer line can embed
run-specific context (target, counts, error summary). Implemented by
`TerminalProgressModule` alongside `LxProgressSessionInt` — the session facade
exposes both surfaces.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
