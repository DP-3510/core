# Core terminal progress internals — research for nested/multi-session progress

## 1. Mandate and scope

Research mandate: document core's terminal progress subsystem deeply enough to design
NESTED/multi-session progress bars ("every observable action gets its own bar, parents stay
live while inner bars run"). Target repo: `/home/main/Projects/Repositories/own/sdks/core`
(read-only). All `path:line` references below are relative to that repo root; all sources are
under `core/src/main/java/io/github/dp3510/core/` unless stated otherwise.

## 2. Confirmed facts

### 2.1 TerminalProgressController — single-active-session enforcement

`tools/progress/TerminalProgressController.java`:

- Holds exactly one session reference: `private volatile TerminalProgress activeProgress;`
  (line 19) plus `private long nextProgressId;` (line 20), guarded by
  `CONTROLLER_LOCK` (line 15, locked at line 241).
- `startProgressInternal` (lines 229–262) is the single funnel for all four public starters
  (`startProgress` PERCENT at :147–167, `startStepProgress` STEPS at :170–192).
  Under `CONTROLLER_LOCK` it checks `activeProgress != null && !state.isFinal()`; if a
  non-final session exists it does **not** overwrite — it returns
  `ProcessingResult.error(LogStatus.WARNING, "Cannot start terminal progress [...] because
  terminal progress [...] is already active.")` (line 254). Only when the previous session
  is final (or null) does it increment `nextProgressId`, construct
  `new TerminalProgress("terminal-progress-" + nextProgressId, ...)` and assign
  `this.activeProgress` (lines 247–249). `renderInitial()` is invoked **after** the lock is
  released (line 256), then a `LogStatus.INFO`/`MESSAGE`-style success result returns the
  `LxTerminalProgressInt`.
- Id generation: `nextProgressId++` then `"terminal-progress-" + id` (line 248). Monotonic
  per controller instance; ids are never reused and never exposed to callers.
- `hasActiveProgress()` (lines 195–198): snapshot of `activeProgress`, true only when
  `state != null && !state.isFinal()`.
- `fetchActiveState()` (lines 201–211): returns the state only while non-final; returns
  `null` when no session or session is final. **There is no way to enumerate sessions or
  fetch a specific session by id** — the controller interface
  (`interfaces/LxTerminalProgressControllerInt.java`) exposes only the four starters plus
  these two queries.
- Renderer resolution happens per `startProgressInternal` call via
  `resolveRenderer()` (lines 283–300) → `RENDERER_RESOLVER.processing()`; on failure/null it
  falls back to `new SimpleTerminalProgressRenderer(DEFAULT_TERMINAL_WIDTH)` (line 299).
  Each session therefore gets its own renderer instance.
- Input validation rejects names/descriptions containing control chars (<32 or 127)
  (`containsUnsafeControlCharacters`, lines 214–227; used at :44–52, :132–135).

### 2.2 TerminalProgress — session lifecycle and thread-safety

`tools/progress/TerminalProgress.java` (1126 lines):

- Modes: `TerminalProgressMode` enum = `PERCENT`, `STEPS`
  (`tools/progress/TerminalProgressMode.java`). `STEPS` requires `totalSteps >= 1`;
  `PERCENT` stores `TOTAL_STEPS = 0` (constructor line 72).
- Two locks: `STATE_LOCK` guards immutable `TerminalProgressState` transitions;
  `RENDER_LOCK` guards the render queue (`pendingFooterLine`, `pendingRenderState`,
  `pendingRenderFinal`, `renderOperationActive`, `renderDriverEpoch`,
  `lastRenderedColoredText`, `finalRenderCommitted`, `finalRenderResult`) — lines 24–25,
  80–87.
- State is an immutable `TerminalProgressState` snapshot swapped under `STATE_LOCK`
  (`this.state = nextState`, e.g. lines 172, 216, 269, 317, 355, 463). `fetchState()`
  returns the volatile reference directly (line 95) — lock-free reads.
- `updatePercent(int)` (:151–188), `updateSteps(long)` (:191–235), `advanceStep()` (:238),
  `advanceSteps(long)` (:243–288), `advanceSkippedSteps(long)` (:291–336): each validates,
  mutates under `STATE_LOCK` (rejects when `isFinal()`, wrong mode, or out of remaining
  range), then calls `renderAcceptedState(nextState, false)` **outside** the state lock.
  Step percent is `(completed + skipped) * 100 / total`, `RoundingMode.DOWN`
  (`calculateStepPercent`, :1091–1099).
- `markInterrupted()` (:339–371): sets sticky `interrupted=true`, keeps `RUNNING` status.
- Completion funnel `completeWithMode(int, TerminalProgressFinalMessageContext)`
  (:427–521) behind `complete()/completeInterrupted()/completeFailed()` with and without
  a `TerminalProgressFinalMessageContext` (:374–407). Status resolution: normal →
  `COMPLETED` with percent forced 100 and steps resolved to total minus skipped
  (:448–454); interrupted (flag or mode) → `INTERRUPTED`; else `FAILED` (:455–460).
- Final-line protocol (:470–497): builds a `TerminalFooterLine` for the final frame
  (frontier pinned to `#`, `buildFooterLine` :534–550), commits it through the renderer
  (which deactivates the live frame), falls back to default-width line or
  `deactivateLiveFrameSafely()` (`commitFinal(null)`, :1043–1051) so "the console footer can
  never stay owned" (:471–472 comment). Then `clearCaptionSafely()` (:491). Only then:
  `System.out.println(finalColoredLine)` (:496) and
  `LogOutput.print(finalColoredLine, false, null, false)` (:497) — note
  `consoleOutput=false`, so the colored final line goes to **file sink only** via
  `LogOutput`; the console copy comes from `System.out.println` passing through whatever
  stream wrappers are installed. Two `ProcessingResult`s are emitted: one `finalComment`
  (MESSAGE/WARNING/ERROR by status) and one `finalBarMessage` (:502–516).
- Render pipeline `renderState` (:764–833): coalesces frames — drops frames older than the
  latest `updateSequence` and identical content (:777–784); queues at most one pending
  frame; a non-driving caller for a **final** frame blocks in
  `awaitFinalRenderCommit()` (:1053–1073, waits on `RENDER_LOCK` with interrupt tolerance).
  `driveRenderLoop` (:835–925) drains the queue, dedupes again, calls
  `invokeRenderer(finalFrame, footerLine)` (:927–956) → `RENDERER.render()` for live or
  `RENDERER.commitFinal()` for final; a stranded final frame is force-committed in the
  `finally` (:889–918) so finalizers never hang.
- Blink driver: daemon thread `terminal-progress-blink-<id>` started by `renderInitial()`
  via `startBlinkDriver()` (:552–576, daemon, 500 ms period `BLINK_PERIOD_MILLIS` :22).
  `driveBlinkLoop` (:578–615) exits when state is final, renderer `!isLive()`, or the
  render pipeline is busy; toggles `frontierCellFilled` and re-renders — one blink thread
  **per session**.
- Caption: `renderCaptionOnce()` (:958–991) emits the description row exactly once before
  the first live frame (flag set before renderer call under `RENDER_LOCK`);
  `buildCaptionLine()` (:993–1031) truncates to terminal width; `clearCaptionSafely()`
  (:1033–1041) on every final path. Pre-terminal renderer treats caption as a permanent
  scrollback line (see §2.3).
- `isFinal()` = `STATUS != RUNNING` (`TerminalProgressState.java:76`). Statuses:
  `RUNNING/COMPLETED/INTERRUPTED/FAILED` (`TerminalProgressStatus.java`).

### 2.3 Renderers

Interface `interfaces/LxTerminalProgressRendererInt.java`: `render(TerminalFooterLine)`,
`commitFinal(TerminalFooterLine)`, `renderCaption(TerminalFooterLine)`, `clearCaption()`,
`isLive()`, `fetchTerminalWidth()`, `fetchRendererName()`.

- `InteractiveTerminalProgressRenderer` (`tools/progress/InteractiveTerminalProgressRenderer.java`)
  — wraps `ConsoleController`; implements `LxTerminalLeaseOwnerInt` with `FOOTER_OWNER =
  this` (lines 29, 80). `isLive()` = consoleController != null (:35). `render` →
  `CONSOLE_CONTROLLER.renderFooterLine(footerLine, FOOTER_OWNER)` (:80);
  `commitFinal` releases caption lease then commits footer, and on any path sets
  `footerSessionAlive = false` in `finally` (:88–116) so a leftover lease is reclaimable as
  stale. `renderCaption`/`clearCaption` → `renderCaptionLine`/`releaseCaptionLease`.
- `PreTerminalProgressRenderer` (`tools/progress/PreTerminalProgressRenderer.java`) — used
  before the interactive terminal exists (or in tests). Owns a
  `TransientProgressFooterController` only when `consoleAttached && targetStream != null`
  (:33). `commitFinal` calls `FOOTER_CONTROLLER.commit()` then sets `liveOutputClosed`
  (:92–125). `renderCaption` writes the caption as a permanent scrollback line through
  `writeAppChunk` (:128–158); `clearCaption` is a no-op (:161–170).
- `SimpleTerminalProgressRenderer` (`tools/progress/SimpleTerminalProgressRenderer.java`) —
  `isLive()=false` (:25); render/commit/caption all no-op successes (:51–103). Fallback used
  for narrow terminals (< `MIN_TERMINAL_WIDTH=13`) and resolver failure.
- `TerminalProgressRendererResolver` (`tools/progress/TerminalProgressRendererResolver.java`)
  — picks per session: if `ModuleManager.fetchTerminal().fetchConsoleController()` has
  `fetchConsoleStreamsInstalled()` and width ≥ 13 → Interactive (:30–34); narrow → Simple
  (:36); terminal enabled but no console streams → Simple (:39–40); else
  `PreTerminalProgressRenderer(System.out, consoleAttached, probedWidth)` (:42–56) or
  Simple when `System.console()==null`… actually: `consoleAttached` decides pre-terminal vs
  simple via width (:53–56).
- `TerminalProgressLineBuilder` (`tools/progress/TerminalProgressLineBuilder.java`) —
  constants `DEFAULT_TERMINAL_WIDTH=80`, `MAX_WIDTH_DIVISOR=3`, `FIXED_VISIBLE_OVERHEAD=10`,
  `WRAP_SAFETY_MARGIN=1`, `MIN_BAR_WIDTH=3`, `MIN_TERMINAL_WIDTH=13` (:15–20). Builds one
  `TerminalFooterLine` per frame: effective width = clamp(terminalWidth, min 13,
  terminalWidth/3 max) (:170–171), bar width = effective − 10 − 1 (:175), `#`/`.` cells with
  optional blinking frontier cell (:179–187), percent text with ≤2 decimals (:210–220),
  colors yellow running / green completed / red interrupted+failed (:239–264), ETA suffix
  ` · ~HH:MM:SS left` only when it fits and never shrinks the bar (:266–320, uses
  velocity-between-samples clamped to since-start average). Strict state validation
  (:28–151) including percent↔steps consistency.
- `TransientProgressFooterController` (`tools/progress/TransientProgressFooterController.java`)
  — **the critical piece for "logging must work same well"**. Owns the single bottom-row
  footer slot of a pre-terminal session:
  - Static process-wide guard: `INSTALLED_WRAPPER` + `INSTALL_LOCK` (:21–22). `ensureInstalled()`
    (:220–266) wraps **both** `System.out` and `System.err` in `FooterAwareOutputStream`s
    **only when the session owns the real console streams** (`ORIGINAL_STREAM == System.out`,
    :236–237); a second controller fails with "console output stream is already wrapped by
    another footer session" (:242–243) — a second hard single-session gate, independent of
    the controller's `activeProgress`.
  - Frame protocol: `render()` (:114–173) writes `\r<body>\r` to the **original** stream,
    pads to allocated width, skips frames while application output is mid-line
    (`cursorAtLineStart`, :144–145).
  - App-write protocol `writeAppChunk` (:292–330): every write through the wrapper first
    emits `FOOTER_ERASE_SEQUENCE = "\r\u001B[K"` (:24), writes bytes, tracks line-start, and
    on newline-terminated writes redraws the footer via `redrawFooterUnderLock` (:345–355).
    This is what makes `System.out.println`/`LogOutput`/any logging "just work" while a
    footer is live.
  - `commit()` (:175–217): erases footer, terminates a partial app line, sets
    `sessionCommitted`, then `restoreInstalledStreams()` (:268–289) puts back
    `System.out`/`System.err` **before** the console controller installs its own wrappers
    (comment :275–276) — stream restore ordering is already carefully choreographed.
  - `writeRaw` (:369–379) forwards every footer/caption byte to
    `TerminalSessionCaptureController.captureDirectWrite(...)` so live frames reach
    `terminal-session.log`.

### 2.4 ConsoleController footer block (interactive mode)

`terminal/tools/ConsoleController.java`:

- Process-wide static leases under `FOOTER_LEASE_LOCK`: `ACTIVE_FOOTER_OWNER`,
  `ACTIVE_METRICS_OWNER`, `ACTIVE_CAPTION_OWNER` (:22–35). Three independent single-owner
  rows: metrics row, caption row (between metrics and progress bar), progress footer row.
- Owner liveness: `fetchLeaseOwnerAlive` (:907–922) reclaims a lease only when the owner
  implements `LxTerminalLeaseOwnerInt.isLeaseOwnerAlive()` and returns false —
  `InteractiveTerminalProgressRenderer` sets `footerSessionAlive=false` after its final
  commit, enabling stale-lease reclaim (:295–308, :378–388, :701–714, :784–794).
- `renderFooterLine(footerLine, owner)` (:278–348): rejects render when another **live**
  owner holds the lease ("owned by another progress session", :334–335); otherwise stores
  `footerLineColoredText` and repaints/redraws via `TERMINAL_INPUT_STREAM`.
- `commitFooterLine` (:356–431) and `releaseFooterLease` (:433–465): erase footer block,
  release lease, redraw input line if active.
- `writeChunk` (:238–270): every application write through `ConsoleOutputStream` first
  `eraseFooterUnderLock()`, writes, then `redrawFooterUnderLock()` on newline — same
  erase/redraw discipline as the pre-terminal wrapper, for the cooked→raw console.
- `TerminalInputStream` (`terminal/tools/TerminalInputStream.java`) draws a multi-row
  footer block: input line + metrics + caption + progress rows
  (`appendRedrawSequenceUnsafe` :626–660 orders metrics → caption → footer → input prompt);
  `eraseFooterUnsafe` (:558–596) computes cursor-up rows from drawn-row flags
  (:554–556, :598–604). **The block geometry assumes at most one row of each kind** — two
  simultaneous progress sessions cannot be represented.
- `ConsoleController.writeRawString` (:896–904) writes to `ORIGINAL_OUT` and calls
  `TerminalSessionCaptureController.captureDirectWrite` — all footer/input redraw bytes
  reach the session capture.

### 2.5 Runner, command adapter, bootstrap

- `tools/progress/TerminalProgressRunner.java` — synchronous task wrapper:
  `processing(name, totalSteps[, description], task)` (:64–111) starts a step session via
  the injected `LxTerminalProgressControllerInt`, runs `task.processing(progress)` catching
  `Exception`, and in `finally` calls `finalizeProgress` (:129–156) which picks
  `completeInterrupted()` when `Thread.currentThread().isInterrupted()` or state flag set,
  `completeFailed()` on null/failed task result, else `complete()`. Verifies
  `finalState.isFinal()` before returning the task result.
- `terminal/tools/TerminalProgressCommandAdapter.java` — `LxInterruptibleCommandInt`
  wrapper for `$`-commands: runs the task on a worker thread named
  `terminal-progress-task-<name>` (:167–169), main thread `join()`s in a loop; on
  `InterruptedException` it marks progress interrupted and re-interrupts the worker
  (:177–188). `interrupt()` (:232–251) sets `interruptionRequested`, calls
  `progress.markInterrupted()` and `taskThread.interrupt()`. `finally` finalizes with
  interruption dominating failure (:199–222, `finalizeProgress` :269–292). Single-run
  guard via `processingStarted` (:114–125); state reset for repeat runs (:217–221).
- `main/CoreBootstrapProgressController.java` — bootstrap's own 13-step session
  (`PROGRESS_NAME="core-bootstrap"`, `TOTAL_STEPS=13`, :16–17) started once via
  `ModuleManager.initTerminalProgressController()` + `getTerminalProgressController()`
  (:72–80), `advance()`/`advanceSkippedSteps(6)` (:89–113), and idempotent
  `completeProgress` (:128–176) that prefers `LxTerminalProgressContextualCompletionInt`
  with `FINAL_MESSAGE_CONTEXT` prefixes (:19–23, :150–160). Injected-progress constructor
  for tests (:41–50).
- Wiring call sites: `main/CoreStarter.java:62–63` (init + bootstrap controller),
  `builders/ModuleBuilderController.java:152` (`initTerminalProgressController`).

### 2.6 ModuleManager wiring

`main/ModuleManager.java`:

- `getTerminalProgressController()` :411–413 → `getModule(LxTerminalProgressControllerInt.class)`;
  `setTerminalProgressController(...)` :415–421 → `storeModule` + INFO log;
  `initTerminalProgressController()` :423–437 — idempotent, double-checked under
  `synchronized (ModuleManager.class)`, stores `new TerminalProgressController()`.
  The module key is the interface class itself.

### 2.7 Session/file logging interaction

- `tools/debugging/LogOutput.java` — static `SINK` (console, default `ConsoleLogSink`) and
  `FILE_SINK` (:23–26). `print(output, errorStream, logStatus, consoleOutput)` (:81–102)
  under `OUTPUT_LOCK`: console only when `consoleOutput=true`; file sink always when set,
  failures reported to `System.err` without recursion (:91–99). `setFileSink`/`clearFileSink`
  (:45–56) used by `FileLoggingController` (`tools/debugging/FileLoggingController.java:111,396`).
- `TerminalProgress.completeWithMode` emits the final colored line twice: `System.out.println`
  (:496, reaches console through installed wrappers AND the session-capture stream) and
  `LogOutput.print(..., consoleOutput=false)` (:497, reaches the file sink only). Live
  frames never go through `LogOutput`/`ProcessingResult` — they are raw stream writes.
- `TerminalSessionCaptureController` (`tools/debugging/TerminalSessionCaptureController.java`)
  wraps `System.out`/`System.err` at file-logging start (`start` :169–222,
  `System.setOut/setErr` :190–191), decodes bytes, sanitizes ANSI/OSC/CSI/C0 and converts
  `\r`→`\n` (`sanitizeCapturedText` :470–487) so every footer frame lands as a readable
  line, and is restored only when still the installed stream (`stop` :224–275). Started by
  `FileLoggingController` when `FILE_LOGGING_TERMINAL_CAPTURE` is on
  (`FileLoggingController.java:119–125`); session file name defaults to
  `terminal-session.log` (`builders/env/configurations/FileLoggingConfigurationsBuilder.java:85`,
  `configs/FileLoggingConfigurations.java:34`). Raw footer/caption writes bypass wrappers via
  `captureDirectWrite` (`TerminalSessionCaptureController.java:333–357`, called from
  `TransientProgressFooterController.writeRaw` :378 and `ConsoleController.writeRawString`
  :903).
- Stream wrapper ordering already handled: footer `restoreInstalledStreams` runs before
  console wrappers install (`TransientProgressFooterController.java:275–276` comment);
  capture `stop` tolerates an outer wrapper staying in the chain as inert pass-through
  (`TerminalSessionCaptureController.java:237–246` comment).

### 2.8 Existing tests and test infrastructure

`core/src/test/java/io/github/dp3510/core/`:

- `tools/progress/TerminalProgressControllerTest.java` (361 lines) — covers single-active
  rejection (`testSecondNonFinalSessionIsRejectedWithWarning` :123), acceptance after
  finalization (:140), unique ids (:159), description validation, injected resolver
  (`RecordingTerminalProgressRendererResolver`).
- `tools/progress/TerminalProgressTest.java` (1058), `TerminalProgressRunnerTest.java`
  (318), `TerminalProgressRendererBehaviorTest.java` (164),
  `TerminalProgressLineBuilderTest.java` (561), `PreTerminalProgressRendererTest.java`
  (250), `TransientProgressFooterControllerTest.java` (440).
- `terminal/tools/TerminalProgressCommandAdapterTest.java` (497),
  `terminal/TerminalProgressRendererResolverLifecycleTest.java` (97).
- `CoreBootstrapProgressControllerTest.java` (219), `CoreStarterProgressTest.java` (322),
  `TerminalProgressModuleWiringTest.java` (59).
- Test doubles: `RecordingTerminalProgressRenderer.java` (178 — records rendered/committed/
  caption lines, can fail on render/commit, `isLive()=true`),
  `RecordingTerminalProgressRendererResolver.java` (86 — hands out recording renderers,
  counts invocations). Controller tests inject these via the
  `TerminalProgressController(resolver, lineBuilder)` constructor (:27–37) — the seam
  planners will reuse for multi-session tests.

### 2.9 Build/test commands

- Maven multi-module-ish layout: the actual project is `core/pom.xml`
  (`core/core/pom.xml` does not exist; repo root has no aggregator pom — `core/` IS the
  Maven project dir). GroupId `io.github.dp-3510`, artifact `core`,
  version `1.5.1-beta-01-SNAPSHOT`, Java 21 (`maven.compiler.release=21`, enforcer
  `[21,22)`), `-Werror` lint (:139–141), JaCoCo report bound to `test` phase (:167–185),
  Surefire `useModulePath=false` (:147–152), JUnit 5 only (:83–87).
- Commands (run from `/home/main/Projects/Repositories/own/sdks/core/core`):
  - `mvn -q compile` / `mvn test` / `mvn -Dtest=TerminalProgressControllerTest test`
  - `mvn -Dtest='TerminalProgress*Test,TransientProgressFooterControllerTest' test`
  - `mvn install` needed before downstream repos build against it.
- Docs: `docs/1.5.0/components/TerminalProgress.md` describes the visual/state contract and
  notes live frames are mirrored into the session log when capture is enabled.

## 3. Implementation implications for planners (what breaks with two live sessions)

Evidence-based failure points if two `TerminalProgress` sessions were live today:

1. **Controller gate**: `startProgressInternal` rejects the second session outright
   (`TerminalProgressController.java:244–254`). Any nesting requires replacing the single
   `activeProgress` field with a registry/stack.
2. **Pre-terminal stream wrapper**: `TransientProgressFooterController.INSTALLED_WRAPPER`
   is a process-wide singleton (:21–22, :242–243) — a second pre-terminal session cannot
   even install its footer wrapper; the second session's `render()` fails and its frames
   are silently dropped (TerminalProgress tolerates render failure, :527–529).
3. **Interactive footer lease**: `ConsoleController.ACTIVE_FOOTER_OWNER` is a single owner
   (:24); a second live renderer gets `footerIsOwnedByAnotherSession` → WARNING, no frame
   (:295–296, :334–335). Same for caption lease (:701–702, :740–741). Metrics row already
   demonstrates the pattern for a *parallel* row with its own owner.
4. **Footer block geometry**: `TerminalInputStream` tracks one `footerLineDrawn`,
   `metricsLineDrawn`, `captionLineDrawn`, `inputLineDrawn` (:34–35 area, :554–556,
   :598–604, :626–660). Two progress bars need either N footer rows (erase/redraw math in
   `appendEraseSequenceUnsafe` :569–596 counts rows) or a composite single row.
5. **Renderer-per-session is already fine**: each session resolves its own renderer
   (`TerminalProgressController.java:237`, resolver :23–56), and `InteractiveTerminalProgressRenderer`
   uses `FOOTER_OWNER = this` so lease ownership is per-session — the lease *mechanism*
   already supports multiple owners sequentially; it just rejects concurrent ones.
6. **Final-line ordering**: `completeWithMode` prints the final line only after the live
   frame commit (:470–497). With nested sessions, a child completing while the parent is
   live must not disturb the parent's footer row; final scrollback ordering (child final
   line above parent's later updates) needs a defined rule.
7. **Interruption propagation**: `TerminalProgressCommandAdapter.interrupt()` and
   `TerminalProgressRunner.finalizeProgress` operate on one progress handle; nested tasks
   need a decision on whether interrupting a parent cascades to children (state flag is
   per-session, `TerminalProgress.java:339–371`).
8. **Blink threads**: one daemon blink thread per session (:561–569) — N sessions = N
   threads; harmless but worth noting. Blink loop exits on `!renderer.isLive()` (:594).
9. **`hasActiveProgress`/`fetchActiveState` semantics**: currently singular; callers
   (e.g. status commands, other layers) may assume at most one. Audit call sites before
   changing return semantics.
10. **Session/file logging**: live frames reach `terminal-session.log` via
    `captureDirectWrite` regardless of renderer (footer controller :378,
    console controller :903), sanitized `\r`→`\n`. Multiple concurrent footers would
    interleave frames in the session file — acceptable but ordering becomes
    nondeterministic; final lines are deterministic (printed post-commit).
11. **Pre-terminal caption is scrollback-permanent** (`PreTerminalProgressRenderer.java:144–153`)
    while interactive caption is a leased row — nested captions need a policy.

### Extension options (for planners — not decisions)

- **Option A — Session stack/registry in `TerminalProgressController`**: replace
  `activeProgress` with an ordered collection; enforce "only top-of-stack renders live";
  child sessions run with `SimpleTerminalProgressRenderer`-style state tracking or a shared
  composite renderer. Lowest risk to logging; bars appear sequentially in scrollback.
- **Option B — Parent-child sessions with a composite footer**: extend
  `TerminalFooterLine`/`TerminalInputStream` to draw N progress rows (metrics/caption rows
  already prove multi-row blocks work); generalize the three static leases
  (`ACTIVE_FOOTER_OWNER` etc.) to per-row leases. Highest fidelity (true simultaneous
  nested bars) but touches the most delicate terminal code (erase/redraw math,
  `TransientProgressFooterController` single-wrapper guard, pre-terminal mid-line skip
  logic).
- **Option C — Sequential-with-history**: keep single live session; when a nested action
  starts, auto-complete/suspend the parent visually (print its current state as a
  scrollback line) and resume it after. Simplest; matches "every observable action gets a
  bar" but parents flicker.
- **Option D — Hybrid**: registry + composite renderer module (`LxTerminalProgressRendererInt`
  already abstracts the row; a `CompositeTerminalProgressRenderer` could multiplex N
  `TerminalProgress` states into one footer block). Keeps `TerminalProgress` per-session
  state machine untouched; concentrates complexity in one new renderer + controller
  registry.

Tradeoffs to weigh: B/D give real nesting but must rework footer geometry and the
process-wide wrapper/lease guards; A/C preserve all logging guarantees with minimal core
change but show only one live bar. Whichever option, `LxTerminalProgressControllerInt`
likely needs new methods (enumerate sessions, parent linkage) — it is a public interface
consumed by SDKs/services.

## 4. Contradictions, risks, open questions

- `TerminalProgressRendererResolver.java:42–56`: when `consoleAttached==false`, code still
  constructs `PreTerminalProgressRenderer(System.out, false, width)` whose
  `FOOTER_CONTROLLER` is null and `render()` returns "not active" — effectively simple
  mode; not a bug but worth noting for nesting (a headless session is state-only).
- `fetchActiveState()` returns null both for "no session" and "session final" — callers
  cannot distinguish.
- `TerminalProgress.completeWithMode` prints the final line via `System.out.println`
  (:496) — if a *different* session's footer wrapper is installed at that moment (only
  possible after Option A/B changes), the final line would trigger erase/redraw of the
  foreign footer; ordering rules needed.
- Unknown: whether downstream repos (SDK, MDC, FE) call `hasActiveProgress`/
  `fetchActiveState` or rely on the WARNING rejection of concurrent starts — flagged for
  the ecosystem audit artifact.
- Unknown: `LxTerminalProgressInt` has no `suspend/resume`; nested UX may need interface
  additions (public API change for all consumers).

## 5. Sources inspected

- `core/src/main/java/io/github/dp3510/core/tools/progress/` — all 13 files (controller,
  progress, runner, 3 renderers, resolver, line builder, state/mode/status/final-message,
  transient footer controller).
- `core/src/main/java/io/github/dp3510/core/interfaces/` — `LxTerminalProgressInt`,
  `LxTerminalProgressControllerInt`, `LxTerminalProgressRendererInt`,
  `LxTerminalProgressTaskInt`, `LxTerminalProgressContextualCompletionInt`.
- `core/src/main/java/io/github/dp3510/core/terminal/tools/` — `ConsoleController.java`,
  `TerminalInputStream.java` (footer block portions), `TerminalProgressCommandAdapter.java`,
  `TerminalFooterLine.java`.
- `core/src/main/java/io/github/dp3510/core/main/` — `ModuleManager.java` (:400–437),
  `CoreStarter.java` (:59–63), `CoreBootstrapProgressController.java`;
  `builders/ModuleBuilderController.java:152`.
- `core/src/main/java/io/github/dp3510/core/tools/debugging/` — `LogOutput.java`,
  `FileLoggingController.java`, `TerminalSessionCaptureController.java`;
  `builders/env/configurations/FileLoggingConfigurationsBuilder.java:85`,
  `configs/FileLoggingConfigurations.java:34`.
- Tests: `core/src/test/java/io/github/dp3510/core/tools/progress/*`,
  `terminal/tools/TerminalProgressCommandAdapterTest.java`,
  `terminal/TerminalProgressRendererResolverLifecycleTest.java`,
  `RecordingTerminalProgressRenderer(Resolver).java`, `CoreBootstrapProgressControllerTest.java`,
  `CoreStarterProgressTest.java`, `TerminalProgressModuleWiringTest.java`.
- `core/pom.xml`, `docs/1.5.0/components/TerminalProgress.md`.
