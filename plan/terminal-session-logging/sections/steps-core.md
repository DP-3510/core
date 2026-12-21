# Section — core implementation steps

CANONICAL STEP IDS: the ids in this file are the single source of truth for the merged
step table. The docs/docker planner aligns its steps to these ids
(`progress-full-width-line`, `file-logging-config-surface`,
`terminal-session-capture-controller`, `file-logging-lifecycle-wiring`,
`terminal-io-capture-hooks`, `tests-progress-line`, `tests-session-capture`,
`docs-progress-capture`). `docs-progress-capture` is the SOLE owner of edits to
`docs/1.5.0/components/TerminalProgress.md` and
`docs/1.5.0/components/FileLogging.md`; other planners must not touch those files.

Publication note (for PLAN.md): implementation commits must be SPLIT by concern —
one commit for the progress-line work (`progress-full-width-line` +
`tests-progress-line`) and a separate commit for the session-capture work
(`file-logging-config-surface` + `terminal-session-capture-controller` +
`file-logging-lifecycle-wiring` + `terminal-io-capture-hooks` + `tests-session-capture`),
then docs; never one sweeping impl commit.

Step schema per `plan-format.md`. All paths relative to repo root
`/home/main/Projects/Repositories/own/sdks/core`; Maven module dir is `core/`
(`core/pom.xml`). Verification baseline: `cd core && mvn test`
(README documents `mvn -B -ntp -f core/pom.xml clean verify`).

Design inputs: `sections/core-progress-line.md`, `sections/terminal-session-capture.md`,
`research/terminal-io-logging.md`.

### Step progress-full-width-line — Full-width progress line and direct final println
- id: progress-full-width-line
- stage: implementation
- title: Full-width progress line + direct final bar println
- goal: Progress footer lines occupy the full terminal width; the final bar is printed
  via `System.out.println` plus a file-only `LogOutput.print`, and the second
  `ProcessingResult` message becomes stats-only.
- depends_on: []
- touches: [core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilder.java,
  core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalFooterLineValidator.java,
  core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgress.java]
- inputs: [sections/core-progress-line.md]
- outputs: [modified TerminalProgressLineBuilder.java, TerminalFooterLineValidator.java,
  TerminalProgress.java]
- acceptance:
  - `TerminalProgressLineBuilder.processing` emits `TerminalFooterLine` with
    `allocatedVisibleWidth == terminalWidth` (for width >= 13) and both texts padded
    to that width; `/4` shrink removed.
  - `TerminalFooterLineValidator.validateWidth` accepts `allocatedVisibleWidth == terminalWidth`.
  - `TerminalProgress.completeWithMode` prints `System.out.println(finalColoredLine)`
    and `LogOutput.print(finalColoredLine, false, null, false)` after footer
    deactivation and before the two `ProcessingResult` emissions.
  - `buildFinalBarMessage` returns `"Final state: completed [x], skipped [y], total [z]."`
    with no embedded colored line; signature loses the `finalColoredLine` param.
  - Exact-width wrap-pending analysis from core-progress-line.md §"Exact-width
    wrap-pending analysis" is respected: NO width margin is reintroduced; interactive
    footer relies on deferred-wrap + trailing `\n` behavior (accepted residual risk on
    immediate-wrap terminals is documented, not coded around).
  - `cd core && mvn -q compile` passes.
- size: one class group (progress rendering)

### Step file-logging-config-surface — FileLoggingConfigurations capture fields + env parsing
- id: file-logging-config-surface
- stage: implementation
- title: Add FILE_LOGGING_TERMINAL_CAPTURE and FILE_LOGGING_TERMINAL_SESSION_FILE_NAME
- goal: Config surface for session capture exists and parses from env.
- depends_on: []
- touches: [core/src/main/java/io/github/dp3510/core/configs/FileLoggingConfigurations.java,
  core/src/main/java/io/github/dp3510/core/builders/env/configurations/FileLoggingConfigurationsBuilder.java,
  core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingIntegrationTest.java]
- inputs: [sections/terminal-session-capture.md §4]
- outputs: [modified FileLoggingConfigurations.java, FileLoggingConfigurationsBuilder.java,
  modified FileLoggingIntegrationTest.java]
- acceptance:
  - Both new `public final` fields present; no-arg defaults `true` / `"terminal-session.log"`;
    full constructor sets them; `ARE_SET` semantics unchanged.
  - Both fields included in `hasSameLifecycleSettings`.
  - Builder parses `FILE_LOGGING_TERMINAL_CAPTURE` (boolean, default true) and
    `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` (string, default `terminal-session.log`),
    validates the file name with the same rules as `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`,
    AND rejects `sessionFileName.equals(allInOneFileName)` with a `ProcessingResult.error`
    (two independent APPEND writers must never share one file).
  - The three `FileLoggingIntegrationTest` full-constructor call sites (~lines 104,
    298, 339) are updated in THIS step so `mvn test` never sees a broken intermediate
    state (`mvn -q compile` does not compile tests).
  - `cd core && mvn -q compile` AND `cd core && mvn -q test-compile` pass.
- size: one config class + its builder + call-site fixes

### Step terminal-session-capture-controller — New TerminalSessionCaptureController
- id: terminal-session-capture-controller
- stage: implementation
- title: TerminalSessionCaptureController with stream wrappers, sanitizer, input recorder
- goal: Standalone capture controller class implementing the §2 contract of
  terminal-session-capture.md (start/stop/recordUserInput/captureDirectWrite/
  isActiveCaptureStream, SessionCapturePrintStream + SessionCaptureOutputStream,
  byte-buffered UTF-8 decode, ANSI/C0 sanitizer, failure policy).
- depends_on: []
- touches: [core/src/main/java/io/github/dp3510/core/tools/debugging/TerminalSessionCaptureController.java]
- inputs: [sections/terminal-session-capture.md §2, §7]
- outputs: [new TerminalSessionCaptureController.java]
- acceptance:
  - Class compiles standalone; `start` wraps System.out/err, `stop` restores only when
    the wrapper is still installed and otherwise leaves an inert pass-through.
  - Sanitizer removes CSI/OSC escapes and C0 controls (except \n, \t), converts \r to \n.
  - `captureDirectWrite` no-ops when target is an active capture stream or capture inactive.
  - `cd core && mvn -q compile` passes.
- size: one new class

### Step file-logging-lifecycle-wiring — Wire capture into FileLoggingController
- id: file-logging-lifecycle-wiring
- stage: implementation
- title: FileLoggingController owns capture lifecycle + recordTerminalSessionInput
- goal: Capture starts/stops with file logging; `recordTerminalSessionInput(input, kind)`
  public delegate exists.
- depends_on: [terminal-session-capture-controller]
- touches: [core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java]
- inputs: [sections/terminal-session-capture.md §3, §5]
- outputs: [modified FileLoggingController.java]
- acceptance:
  - `startWithResult` installs capture after `LogOutput.setFileSink` when
    `FILE_LOGGING_TERMINAL_CAPTURE` is true; failure logs error and does not fail startup.
  - `stopInternal` and `closePartiallyStartedResources` stop capture before sink close
    and directory rename.
  - `recordTerminalSessionInput(String, String)` delegates to the capture controller.
  - `cd core && mvn -q compile` passes.
- size: one class

### Step terminal-io-capture-hooks — Bypass write hooks + input hook
- id: terminal-io-capture-hooks
- stage: implementation
- title: Hook ConsoleController.writeRawString, footer writeRaw, Terminal.processTerminalInput
- goal: Output written to pre-capture original streams and every user-submitted input
  line reach the session capture.
- depends_on: [terminal-session-capture-controller, file-logging-lifecycle-wiring]
- touches: [core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java,
  core/src/main/java/io/github/dp3510/core/tools/progress/TransientProgressFooterController.java,
  core/src/main/java/io/github/dp3510/core/terminal/Terminal.java]
- inputs: [sections/terminal-session-capture.md §5, §6]
- outputs: [modified ConsoleController.java, TransientProgressFooterController.java,
  Terminal.java]
- acceptance:
  - `ConsoleController.writeRawString` calls `captureDirectWrite(ORIGINAL_OUT, rawString, false)`.
  - `TransientProgressFooterController.writeRaw` calls `captureDirectWrite(targetStream, rawString, false)`
    for footer frames/erase/commit-newline payloads ONLY; `writeRawBytes` and
    `writeAppChunk` are explicitly NOT hooked (app bytes already captured upstream —
    hooking them double-logs in the footer-first ordering).
  - `Terminal.processTerminalInput` computes kind (`command` / `command-answer` /
    `invalid`) and calls `ModuleManager.getFileLoggingController().recordTerminalSessionInput`
    for every non-null submitted line.
  - `cd core && mvn -q compile` passes.
- size: three hook sites in three classes

### Step tests-progress-line — Update progress line/final-emission tests
- id: tests-progress-line
- stage: tests
- title: Update TerminalProgressLineBuilderTest, TerminalProgressTest, validator/footer tests
- goal: Existing progress tests reflect full-width lines, direct println, stats-only message.
- depends_on: [progress-full-width-line]
- touches: [core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilderTest.java,
  core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressTest.java,
  core/src/test/java/io/github/dp3510/core/tools/progress/TransientProgressFooterControllerTest.java,
  core/src/test/java/io/github/dp3510/core/tools/progress/PreTerminalProgressRendererTest.java,
  core/src/test/java/io/github/dp3510/core/terminal/tools/ConsoleFooterCompositionTest.java,
  core/src/test/java/io/github/dp3510/core/CoreStarterProgressTest.java]
- inputs: [sections/core-progress-line.md §3, prior step outputs]
- outputs: [updated test files; new equality-width validator case]
- acceptance:
  - Line-builder tests assert full-width `allocatedVisibleWidth`/padding.
  - `testFinalBarMessageContainsColoredBarWithoutCursorControl` rewritten: message is
    stats-only; captured System.out contains the colored bar line.
  - A validator test proves `allocatedVisibleWidth == terminalWidth` is accepted.
  - `cd core && mvn test -Dtest='TerminalProgressLineBuilderTest,TerminalProgressTest,TransientProgressFooterControllerTest,PreTerminalProgressRendererTest,ConsoleFooterCompositionTest,CoreStarterProgressTest'` passes.
- size: one test class group

### Step tests-session-capture — New capture controller + integration tests
- id: tests-session-capture
- stage: tests
- title: TerminalSessionCaptureControllerTest + FileLogging/Terminal capture coverage
- goal: Prove bytes through System.out/err and submitted input lines land sanitized in
  the session file; bypass hooks do not double-capture.
- depends_on: [terminal-session-capture-controller, file-logging-lifecycle-wiring, terminal-io-capture-hooks, file-logging-config-surface]
- touches: [core/src/test/java/io/github/dp3510/core/tools/debugging/TerminalSessionCaptureControllerTest.java (new),
  core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingIntegrationTest.java,
  core/src/test/java/io/github/dp3510/core/terminal/TerminalTest.java]
- inputs: [sections/terminal-session-capture.md, prior step outputs]
- outputs: [new TerminalSessionCaptureControllerTest.java; updated FileLoggingIntegrationTest.java, TerminalTest.java]
- acceptance:
  - New test: start capture on temp dir, write bytes incl. ANSI + split multibyte to
    System.out/err, assert session file contains sanitized text and no ESC bytes.
  - `recordUserInput` writes `[user-input:<kind>] <line>` lines.
  - `captureDirectWrite` with an active capture stream target does not duplicate;
    with a plain PrintStream target it appends.
  - REGRESSION (footer-first ordering): simulate `TransientProgressFooterController`
    holding a plain pre-capture `ORIGINAL_STREAM` (footer installed before capture),
    install capture on top, push app bytes through the footer wrapper, and assert the
    session file contains each app line EXACTLY ONCE (guards the `writeRawBytes`
    double-capture bug — app bytes must not be re-captured by the bypass hook).
  - FileLogging integration: enabled config produces `terminal-session.log` inside the
    run dir; disabled `FILE_LOGGING_TERMINAL_CAPTURE` produces none; a config with
    `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME == FILE_LOGGING_ALL_IN_ONE_FILE_NAME`
    fails validation with the specified error.
  - Terminal test: submitted `$`-line and interactive answer are recorded once each.
  - `cd core && mvn test -Dtest='TerminalSessionCaptureControllerTest,FileLoggingIntegrationTest,TerminalTest,FileLoggingRebuildIntegrationTest'` passes.
- size: one test class group

### Step docs-progress-capture — Document progress line, final println, session capture
- id: docs-progress-capture
- stage: docs
- title: Update TerminalProgress.md and FileLogging.md for new behavior/env vars
- goal: User-facing docs describe full-width line, direct final println, session
  capture file, and the two new env vars (coordinate exact env-var doc text with the
  docker/env planner to avoid conflicts).
- depends_on: [progress-full-width-line, tests-session-capture]
- touches: [docs/1.5.0/components/TerminalProgress.md,
  docs/1.5.0/components/FileLogging.md]
- inputs: [sections/core-progress-line.md, sections/terminal-session-capture.md §4, §8]
- outputs: [updated docs pages]
- acceptance:
  - TerminalProgress.md describes full-width line and the direct final println +
    stats-only final message.
  - FileLogging.md documents `FILE_LOGGING_TERMINAL_CAPTURE`,
    `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`, the `terminal-session.log` mirror
    semantics, verbatim-input security note, and opt-out.
- size: two doc pages

## Step dependency graph

```text
progress-full-width-line ──> tests-progress-line ──────────> docs-progress-capture
file-logging-config-surface ──> terminal-session-capture-controller
                                    ├──> file-logging-lifecycle-wiring ──> terminal-io-capture-hooks
                                    └──> tests-session-capture ─────────> docs-progress-capture
```

`progress-full-width-line` and `file-logging-config-surface` are independent (disjoint
touches) and may run in the same wave. `tests-session-capture` depends on all three
capture impl steps; `docs-progress-capture` depends on both test steps.

## Verification plan (core)

- Compile: `cd core && mvn -q compile`
- Targeted: `cd core && mvn test -Dtest='TerminalProgressLineBuilderTest,TerminalProgressTest,TerminalSessionCaptureControllerTest,FileLoggingIntegrationTest,FileLoggingRebuildIntegrationTest,TerminalTest,ConsoleFooterCompositionTest,CoreStarterProgressTest'`
- Full suite: `cd core && mvn test`
- Full verify (README): `mvn -B -ntp -f core/pom.xml clean verify`
