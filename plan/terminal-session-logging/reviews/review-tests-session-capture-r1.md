# Review — tests-session-capture (round 1)

- Step id: `tests-session-capture`
- Stage: tests
- Review round: 1
- Date: 2026-12-12
- Verdict: **APPROVED**

## Evidence inspected

Files (all under `/home/main/Projects/Repositories/own/sdks/core`):

- `core/src/test/java/io/github/dp3510/core/tools/debugging/TerminalSessionCaptureControllerTest.java` (new, 297 lines, 5 tests) — read in full.
- `git diff` of `core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingIntegrationTest.java` (+147: 4 new tests + ctor call-site updates) and `core/src/test/java/io/github/dp3510/core/terminal/TerminalTest.java` (+132: 1 new test, `@TempDir`, `@AfterEach` cleanup) — read in full.
- Production code cross-checked (read-only): `TerminalSessionCaptureController.java` (`start` overloads `:122/:142`, `stop` `:197`, `recordUserInput` `:250`, `captureDirectWrite`/`isActiveCaptureStream` `:271/:286`), `TransientProgressFooterController.java` (`render`→`ensureInstalled` `:113/:219`, `writeRaw` hook `:368-377`, `writeRawBytes`/`writeAppChunk` `:291/:380`), `FileLoggingConfigurationsBuilder.java` (`validateInputArgs` collision check `:56-59`, defaults for all parsed vars).
- `git status --short` + `stat` mtimes: every `core/src/main` file was last modified 21:00–21:09, all three test files 21:11 — consistent with a tests-only step on top of the previously REVIEWED-ACCEPTED implementation steps; `git diff core/src/main` content matches those accepted diffs (hook additions only).

Commands run by reviewer:

- `cd core && mvn -q test -Dtest='TerminalSessionCaptureControllerTest,FileLoggingIntegrationTest,TerminalTest,FileLoggingRebuildIntegrationTest'` → exit 0; surefire reports: 5 + 14 + 9 + 5 = 33 tests, 0 failures/errors.
- `cd core && mvn -q test` (full suite) → exit 0; aggregate over `target/surefire-reports/*.txt`: **292 tests, 0 failures, 0 errors, 0 skipped** (matches implementer claim; +10 vs the 282 baseline = 5 + 4 + 1 new tests).

## Acceptance criteria check (steps-core.md §tests-session-capture)

1. **ANSI/OSC/CSI strip + `\r`→lines + split multibyte** — `testCapturedConsoleOutputIsSanitizedAndMultibyteSafe` writes SGR (`\u001B[31m`), OSC-8 hyperlink, two `\r…\r` frames, `€` as three single-byte `System.out.write(int)` calls, and an err-stream line. Asserts sanitized fragments present, `€` reassembled (fails under per-byte REPLACE or mojibake), `assertFalse(content.contains("\u001B"))` (no ESC byte at all), `\nprogress-frame-one\n`/`\nprogress-frame-two\n` prove `\r`→`\n` framing, downstream console bytes still raw, `System.out`/`err` restored via `assertSame`. Genuine.
2. **`recordUserInput` format** — all three kinds asserted verbatim: `[user-input:command] $ help`, `[user-input:command-answer] s3cr3t-value`, `[user-input:invalid] junk input`.
3. **`captureDirectWrite` guard** — `testCaptureDirectWriteAppendsOnlyForNonCaptureTargets`: inactive controller no-op; plain `PrintStream` target appends `bypass-line`; `captureDirectWrite(System.out, …)` on the live capture stream does NOT append `self-target-line`; `via-system-out-line` occurs exactly once (`countOccurrences == 1`).
4. **Footer-first double-capture regression** — `testFooterInstalledBeforeCaptureDoesNotDoubleCaptureAppBytes`: `TransientProgressFooterController` is constructed with the plain `testOutStream` and `render()` triggers `ensureInstalled`, which sets `System.out = wrappedStream` (FooterAwareOutputStream over `ORIGINAL_STREAM=testOutStream`) BEFORE capture starts; capture then wraps on top. App bytes via `System.out.println` pass the capture wrapper once upstream; the footer's `writeAppChunk`→`writeRawBytes` targets the plain pre-capture `ORIGINAL_STREAM` and is correctly unhooked. Asserts `alpha-app-line`/`beta-app-line` each occur **exactly once** in the session file. Traced against production code (`:235` `wrapsConsoleOut`, `:244-253` install, `:291-318` writeAppChunk) — this genuinely exercises the `writeRawBytes` exclusion; a hooked `writeRawBytes` would produce count 2 and fail.
5. **FileLogging integration** — `testTerminalSessionCaptureMirrorsConsoleAndInputIntoRunDirectory`: enabled config → `terminal-session.log` exists inside `controller.getRunDirectory()` **after** `stopWithResult()` (run dir already renamed `<run>`→dated), proving the writer was flushed/closed before `renameRunDirectoryForFinish`; asserts console marker + `[user-input:command]` content + no `\u001B[`. `testTerminalSessionCaptureDisabledProducesNoSessionFile`: `FILE_LOGGING_TERMINAL_CAPTURE=false` → no session file, `core.log` still produced, `recordTerminalSessionInput` returns success/false. `testTerminalSessionCaptureStartFailureDoesNotFailFileLogging`: unwritable session path (`missing-dir/…`) → `startWithResult` still succeeds, `isRunning()` true, `core.log` receives output, missing dir not created. `testSessionFileNameEqualToAllInOneFileNameFailsValidation`: traced `validateInputArgs` — all other inputs are valid defaults, so the collision check (`:56-59`) is the sole failure cause; reviewer-run log shows the exact specified error `Variable [FILE_LOGGING_TERMINAL_SESSION_FILE_NAME] must differ from [FILE_LOGGING_ALL_IN_ONE_FILE_NAME].`
6. **Terminal hook once-per-line** — `testSubmittedInputLinesAreRecordedIntoSessionCapture` runs a real `Terminal` (enhanced ctor) + live `FileLoggingController` on a `PipedInputStream`; submits `$ capture-input-test-command`, an interactive answer consumed via `ModuleManager.getScanner().nextLine()`, and a junk line; asserts each `[user-input:<kind>]` line occurs **exactly once** in the session file. Covers command/command-answer/invalid kinds end-to-end.
7. **Stop-before-rename / inert pass-through** — additionally covered by `testStopKeepsInertPassThroughWhenOuterWrapperInstalled` (outer wrapper on top → capture stays in chain, `after-stop-line` NOT captured but still forwarded downstream) and the renamed-run-dir assertion above.

## Findings

No blocking findings.

Non-blocking observations:

- The env-collision test asserts only `!result.getSuccess()` rather than the message text; the specific error is emitted as a `ProcessingResult.error` log side-effect (the returned message is the generic `"Failed to build the FILE_LOGGING_CONFIGURATIONS module."`), so nothing more specific is assertable on the result — and the reviewer-run output confirms the specified message fired. Acceptable.
- `FileLoggingIntegrationTest` ctor call-site updates (+2 args at three sites) belong to `file-logging-config-surface`'s declared responsibility but appear in this step's diff only because the whole initiative is uncommitted; mtime ordering and prior reviews confirm they predate this step.

## Verification evidence produced by this reviewer

- Targeted `mvn -q test -Dtest='TerminalSessionCaptureControllerTest,FileLoggingIntegrationTest,TerminalTest,FileLoggingRebuildIntegrationTest'` → exit 0, 33 tests / 0 failures.
- Full `cd core && mvn -q test` → exit 0, surefire aggregate **292 tests / 0 failures / 0 errors / 0 skipped**.
- `stat` mtime ordering confirms no `core/src/main` file was touched after the implementation steps; `git diff core/src/main` content matches previously accepted step diffs.

## Another review pass required?

No.
