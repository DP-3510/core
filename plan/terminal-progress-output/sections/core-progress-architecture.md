# Section plan — core progress architecture

- initiative: `terminal-progress-output`
- planning ownership: core progress API, state model, renderer architecture, interactive console/footer integration, interruption semantics, concurrency/thread-safety, fallback modes
- target repository: `/home/main/Projects/Repositories/own/sdks/core`
- status: planning section draft for orchestrator/master-planner assembly

This section is binding design input for implementers. It deliberately fixes names, state transitions, rendering geometry, fallback behavior, and lock ordering so implementation agents do not invent a second architecture.

## 1. Decisions made by this section

The following decisions are deliberate and must not be reopened unless implementation evidence proves them impossible:

1. **The progress row is above the input row in enhanced interactive mode.** The visual bottom unit is a composite footer block: first zero/one progress row, then the editable prompt/input rows beneath it. This is not a physically fixed terminal row; terminal scrolling makes a permanently fixed row impossible without a scroll-region redesign. The row remains at the bottom near the prompt because every output/input/progress mutation erases and redraws the composite footer as one unit.
2. **Percent is the canonical state and step-based progress is a convenience.** Public percent values are integers `0..100`. Step-based sessions derive integer percent with floor rounding. No indeterminate spinner is in scope.
3. **Single-owner reject policy is the multi-progress policy.** One console has one footer row. Starting a second non-final progress session is rejected with an unsuccessful `WARNING` result. Queueing can starve and surprise operators, latest-wins would corrupt the earlier task's completion semantics, and multi-row footers multiply geometry/concurrency scope. Rejection is deterministic and minimal.
4. **Progress renderer selection is fixed at session creation.** A session does not migrate from pre-terminal/simple rendering to enhanced footer rendering if the terminal starts later. This keeps ownership and tests deterministic. Core bootstrap finishes its progress before optional terminal startup, so the fixed rule does not weaken the required bootstrap use case.
5. **Failure is a distinct final state.** `FAILED` is required because bootstrap and SDK failure must never be represented as interruption. Failure uses the same red color family for `#` cells and numeric percent as interruption, while the immutable state and final `ProcessingResult` message/log status distinguish failure from interruption. Green is reserved for successful completion. This aligns with `sections/sdk-migration-integration-plan.md:32`.
6. **Simple and non-interactive modes do not attempt bottom/in-place rendering.** They track state normally and emit the final state through `ProcessingResult`; they do not emit carriage-return frames, cursor movement, or erase sequences. This is honest because bottom positioning and input protection are impossible there. Evidence: simple mode has no erase/redraw protection in `docs/1.5.0/terminal/README.md:58-62`.
7. **Pre-terminal rendering is best-effort transient TTY rendering, not bottom rendering.** Before terminal startup there is no editable input footer to protect. If `System.console()` is non-null, the pre-terminal renderer may write padded `\r` carriage-return frames directly to the primary output stream. It must not use cursor-up/down/erase-screen sequences and must honestly have no bottom guarantee. If no console exists, it writes no live frames.
8. **Final sequencing is strict:** mutate terminal state to a final state atomically, commit/deactivate the live visual frame, release all render/console locks, and only then construct the final `ProcessingResult<TerminalProgressState>`. Constructing that result is the required final emission. This prevents a live footer redraw after the final log and avoids lock-order inversion.
9. **Existing `$ interrupt` controller mechanics remain unchanged.** `TerminalCommandController` still interrupts the active command thread and then invokes `LxInterruptibleCommandInt.interrupt()`. No completion listener is added to `LxCommandControllerInt`, and `LxCommandInt.processing()` remains void. Progress-aware interruption is provided by a reusable adapter plus the sticky session state.
10. **The progress command adapter uses a worker task thread.** The adapter command thread starts/joins the worker. When the adapter thread is interrupted while joining, that interruption is definitive even if the worker cleared its own interrupt status. The adapter marks sticky interruption and propagates interruption to the worker. This removes the practical hook race without changing terminal controller mechanics.
11. **Adaptive width is deterministic and one-row-only.** The progress row never wraps. Width is read once, consistent with existing `ConsoleController` behavior; resize/SIGWINCH support is out of scope. Terminals narrower than the minimum live-render width degrade to simple/state-only rendering.
12. **Progress observability must not independently fail business processing.** Renderer/session creation problems are logged through `ProcessingResult`, but bootstrap/task control flow continues unless the caller independently chooses otherwise. Final progress emission still happens whenever a session exists.
13. **Live footer control sequences never pass through `ProcessingResult`, `LogOutput`, or file logging.** Only plain final progress text is included in final `ProcessingResult` messages. This is mandatory because file logging strips color `...m` sequences but not cursor/erase sequences. Evidence: `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLogSink.java:152-156`.
14. **Core version targeting is external to this section's implementation ownership.** The architecture is for exact core `1.5.1-beta-01-SNAPSHOT`, but the POM/docs/version bump steps belong to the versioning/bootstrap plan ownership. No hardcoded competing version constant is introduced.

## 2. Current-state constraints used by this design

1. `ConsoleController.writeChunk(...)` currently erases only the input line, writes output, and redraws input only after a newline: `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java:127-154`.
2. `TerminalInputStream` performs input editing under the console-controller monitor but its erase geometry knows only prompt/input rows: `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java:475-523`.
3. `\u001B[J` erases downward. The chosen progress-above-input geometry uses that behavior deliberately: once the cursor moves to the progress row, one erase-down clears progress and all input wrap rows.
4. `Terminal.start()` installs `ConsoleController` only when available and otherwise enters simple mode: `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java:152-184`.
5. `CoreBootstrap.start()` runs core startup before optional terminal startup: `core/src/main/java/io/github/dp3510/core/main/CoreBootstrap.java:27-44`. Therefore bootstrap progress cannot depend on the terminal-owned enhanced console without a behavior-breaking lifecycle redesign.
6. `$ interrupt` currently snapshots the active command under `COMMAND_LOCK`, calls `threadToInterrupt.interrupt()`, then invokes the optional hook: `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandController.java:143-173`.
7. Constructing a `ProcessingResult` emits output immediately: `core/src/main/java/io/github/dp3510/core/tools/debugging/ProcessingResult.java:61-70`. New progress/footer code must not construct one while holding the console-controller monitor.
8. Normal logging takes `LogOutput.OUTPUT_LOCK` and then reaches the console gate through `System.out`/`System.err`: `core/src/main/java/io/github/dp3510/core/tools/debugging/LogOutput.java:81-95`. The inverse edge from console lock to logging must not be introduced.
9. Canonical verification is `mvn -B -ntp -f core/pom.xml clean verify` from the repository root; see `STYLE_GUIDE.md:215-222` and `.github/workflows/ci.yml`.

## 3. Exact production structure

Paths are relative to `core/src/main/java`.

### 3.1 Interfaces in `io.github.dp3510.core.interfaces`

| Exact file | Contract role |
| --- | --- |
| `io/github/dp3510/core/interfaces/LxTerminalProgressInt.java` | one task-facing progress session |
| `io/github/dp3510/core/interfaces/LxTerminalProgressControllerInt.java` | session factory and single-footer ownership boundary |
| `io/github/dp3510/core/interfaces/LxTerminalProgressRendererInt.java` | interchangeable rendering boundary |
| `io/github/dp3510/core/interfaces/LxTerminalProgressRendererResolverInt.java` | interchangeable renderer-selection boundary |
| `io/github/dp3510/core/interfaces/LxTerminalProgressTaskInt.java` | progress-aware unit of work used by the command adapter |

These interfaces are general contracts. They must not contain bootstrap names, command names, layer names, or scenario-specific logic.

### 3.2 Progress implementation package `io.github.dp3510.core.tools.progress`

| Exact file | Role |
| --- | --- |
| `io/github/dp3510/core/tools/progress/TerminalProgress.java` | thread-safe session implementation of `LxTerminalProgressInt` |
| `io/github/dp3510/core/tools/progress/TerminalProgressController.java` | default implementation of `LxTerminalProgressControllerInt` |
| `io/github/dp3510/core/tools/progress/TerminalProgressState.java` | immutable semantic state/payload model |
| `io/github/dp3510/core/tools/progress/TerminalProgressStatus.java` | lifecycle enum |
| `io/github/dp3510/core/tools/progress/TerminalProgressMode.java` | percent/steps mode enum |
| `io/github/dp3510/core/tools/progress/TerminalProgressLineBuilder.java` | pure ANSI/plain line formatting and adaptive width policy |
| `io/github/dp3510/core/tools/progress/TerminalProgressRendererResolver.java` | production environment-sensitive renderer selection |
| `io/github/dp3510/core/tools/progress/InteractiveTerminalProgressRenderer.java` | enhanced-console footer renderer |
| `io/github/dp3510/core/tools/progress/PreTerminalProgressRenderer.java` | best-effort pre-terminal TTY renderer |
| `io/github/dp3510/core/tools/progress/SimpleTerminalProgressRenderer.java` | no-live-output fallback renderer for terminal simple mode, narrow terminals, and safety fallback |

### 3.3 Terminal implementation package `io.github.dp3510.core.terminal.tools`

| Exact file | Role |
| --- | --- |
| `io/github/dp3510/core/terminal/tools/TerminalFooterLine.java` | immutable generic footer-line payload with colored/plain text and width metadata |
| `io/github/dp3510/core/terminal/tools/TerminalProgressCommandAdapter.java` | reusable `LxInterruptibleCommandInt` adapter for progress-aware tasks |
| `io/github/dp3510/core/terminal/tools/SttyCommandExecutor.java` | small shared Unix `stty` execution module extracted from existing console logic |
| `io/github/dp3510/core/terminal/tools/TerminalWidthProbe.java` | terminal-width probe using `SttyCommandExecutor` |
| existing `ConsoleController.java` | owns enhanced output gate and generic one-line footer composition |
| existing `TerminalInputStream.java` | owns raw input editing and participates in composite footer geometry |
| existing `terminal/available_commands/main/ClearCommand.java` | uses enhanced console-aware clear when available, preserving simple fallback |

`TerminalFooterLine` is generic rather than progress-specific so `ConsoleController` does not learn task/state semantics. The progress line builder is the only progress-specific formatter.

### 3.4 Module wiring changes

1. `ModuleManager` gains a process-wide `LxTerminalProgressControllerInt` module field, getter, setter/clear seam, and idempotent initializer:
   ```java
   private volatile static LxTerminalProgressControllerInt TERMINAL_PROGRESS_CONTROLLER;

   public static LxTerminalProgressControllerInt getTerminalProgressController()
   public static void setTerminalProgressController(LxTerminalProgressControllerInt terminalProgressController)
   public static void initTerminalProgressController()
   ```
   The default initializer constructs `new TerminalProgressController()`. The setter accepts a replacement implementation for embedding/tests; passing `null` deliberately clears the module so a later initializer can create the default. Getter/setter logging uses `LogStatus.INFO`, not `MESSAGE`, because this is routine module access.
2. `ModuleBuilderController.buildBasicToolsWithResult()` invokes `ModuleManager.initTerminalProgressController()` after scanner/object-mapper setup. This makes the tool available for consumers that use the builder outside bootstrap.
3. `CoreStarter` also ensures the module is initialized before creating bootstrap progress because bootstrap starts before basic tools are built.

## 4. Exact state and payload models

### 4.1 `TerminalProgressStatus`

```java
public enum TerminalProgressStatus {
    RUNNING,
    COMPLETED,
    INTERRUPTED,
    FAILED
}
```

Meaning:

- `RUNNING`: session is active; it may already have sticky interruption requested.
- `COMPLETED`: normal successful final state; percent is exactly `100`.
- `INTERRUPTED`: final state after sticky interruption; latest percent is preserved.
- `FAILED`: final state after ordinary failure; latest percent is preserved.

### 4.2 `TerminalProgressMode`

```java
public enum TerminalProgressMode {
    PERCENT,
    STEPS
}
```

### 4.3 `TerminalProgressState`

Immutable final class, not a record. Exact constructor and fields:

```java
public final class TerminalProgressState {

    private final String PROGRESS_ID;
    private final String PROGRESS_NAME;
    private final TerminalProgressMode MODE;
    private final int percent;
    private final long completedSteps;
    private final long totalSteps;
    private final TerminalProgressStatus STATUS;
    private final boolean interrupted;
    private final long updateSequence;

    public TerminalProgressState(
        String progressId,
        String progressName,
        TerminalProgressMode mode,
        int percent,
        long completedSteps,
        long totalSteps,
        TerminalProgressStatus status,
        boolean interrupted,
        long updateSequence
    )
}
```

Exact semantics:

1. `PROGRESS_ID` is controller-generated as `"terminal-progress-" + nextId`; it is unique within one controller instance.
2. `PROGRESS_NAME` is the trimmed caller-provided name, for example `core-bootstrap` or `l1-bootstrap`.
3. `percent` is always `0..100`.
4. `completedSteps` and `totalSteps` are meaningful in `STEPS` mode. In `PERCENT` mode `totalSteps` is `0` and `completedSteps` is `0`.
5. `interrupted` is sticky. Once true it never becomes false, including while `STATUS` is still `RUNNING`. This is what allows red rendering while the task unwinds.
6. `STATUS` remains `RUNNING` after `markInterrupted()` until a final completion method executes.
7. `updateSequence` starts at `0` for initial state and increments by one for every accepted mutation, including sticky interruption and final transitions.
8. In normal `COMPLETED` state `percent` is `100`; in `STEPS` mode `completedSteps == totalSteps`.
9. In `INTERRUPTED` and `FAILED` states percent/steps are the latest accepted values; they are not forced to 100.

Exact accessors are one-line getters in DP style:

```java
public String getProgressId() { return this.PROGRESS_ID; }
public String getProgressName() { return this.PROGRESS_NAME; }
public TerminalProgressMode getMode() { return this.MODE; }
public int getPercent() { return this.percent; }
public long getCompletedSteps() { return this.completedSteps; }
public long getTotalSteps() { return this.totalSteps; }
public TerminalProgressStatus getStatus() { return this.STATUS; }
public boolean getInterrupted() { return this.interrupted; }
public long getUpdateSequence() { return this.updateSequence; }
public boolean isFinal() { return this.STATUS != TerminalProgressStatus.RUNNING; }
```

The model contains no ANSI text, renderer reference, stream, command, or task logic.

### 4.4 `TerminalFooterLine`

Immutable final class in `io.github.dp3510.core.terminal.tools`, not a record:

```java
public final class TerminalFooterLine {

    private final String COLORED_TEXT;
    private final String PLAIN_TEXT;
    private final int VISIBLE_WIDTH;
    private final int ALLOCATED_VISIBLE_WIDTH;

    public TerminalFooterLine(
        String coloredText,
        String plainText,
        int visibleWidth,
        int allocatedVisibleWidth
    )
}
```

Exact semantics:

1. `COLORED_TEXT` may contain only ANSI color-select sequences ending in `m`; it must not contain newline, carriage return, cursor movement, erase, or other console-control sequences.
2. `PLAIN_TEXT` is the exact visible ASCII representation without ANSI bytes and without trailing padding.
3. `VISIBLE_WIDTH == PLAIN_TEXT.length()` because the progress line is ASCII-only.
4. `ALLOCATED_VISIBLE_WIDTH` is the fixed maximum width reserved for the line at the selected bar width, using three percent digits. Pre-terminal padding uses it; interactive erase/redraw does not need padding.
5. Getters: `getColoredText()`, `getPlainText()`, `getVisibleWidth()`, `getAllocatedVisibleWidth()`.

## 5. Exact public/protected API contracts

### 5.1 `LxTerminalProgressControllerInt`

```java
public interface LxTerminalProgressControllerInt {

    public ProcessingResult<LxTerminalProgressInt> startProgress(
        String progressName
    );

    public ProcessingResult<LxTerminalProgressInt> startStepProgress(
        String progressName,
        long totalSteps
    );

    public boolean hasActiveProgress();

    public TerminalProgressState fetchActiveState();
}
```

Exact semantics:

1. `startProgress` creates a `PERCENT` session.
2. `startStepProgress` creates a `STEPS` session; `totalSteps` must be greater than zero.
3. Both start methods reject creation when the current active session is non-final. Return:
   ```java
   ProcessingResult.error(LogStatus.WARNING, "Cannot start terminal progress [" + progressName + "] because terminal progress [" + activeName + "] is already active.")
   ```
4. A final retained session does not block replacement; the controller may keep the latest final reference for inspection but `hasActiveProgress()` is false.
5. `fetchActiveState()` returns the immutable state of the non-final active session, or `null` when none exists. It is a getter-like exception to the `ProcessingResult` rule.
6. After successful creation the controller invokes the concrete session's package-private initial-render operation so a live interactive/pre-terminal session appears at 0% immediately. An initial rendering failure is already logged by the renderer path and does not prevent returning the session.
7. Progress acquisition is observability. Callers such as bootstrap must log/continue rather than fail business startup merely because a session was rejected or rendering is unavailable.

Exact controller start workflow for both factory methods:

1. Validate input outside `CONTROLLER_LOCK`.
2. Resolve the renderer through the injected resolver outside `CONTROLLER_LOCK`, because resolution may inspect `ModuleManager`/terminal state and construct routine results.
3. If resolution fails, substitute the simple fallback renderer as specified in section 8.4; the original resolution failure remains logged.
4. Enter `CONTROLLER_LOCK`; re-check whether the retained active session is non-final, allocate the next progress id, construct `TerminalProgress`, publish it as the active session, and leave the lock.
5. Invoke `renderInitial()` outside `CONTROLLER_LOCK`.
6. Construct the successful start result outside all locks with the session as payload.

If two threads race, only the thread that publishes under `CONTROLLER_LOCK` can win. A thread that loses after resolver creation discards its unused renderer without writing anything.

### 5.2 `LxTerminalProgressInt`

```java
public interface LxTerminalProgressInt {

    public ProcessingResult<TerminalProgressState> updatePercent(
        int percent
    );

    public ProcessingResult<TerminalProgressState> updateSteps(
        long completedSteps
    );

    public ProcessingResult<TerminalProgressState> advanceStep();

    public ProcessingResult<TerminalProgressState> advanceSteps(
        long steps
    );

    public ProcessingResult<TerminalProgressState> markInterrupted();

    public ProcessingResult<TerminalProgressState> complete();

    public ProcessingResult<TerminalProgressState> completeInterrupted();

    public ProcessingResult<TerminalProgressState> completeFailed();

    public TerminalProgressState fetchState();
}
```

Exact method semantics:

#### `updatePercent(int percent)`

- Valid only in `PERCENT` mode.
- Valid range is inclusive `0..100`; invalid input does not mutate or render.
- Percent regression is allowed because the percent API is generic and cannot know whether the caller is correcting an estimate. Step-based progress is the monotonic convenience API.
- Accepted mutation increments `updateSequence` and renders if the colored line changed and the frame is not stale.

#### `updateSteps(long completedSteps)`

- Valid only in `STEPS` mode.
- `completedSteps` must be `0..totalSteps`.
- Percent is floor-derived without overflow using `BigDecimal` or equivalently safe exact arithmetic:
  `(completedSteps * 100) / totalSteps`, rounded down to an integer.
- Values equal to `totalSteps` produce exactly 100 but do not by themselves finalize the session; callers still invoke `complete()` so final emission happens deliberately.

#### `advanceStep()` / `advanceSteps(long steps)`

- Valid only in `STEPS` mode.
- `advanceStep()` delegates conceptually to `advanceSteps(1)`.
- `steps` must be positive and must not make `completedSteps` exceed `totalSteps`; overflow/out-of-range input does not mutate or render.
- These methods are the bootstrap-friendly monotonic API. A caller may count intentionally skipped deterministic phases as advanced milestones, but the generic progress model does not pretend to know domain skip semantics.

#### `markInterrupted()`

- Valid in either mode while non-final.
- Sets sticky `interrupted=true` and increments `updateSequence`; repeated calls while already interrupted are idempotent successful no-ops.
- Does not finalize the session and does not force a final `ProcessingResult`.
- Causes subsequent rendering to use red `#` cells and red numeric percent even though `STATUS` is still `RUNNING`.
- If the session is already final, returns unsuccessful `WARNING` with the current state payload and performs no mutation/rendering.

#### `complete()`

- Finalizes exactly once.
- If sticky `interrupted` is false, final status is `COMPLETED`, percent is forced to 100, and step-based completed steps are forced to `totalSteps`.
- If sticky `interrupted` is true, final status is forced to `INTERRUPTED` and latest percent/steps are preserved. A sticky-interrupted session can never become green through `complete()`.
- After visual commit/deactivation, normal completion emits:
  ```java
  ProcessingResult.success(LogStatus.MESSAGE,
      "Terminal progress [" + progressName + "] completed: " + plainLine + ".",
      finalState)
  ```
- If sticky interruption dominated, completion instead emits the interrupted result described under `completeInterrupted()`.

#### `completeInterrupted()`

- Atomically marks sticky interruption and finalizes as `INTERRUPTED` in one state transition when the session is still running.
- Preserves latest percent/steps.
- Commits/deactivates the visual frame first, then emits:
  ```java
  ProcessingResult.error(LogStatus.WARNING,
      "Terminal progress [" + progressName + "] interrupted: " + plainLine + ".",
      finalState)
  ```
- The result is intentionally unsuccessful because the represented task did not complete normally.

#### `completeFailed()`

- Finalizes ordinary failure as `FAILED` unless sticky interruption is already true; sticky interruption always takes precedence and produces `INTERRUPTED` instead.
- Preserves latest percent/steps.
- Commits/deactivates the visual frame first, then emits:
  ```java
  ProcessingResult.error(LogStatus.ERROR,
      "Terminal progress [" + progressName + "] failed: " + plainLine + ".",
      finalState)
  ```

#### Final-call race semantics

1. The first final transition wins under the session state lock. Later final methods return unsuccessful `WARNING` with the already-final state payload and do not render or emit another final-state result.
2. Renderer commit failure does not suppress the one final `ProcessingResult`; the renderer failure is already logged and final state emission is required independently of visual availability.
3. Update methods after final return unsuccessful `WARNING` with the current immutable state payload and do not render.
4. Every final emission uses the normal `success/error(..., data)` factories, not `successWithDataOutput`/`errorWithDataOutput`; the state must not be recursively dumped into the log. The human-readable plain line is already in the message.

### 5.3 `LxTerminalProgressRendererInt`

```java
public interface LxTerminalProgressRendererInt {

    public ProcessingResult<Boolean> render(
        TerminalFooterLine footerLine
    );

    public ProcessingResult<Boolean> commitFinal(
        TerminalFooterLine footerLine
    );

    public boolean isLive();

    public int fetchTerminalWidth();

    public String fetchRendererName();
}
```

Exact semantics:

1. `render` means “draw/update a transient live frame if this renderer supports one.” It must not emit through `ProcessingResult` as a user-facing milestone; its own routine result is `INFO` and normally muted.
2. `commitFinal` means “commit/deactivate the visual representation owned by this renderer.” It does not construct the user-facing final progress-state result; the session does that after this method returns.
3. Payload `true` means a separate visible frame was written. Payload `false` with a successful result means rendering was deliberately skipped/no-op because this mode has no safe live output. Payload failure means an actual operational rendering failure.
4. `isLive`, `fetchTerminalWidth`, and `fetchRendererName` are simple getter-like exceptions.
5. Renderer implementations receive already formatted `TerminalFooterLine` objects. They do not calculate percent, colors, state transitions, or task semantics.

### 5.4 `LxTerminalProgressRendererResolverInt`

```java
public interface LxTerminalProgressRendererResolverInt {

    public ProcessingResult<LxTerminalProgressRendererInt> processing();
}
```

The method is the module entry point because resolution is the module's single operation. Production resolution must not write output and must be safe without a TTY.

### 5.5 `LxTerminalProgressTaskInt`

```java
public interface LxTerminalProgressTaskInt {

    public ProcessingResult<Boolean> processing(
        LxTerminalProgressInt progress
    );
}
```

Exact semantics:

1. The task receives the already-started session and performs domain work/updates.
2. The task returns success/failure so the adapter can distinguish normal completion from ordinary failure.
3. Implementations must not finalize the session; the adapter owns finalization. Document this in implementation docs.
4. Tasks remain cooperative interruption citizens: blocking operations should respond to interruption and long loops should check interruption. The adapter propagates interruption but cannot kill non-cooperative code.

### 5.6 Concrete construction and initial-render wiring

`TerminalProgressController` exact constructors:

```java
public TerminalProgressController() {
    this(new TerminalProgressRendererResolver(), new TerminalProgressLineBuilder());
}

public TerminalProgressController(
    LxTerminalProgressRendererResolverInt rendererResolver,
    TerminalProgressLineBuilder lineBuilder
)
```

Constructor nulls in the second form are replaced by those production defaults rather than thrown; operational validation still applies to session creation inputs. The no-arg constructor is the one used by `ModuleManager.initTerminalProgressController()`.

`TerminalProgress` exact constructor is package-private because ownership must go through the controller:

```java
TerminalProgress(
    String progressId,
    String progressName,
    TerminalProgressMode mode,
    long totalSteps,
    LxTerminalProgressRendererInt renderer,
    TerminalProgressLineBuilder lineBuilder
)
```

It creates initial immutable state at sequence `0`, percent `0`, `RUNNING`, not interrupted. It performs no rendering in the constructor. The controller then invokes this package-private operational method exactly once after publishing ownership:

```java
ProcessingResult<TerminalProgressState> renderInitial()
```

`renderInitial()` uses the same render/coalescing path as later updates. Tests in the same package may construct/inject directly, while consumers use only the controller interface.

## 6. Validation and `ProcessingResult` logging semantics

### 6.1 Validators

Every public operational method in controller/session/renderers has a private `validateInputArgs(...)` immediately after getters/setters according to the class hierarchy. Validators check one cohesive condition per `if`, construct the concrete `ProcessingResult.error(...)` before returning false, and are themselves wrapped in `try/catch` returning false on exception.

Exact validation requirements:

1. `progressName`: non-null and non-empty after `trim()`; the stored name is the trimmed value.
2. `totalSteps`: greater than zero for `STEPS` creation.
3. `percent`: `0 <= percent <= 100`.
4. `completedSteps`: `0 <= completedSteps <= totalSteps`.
5. `steps`: positive and, after addition, not greater than `totalSteps`.
6. `terminalWidth` passed to the line builder/renderer validation: positive integer; values below `MIN_TERMINAL_WIDTH` are normalized only for final/plain formatting, while live renderer selection remains responsible for disabling live output below the minimum.
7. `TerminalProgressState`: non-null and internally consistent (`percent` range, non-negative step counts, non-null mode/status, non-empty id/name). The builder validates before formatting.
7. `TerminalFooterLine`: non-null; colored/plain text non-null; plain text non-empty; no CR/LF; `visibleWidth == plainText.length()`; `allocatedVisibleWidth >= visibleWidth`; allocated width strictly smaller than renderer/console terminal width so at least one terminal column remains as wrap safety margin.
8. Footer-line colored text is scanned for ANSI escapes. Every `ESC [` sequence must end in `m` after only digits/semicolons; malformed sequences and final bytes such as `A`, `B`, `C`, `D`, `H`, `J`, or `K` are rejected. This prevents a renderer caller from injecting cursor control into the one-row footer invariant.
9. Null renderer/resolver/task/controller arguments are rejected by operational methods; constructors use safe defaults only where explicitly stated below.

Standard caller shape remains:

```java
if (!validateInputArgs(...))
    return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
```

### 6.2 Logging levels

| Operation | Result shape | Status | Rationale |
| --- | --- | --- | --- |
| controller/session creation | success with session payload | `INFO` | routine; muted by default |
| accepted update/advance | success with state payload | `INFO` | routine high-frequency; muted by default |
| rejected invalid input | unsuccessful | `ERROR` | caller/programming error |
| update after final | unsuccessful with current state payload | `WARNING` | expected race/unusual state |
| second session while active | unsuccessful | `WARNING` | ownership conflict, not system failure |
| sticky interruption mark | success with state payload | `INFO` | `$ interrupt` already emits operator-visible request message |
| normal final | success with state payload | `MESSAGE` | operator milestone, required final emission |
| interrupted final | unsuccessful with state payload | `WARNING` | unusual but cooperative/expected terminal state |
| failed final | unsuccessful with state payload | `ERROR` | ordinary failure |
| renderer no-op fallback | success payload `false` | `INFO` | deliberate degradation, not failure |
| renderer operational failure | unsuccessful | `ERROR` or `EXCEPTION` | actual output/composition problem |

Final emission honors existing console/file output toggles. The progress system must not bypass them. If a user mutes `MESSAGE`, `WARNING`, or `ERROR`, construction still returns the result object but console/file visibility follows existing `ProcessingResult` rules.

## 7. Exact ANSI visual contract

### 7.1 Plain shape

The canonical visible line is exactly:

```text
<[<filled-cells><empty-cells>] <percent>%>
```

Where:

1. The line starts with `<`, then `[`.
2. Filled cells are `#`.
3. Empty cells are `.`.
4. After `]` there is one space, the integer percent digits without padding, `%`, then `>`.
5. The line contains only ASCII visible characters.
6. The plain representation has no trailing spaces and no ANSI bytes.

At terminal width 80, bar width is 70. Exact examples:

```text
0%:   <[......................................................................] 0%>
38%:  <[##########################............................................] 38%>
100%: <[######################################################################] 100%>
```

For 38% at width 80 the exact cell counts are 26 `#` and 44 `.` because filled cells are floor(`38 * 70 / 100`).

### 7.2 Width algorithm

`TerminalProgressLineBuilder` owns these constants:

```java
public static final int DEFAULT_TERMINAL_WIDTH = 80;
public static final int FIXED_VISIBLE_OVERHEAD = 9;
public static final int WRAP_SAFETY_MARGIN = 1;
public static final int MIN_BAR_WIDTH = 3;
public static final int MIN_TERMINAL_WIDTH = 13;
```

Derivation:

1. Fixed visible punctuation is `<`, `[`, `]`, one space, `%`, `>` = 6 cells.
2. Three cells are reserved for the maximum integer percent digits `100`, so `FIXED_VISIBLE_OVERHEAD = 6 + 3 = 9`.
3. One wrap-safety column is reserved because exact-width auto-wrap behavior is terminal-dependent.
4. `MIN_TERMINAL_WIDTH = FIXED_VISIBLE_OVERHEAD + MIN_BAR_WIDTH + WRAP_SAFETY_MARGIN = 13`.
5. For any positive input width, formatting uses `effectiveWidth = max(MIN_TERMINAL_WIDTH, terminalWidth)` so final/plain logs can always be generated.
6. `barWidth = max(MIN_BAR_WIDTH, effectiveWidth - FIXED_VISIBLE_OVERHEAD - WRAP_SAFETY_MARGIN)`.
7. `filledCells = floor(percent * barWidth / 100)`; `emptyCells = barWidth - filledCells`.
8. `allocatedVisibleWidth = FIXED_VISIBLE_OVERHEAD + barWidth`, which is at most `effectiveWidth - WRAP_SAFETY_MARGIN`.
9. Width is captured/selected at session creation. Resize events do not mutate an existing session because core currently reads terminal width once and has no resize handling.

Live rendering is disabled when the actual terminal width is below `MIN_TERMINAL_WIDTH`; the resolver chooses the simple renderer. Formatting still normalizes to width 13 for final plain text so final logs remain structurally correct even though they may wrap on a pathological terminal.

### 7.3 Color constants and exact segmentation

Use the existing terminal color family:

```java
private static final String RESET = "\u001B[0m";
private static final String GREEN = "\u001B[32m";
private static final String YELLOW = "\u001B[33m";
private static final String RED = "\u001B[31m";
```

Exact color policy:

1. **Running, not interrupted:** `#` cells green; numeric percent digits yellow; `<`, `[`, `]`, `.` cells, space, `%`, and `>` remain default terminal color.
2. **Completed:** the complete plain line is green, including all punctuation and `%`. This implements the confirmed “all green at 100%” requirement.
3. **Sticky interrupted or final interrupted:** `#` cells red; numeric percent digits red; dots/brackets/percent sign/punctuation remain default terminal color.
4. **Failed:** same red `#` and red numeric percent family as interruption; final state/message/log status distinguish failure. Green is never used.
5. Empty colored segments are omitted rather than emitting meaningless color/reset pairs around an empty string.

Exact running construction at non-zero partial progress is conceptually:

```text
"<[" + GREEN + hashes + RESET + dots + "] " + YELLOW + percentDigits + RESET + "%>"
```

Exact interrupted/failed construction at non-zero partial progress is conceptually:

```text
"<[" + RED + hashes + RESET + dots + "] " + RED + percentDigits + RESET + "%>"
```

Exact completed construction is:

```text
GREEN + plainLine + RESET
```

### 7.4 File/final plain representation

1. Final `ProcessingResult` messages embed `TerminalFooterLine.getPlainText()` only.
2. No ANSI color sequence is embedded in final messages even on console. The separately committed interactive final frame supplies the colored visual artifact.
3. No `\r`, cursor movement, or erase sequence is ever embedded in a `ProcessingResult` message or data payload.
4. File logs therefore contain the plain bar naturally, for example:
   ```text
   Terminal progress [core-bootstrap] completed: <[######################################################################] 100%>.
   ```
   Exact width depends on the selected renderer width.

## 8. Renderer implementations and fallback behavior

### 8.1 `InteractiveTerminalProgressRenderer`

Constructor seam:

```java
public InteractiveTerminalProgressRenderer(
    ConsoleController consoleController
)
```

Behavior:

1. `fetchTerminalWidth()` delegates to `consoleController.fetchTerminalWidth()`.
2. `isLive()` is true and `fetchRendererName()` returns `"interactive-footer"`.
3. `render(footerLine)` delegates to `consoleController.renderFooterLine(footerLine)` and returns that result.
4. `commitFinal(footerLine)` delegates to `consoleController.commitFooterLine(footerLine)` and returns that result.
5. It contains no direct stream writes, ANSI composition, state logic, or scenario logic.

### 8.2 `PreTerminalProgressRenderer`

Constructor seams:

```java
public PreTerminalProgressRenderer(
    PrintStream targetStream,
    boolean consoleAttached,
    int terminalWidth
)
```

Behavior:

1. `fetchRendererName()` returns `"pre-terminal-transient"`.
2. `isLive()` returns `consoleAttached`.
3. If `consoleAttached` is false, `render` and `commitFinal` write nothing and return successful `INFO` payload `false`.
4. If `consoleAttached` is true, `render` writes exactly one transient frame:
   - carriage return `\r`;
   - colored line;
   - spaces up to `allocatedVisibleWidth` so changing percent digit counts cannot leave stale characters;
   - flush.
5. The renderer must not write `\n` in `render`, and must not write cursor-up/down, erase-line, erase-screen, or scroll-region sequences.
6. `commitFinal` writes `\r` + final colored line padded to allocated width + `\n` only when console output is attached. It then marks live output closed. No live frame is written in non-console mode.
7. Writes are serialized by the renderer instance lock. The implementation uses the capture-exception-and-log-after-lock pattern; no `ProcessingResult` is constructed inside that lock.
8. This renderer is honest best-effort output only: ordinary logs can interleave or scroll the frame, and there is no bottom/footer guarantee before console installation. It never reads or buffers `System.in` and never enables raw mode.
9. The default production constructor is not required; the resolver explicitly injects `System.out`, `System.console() != null`, and the probed/default width. Tests inject a `PrintStream` over `ByteArrayOutputStream`.

### 8.3 `SimpleTerminalProgressRenderer`

Constructor seam:

```java
public SimpleTerminalProgressRenderer(
    int terminalWidth
)
```

Behavior:

1. `fetchRendererName()` returns `"simple-state-only"`.
2. `isLive()` is false.
3. `render` validates its input and otherwise writes nothing, returning successful `INFO` payload `false`.
4. `commitFinal` validates its input and otherwise writes nothing, returning successful `INFO` payload `false`.
5. The final progress state remains visible through the session's final `ProcessingResult` plain-line message, subject to normal output toggles.
6. This renderer is used for terminal simple mode, narrow terminals, and as the safety fallback if resolver/interactive construction fails. A pre-terminal session without a console instead uses the pre-terminal renderer in its no-output mode, preserving the accurate renderer category. Both modes write no live frames. This renderer must never emit `\r`, ANSI cursor movement, or erase sequences.

### 8.4 `TerminalProgressRendererResolver` selection

Production resolution algorithm, in exact order:

1. Fetch `Terminal` through `ModuleManager.getTerminal()`.
2. If terminal is non-null, `terminal.fetchTerminalEnabled()` is true, and `terminal.fetchConsoleController()` is non-null:
   - if `consoleController.fetchTerminalWidth() >= TerminalProgressLineBuilder.MIN_TERMINAL_WIDTH`, return `new InteractiveTerminalProgressRenderer(consoleController)`;
   - otherwise return `new SimpleTerminalProgressRenderer(consoleController.fetchTerminalWidth())`.
3. If terminal is non-null and enabled but has no enhanced console controller, return `new SimpleTerminalProgressRenderer(TerminalProgressLineBuilder.DEFAULT_TERMINAL_WIDTH)`.
4. Otherwise the session is pre-terminal:
   - `consoleAttached = System.console() != null`;
   - if console is attached, probe width through `TerminalWidthProbe`; on probe failure use `DEFAULT_TERMINAL_WIDTH` because width probing is observability, not a business failure;
   - return `new PreTerminalProgressRenderer(System.out, consoleAttached, selectedWidth)`.
5. If an unexpected resolution failure occurs, the controller uses `new SimpleTerminalProgressRenderer(DEFAULT_TERMINAL_WIDTH)` after the failure has been logged. It does not fail task progress solely because renderer resolution failed.

`TerminalWidthProbe` uses `SttyCommandExecutor` with the same timeout/error behavior currently present in `ConsoleController`. `SttyCommandExecutor` is extracted without changing raw-mode behavior.

## 9. Exact interactive footer composition design

### 9.1 Composite footer invariants

While enhanced console mode is installed, these invariants are mandatory:

1. The visible editable/footer region is one atomic block:
   - optional one-row progress/footer line first;
   - optional editable prompt/input row(s) immediately beneath it.
2. The progress/footer row never wraps. Validation rejects any allocated width that does not fit with the safety margin.
3. The input row may wrap exactly as it does today. Existing visible-width limitations for wide Unicode input are not expanded in this initiative.
4. All footer mutations occur while holding the `ConsoleController` monitor: ordinary output, progress render/final commit, input key echo/editing, input submission, clear, and console restoration.
5. The logical cursor remains in the input row while input is active. Because progress is above input, drawing progress then newline then input naturally leaves the cursor in the input row; no cursor-down/up restoration is needed after drawing.
6. Ordinary output sequence is always erase complete footer -> write output chunk -> redraw complete footer when the chunk ended with `\n`.
7. If output does not end with `\n`, the existing partial-output rule is preserved: the footer is not redrawn into the middle of that partial line. The logical footer line is updated in memory, and the latest state is drawn when output reaches a newline or when user input forces the documented fresh-line behavior.
8. No thread writes progress frames directly to `System.out` in enhanced mode. They go through `ConsoleController` original-stream composition under its lock.
9. No `ProcessingResult` is constructed while holding the `ConsoleController` monitor.

### 9.2 New/changed `ConsoleController` state

Add private fields:

```java
private String footerLineColoredText;
private boolean footerLineActive;
```

Constructor defaults are `null` and `false`.

Existing `waitingForCommand` should become `volatile` or be consistently accessed under the controller monitor as part of this concurrency cleanup; do not broaden this into unrelated terminal redesign.

### 9.3 New `ConsoleController` API

```java
public ProcessingResult<Boolean> renderFooterLine(
    TerminalFooterLine footerLine
);

public ProcessingResult<Boolean> commitFooterLine(
    TerminalFooterLine footerLine
);

public ProcessingResult<Boolean> clearConsole();

public boolean fetchFooterLineActive();

public String fetchFooterLineColoredText();
```

Exact `renderFooterLine` behavior:

1. Validate outside the console lock.
2. Update `footerLineColoredText` and `footerLineActive=true` under the lock even if the physical footer is temporarily hidden by partial output.
3. If a physical footer block is currently drawn, erase it and redraw it with the new line.
4. Else if the cursor is at line start, draw the footer now.
5. Else return success payload `false`: the line was stored but not drawn because output is mid-line. No newline is invented and no partial application output is erased.
6. Construct the return `ProcessingResult` only after leaving the lock. Success messages distinguish rendered versus stored-for-line-boundary.

Exact `commitFooterLine` behavior:

1. Validate outside the console lock.
2. Under the lock, if the physical footer block is drawn, erase it.
3. If it is not drawn and the cursor is not at line start, write one `\n` first. This preserves existing partial output by terminating it instead of corrupting it.
4. Write `footerLine.getColoredText() + "\n"` directly to the original stdout. This becomes static scrollback output.
5. Clear `footerLineColoredText` and set `footerLineActive=false`.
6. Mark cursor at line start and redraw the remaining input-only footer if input is active.
7. Leave the lock and only then return a successful `INFO` result payload `true`.
8. If an exception occurs, capture it inside the lock but construct `ProcessingResult.error(LogStatus.EXCEPTION, ..., e)` after leaving the lock.

Exact `clearConsole` behavior:

1. Erase the physical footer if drawn.
2. Write `\u001B[H\u001B[2J` directly to original stdout and flush.
3. Mark cursor at line start.
4. Redraw the complete current footer at the cleared top-left area, including active progress and input.
5. Return the result after leaving the lock.

### 9.4 `TerminalInputStream` composition changes

Add one physical-drawn tracking field:

```java
private boolean footerLineDrawn;
```

This is distinct from `ConsoleController.footerLineActive`: active means logically owned by a session; drawn means physically present on screen right now.

Add synchronized getter-like accessors used by `ConsoleController`:

```java
public boolean fetchCursorAtLineStart();
public boolean fetchFooterBlockDrawn(); // inputLineDrawn || footerLineDrawn
```

Introduce footer-level methods while preserving existing public method names as delegates:

```java
public void eraseFooter();
public void redrawFooter();

public void eraseInputLine();  // remains, delegates to eraseFooter()
public void redrawInputLine(); // remains, delegates to redrawFooter()
```

Exact erase geometry:

1. If neither `inputLineDrawn` nor `footerLineDrawn`, do nothing.
2. Let `inputCursorRow` be the existing zero-based row of the editing cursor relative to the first input row: `fetchCursorColumn() / terminalWidth` when input is drawn.
3. Let `rowsAboveCursor` be `inputCursorRow + 1` when both progress/footer row and input are drawn, because progress is one row above input; otherwise `inputCursorRow` when only input is drawn; otherwise `0` when only the progress row is drawn.
4. Write exactly:
   ```text
   "\r" + ("\u001B[<rowsAboveCursor>A" when rowsAboveCursor > 0) + "\u001B[J"
   ```
5. Set `inputLineDrawn=false`, `footerLineDrawn=false`, and `cursorAtLineStart=true`.

Exact redraw geometry:

1. If footer line is logically active, write its colored text and mark `footerLineDrawn=true`.
2. If input is active after writing the progress row, write `\n` so input starts immediately below it.
3. Draw prompt/buffer using the existing input drawing/cursor positioning logic when input is active; this sets `inputLineDrawn=true` and leaves the editing cursor correctly positioned.
4. If only the progress row is drawn, cursor remains at the end of that row and `cursorAtLineStart=false`.
5. Do not write any trailing newline after the input row; the input row remains editable.

`startLineSession()` exact behavior adjustment:

1. If input is already physically drawn, return as today.
2. If a progress-only footer is physically drawn, erase it first so it can be redrawn above the new prompt rather than leaving it stranded.
3. Else preserve existing behavior: if cursor is not at line start, write one `\n` before starting input.
4. Set prompt/input active state according to `fetchWaitingForCommand()` and redraw the composite footer.

`drawInputLine()` exact behavior adjustment:

1. If any physical footer block is drawn, erase the complete footer.
2. Else if cursor is not at line start, write one `\n` first, preserving the documented fresh-line behavior after partial output.
3. Redraw the complete footer.
4. Keep the existing append-at-end optimization in `insertChars(...)`: when editing at the end and the input line is drawn, direct echo is still valid because progress is above input and does not need to move when input wraps downward.

### 9.5 Ordinary logs behavior

`ConsoleController.writeChunk(...)` changes only the composition target, not stream ownership:

1. erase complete physical footer;
2. write chunk to the original target stream and flush;
3. mark whether cursor is at line start based on the final byte;
4. if final byte was `\n`, redraw complete footer;
5. otherwise leave it physically undrawn until newline/input behavior as described.

Visual result for newline-terminated logs:

```text
<[##########################............................................] 38%>
> typed-so-far
```

becomes:

```text
log line
<[##########################............................................] 38%>
> typed-so-far
```

Thus the footer stays at the bottom adjacent to input without a scroll-region hack.

### 9.6 Key input behavior

1. Key processing remains serialized on the console-controller monitor.
2. A progress update cannot interleave inside a key echo/edit because both use the same monitor.
3. Mid-line edits that require redraw erase/redraw the complete footer.
4. End-of-line printable echo remains direct when safe.
5. History, cursor movement, UTF-8 decoding, and control-key semantics remain unchanged.

### 9.7 Input submission behavior

`submitLine()` must become footer-aware. Exact sequence under the console lock:

1. Copy the current buffer to `line`.
2. Erase the complete footer.
3. Re-emit the submitted line as static terminal scrollback in the same visible form: prompt when it was drawn + `line` + `\n`.
4. Store history and pending bytes exactly as current logic does.
5. Clear buffer/cursor and mark input inactive/not drawn exactly as current logic does.
6. Redraw the remaining footer. If progress is active, it appears as a progress-only row beneath the submitted line.

The next terminal read erases that progress-only row and redraws the normal composite block, yielding stable visual order:

```text
> $ long-task
<[##########################............................................] 38%>
> ·
```
In the last row `·` represents the empty editable position after the trailing prompt space; it is notation only, not output text.

This is a deliberate correction; simply echoing `\n` as current code does would strand the progress row above the submitted line.

### 9.8 `$ clear` behavior

Modify `ClearCommand` only at its output boundary:

1. If `ModuleManager.getTerminal()` exists and `terminal.fetchConsoleController()` is non-null, call `consoleController.clearConsole()`.
2. Otherwise preserve the exact existing simple-mode output `System.out.print("\033[H\033[2J"); System.out.flush();`.
3. Do not change command registration, command threading, or the `$ clear` name.

Enhanced-mode clear therefore cannot strand or corrupt the footer; simple-mode behavior remains as-is.

### 9.9 Console restoration behavior

`restoreConsole()` erases the complete physical footer before restoring streams/raw mode. It does not attempt to finalize progress state because console restoration does not know session ownership. Active progress finalization remains the task/session owner's responsibility. Reorder raw-mode disabling/result construction so no `ProcessingResult` is constructed while holding the console lock.

### 9.10 Narrow terminals and no-corruption rule

1. Interactive footer rendering is selected only when width is at least 13.
2. `renderFooterLine`/`commitFooterLine` revalidate that allocated width is strictly below actual console width.
3. Violations are rejected before writing; they must not emit a wrapping row.
4. Input wrapping calculations continue using the existing simple cell-count model. Unicode display-width improvement is explicitly out of scope.
5. One console monitor is the only footer-write serialization point. Renderer/session locks are never held while a `ProcessingResult` is constructed, and console code never calls back into session/state logic.

## 10. Interruption semantics and command adaptation

### 10.1 Session-level sticky semantics

1. `markInterrupted()` is the sticky interruption signal. It is idempotent while running.
2. Sticky state changes color immediately/red on the next accepted render even if the task performs cleanup updates before exiting.
3. Once sticky, `complete()` cannot produce a green/normal completion; it finalizes as `INTERRUPTED`.
4. Sticky interruption takes precedence over `completeFailed()` when both occur.
5. Final emission happens only in the task-controlled finalization path, never inside the interrupt hook itself. The hook is too early to be the “last possible moment.”

### 10.2 `TerminalProgressCommandAdapter` exact design

Package: `io.github.dp3510.core.terminal.tools`.

Implements `LxInterruptibleCommandInt` and therefore also remains a valid `LxCommandInt`; no command interface changes are required.

Constructors:

```java
public TerminalProgressCommandAdapter(
    String progressName,
    LxTerminalProgressControllerInt progressController,
    LxTerminalProgressTaskInt task
);

public TerminalProgressCommandAdapter(
    String progressName,
    long totalSteps,
    LxTerminalProgressControllerInt progressController,
    LxTerminalProgressTaskInt task
);
```

The first creates percent-mode sessions; the second creates step-mode sessions. Constructor nulls are stored/validated operationally rather than throwing.

Fields, conceptually:

```java
private final Object TASK_LOCK;
private final String PROGRESS_NAME;
private final long TOTAL_STEPS;
private final boolean STEP_BASED;
private final LxTerminalProgressControllerInt PROGRESS_CONTROLLER;
private final LxTerminalProgressTaskInt TASK;

private volatile boolean interruptionRequested;
private volatile boolean taskFailed;
private volatile LxTerminalProgressInt progress;
private volatile Thread taskThread;
```

Exact `processing()` algorithm:

1. Validate `progressName`, controller, task, and step total. On failure construct the concrete error result and return; the interface-fixed method remains void.
2. Start the appropriate session through the injected controller. If creation fails, construct a higher-level error such as `"Cannot proceed, failed to start terminal progress."` and return; existing controller result already carries details.
3. Publish the session to `volatile progress` before starting the worker.
4. If `interruptionRequested` is already true because the hook raced ahead of worker startup, immediately call `markInterrupted()`.
5. Create an anonymous `Runnable` worker (no lambda) whose `run()` invokes `TASK.processing(progress)`. Catch exceptions, log them as `EXCEPTION`, and set `taskFailed=true`. If the returned result is null/unsuccessful, set `taskFailed=true`.
6. Create `new Thread(runnable)`, name it `"terminal-progress-task-" + normalizeThreadName(progressName)`, and do not explicitly set daemon status; Java inherits the creating terminal-command thread's daemon flag.
7. Publish/start the worker and join it in a loop on the adapter command thread.
8. If `join` throws `InterruptedException`, this is definitive evidence that the adapter command thread was interrupted even though `join` clears the interrupt status. In the catch block: set `interruptionRequested=true`, call `markInterrupted()`, interrupt the worker, do not reinstate the interrupt flag yet, and continue joining. Do not abandon a non-cooperative worker because existing `$ interrupt` semantics are cooperative.
9. After the worker ends, determine final precedence exactly: sticky/requested interruption first, task failure second, normal completion third.
10. In a `finally` owned by the adapter command thread, invoke exactly one of `completeInterrupted()`, `completeFailed()`, or `complete()` according to that precedence. This is the last possible task-controlled moment before `TerminalCommandController.executeCommand(...)` returns/cleans active state.
11. Only after final progress emission, restore the adapter thread interrupt flag if the join interruption was caught. This preserves correct thread status for outer infrastructure without letting the flag be lost before finalization.

Exact `interrupt()` hook algorithm:

1. Set `interruptionRequested=true` first.
2. Snapshot `progress` and `taskThread` without holding a lock that rendering/logging might need.
3. If progress exists, call `markInterrupted()` outside any adapter lock. This turns the live frame red as early as possible.
4. If the worker exists, call `worker.interrupt()`.
5. If the session has not started yet, return success anyway; the published flag is applied when `processing()` starts the session.
6. If progress is already final, treat marking as a non-final-ordering no-op and return success for the hook because thread interruption was still requested; the already-final warning result has been logged by the session.
7. Catch exceptions into `ProcessingResult.error(LogStatus.EXCEPTION, "Exception while interrupting terminal progress command.", e)`.

### 10.3 Hook-race analysis

The existing controller order remains thread interrupt first, hook second. The adapter removes the practical race as follows:

1. Domain work does not finalize progress directly; only the adapter command thread finalizes after worker completion.
2. If interruption reaches the adapter thread while the worker is still running, the interrupted `join` is definitive even if the worker cleared its own interrupt status.
3. If interruption arrives before the worker/session startup window, the volatile hook flag is applied during startup.
4. If the worker genuinely finished before the interrupt request reached the adapter thread, normal completion is the correct ordering, not a lost race.
5. The hook remains useful because it marks red early and propagates interruption even if the adapter thread is momentarily outside `join`.

Residual honesty: for code that uses a progress session directly without this adapter, core cannot guarantee last-moment final emission because `LxCommandInt` has no completion result contract and the controller has no completion listener. Such commands must implement `LxInterruptibleCommandInt` and use their own `try/finally`, or preferably be adapted to `LxTerminalProgressTaskInt`. This limitation is inherent to preserving `$ interrupt` mechanics and must be documented rather than hidden.

## 11. Thread-safety and lock-order design

### 11.1 State/session locks

`TerminalProgress` uses:

1. immutable state snapshots in a `volatile TerminalProgressState state` field;
2. `STATE_LOCK` only for atomic check-and-set transitions;
3. `RENDER_LOCK` only to serialize visual frames and staleness/coalescing decisions;
4. `lastRenderedColoredText`, guarded by `RENDER_LOCK`.

Exact mutation/render separation:

1. Validate outside locks.
2. Enter `STATE_LOCK`; check final/mode/range; construct the next immutable state; assign it; capture whether this caller won a final transition.
3. Leave `STATE_LOCK` before building lines, calling renderers, or constructing operational results.
4. Build `TerminalFooterLine` outside locks.
5. Enter `RENDER_LOCK`; skip stale non-final frames when a newer `updateSequence` already exists; skip duplicate non-final frames when colored text is unchanged; invoke renderer render/commit.
6. Leave `RENDER_LOCK`; construct/return the operation result.

### 11.2 Coalescing/staleness policy

1. Content-based coalescing is mandatory: unchanged colored non-final frames are not redrawn.
2. Sequence-based staleness is mandatory: if two update threads pass state mutation in order A then B, frame A must not overwrite newer frame B merely because A reaches the renderer later. Inside `RENDER_LOCK`, a non-final snapshot with sequence lower than the current volatile state sequence is skipped.
3. Final frames are never skipped as stale; the final transition increments sequence and updates after final are rejected.
4. No time-based throttle is introduced. Integer percent plus cell-level/content coalescing is deterministic and avoids hidden loss of final/interruption color transitions.

### 11.3 Lock ordering

Allowed order, with no reverse edges introduced by new code:

```text
TerminalProgressController.CONTROLLER_LOCK
    -> TerminalProgress state read only through volatile immutable reference

TerminalProgress.RENDER_LOCK
    -> renderer implementation lock
    -> ConsoleController monitor / target PrintStream lock

LogOutput.OUTPUT_LOCK
    -> System.out/System.err
    -> ConsoleController monitor
```

Rules:

1. Never call renderer/console while holding `STATE_LOCK` or controller lock.
2. Never construct the session-level update/final `ProcessingResult<TerminalProgressState>` while holding `STATE_LOCK`, `RENDER_LOCK`, adapter locks, or the console monitor.
3. Renderer methods must release their implementation/target/console locks before constructing their own routine `ProcessingResult<Boolean>` return object. Because the session invokes a renderer while serializing frames under `RENDER_LOCK`, such renderer-owned routine results may technically be constructed beneath `RENDER_LOCK`; this is deliberately safe only because the lock graph remains acyclic and no console/input path ever waits for `RENDER_LOCK`. The required final user-facing progress-state result is still constructed only after `RENDER_LOCK` is released.
4. Console/footer methods use a local `caughtException`/outcome variable inside the synchronized block and construct their result after monitor exit. In particular, `ProcessingResult` construction inside `ConsoleController`/`TerminalInputStream` progress paths is forbidden while the console monitor is held.
5. Console code must not call `TerminalProgress`, controller, resolver, or `LogOutput`; it only manipulates footer strings/input geometry.
6. `TerminalCommandController.COMMAND_LOCK` is unchanged and independent. The adapter hook does not render while holding any adapter lock; volatile snapshots are enough.
7. `PrintStream` writes can still be interrupted by runtime errors only; exceptions are captured and reported after lock exit where the surrounding API permits.

## 12. Core bootstrap usage contract for this architecture

Detailed bootstrap/version editing may be assembled by another planning owner, but the core progress architecture fixes this usage contract.

### 12.1 Bootstrap session shape

1. `CoreStarter.processing(Environment)` is the instrumentation point, so direct `CoreStarter` use and facade `CoreBootstrap` use both receive progress.
2. Session name is exactly `"core-bootstrap"`.
3. Session mode is `STEPS` with a static superset total of exactly `12` steps.
4. A static superset is chosen over dynamic total mutation because it never visually regresses and treats intentionally disabled full-bootstrap phases as deterministic skipped milestones.
5. The early custom-client attempt is not a progress milestone because it is conditional and its result is intentionally ignored.
6. Optional terminal startup in `CoreBootstrap` is outside the L0 core-start session; core progress completes before terminal initialization/startup.
7. If session creation is rejected because unrelated progress is active, core bootstrap continues without progress; the conflict is already logged as progress-ownership failure.
8. Progress operation failure does not override the original core startup result. Business/module failures are represented by the existing core result plus progress failure finalization when a session exists.

### 12.2 Exact static milestone table

| Step | Milestone | Advance point |
| ---: | --- | --- |
| 1 | Runtime environment stored in `ModuleManager` | after `ModuleManager.setEnvironment(currentEnvironment)` returns |
| 2 | Basic configuration module build attempted | after `buildBasicConfigModules(...)` returns |
| 3 | Basic tools build attempted | after `buildBasicToolsWithResult()` returns |
| 4 | File logging start attempted | after `fileLoggingController.startWithResult()` returns |
| 5 | Basic lifecycle/start marker and auto-start decision reached | after the `CORE_AUTO_START` branch is known |
| 6 | Additional configuration modules attempted or intentionally skipped | full path: after builder returns; basic-only path: skipped advancement |
| 7 | Environment-secret loading attempted or intentionally skipped | full path: after loader returns; basic-only path: skipped advancement |
| 8 | Default HTTP-client build attempted or intentionally skipped | full path: after builder returns; basic-only path: skipped advancement |
| 9 | Trust-every-one HTTP-client build attempted or intentionally skipped | full path: after builder returns; basic-only path: skipped advancement |
| 10 | Remote-secret loading attempted or intentionally skipped | full path: after loader returns; basic-only path: skipped advancement |
| 11 | Final configured HTTP-client build attempted or intentionally skipped | full path: after builder returns; basic-only path: skipped advancement |
| 12 | Bootstrap finalization reached | immediately before final successful completion/failure finalization |

Rules:

1. Steps 6-11 are advanced as skipped milestones in the `CORE_AUTO_START=false` path, then step 12/final completion occurs. Skipping means “not required by configuration,” not failure.
2. If a phase fails, advance the attempted phase when it returned, then call `completeFailed()` and preserve the existing early-return error result.
3. If an exception escapes before a phase can be advanced, finalize failure at the latest current state; do not fabricate unattempted progress.
4. Successful completion calls `complete()`, which forces 100/12 even if a future refactor miscounts a skip advancement.
5. Core bootstrap does not mark itself interrupted merely because terminal `$ interrupt` exists; `$ interrupt` cannot target bootstrap under the current order. External wrapping through `TerminalProgressCommandAdapter` can make sticky interruption accurate.
6. Progress rendering during bootstrap is normally `PreTerminalProgressRenderer` because terminal starts later. If a consumer intentionally starts/enables the terminal before invoking core bootstrap, resolver may select interactive mode; both are valid because selection occurs at session creation.

## 13. Testability design without a TTY

### 13.1 Production seams intentionally provided

1. `TerminalProgressController` constructor injection:
   ```java
   public TerminalProgressController(
       LxTerminalProgressRendererResolverInt rendererResolver,
       TerminalProgressLineBuilder lineBuilder
   )
   ```
   The no-arg constructor wires production defaults. Tests inject a fake resolver returning a recording renderer.
2. `PreTerminalProgressRenderer` constructor injection of `PrintStream`, console-attached boolean, and width.
3. `InteractiveTerminalProgressRenderer` constructor injection of `ConsoleController`.
4. `ConsoleController` already accepts original output/error/input streams. Add a package-private/test-oriented constructor overload accepting explicit terminal width so footer tests can exercise width policy without `stty` or `System.console()`.
5. `ModuleManager.setTerminalProgressController(...)` allows a fake controller in bootstrap tests and `null` cleanup.
6. Existing `LogOutput.setSink(...)` captures final `ProcessingResult` output without a TTY, as already proven by `CoreBootstrapTest`.
7. Existing `PipedInputStream` terminal tests show input can be driven without a TTY. Do not call `ConsoleController.processing()` in these tests; construct the controller directly so no `stty` or interactive console is required.

### 13.2 Exact test helper seams

Use test-local anonymous classes or a test helper implementing `LxTerminalProgressRendererInt` that records:

- every `TerminalFooterLine` passed to `render`;
- every `TerminalFooterLine` passed to `commitFinal`;
- invocation order/count;
- configurable failure behavior.

A test-local resolver returns that recording renderer. No production test-only renderer is required.

### 13.3 Required unit tests

Add these focused tests; none require a TTY:

1. `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilderTest.java`
   - width 80 at 0/38/100 has exact bar width 70 and exact 0/26/70 filled counts;
   - plain text has no ANSI and exact `<[...] NN%>` shape;
   - running ANSI wraps `#` green and digits yellow, not dots/brackets;
   - completed entire line is green;
   - sticky interrupted/failed `#` and digits are red;
   - width below 13 normalizes formatting but resolver/live policy treats actual width below 13 as non-live.
2. `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressTest.java`
   - invalid percent/total/step input does not mutate;
   - step percent uses floor rounding without overflow;
   - `complete()` forces 100/total and emits exactly one final state;
   - `markInterrupted()` is sticky, repeated marking is idempotent, and later cleanup updates render red;
   - sticky `complete()` finalizes interrupted, never green;
   - `completeInterrupted()` preserves latest percent;
   - `completeFailed()` produces failed distinct state, and sticky interruption wins over failure;
   - update/final methods after final are rejected without a second final commit;
   - concurrent updates do not allow an older frame to overwrite a newer frame.
3. `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressControllerTest.java`
   - percent and step factories create correct modes;
   - second non-final session is rejected with `WARNING`;
   - a new session is accepted after finalization;
   - injected fake resolver is used and initial 0% render occurs;
   - controller ownership is safe under concurrent start attempts.
4. `core/src/test/java/io/github/dp3510/core/tools/progress/PreTerminalProgressRendererTest.java`
   - captured stream receives `\r` frames padded to allocated width with no newline during live updates;
   - final commit ends with newline;
   - output contains no cursor-up/down or erase-screen/line sequence;
   - consoleAttached=false writes nothing but returns successful payload false.
5. `core/src/test/java/io/github/dp3510/core/terminal/tools/ConsoleFooterCompositionTest.java`
   - use captured `ByteArrayOutputStream` original stdout/stderr and piped/byte input, never `processing()`;
   - partial typed input plus active footer redraw preserves prompt/buffer order progress row first, input row second;
   - newline output produces erase sequence before log and redraw after log;
   - non-newline output does not redraw/corrupt footer and a later newline/key input redraws latest stored state;
   - input submission emits one static submitted line and then progress-only/footer composition in correct order;
   - final commit writes colored final line plus newline before the final input redraw and clears active footer state;
   - clear writes clear sequence and redraws active footer;
   - no test requires `System.console()` or `stty`.
6. `core/src/test/java/io/github/dp3510/core/terminal/tools/TerminalProgressCommandAdapterTest.java`
   - normal task completion produces one final completed green/100 commit and one final `MESSAGE` result captured through `LogOutput`;
   - interrupting the adapter through the existing `TerminalCommandController` marks sticky red, interrupts the worker, and emits exactly one final interrupted `WARNING` result before command cleanup;
   - task failure produces `FAILED`, not `INTERRUPTED`;
   - hook-before-start race is handled by the volatile interruption flag;
   - a task that clears its own interrupt status still finalizes interrupted because adapter `join` interruption is definitive;
   - existing `TerminalCommandControllerTest` interruption/scanner tests continue to pass unchanged.
7. `core/src/test/java/io/github/dp3510/core/main/CoreStarterProgressTest.java`
   - fake/captured progress controller proves the exact 12-step model;
   - `CORE_AUTO_START=false` advances steps 6-11 as skipped and completes successfully;
   - forced basic-module failure finalizes failed rather than interrupted;
   - progress creation rejection does not change the existing bootstrap result;
   - captured final messages use plain text with no cursor-control sequences.

### 13.4 Exact verification commands

Canonical full verification from repository root:

```bash
git diff --check
mvn -B -ntp -f core/pom.xml clean verify
```

Focused commands after tests exist:

```bash
mvn -B -ntp -f core/pom.xml -Dtest=TerminalProgressLineBuilderTest,TerminalProgressTest,TerminalProgressControllerTest,PreTerminalProgressRendererTest test
mvn -B -ntp -f core/pom.xml -Dtest=ConsoleFooterCompositionTest,TerminalProgressCommandAdapterTest,TerminalCommandControllerTest,TerminalTest test
mvn -B -ntp -f core/pom.xml -Dtest=CoreStarterProgressTest,CoreBootstrapTest,ColdStartBootstrapTest,BackwardCompatibilityTest test
```

These targeted commands use standard Surefire selection already supported by the repository's Surefire setup; the canonical full command remains authoritative.

## 14. Minimal implementation steps for this ownership area

External/shared gates referenced below: these steps intentionally exclude POM/version/documentation/SDK work owned by other plan sections. Each implementation step must be independently reviewed before acceptance.

Explicit independence notes: `core-progress-02-line-builder` and `core-progress-03-console-footer` are independent after contracts and may run in the same wave because their `touches` lists do not overlap. `core-progress-06-module-wiring` and `core-progress-07-command-adapter` are independent after the session/controller step and may run in the same wave. The four test steps are independent after bootstrap integration because they touch disjoint test files; they are ordered numerically only for readability. All other dependencies are intentional.

### Step core-progress-01-contracts — Add progress contracts and immutable models

- id: core-progress-01-contracts
- stage: implementation
- title: Add progress contracts and immutable models
- goal: Create the exact interfaces, enums, `TerminalProgressState`, and `TerminalFooterLine` payload without behavior logic.
- depends_on: []
- touches: [`core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressInt.java`, `core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressControllerInt.java`, `core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressRendererInt.java`, `core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressRendererResolverInt.java`, `core/src/main/java/io/github/dp3510/core/interfaces/LxTerminalProgressTaskInt.java`, `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressState.java`, `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressStatus.java`, `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressMode.java`, `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalFooterLine.java`]
- inputs: [sections 3-5, `STYLE_GUIDE.md`]
- outputs: [compiling contract/model skeletons with exact fields/signatures]
- acceptance:
  - All listed files exist with exact package/class/interface names and no records, lambdas, streams, `var`, `Optional`, or enhanced-for production idioms.
  - `TerminalProgressState` and `TerminalFooterLine` are immutable final classes with exact constructor/getter semantics.
  - Interfaces contain exactly the signatures in section 5 unless a compile-required trivial formatting variation is needed.
  - `mvn -B -ntp -f core/pom.xml clean verify` passes.
- size: one contract/model boundary

### Step core-progress-02-line-builder — Implement adaptive ANSI/plain line builder

- id: core-progress-02-line-builder
- stage: implementation
- title: Implement adaptive ANSI/plain line builder
- goal: Implement the exact width algorithm, color segmentation, plain representation, and validation in `TerminalProgressLineBuilder`.
- depends_on: [core-progress-01-contracts]
- touches: [`core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilder.java`]
- inputs: [sections 4, 6, 7, `TerminalProgressState`, `TerminalFooterLine`]
- outputs: [production line builder]
- acceptance:
  - Width constants and formulas exactly match section 7.2.
  - Width-80 examples exactly match section 7.1 counts/shape.
  - Running/completed/interrupted/failed ANSI segmentation exactly matches section 7.3.
  - Builder returns `ProcessingResult<TerminalFooterLine>` and validates state/width consistently.
  - No cursor movement/erase sequence is generated.
  - `mvn -B -ntp -f core/pom.xml clean verify` passes.
- size: one pure formatting module

### Step core-progress-03-console-footer — Implement enhanced composite footer composition

- id: core-progress-03-console-footer
- stage: implementation
- title: Implement enhanced composite footer composition
- goal: Refactor `ConsoleController`/`TerminalInputStream` around the exact atomic footer invariants, including partial-output behavior, submission, clear, restoration, and lock-safe result construction.
- depends_on: [core-progress-01-contracts]
- touches: [`core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java`, `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java`, `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/ClearCommand.java`, `core/src/main/java/io/github/dp3510/core/terminal/tools/SttyCommandExecutor.java`, `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalWidthProbe.java`]
- inputs: [sections 2, 6, 9, existing `ConsoleController`, `TerminalInputStream`, `ClearCommand`]
- outputs: [footer-aware enhanced console composition and shared width/`stty` modules]
- acceptance:
  - Footer row is above input and all sequences/invariants in section 9 are implemented.
  - Existing `eraseInputLine`/`redrawInputLine` names remain as delegates; no terminal command interface changes occur.
  - `$ clear` uses enhanced `clearConsole()` when available and exact simple output otherwise.
  - New/modified console paths do not construct `ProcessingResult` while holding the console monitor.
  - Raw-mode save/restore and width-read behavior remain operationally equivalent after `SttyCommandExecutor` extraction.
  - `mvn -B -ntp -f core/pom.xml clean verify` passes.
- size: one console/input composition concern

### Step core-progress-04-renderers-resolver — Implement renderer modules and environment resolver

- id: core-progress-04-renderers-resolver
- stage: implementation
- title: Implement renderer modules and environment resolver
- goal: Implement interactive, pre-terminal, and simple renderers plus production selection/fallback rules.
- depends_on: [core-progress-02-line-builder, core-progress-03-console-footer]
- touches: [`core/src/main/java/io/github/dp3510/core/tools/progress/InteractiveTerminalProgressRenderer.java`, `core/src/main/java/io/github/dp3510/core/tools/progress/PreTerminalProgressRenderer.java`, `core/src/main/java/io/github/dp3510/core/tools/progress/SimpleTerminalProgressRenderer.java`, `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressRendererResolver.java`]
- inputs: [sections 5, 7, 8, 9, console footer implementation]
- outputs: [three interchangeable renderer modules and resolver]
- acceptance:
  - Renderer interface methods/result payload semantics match section 5.3 exactly.
  - Interactive renderer delegates to console footer methods and owns no direct stream writes.
  - Pre-terminal renderer emits only padded `\r` transient frames on an attached console and no cursor/erase control sequences.
  - Simple renderer emits no live output and returns successful payload false.
  - Resolver selection/narrow-terminal/no-TTY fallback follows section 8.4 exactly.
  - `mvn -B -ntp -f core/pom.xml clean verify` passes.
- size: one renderer module group

### Step core-progress-05-session-controller — Implement progress state machine and ownership controller

- id: core-progress-05-session-controller
- stage: implementation
- title: Implement progress state machine and ownership controller
- goal: Implement `TerminalProgress` and `TerminalProgressController` with exact state transitions, sticky interruption, final emission sequencing, reject ownership, coalescing, and lock separation.
- depends_on: [core-progress-04-renderers-resolver]
- touches: [`core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgress.java`, `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressController.java`]
- inputs: [sections 4-6, 10.1, 11]
- outputs: [thread-safe session implementation and default controller]
- acceptance:
  - Every method in section 5.2 has exact validation/mutation/final semantics.
  - Final state is emitted exactly once through `ProcessingResult<TerminalProgressState>` after renderer commit/deactivation and outside locks.
  - Sticky interruption cannot become green and dominates failure.
  - Concurrent ownership start rejects all but one non-final session.
  - Content coalescing and sequence staleness follow section 11.2.
  - No `ProcessingResult` construction occurs while holding state/render/controller locks.
  - `mvn -B -ntp -f core/pom.xml clean verify` passes.
- size: one state-machine/controller concern

### Step core-progress-06-module-wiring — Register progress controller as a core module

- id: core-progress-06-module-wiring
- stage: implementation
- title: Register progress controller as a core module
- goal: Add replaceable process-wide progress-controller wiring to `ModuleManager` and initialize it as a basic core tool.
- depends_on: [core-progress-05-session-controller]
- touches: [`core/src/main/java/io/github/dp3510/core/main/ModuleManager.java`, `core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderController.java`]
- inputs: [sections 3.4, 5.1, 11]
- outputs: [process-wide replaceable progress-controller module]
- acceptance:
  - `ModuleManager` exposes exactly the getter/setter/initializer contract in section 3.4.
  - Default initialization is idempotent/thread-safe and uses `TerminalProgressController`.
  - Null setter cleanup/replacement seam is available for embedding/tests.
  - `buildBasicToolsWithResult()` initializes the controller without changing object-mapper/scanner behavior.
  - `mvn -B -ntp -f core/pom.xml clean verify` passes.
- size: one module-wiring concern

### Step core-progress-07-command-adapter — Implement interruption-aware command adapter

- id: core-progress-07-command-adapter
- stage: implementation
- title: Implement interruption-aware command adapter
- goal: Implement `TerminalProgressCommandAdapter` with worker-thread join interruption detection, sticky red marking, final precedence, and unchanged `LxCommandInt` compatibility.
- depends_on: [core-progress-05-session-controller]
- touches: [`core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalProgressCommandAdapter.java`]
- inputs: [sections 5.5, 10, existing `TerminalCommandController` behavior]
- outputs: [reusable progress-aware `LxInterruptibleCommandInt` adapter]
- acceptance:
  - Adapter implements `LxInterruptibleCommandInt` without modifying `LxCommandInt`, `LxInterruptibleCommandInt`, or `TerminalCommandController`.
  - Worker thread is anonymous-class based, named as specified, and inherits daemon status from the creating command thread.
  - Join interruption is definitive, marks sticky red, propagates to worker, and finalizes before adapter return.
  - Final precedence is interrupted > failed > completed.
  - Final progress emission occurs exactly once and before command-controller cleanup can occur.
  - No lambda/stream/record/var/Optional/enhanced-for idiom is introduced.
  - `mvn -B -ntp -f core/pom.xml clean verify` passes.
- size: one adapter/interruption concern

### Step core-progress-08-bootstrap-integration — Wire core bootstrap milestones

- id: core-progress-08-bootstrap-integration
- stage: implementation
- title: Wire core bootstrap milestones
- goal: Instrument `CoreStarter` with the exact 12-step static-superset progress model while preserving existing bootstrap control flow/results.
- depends_on: [core-progress-06-module-wiring]
- touches: [`core/src/main/java/io/github/dp3510/core/main/CoreStarter.java`]
- inputs: [section 12, `research/core-bootstrap-versioning.md`, existing `CoreStarter`]
- outputs: [core bootstrap progress creation/advancement/finalization]
- acceptance:
  - Session name/mode/total are exactly `core-bootstrap`/`STEPS`/`12`.
  - Milestones and failure/skip rules match section 12.2 exactly; early custom-client attempt is not a milestone.
  - Optional terminal startup remains outside the L0 session and after core startup.
  - Existing `processing()`/`processingWithResult()` signatures and `ProcessingResult<Boolean>` return contract are unchanged.
  - Progress session creation/update failure does not override core startup control flow.
  - Ordinary bootstrap failure finalizes failed, not interrupted.
  - `mvn -B -ntp -f core/pom.xml clean verify` passes.
- size: one bootstrap integration concern

### Step core-progress-09-unit-tests — Add pure progress/renderer/controller tests

- id: core-progress-09-unit-tests
- stage: tests
- title: Add pure progress/renderer/controller tests
- goal: Prove formatting, state transitions, ownership, fallback rendering, final emission, and concurrency semantics without a TTY.
- depends_on: [core-progress-08-bootstrap-integration]
- touches: [`core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilderTest.java`, `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressTest.java`, `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressControllerTest.java`, `core/src/test/java/io/github/dp3510/core/tools/progress/PreTerminalProgressRendererTest.java`]
- inputs: [section 13.3 items 1-4, implemented progress classes, fake renderer/resolver seams]
- outputs: [four focused no-TTY test classes]
- acceptance:
  - Every bullet in section 13.3 items 1-4 is covered.
  - Tests use captured streams/fake renderers and do not require `System.console()`, `stty`, or live terminal input.
  - `mvn -B -ntp -f core/pom.xml -Dtest=TerminalProgressLineBuilderTest,TerminalProgressTest,TerminalProgressControllerTest,PreTerminalProgressRendererTest test` passes.
  - Full `mvn -B -ntp -f core/pom.xml clean verify` passes.
- size: one pure test class group

### Step core-progress-10-console-tests — Add console footer composition tests

- id: core-progress-10-console-tests
- stage: tests
- title: Add console footer composition tests
- goal: Prove exact erase/write/redraw geometry around logs, input editing, submission, final commit, clear, narrow validation, and partial output without a TTY.
- depends_on: [core-progress-08-bootstrap-integration]
- touches: [`core/src/test/java/io/github/dp3510/core/terminal/tools/ConsoleFooterCompositionTest.java`]
- inputs: [section 9, section 13.3 item 5, implemented console composition]
- outputs: [captured-stream console composition test class]
- acceptance:
  - Every bullet in section 13.3 item 5 is covered with captured streams/piped input.
  - Test assertions include ordering of erase/output/redraw and progress-above-input composition, not only presence of substrings.
  - No test invokes `ConsoleController.processing()` or requires `stty`/TTY.
  - `mvn -B -ntp -f core/pom.xml -Dtest=ConsoleFooterCompositionTest test` passes.
  - Full `mvn -B -ntp -f core/pom.xml clean verify` passes.
- size: one console test concern

### Step core-progress-11-interruption-tests — Add adapter and regression interruption tests

- id: core-progress-11-interruption-tests
- stage: tests
- title: Add adapter and regression interruption tests
- goal: Prove sticky interruption/final timing through existing `$ interrupt` mechanics while preserving all current command-controller behavior.
- depends_on: [core-progress-08-bootstrap-integration]
- touches: [`core/src/test/java/io/github/dp3510/core/terminal/tools/TerminalProgressCommandAdapterTest.java`, `core/src/test/java/io/github/dp3510/core/terminal/TerminalCommandControllerTest.java`, `core/src/test/java/io/github/dp3510/core/terminal/TerminalTest.java`]
- inputs: [section 10, section 13.3 item 6, existing terminal tests]
- outputs: [adapter interruption tests plus regression adjustments only if required]
- acceptance:
  - Every bullet in section 13.3 item 6 is covered.
  - Existing `$ interrupt` registration, active-thread interruption, hook invocation, scanner unblocking, non-interactive command behavior, and `$` routing tests still pass.
  - Captured output proves exactly one interrupted final progress emission before active command cleanup.
  - `mvn -B -ntp -f core/pom.xml -Dtest=TerminalProgressCommandAdapterTest,TerminalCommandControllerTest,TerminalTest test` passes.
  - Full `mvn -B -ntp -f core/pom.xml clean verify` passes.
- size: one interruption test concern

### Step core-progress-12-bootstrap-tests — Add core bootstrap progress tests

- id: core-progress-12-bootstrap-tests
- stage: tests
- title: Add core bootstrap progress tests
- goal: Prove exact bootstrap milestone counts, skip behavior, failure distinction, final plain output, and no regression to existing bootstrap contracts.
- depends_on: [core-progress-08-bootstrap-integration]
- touches: [`core/src/test/java/io/github/dp3510/core/main/CoreStarterProgressTest.java`, `core/src/test/java/io/github/dp3510/core/CoreBootstrapTest.java`, `core/src/test/java/io/github/dp3510/core/ColdStartBootstrapTest.java`, `core/src/test/java/io/github/dp3510/core/BackwardCompatibilityTest.java`]
- inputs: [section 12, section 13.3 item 7, existing bootstrap tests]
- outputs: [bootstrap progress tests and minimal regression updates]
- acceptance:
  - Every bullet in section 13.3 item 7 is covered.
  - Reflection/backward-compatibility tests still prove legacy void and result-returning `CoreStarter` signatures.
  - Captured final progress messages contain plain text and no cursor/erase control sequences.
  - `mvn -B -ntp -f core/pom.xml -Dtest=CoreStarterProgressTest,CoreBootstrapTest,ColdStartBootstrapTest,BackwardCompatibilityTest test` passes.
  - `git diff --check` passes.
  - Full `mvn -B -ntp -f core/pom.xml clean verify` passes.
- size: one bootstrap test concern

## 15. Open questions and explicit limitations

No blocking design question remains for this ownership area. The major user-sensitive choices are decided above: reject ownership, failure red but semantically distinct, progress-above-input composite footer, behavior-preserving pre-terminal fallback, no simple-mode live rendering, fixed-width/no-resize behavior, and worker-based interruption adaptation.

Explicit limitations implementers/docs must state honestly:

1. Enhanced mode does not use a terminal scroll region; “bottom” means continuously recomposed footer near the prompt, not a permanently fixed physical row.
2. Pre-terminal frames are best-effort transient output and can interleave/scroll with bootstrap logs; they cannot be bottom-positioned before console ownership exists.
3. Simple/non-interactive mode intentionally has no live progress frames; final `ProcessingResult` is the honest completion representation.
4. Terminal resize is unsupported because current console width is read once.
5. Unicode display-width editing remains the existing approximate cell-count behavior; this initiative does not solve grapheme width.
6. Progress-unaware legacy commands cannot magically gain accurate incremental progress by wrapping. They must either be rewritten as `LxTerminalProgressTaskInt` or use the session directly with their own interruption/finally discipline.
7. This section does not approve or perform any commit, push, pull request, merge, tag, release, POM version edit, SDK edit, or documentation edit.
