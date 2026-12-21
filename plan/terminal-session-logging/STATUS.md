# STATUS — terminal-session-logging

- Initiative state: `terminal-session-logging`, STATUS `INTAKE`, stage `INTAKE`, last updated 2026-12-12.
- Current stage: intake complete via user Q&A; research dispatching.
- Target repository: `/home/main/Projects/Repositories/own/sdks/core` (branch `dev`).
- Authorized read-only research root: `/home/main/Projects/Repositories/own/other/docker-images`.
- Publication plan (draft): purpose branch `dev` in core; docker-images template changes need their own branch decision at the approval gate. Core version stays unchanged.

## Confirmed user decisions (intake)

- Progress line must fill the whole terminal width ("chars length = all line length on full screen terminal").
- Final progress bar must be printed directly (System.out style, one line only), NOT embedded in a `ProcessingResult` message.
- Final output must also land in logs.
- When file logging is enabled, ALL terminal output must be saved to logs: application/command output AND everything the user types (logs must mirror the terminal session).
- Update docker-images java-21 example presets; `debugging.env` is outdated regarding the file-logging env vars; other newer env vars are also missing.
- Keep the same core version; work happens on `dev`; merge to `main` only on explicit user request.

## Step table

| id | stage | state | assigned agent | review state | notes |
| --- | --- | --- | --- | --- | --- |
| file-logging-config-surface | implementation | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED | Reviewer: all acceptance criteria verified in diff; `mvn -q compile` + `mvn -q test-compile` exit 0 (reviewer-run); verdict `reviews/review-file-logging-config-surface-r1.md`. |
| docker-env-template-sync | expl | IMPLEMENTED | implementer | REVIEWED-ACCEPTED | Reviewer greps: `root@`/`VAULT_TLS_VERSION` zero hits in `docker/`; `FILE_LOGGING_MODE=ALL_IN_ONE / PER_TYPE / MIXED`; compose diff empty; only the 3 declared files modified. Verdict: `reviews/review-docker-env-template-sync-r1.md`. |
| progress-full-width-line | implementation | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED | Reviewer r2: F1 resolved — `padRight` pads by visible width via `fetchVisibleLength`; probe shows ANSI-stripped coloredText == lineWidth at all widths; `mvn -q compile` exit 0. `reviews/review-progress-full-width-line-r2.md`. |
| docs-arguments-env-vars | docs | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED | Reviewer r1: verdict `reviews/review-docs-arguments-env-vars-r1.md`; both pages verified against builder/configs/plan §3-§5-§8; README rows at lines 91-92. |
| docs-progress-secondary | docs | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED | Reviewer r1: verdict `reviews/review-docs-progress-secondary-r1.md`; `grep -rn '38%' docs/ README.md` → zero hits (reviewer-run); stale `ProcessingResult`-line/bypass phrasings grep → zero hits; direct `System.out.println` final bar (`TerminalProgress.java:469`), stats-only `Final state:` message (:563), ANSI-aware full-width padding + up-to-two-decimal percent, and session-mirror capture hooks all verified against code. Non-blocking: stray `>` in `terminal/README.md:206` example span. |
| terminal-session-capture-controller | implementation | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED | Reviewer r1: `mvn -q compile` exit 0 (reviewer-run); independent probes verified ANSI strip, split-UTF-8 `€`, `\r`-frame lines, user-input records, self-capture guard (0 doubles on active stream, 1 append on plain stream), disabled-path no-op, conditional stream restore. All 4 deviations adjudicated acceptable. Verdict `reviews/review-terminal-session-capture-controller-r1.md`. |
| tests-progress-line | tests | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED | Reviewer r1: all acceptance criteria verified in diff — full-width `allocatedVisibleWidth == 80` + ANSI-aware padding asserted, exact-fit `allocated == terminalWidth` accepted (new `TerminalFooterLineValidatorTest`), stats-only `"Final state: ..."` message asserted exactly, colored bar asserted on captured `System.out`; no src/main changes from this step. Reviewer-run `mvn -q clean test` → 282 tests / 0 failures / 0 errors. Verdict `reviews/review-tests-progress-line-r1.md`. |
| docker-images-sync | expl | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED | Reviewer r1: all greps re-run by reviewer (`root@`/`VAULT_TLS_VERSION` zero hits, `MIXED` at debugging.env:15, TERMINAL vars at 28-29 with comment verbatim from core `.example`, concrete values per §3, compose untouched, only 3 files modified). Verdict `reviews/review-docker-images-sync-r1.md`. |
| file-logging-lifecycle-wiring | implementation | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED | Reviewer r1: all acceptance criteria verified in diff — capture start after `setFileSink`/`running`/`ACTIVE_CONTROLLER`/`ensureShutdownHook` gated on `FILE_LOGGING_TERMINAL_CAPTURE`, best-effort failure; `stopInternal` + `closePartiallyStartedResources` stop capture before sink close and `renameRunDirectoryForFinish`; `recordTerminalSessionInput(String, String)` signature matches §5/`terminal-io-capture-hooks` expectation; restart + partial-start + shutdown-hook paths covered. Reviewer-run `mvn -q compile` + `mvn -q test-compile` exit 0. Verdict `reviews/review-file-logging-lifecycle-wiring-r1.md`. |
| expl-expectations-verify | expl | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED | Reviewer r1: diff on both docs shows only the two claimed placeholder fixes; `find docker/java-21` tree matches docs; stale patterns zero hits repo-wide; `<boolean>`/`<application-name>`/`<application-jar-name>` confirmed in env examples; compose claims spot-checked accurate; removal commit `3f932a2` verified; no production code touched. Verdict `reviews/review-expl-expectations-verify-r1.md`. |
| terminal-io-capture-hooks | implementation | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED | Reviewer r1: all 3 hooks verified in diff — `writeRawString`→`captureDirectWrite(ORIGINAL_OUT,…)`, `writeRaw`→`captureDirectWrite(targetStream,…)` only (`writeRawBytes`/`writeAppChunk` confirmed untouched), `processTerminalInput` records every non-null line once with kinds command/command-answer/invalid before dispatch; interactive answers traced through `CommandInputStream`/`writeCommandInput` so no bypass; self-capture guard + null-safety confirmed in `TerminalSessionCaptureController`/`FileLoggingController`; reviewer-run `mvn -q compile` + `mvn -q test-compile` exit 0. Verdict `reviews/review-terminal-io-capture-hooks-r1.md`. |
| tests-session-capture | tests | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED | Reviewer r1: all acceptance criteria verified in diff — ANSI/OSC strip + `\r`→lines + split-`€` asserted, `[user-input:<kind>]` for all 3 kinds, `captureDirectWrite` active-target skip vs plain-target append with exactly-once counts, footer-first regression proves app bytes land once (writeRawBytes exclusion genuinely exercised), enabled/disabled/start-failure/collision integration cases, Terminal once-per-line for command/command-answer/invalid; reviewer-run targeted 33 tests + full `mvn -q test` → 292 tests / 0 failures / 0 errors; no production changes (mtime + diff evidence). Verdict `reviews/review-tests-session-capture-r1.md`. |
| docs-capture-secondary | docs | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED | Reviewer r1: LogOutput.md diff verified — scoped `FileLogSink` bypass + session-mirror clause with FileLogging.md links, defaults match `FileLoggingConfigurations.java:33-34`, `printCommandOutput`→`System.out`-only confirmed at `LogOutput.java:58-64`; three adjacent docs re-read, no stale claims, untouched. Verdict `reviews/review-docs-capture-secondary-r1.md`. |
| docs-progress-capture | docs | IMPLEMENTED | implementer subagent | REVIEWED-ACCEPTED | Reviewer r1: both owned docs verified against code — full-width `NN.NN %` line, `System.out.println` + `LogOutput.print` final bar (`TerminalProgress.java:466-470`), stats-only `Final state:` message (`:563`, all statuses), stale `FileLogging.md:53` console-only claim fixed, session-capture section accurate (kinds `Terminal.java:278-282`, once-on-stderr failure `:402-406`, filename rules + must-differ `FileLoggingConfigurationsBuilder.java:51-58`, lifecycle restart `FileLoggingConfigurations.java:77-88`, close-before-rename `FileLoggingController.java:362-384`); stale-claim greps zero hits repo-wide. Verdict `reviews/review-docs-progress-capture-r1.md`. |

## Step log

- 2026-12-12 — `tests-session-capture` REVIEWED-ACCEPTED (round 1). Reviewer
  read the new `TerminalSessionCaptureControllerTest` (5 tests) in full and the
  diffs of `FileLoggingIntegrationTest` (+4 tests) and `TerminalTest` (+1 test),
  traced the footer-first wrapper chain against
  `TransientProgressFooterController`/`TerminalSessionCaptureController`
  production code to confirm the `writeRawBytes` exclusion is genuinely
  exercised, and confirmed via `stat` mtimes + `git diff core/src/main` content
  that this step touched no production code. Reviewer-run verification:
  targeted `cd core && mvn -q test -Dtest='TerminalSessionCaptureControllerTest,FileLoggingIntegrationTest,TerminalTest,FileLoggingRebuildIntegrationTest'`
  → exit 0 (33 tests, 0 failures/errors); full `cd core && mvn -q test` → exit 0,
  surefire aggregate 292 tests / 0 failures / 0 errors / 0 skipped. Non-blocking:
  the env-collision test asserts only `!getSuccess()` (the specified error is a
  logged side-effect; reviewer-run output confirms the exact message fired).
  Verdict: `reviews/review-tests-session-capture-r1.md`.
- 2026-12-12 — `docs-progress-capture` IMPLEMENTED. Files changed (exactly the step's
  touches, docs only, no code):
  `docs/1.5.0/components/TerminalProgress.md` (visual contract now states the whole
  `[###...] NN.NN %` line is space-padded to exactly the detected terminal width;
  live-frame bullets updated — frames bypass the normal file log files but are
  mirrored into `terminal-session.log` when terminal session capture is enabled,
  deferring details to FileLogging.md; "Final output" rewritten — final bar printed
  directly via `System.out.println` as a single full-width colored line, persisted
  file-only through `LogOutput.print` (plain text in file logs), and the single
  `ProcessingResult` message is now stats-only
  `Final state: completed [x], skipped [y], total [z].` with no ANSI; matching
  Limitations bullet updated);
  `docs/1.5.0/components/FileLogging.md` (env block gained
  `FILE_LOGGING_TERMINAL_CAPTURE=true` / `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME=terminal-session.log`;
  stale "`printCommandOutput` is console-only and never reaches log files" fixed —
  it never reaches the `FileLogSink` status files but IS mirrored into
  `terminal-session.log` when capture is active; new "Terminal session capture"
  section documents the `terminal-session.log` mirror inside the `<run>` dir,
  ANSI/control stripping with `\r` frames as readable lines, `[user-input:<kind>]`
  records (command / command-answer / invalid), verbatim-secrets warning +
  `FILE_LOGGING_TERMINAL_CAPTURE=false` opt-out, file-name rules + must-differ-from
  `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`, best-effort failure policy, and `$ rebuild-conf`
  lifecycle restart; in-place-update lifecycle-settings list extended with both new
  fields; `TerminalSessionCaptureController` added to Module structure).
  Verification: contract cross-checked against `TerminalProgress.java:467-470,563`,
  `FileLoggingConfigurations.java:16-17,33-34,57-58,87-88`,
  `FileLoggingConfigurationsBuilder.java:52-57,84-85`;
  `grep -n 'console-only\|never reaches log files\|bypass file logging\|embeds the\|embedded'`
  on both files → only unrelated "embedded in folder names" hit. No code touched;
  no commits; no deviations.
- 2026-12-12 — `tests-session-capture` IMPLEMENTED. Files changed (tests only, no
  production code): new
  `core/src/test/java/io/github/dp3510/core/tools/debugging/TerminalSessionCaptureControllerTest.java`
  (5 tests: ANSI/OSC/CSI + `\r`-frame sanitization with byte-by-byte split `€` UTF-8
  and configured session file name; disabled-config no-op + arg validation;
  `captureDirectWrite` plain-target append vs active-capture-stream skip;
  inert pass-through when an outer wrapper is installed on top at stop;
  footer-first-ordering regression proving app bytes land in the session file
  exactly once — the `writeRawBytes`/`writeAppChunk` double-capture guard);
  `core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingIntegrationTest.java`
  (+4 tests: enabled capture produces `terminal-session.log` inside the renamed
  run dir with console + `[user-input:*]` content — also proves writer closed
  before directory rename; `FILE_LOGGING_TERMINAL_CAPTURE=false` produces no
  session file; capture start failure leaves file logging running; env
  validation rejects `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME ==
  FILE_LOGGING_ALL_IN_ONE_FILE_NAME`);
  `core/src/test/java/io/github/dp3510/core/terminal/TerminalTest.java`
  (+1 test: submitted `$`-command, interactive command-answer and invalid line
  each recorded exactly once via the running terminal + live file logging;
  `@AfterEach` now also closes a leaked `FileLoggingController`).
  System.out/err redirection is saved/restored in every test. Verification:
  `cd core && mvn -q test -Dtest='TerminalSessionCaptureControllerTest,FileLoggingIntegrationTest,TerminalTest,FileLoggingRebuildIntegrationTest'`
  → 33 tests, 0 failures/errors; full suite `cd core && mvn -q test` →
  292 tests, 0 failures, 0 errors (was 282). No deviations, no production
  changes.
- 2026-12-12 — `docs-progress-secondary` IMPLEMENTED. Files changed (exactly the step's
  touches): `docs/1.5.0/terminal/README.md` (progress section now states the line fills the
  full detected terminal width, `NN.NN %` two-decimal step-counter percent, and the final
  bar printed directly to standard output as a single colored line with a stats-only
  `ProcessingResult` message `Final state: completed [x], skipped [y], total [z].`; added
  deferral sentence to FileLogging.md/TerminalProgress.md for the session-mirror capture
  contract); `docs/1.5.0/usage/terminal.md` (same final-output rewording + capture deferral,
  kept "Legacy commands gain no progress automatically"); `docs/1.5.0/getting-started.md`
  (bootstrap progress sentence: full-width transient line + single final colored bar printed
  directly, stats-only result message); `docs/1.5.0/known-issues.md` (simple-mode bullet now
  describes the direct stdout bar + stats-only message; replaced "live frames bypass file
  logging" with the session-mirror description deferring to
  `components/FileLogging.md`/`components/TerminalProgress.md`); `README.md` (feature bullet
  now says the line fills the detected terminal width and the final bar is printed directly
  with a stats-only `ProcessingResult` message; `38.46 %` format already present). No code
  touched; no commits. Verification: `grep -rn '38%' docs/ README.md` → no hits (exit 1);
  `grep -rn 'final colored .ProcessingResult\|ProcessingResult.*line\|bypass file logging\|
  never reaches log files\|console-only'` on the five files → no hits (exit 1); no remaining
  claim that the final bar is embedded in/printed as a `ProcessingResult` message.
- 2026-12-12 — `docs-capture-secondary` IMPLEMENTED. Files changed: only
  `docs/1.5.0/components/LogOutput.md` — the `printCommandOutput` note now states it never
  reaches the `FileLogSink` status files (unchanged bypass) but IS mirrored into
  `terminal-session.log` inside the run directory when `FILE_LOGGING_TERMINAL_CAPTURE`
  (default `true`) is active, because the capture wrapper sits on `System.out`/`System.err`;
  links to `FileLogging.md`. Verified unchanged (re-read, no edits):
  `docs/1.5.0/components/TerminalInputStream.md` (editing/read contract only — the input
  hook lives in `Terminal.processTerminalInput`, not described here);
  `docs/1.5.0/components/ConsoleController.md` (gate/`writeRawString` descriptions remain
  accurate — capture hook is internal, stated behavior unchanged);
  `docs/1.5.0/architecture/README.md` (boot phases/logging model unchanged — file-logging
  start still one step; capture is internal to `FileLoggingController`). Verification:
  `grep -rn 'never reaches log files\|bypass file logging\|console-only\|does not write the
  block' docs/1.5.0/` — `LogOutput.md` clean; remaining hits are in
  `TerminalProgress.md` (docs-progress-capture-owned), `FileLogging.md:53` (same owner —
  still says `printCommandOutput` "is console-only and never reaches log files", flagged
  for that step), `known-issues.md:77` (docs-progress-secondary-owned). No code touched;
  no commits; no deviations.
- 2026-12-12 — `terminal-io-capture-hooks` REVIEWED-ACCEPTED (round 1). Reviewer
  independently inspected the diffs of the three touched files, traced every byte-emitting
  path (`System.out`/`err` wrapper chain, `writeRawString`→`ORIGINAL_OUT`, footer
  `writeRaw`/`writeRawBytes`/`writeAppChunk`), confirmed `writeRawBytes`/`writeAppChunk`
  carry upstream-captured app bytes and are correctly unhooked, verified the
  `isActiveCaptureStream` self-capture guard and `ACTIVE_CONTROLLER` null path in
  `TerminalSessionCaptureController.captureDirectWrite` (`:286-310`), traced interactive
  answers through `CommandInputStream`/`writeCommandInput` (`Terminal.java:294`,
  `TerminalCommandController.java:115`) confirming every submitted line passes
  `processTerminalInput` exactly once in both terminal modes, and confirmed
  `recordTerminalSessionInput`/`recordUserInput` no-op safely when capture is disabled.
  Reviewer-run `cd core && mvn -q compile` and `mvn -q test-compile` → exit 0. Non-blocking:
  `restoreConsole`'s `ORIGINAL_OUT.println()` (`ConsoleController.java:164`) bypasses the
  hook — inside the §3/§8 documented accepted shutdown edge. Verdict:
  `reviews/review-terminal-io-capture-hooks-r1.md`.
- 2026-12-12 — `file-logging-lifecycle-wiring` REVIEWED-ACCEPTED (round 1). Reviewer
  independently read `FileLoggingController.java` in full plus its `git diff`
  (sole file changed by this step), verified `TerminalSessionCaptureController`'s
  `start(Path,String)`/`stop()`/`recordUserInput` API surface, and re-ran
  `cd core && mvn -q compile && mvn -q test-compile` → exit 0. Ordering vs §3
  confirmed: capture start after `LogOutput.setFileSink`/`running=true`/
  `ACTIVE_CONTROLLER`/`ensureShutdownHook` gated on `FILE_LOGGING_TERMINAL_CAPTURE`,
  failure logged and startup continues; `stopInternal` stops capture before
  `LogOutput.clearFileSink`/`fileLogSink.close()` and before
  `renameRunDirectoryForFinish()`; `closePartiallyStartedResources` mirrors
  stop-first ordering; `recordTerminalSessionInput(String, String)` matches the
  §5 call signature `terminal-io-capture-hooks` will use. No blocking findings;
  verdict `reviews/review-file-logging-lifecycle-wiring-r1.md`.
- 2026-12-12 — `file-logging-lifecycle-wiring` IMPLEMENTED. Files changed:
  `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java`
  (only file touched; `FileLoggingIntegrationTest` untouched — not in this step's
  touches). Added field `private TerminalSessionCaptureController
  terminalSessionCaptureController`; in `startWithResult()` after
  `LogOutput.setFileSink`/`running = true`/`ensureShutdownHook()`, when
  `configurations.FILE_LOGGING_TERMINAL_CAPTURE` is true a new
  `TerminalSessionCaptureController` is created and
  `start(runDirectory, configurations.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME)`
  is called — on `!getSuccess()` an error `ProcessingResult` is logged and
  startup continues (best-effort per §3); in `stopInternal()` the capture
  `stop()` runs BEFORE `LogOutput.clearFileSink`/`fileLogSink.close()` and
  before `renameRunDirectoryForFinish()` (writer flushed/closed while `<run>`
  still exists), failure logged and shutdown continues, field nulled;
  `closePartiallyStartedResources()` mirrors the same stop-first ordering for
  the partial-start failure path (and therefore the `$ rebuild-conf`
  stop/start restart path via `stopWithResult`→`stopInternal`);
  `updateConfigurations()` unchanged (capture fields are lifecycle settings,
  changes always go through full stop/start per §3/§4);
  new public `recordTerminalSessionInput(String input, String inputKind)`
  delegates to `recordUserInput` when running, returns success/false otherwise.
  No hooks added to `Terminal`/`ConsoleController`/footer classes (owned by
  `terminal-io-capture-hooks`). Verification: `cd core && mvn -q compile` →
  exit 0; `cd core && mvn -q test-compile` → exit 0. No deviations.
- 2026-12-12 — `docker-images-sync` IMPLEMENTED. Repo:
  `/home/main/Projects/Repositories/own/other/docker-images` (branch `dev`, changes left
  uncommitted in worktree per assignment — no commits/branches/pushes). Files changed:
  `java-21/add-env/infr.env` (deleted stray leaked line
  `root@main-HP-Notebook:/srv/docker-fs` plus its preceding separator blank line; file now
  ends at `REMOTE_SERVICE_REPORT_NAME=report-name`); `java-21/core-env/debugging.env`
  (`FILE_LOGGING_MODE=ALL_IN_ONE / PER_TYPE` → `... / MIXED` at line 15; appended the
  3-line comment block + `FILE_LOGGING_TERMINAL_CAPTURE=true / false` and
  `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME=terminal-session.log` at lines 25-29,
  matching the file's concrete-value convention while keeping the comment verbatim from
  core's `debugging.env.example`); `java-21/core-env/vault.env` (removed dead
  `#VAULT_TLS_VERSION=TLSv1.3`). `java-21/docker-compose.yml` NOT touched.
  Verification: `grep -rn 'root@' java-21/` → no hits (exit 1);
  `grep -n FILE_LOGGING_MODE` → `15:FILE_LOGGING_MODE=ALL_IN_ONE / PER_TYPE / MIXED`;
  `grep -rn VAULT_TLS_VERSION java-21/` → no hits (exit 1);
  `grep -n FILE_LOGGING_TERMINAL` → lines 28-29 both vars;
  `git diff --stat java-21/docker-compose.yml` → empty; `git status --short` → only the
  three declared files modified. No deviations.
- 2026-12-12 — `docker-images-sync` REVIEWED-ACCEPTED (round 1). Reviewer
  independently re-ran all greps in
  `/home/main/Projects/Repositories/own/other/docker-images/java-21/`: `root@` zero
  hits (infr.env ends cleanly at `REMOTE_SERVICE_REPORT_NAME=report-name\n`),
  `VAULT_TLS_VERSION` zero hits, `FILE_LOGGING_MODE=ALL_IN_ONE / PER_TYPE / MIXED`
  at `debugging.env:15`, `FILE_LOGGING_TERMINAL_CAPTURE`/`FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`
  at lines 28-29 with comment block verbatim identical to core's
  `debugging.env.example` and concrete values per `docker-env-sync.md` §3,
  `docker-compose.yml` absent from `git status` (untouched). Only the three declared
  files modified on `dev`, uncommitted. Verdict: `reviews/review-docker-images-sync-r1.md`.
  Non-blocking: branch/commit decision for the docker-images repo remains an
  orchestrator/user publication gate.
- 2026-12-12 — `tests-progress-line` REVIEWED-ACCEPTED (round 1). Reviewer independently
  inspected all eight test diffs + new `TerminalFooterLineValidatorTest.java`, confirmed
  `git diff core/src/main` contains only previously-accepted changes (no new production
  code from this step), and re-ran `cd core && mvn -q clean test` → exit 0, fresh
  surefire aggregate 282 tests / 0 failures / 0 errors. Verdict:
  `reviews/review-tests-progress-line-r1.md`. Non-blocking: root `README.md` 1-line
  percent-format diff (`38%` → `38.46 %`) is outside this step's touches — flagged for
  docs-step ownership tracking.
- 2026-12-12 — `tests-progress-line` IMPLEMENTED. Files changed (tests only,
  no production code touched):
  `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilderTest.java`
  (bar width expectations updated to full width — 69 cells at width 80;
  `plainText`/`coloredText` expected values padded via new `padRightVisible`
  helper that pads by ANSI-stripped visible width; `testBarWidthIsOneQuarterOfAvailableWidth`
  replaced by `testLineIsPaddedToFullTerminalWidth` asserting
  `visibleWidth == allocatedVisibleWidth == 80`, ANSI-stripped colored length
  == 80, `validateStructure`/`validateWidth` pass; new
  `testColoredTextPaddingIsMeasuredByVisibleWidth` proves ANSI bytes do not
  count toward padding and stripped colored == plain text; narrow-width cases
  updated — width 5 yields `allocatedVisibleWidth == 10` and
  `validateWidth(line, 5)` rejected, widths 13/14 assert exact-fit acceptance);
  `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressTest.java`
  (`testFinalBarMessageContainsColoredBarWithoutCursorControl` rewritten as
  `testFinalBarIsPrintedToStdoutAndFinalMessageIsStatsOnly` — asserts exact
  stats-only message `"Final state: completed [0], skipped [0], total [0]."`,
  no ANSI/CR/LF in message, and the padded colored bar line on captured
  `System.out`; `testInterruptedFinalMessageContainsRedBar` rewritten as
  `testInterruptedFinalBarIsPrintedToStdoutInRed`; emergency-line test now
  asserts stats-only message + well-formed `[....] 100 %` line on stdout;
  committed-line `endsWith` relaxed to `contains` for padding);
  `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressControllerTest.java`
  (initial render `endsWith` → `contains` for padded plain text);
  `core/src/test/java/io/github/dp3510/core/CoreStarterProgressTest.java`
  (`System.out` redirected to a `ByteArrayOutputStream` in `@BeforeEach` /
  restored in `@AfterEach`; percent sequence extraction trims padding;
  committed-line assertions use `contains`; new assertions prove exactly one
  `] 100 %` / `] 23.08 %` line on stdout with GREEN/RED color and `Final state:`
  stats message in the log capture);
  `core/src/test/java/io/github/dp3510/core/tools/progress/TransientProgressFooterControllerTest.java`
  (new `testFooterFrameSpansFullTerminalWidth` — frame is `"\r" + padded
  coloredText + "\r"`, stripped colored == plain, allocated == 80);
  `core/src/test/java/io/github/dp3510/core/tools/progress/PreTerminalProgressRendererTest.java`
  (new `testLiveRenderAcceptsExactFitFullWidthLine` — `allocated == terminalWidth`
  accepted, frame `"\r" + coloredText + "\r"`);
  `core/src/test/java/io/github/dp3510/core/terminal/tools/ConsoleFooterCompositionTest.java`
  (new `testExactFitFooterLineIsAcceptedAndDrawnFullWidth`);
  `core/src/test/java/io/github/dp3510/core/terminal/tools/TerminalFooterLineValidatorTest.java`
  (NEW — `TerminalFooterLineValidatorTest` did not exist; covers exact-fit
  `allocated == terminalWidth` accepted, over-width rejected, null/invalid
  args, visible-width mismatch). Verification: targeted
  `cd core && mvn -q test -Dtest='TerminalProgress*,CoreStarterProgressTest,ConsoleFooterCompositionTest,PreTerminalProgressRendererTest,TransientProgressFooterControllerTest,TerminalFooterLineValidatorTest'`
  → exit 0 (156 tests); full `cd core && mvn -q test` → exit 0, surefire
  reports aggregate 282 tests / 0 failures / 0 errors. No deviations.
- 2026-12-12 — `terminal-io-capture-hooks` IMPLEMENTED. Files changed (exactly the
  step's touches): `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java`
  (import + `TerminalSessionCaptureController.captureDirectWrite(ORIGINAL_OUT, rawString, false)`
  after print/flush in `writeRawString`); `core/src/main/java/io/github/dp3510/core/tools/progress/TransientProgressFooterController.java`
  (import + `captureDirectWrite(targetStream, rawString, false)` after print/flush in
  `writeRaw` ONLY — `writeRawBytes` and `writeAppChunk` deliberately untouched per §6
  double-capture analysis); `core/src/main/java/io/github/dp3510/core/terminal/Terminal.java`
  (import `FileLoggingController`; in `processTerminalInput` after the null check,
  `activeInputCommand` computed first, then kind `command`/`command-answer`/`invalid`
  and `ModuleManager.getFileLoggingController()` null-checked →
  `recordTerminalSessionInput(input, inputKind)` for every submitted line, before the
  `$`/answer/invalid dispatch so all three paths record exactly once — covers both
  simple `System.in` scanner mode and enhanced `TerminalInputStream.pendingLine` mode).
  Verification: `cd core && mvn -q compile` → exit 0; `cd core && mvn -q test-compile` →
  exit 0. No deviations; real code matched the section's assumptions exactly
  (`writeRaw`, `writeRawString`, `processTerminalInput` line numbers/API all as specified).
- 2026-12-12 — `terminal-session-capture-controller` IMPLEMENTED. Files changed:
  `core/src/main/java/io/github/dp3510/core/tools/debugging/TerminalSessionCaptureController.java`
  (new, only file touched). Implements section §2 contract:
  `start(Path, String)` creates UTF-8 `CREATE`+`APPEND` `BufferedWriter`, wraps
  `System.out`/`System.err` in `SessionCapturePrintStream` (public static,
  autoFlush `super(stream, true)`) over `SessionCaptureOutputStream` which
  forwards bytes downstream then feeds `appendCapturedBytes`; `stop()`
  deactivates wrappers first, restores `System.out`/`err` only when the capture
  stream is still installed (inert pass-through otherwise), flushes pending
  decoded bytes, closes writer, clears `ACTIVE_CONTROLLER`;
  `recordUserInput(input, inputKind)` writes `[user-input:<kind>] <line>\n`
  (no-op success/false when inactive or writer failed);
  `isActiveCaptureStream` + static `captureDirectWrite(targetStream, text,
  errorStream)` resolve volatile `ACTIVE_CONTROLLER` and skip active capture
  targets (self-capture guard). Sanitizer strips OSC then CSI then remaining
  ESC/C0 (except `\n`,`\t`) and DEL via precompiled `Pattern`s, then
  `\r\n`→`\n`, `\r`→`\n`. Byte pipeline uses per-stream `CaptureByteDecoder`
  (`CharsetDecoder` UTF-8 REPLACE + carried incomplete tail) so split
  multibyte chars never mojibake; `flush()` decodes with `endOfInput=false`,
  `stop()` forces `endOfInput=true`. Writer failure mirrors
  `FileLogSink.reportFailure` (once-only `System.err` warning,
  `writerFailed` latch, forwarding unaffected). Added one extra overload
  `start(FileLoggingConfigurations, Path)` returning clean no-op success
  when `FILE_LOGGING_TERMINAL_CAPTURE=false` (assignment-required disabled
  path; the section's §3 wiring still calls `start(runDirectory, fileName)`
  after its own flag check — overload is additive, not a deviation from the
  normative signature). Verification: `cd core && mvn -q compile` → exit 0;
  standalone probe `/tmp/tsc-probe/Probe.java` against `core/target/classes`:
  ANSI stripped (no ESC in file), `€` written byte-wise decoded intact,
  `\r`-frame became its own line, both `[user-input:...]` entries present,
  `captureDirectWrite` appended for plain PrintStream target and no-op'd for
  active capture stream. No deviations requiring approval.
- 2026-12-12 — `docs-arguments-env-vars` IMPLEMENTED. Files changed:
  `docs/1.5.0/arguments/file-logging/FILE_LOGGING_TERMINAL_CAPTURE.md` (new),
  `docs/1.5.0/arguments/file-logging/FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md` (new),
  `docs/1.5.0/arguments/README.md` (two table rows after
  `FILE_LOGGING_EXCEPTION_OUT_PUT`). Pages follow the existing file-logging page format
  and state defaults `true` / `terminal-session.log`, the verbatim-secrets warning with
  `CAPTURE=false` opt-out, run-directory placement, ANSI-stripped mirror,
  best-effort failure policy, `$ rebuild-conf` lifecycle restart, and the
  session-name ≠ `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` collision rule. Verification:
  `grep -n 'FILE_LOGGING_TERMINAL' docs/1.5.0/arguments/README.md` → rows at lines
  91-92; both new pages present. No code touched; no deviations.
- 2026-12-12 — `docker-env-session-vars` IMPLEMENTED. Files changed:
  `docker/java-21/core-env/debugging.env.example` (appended comment block +
  `FILE_LOGGING_TERMINAL_CAPTURE=<boolean>` and
  `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME=<terminal-session-file-name>` after
  `FILE_LOGGING_EXCEPTION_OUT_PUT=true`, per `sections/docker-env-sync.md` §7).
  Verified the parsed names/defaults exist in code
  (`FileLoggingConfigurationsBuilder.java:84-85`, `FileLoggingConfigurations.java:16-17,33-34`).
  Verification: `grep -n 'FILE_LOGGING_TERMINAL' docker/java-21/core-env/debugging.env.example`
  → lines 28-29 show both vars. `git status --porcelain docker/` → only the three
  previously-declared template files modified; `docker-compose.yml` untouched.
  No deviations.
- 2026-12-12 — `progress-full-width-line` IMPLEMENTED. Files changed:
  `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilder.java`
  (`/4` shrink removed; `lineWidth = max(plainText.length(), min(effectiveWidth, terminalWidth))`;
  `plainText`/`coloredText` right-padded via new `padRight` helper in `// TOOLS`;
  `TerminalFooterLine` built with `visibleWidth = allocatedVisibleWidth = lineWidth`);
  `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalFooterLineValidator.java`
  (`validateWidth` `>=` → `>` at line 88, error message kept);
  `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgress.java`
  (`LogOutput` import added; `System.out.println(finalColoredLine)` +
  `LogOutput.print(finalColoredLine, false, null, false)` inserted after
  `finalColoredLine` is computed and before the two `ProcessingResult` emissions;
  `buildFinalBarMessage` now stats-only `"Final state: completed [x], skipped [y], total [z]."`,
  `finalColoredLine` parameter dropped, call site updated). Verification:
  `cd core && mvn -q compile` → exit 0, no output. Test files untouched per step
  boundary; existing tests expected to fail until `tests-progress-line` runs.
  No deviations.
- 2026-12-12 — `progress-full-width-line` FIX CYCLE r1 (finding F1). Reviewer
  found `padRight(coloredText, lineWidth)` measured `String.length()`, which
  counts ANSI escape bytes, so zero padding was appended and the rendered line
  was 3–4 columns short. Fix in
  `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilder.java`:
  `padRight` now pads by visible width — it calls new `fetchVisibleLength`
  helper (// TOOLS, plain loop skipping `ESC ... m` sequences) and appends
  `lineWidth - visibleLength` spaces at the end of the string, i.e. after all
  ANSI content, so `containsOnlyColorSequences` still passes. `plainText` is
  unaffected (no ANSI bytes → visible length == length). No existing
  ANSI-strip/visible-width utility was found in main code
  (`FileLogSink.stripConsoleColors` is private/regex in another package), so a
  small dedicated helper was added per DP-3510 style. Verification:
  `cd core && mvn -q compile` → exit 0; probe against `core/target/classes`
  shows ANSI-stripped `coloredText` length == `lineWidth` at widths
  13/20/40/80/120. Ready for re-review.

- 2026-12-12 — `expl-expectations-verify` IMPLEMENTED. Verification-only step: re-read
  `expl/docker/java-21-template-expectations.md` and
  `docs/1.5.0/integration/docker-java-21.md` and checked every claim against the current
  `docker/java-21/` tree after the env-example changes. Confirmed: stray leaked line gone from
  `add-env/infr.env.example` (ends at `REMOTE_SERVICE_REPORT_NAME`, line 14);
  `FILE_LOGGING_MODE=ALL_IN_ONE / PER_TYPE / MIXED` at `debugging.env.example:15` (matches
  `FileLoggingConfigurationsBuilder.java:38-42` which accepts exactly those three modes);
  `#VAULT_TLS_VERSION` removed from `vault.env.example`; `FILE_LOGGING_TERMINAL_CAPTURE` /
  `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` appended at `debugging.env.example:28-29` with the
  planned comment block; `docker-compose.yml` untouched (commented `# ./add-env/shared.env`
  optional entry intact at line 21). File-layout trees, copy commands, `.env` var names,
  `eclipse-temurin:21-jdk`, `docker_subnet` external network, `tty`/`stdin_open`, `:ro` TLS
  mount, and the `java ${JAVA_OPTS} -jar ${APP_DATA_PATH}/${JAR_NAME}` entrypoint all still
  accurate. STALE CLAIM FOUND AND FIXED: both docs named placeholder examples `true / false`,
  `5000x`, `name-version-SNAPSHOT.jar`, `RAM_Q` — none exist anywhere under `docker/java-21/`
  (removed in commit `3f932a2` "Hardened environment templates and repository hygiene", which
  switched the template to `<...>`-style placeholders). Minimal fix: both sentences now name
  real placeholders `<boolean>`, `<application-name>`, `<application-jar-name>`.
  Files changed: `expl/docker/java-21-template-expectations.md` (1 sentence),
  `docs/1.5.0/integration/docker-java-21.md` (step 4 sentence). No code touched; no commits.

## Deviation log

- (append-only)

## Verification evidence log

- 2026-12-12 — `tests-session-capture` (reviewer): targeted `cd core && mvn -q test -Dtest='TerminalSessionCaptureControllerTest,FileLoggingIntegrationTest,TerminalTest,FileLoggingRebuildIntegrationTest'` → exit 0; surefire reports 5 + 14 + 9 + 5 = 33 tests, 0 failures/errors. Full `cd core && mvn -q test` → exit 0; `grep -h 'Tests run:' target/surefire-reports/*.txt` aggregate = 292 tests / 0 failures / 0 errors / 0 skipped.
- 2026-12-12 — step `docs-progress-secondary` (implementer): `grep -rn '38%' docs/ README.md` → no hits (exit 1); `grep -rn 'final colored .ProcessingResult\|ProcessingResult.*line\|bypass file logging\|never reaches log files\|console-only' docs/1.5.0/terminal/README.md docs/1.5.0/usage/terminal.md docs/1.5.0/getting-started.md docs/1.5.0/known-issues.md README.md` → no hits (exit 1); `grep -rn 'embed'` on the five files → only unrelated "embedded hosts" hits.
- 2026-12-12 — `docs-capture-secondary` (implementer): `grep -rn 'never reaches log files\|bypass file logging\|console-only\|does not write the block' docs/1.5.0/` → remaining hits only in `TerminalProgress.md:111,195`, `FileLogging.md:53`, `known-issues.md:77` (all owned by other docs steps); `LogOutput.md` no longer contains the stale unconditional claim.
- 2026-12-12 — step `terminal-io-capture-hooks` (implementer): `cd core && mvn -q compile` → exit 0 (no output); `cd core && mvn -q test-compile` → exit 0 (no output). `git diff` on the three touched files inspected — only the specified hook calls and imports added.
- 2026-12-12 — step `file-logging-lifecycle-wiring` (implementer): `cd core && mvn -q compile` → exit 0 (no output); `cd core && mvn -q test-compile` → exit 0 (no output).
- 2026-12-12 — `docker-images-sync` (implementer, repo `other/docker-images` on `dev`): `grep -rn 'root@' java-21/` → no hits (exit 1); `grep -n 'FILE_LOGGING_MODE' java-21/core-env/debugging.env` → `15:FILE_LOGGING_MODE=ALL_IN_ONE / PER_TYPE / MIXED`; `grep -rn 'VAULT_TLS_VERSION' java-21/` → no hits (exit 1); `grep -n 'FILE_LOGGING_TERMINAL' java-21/core-env/debugging.env` → `28:FILE_LOGGING_TERMINAL_CAPTURE=true / false`, `29:FILE_LOGGING_TERMINAL_SESSION_FILE_NAME=terminal-session.log`; `git diff --stat java-21/docker-compose.yml` → empty; `git status --short` → `M java-21/add-env/infr.env`, `M java-21/core-env/debugging.env`, `M java-21/core-env/vault.env` only.
- 2026-12-12 — step `tests-progress-line` (implementer): targeted `cd core && mvn -q test -Dtest='TerminalProgress*,CoreStarterProgressTest,ConsoleFooterCompositionTest,PreTerminalProgressRendererTest,TransientProgressFooterControllerTest,TerminalFooterLineValidatorTest'` → exit 0 (156 tests run). Full suite `cd core && mvn -q test` → exit 0; `grep -h 'testsuite ' target/surefire-reports/TEST-*.xml` aggregates: 282 tests, 0 failures, 0 errors. First targeted run showed 25 expected failures against the pre-update contract (old quarter-width/embedded-bar assertions); all resolved by the test updates above.
- 2026-12-12 — `terminal-session-capture-controller` (implementer): `cd core && mvn -q compile` → exit 0 (no output). Probe `/tmp/tsc-probe/Probe.java` run against `core/target/classes`: session file contained sanitized text only (`hasESC=false`), split-written `€` intact (`euroOK=true`), `[user-input:command] $ help` and `[user-input:command-answer] s3cr3t` recorded, `captureDirectWrite` on plain `PrintStream` appended `bypass-line`, on active capture stream produced no duplicate.
- 2026-12-12 — `docker-env-session-vars` (reviewer): `grep -n 'FILE_LOGGING_TERMINAL' docker/java-21/core-env/debugging.env.example` → lines 28-29; `git status --porcelain docker/` → only the 3 previously-accepted template files; `git diff docker/java-21/docker-compose.yml` → empty; var names/defaults cross-checked against `FileLoggingConfigurationsBuilder.java:84-85` and `FileLoggingConfigurations.java:16-17,33-34` (`true` / `"terminal-session.log"`).
- 2026-12-12 — `docker-env-session-vars` (implementer): `grep -n 'FILE_LOGGING_TERMINAL' docker/java-21/core-env/debugging.env.example` → `28:FILE_LOGGING_TERMINAL_CAPTURE=<boolean>`, `29:FILE_LOGGING_TERMINAL_SESSION_FILE_NAME=<terminal-session-file-name>`; `git status --porcelain docker/` → `M add-env/infr.env.example`, `M core-env/debugging.env.example`, `M core-env/vault.env.example` only.
- 2026-12-12 — `docker-env-template-sync` (implementer): `grep -rn 'root@' docker/` → no hits; `grep -n 'FILE_LOGGING_MODE' docker/java-21/core-env/debugging.env.example` → `15:FILE_LOGGING_MODE=ALL_IN_ONE / PER_TYPE / MIXED`; `grep -rn 'VAULT_TLS_VERSION' docker/` → no hits; `git diff docker/java-21/docker-compose.yml` → empty.
- 2026-12-12 — `docker-env-template-sync` (reviewer, independently reproduced): `grep -rn 'root@' docker/` → no hits (exit 1); `grep -rn 'VAULT_TLS_VERSION' docker/` → no hits (exit 1); `git diff docker/java-21/docker-compose.yml` → empty; `git status --porcelain docker/` → only `add-env/infr.env.example`, `core-env/debugging.env.example`, `core-env/vault.env.example` modified; full `git diff docker/` inspected — exactly the three planned one-line edits; no `FILE_LOGGING_TERMINAL_*` vars yet (correctly deferred to `docker-env-session-vars`).
- 2026-12-12 — step `file-logging-config-surface` (implementer): `cd core && mvn -q compile` → exit 0 (no output); `cd core && mvn -q test-compile` → exit 0 (no output). First test-compile attempt failed on two test call sites missing the new boolean ctor param; fixed, re-ran clean.
- 2026-12-12 — step `file-logging-config-surface` (reviewer, independently reproduced): `cd core && mvn -q compile` → exit 0; `cd core && mvn -q test-compile` → exit 0; `git diff` of the 3 declared touches inspected line-by-line; `grep "new FileLoggingConfigurations("` confirms all full-ctor call sites updated; no `TerminalSessionCaptureController` file exists yet (correctly deferred).
- expl-expectations-verify: REVIEWED-ACCEPTED — `reviews/review-expl-expectations-verify-r1.md`; reviewer-verified `git diff` shows only the two claimed placeholder fixes in `expl/docker/java-21-template-expectations.md` and `docs/1.5.0/integration/docker-java-21.md`; `find docker/java-21 -type f` = 10 files matching both docs' trees; `grep -rn 'true / false\|5000x\|name-version-SNAPSHOT.jar\|RAM_Q' docker/ expl/ docs/` → no hits; `<boolean>`/`<application-name>`/`<application-jar-name>` confirmed at `main.env.example:3` / `.env.example:23` / 9 boolean sites; compose claims spot-checked at `docker-compose.yml:6,10-11,13-24,31,33,37-38`; removal confirmed by commit `3f932a2`.
- 2026-12-12 — `expl-expectations-verify` (implementer): `find docker/java-21 -type f` → 10 files matching both docs' trees; `grep -rn 'true / false\|5000x\|name-version-SNAPSHOT.jar\|RAM_Q' docker/java-21/` → no hits (stale doc claim, fixed in both docs); `git diff docker/java-21/` inspected — exactly the three planned env-example edits, compose untouched; `git log -S 'name-version-SNAPSHOT.jar' -- docker/java-21` → removed by `3f932a2`; new placeholder names `<boolean>`/`<application-name>`/`<application-jar-name>` confirmed present in `.env.example`/`add.env.example`; compose claims re-verified at `docker-compose.yml:6,10-11,21,24,33,37-38`.

## Publication record

- (pending)

## Review log

- 2026-12-12 — Critic (completeness/step-sizing/contracts/verification) verdict **CHANGES_REQUESTED**: `reviews/critic-completeness.md`. Blocking: F1 new `FILE_LOGGING_TERMINAL_*` vars not scheduled into any docker/env file; F2 docs step ids are placeholders and docs file ownership overlaps between the two planners; F3 `FileLoggingConfigurations` ctor change breaks `FileLoggingIntegrationTest` call sites with no owning step (test-compile hazard for `tests-progress-line`).

## Review log

- 2026-12-12 — Critic (ecosystem/code correctness) verdict **CHANGES**: `reviews/critic-ecosystem.md`. Blocking: `writeRawBytes` bypass hook double-captures all app output in bootstrap footer-first ordering; plus MEDIUM findings on exact-width interactive footer wrap risk, session/all-in-one filename collision, and duplicated docs steps.
- 2026-12-12 — Critic round-2 (ecosystem/code correctness re-verification) verdict **APPROVE**: `reviews/critic2-ecosystem.md`. All 8 round-1 findings RESOLVED (writeRawBytes hook removed + footer-first regression test; exact-width wrap analysis verified sound vs TerminalInputStream/TransientProgressFooterController; filename collision rejection; single captureDirectWrite signature; FileLoggingIntegrationTest call-site fix + test-compile acceptance; canonical step ids + docs ownership + env-var docker ownership; publication split; auto-flush + restoreConsole edge). Residual LOW: manual terminal smoke check not propagated into step acceptance.

## Planning log

- 2026-12-12 — Planner revision after critic CHANGES_REQUESTED (ecosystem + completeness): `docker-env-sync.md` and `docs-and-publication.md` rewritten. Resolved: (F1) both new `FILE_LOGGING_TERMINAL_*` env vars now scheduled into core `debugging.env.example` (new step `docker-env-session-vars`, depends_on `file-logging-config-surface`) and docker-images `debugging.env` (inside BLOCKED `docker-images-sync`); (F2) all placeholder step ids replaced with real ids from `steps-core.md`; `user-decision-on-docker-images-publication` removed from depends_on — `docker-images-sync` is now explicitly BLOCKED on user decision; (F2/F4) docs ownership reconciled — `docs-progress-capture` (steps-core) solely owns `TerminalProgress.md`+`FileLogging.md`, my steps cover only secondary pages (`docs-progress-secondary`, `docs-capture-secondary`, `docs-arguments-env-vars`, `expl-expectations-verify`) with disjoint touches; (F5) publication split into per-concern commits (impl-progress / impl-capture-config / impl-capture-wiring / tests-progress / tests-capture / docs-progress / docs-capture / docker-config). Earlier decisions kept (stray line in BOTH repos, MIXED enumeration, VAULT_TLS_VERSION removal, compose unchanged). No implementation performed.
- 2026-12-12 — Planner (deployment/config/docs/publication scope) wrote `sections/docker-env-sync.md` and `sections/docs-and-publication.md`. Key findings: env coverage already in sync; real drift = stray `root@main-HP-Notebook` line in BOTH core `docker/java-21/add-env/infr.env.example:16` AND docker-images `java-21/add-env/infr.env:16` (research missed the docker-images copy — corrected), `FILE_LOGGING_MODE` missing `MIXED` enumeration, dead commented `VAULT_TLS_VERSION`, docker-images compose hardcoded shared.env mount (recommend leave). Docs partially updated already in worktree for `NN.NN %`; remaining docs work = full-width line, direct final bar line, session capture docs. Publication: 4-commit split on `dev` (impl/tests/docs/docker-config), core version unchanged; docker-images publication is an open user question. No implementation performed.

## Planning log

- 2026-12-12 — Planner revision after CHANGES_REQUESTED (critic-ecosystem +
  critic-completeness): dropped `writeRawBytes`/`writeAppChunk` capture hooks
  (double-capture in footer-first ordering); added exact-width wrap-pending analysis
  keeping full-width fit with documented deferred-wrap assumption; added
  session-file-name ≠ all-in-one-name validation; fixed `captureDirectWrite`
  signature to single normative `ProcessingResult<Boolean>` form; assigned
  `FileLoggingIntegrationTest` constructor call-site fixes to
  `file-logging-config-surface` (+`mvn -q test-compile` acceptance); declared
  steps-core ids canonical with `docs-progress-capture` sole owner of the two docs
  files; specified PrintStream auto-flush and documented the
  `ConsoleController.restoreConsole` shutdown edge; noted commit split
  progress-line vs session-capture for publication.

## Research log

- 2026-12-12 — Core planner wrote `sections/core-progress-line.md` (full-width formula,
  `validateWidth` equality, direct `System.out.println` final bar + file-only
  `LogOutput.print`, stats-only `"Final state: completed [x], skipped [y], total [z]."`
  message), `sections/terminal-session-capture.md` (new
  `TerminalSessionCaptureController` stream wrapper + `Terminal.processTerminalInput`
  line hook + bypass hooks in `ConsoleController.writeRawString` /
  `TransientProgressFooterController.writeRaw*`, new env vars
  `FILE_LOGGING_TERMINAL_CAPTURE` / `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`,
  verbatim input capture decision), and `sections/steps-core.md` (8 steps).
- 2026-12-12 — Research complete: `plan/terminal-session-logging/research/terminal-io-logging.md` — terminal output/input/file-logging paths mapped; capture gaps identified.
- 2026-12-12 — Research complete: `plan/terminal-session-logging/research/docker-template-drift.md` — env coverage already in sync; only cosmetic drift (stray line, MIXED mode undocumented, dead VAULT_TLS_VERSION, compose path difference).

## Approval

- 2026-12-12 — User approved the plan ("yeah, I approve"). Open questions resolved by approval of the plan as written: verbatim secret capture accepted; docker-images repo edits approved pending branch decision at publication; VAULT_TLS_VERSION dead comments to be removed; docker-compose hardcoded path left as operator config.
- STATUS → APPROVED; stage → STEP EXECUTION.
- 2026-12-12 — Reviewer r1 `progress-full-width-line` verdict **CHANGES_REQUESTED**: `reviews/review-progress-full-width-line-r1.md`. Blocking F1: `padRight(coloredText, lineWidth)` is a no-op because `String.length()` counts ANSI escape bytes — probe shows ANSI-stripped coloredText is 3-4 cols short of lineWidth at all widths (tw=80 → 76 vs 80). Reviewer evidence: `cd core && mvn -q compile` exit 0; empirical probe `/tmp/probe/Probe.java` against `core/target/classes`. All other acceptance criteria verified OK.
- file-logging-config-surface: REVIEWED-ACCEPTED — verdict `reviews/review-file-logging-config-surface-r1.md`; reviewer-verified `cd core && mvn -q compile` and `mvn -q test-compile` exit 0; diff inspected, all acceptance criteria met, no out-of-scope files.
- docs-arguments-env-vars: REVIEWED-ACCEPTED — `reviews/review-docs-arguments-env-vars-r1.md`; reviewer read both new pages, `arguments/README.md` (rows at lines 91-92), format reference `FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md`, `FileLoggingConfigurations.java:33-34,87-88`, `FileLoggingConfigurationsBuilder.java:51-59,64-77,84-85`, and plan §3/§4/§5/§8; defaults `true`/`terminal-session.log`, secrets warning + `=false` opt-out, `$ rebuild-conf` restart, collision rejection all verified accurate.
- docker-env-session-vars: REVIEWED-ACCEPTED — verdict `reviews/review-docker-env-session-vars-r1.md`; reviewer-verified `grep -n 'FILE_LOGGING_TERMINAL' docker/java-21/core-env/debugging.env.example` → lines 28-29 both vars with `<boolean>`/`<terminal-session-file-name>` placeholders; comment block verbatim per `docker-env-sync.md` §7 states console+input mirror and enabled-by-default; `git status --porcelain docker/` shows only the 3 previously-accepted template files; `git diff docker/java-21/docker-compose.yml` empty; defaults (`true`/`terminal-session.log`) match `FileLoggingConfigurationsBuilder.java:84-85`.
- 2026-12-12 — `terminal-session-capture-controller` REVIEWED-ACCEPTED (r1): `reviews/review-terminal-session-capture-controller-r1.md`. Reviewer evidence: `cd core && mvn -q compile` exit 0; `/tmp/tsc-review/Probe.java` + `Probe2.java` against `core/target/classes` — session file ANSI-free, split-written `€` intact, `\r` frames on own lines, both `[user-input:*]` entries present, `captureDirectWrite` appended once for plain PrintStream and zero times for the active capture stream, disabled overload returned success/false with streams untouched. Deviations adjudicated: additive `start(FileLoggingConfigurations, Path)` overload, non-final `runDirectory`/`sessionFileName`, unused `errorStream` param — all non-blocking.
- 2026-12-12 — Reviewer r2 `progress-full-width-line` verdict **APPROVED** (REVIEWED-ACCEPTED): `reviews/review-progress-full-width-line-r2.md`. F1 resolved: `padRight` now uses `fetchVisibleLength` (skips SGR sequences), spaces appended after final RESET; probe at tw=1..200, pct=0/50/100 → ANSI-stripped coloredText == lineWidth == allocatedVisibleWidth, validateStructure/validateWidth pass, narrow-terminal rejection preserved. Reviewer evidence: `cd core && mvn -q compile` exit 0; `/tmp/probe/Probe.java` against `core/target/classes`.
- docs-capture-secondary: REVIEWED-ACCEPTED — `reviews/review-docs-capture-secondary-r1.md`; reviewer inspected `git diff docs/1.5.0/components/LogOutput.md` (only changed file), re-read `LogOutput.md`, `TerminalInputStream.md`, `ConsoleController.md`, `architecture/README.md` lines 50-94+180-186, verified `LogOutput.java:58-64` (`printCommandOutput` → `System.out` only, never `FILE_SINK`), `FileLoggingConfigurations.java:33-34` (defaults `true`/`terminal-session.log`), and re-ran grep for stale unconditional claims — `LogOutput.md` clean, remaining hits owned by pending `docs-progress-capture`.
- docs-progress-capture: REVIEWED-ACCEPTED — `reviews/review-docs-progress-capture-r1.md`; reviewer inspected both doc diffs and re-verified every claim against code (`TerminalProgress.java:466-470,563`, `TerminalProgressLineBuilder.java:167-241`, `TerminalSessionCaptureController.java:259-406`, `Terminal.java:278-282`, `FileLoggingController.java:102-105,362-384`, `FileLoggingConfigurations(Builder).java` defaults/rules/lifecycle); reviewer-run greps confirm stale claims removed and zero residual hits outside owned files.

## Publication (2026-12-12)

- All 13 steps REVIEWED-ACCEPTED; full suite 292 tests green.
- Commits on `dev` (same core version, no bump): `2233302` progress line precision/coloring/width, `2440f38` terminal session capture, `dedd6bb` docs, `60056b2` docker env examples.
- `dev` pushed; `main` fast-forward merged and pushed (`7602b51..60056b2`).
- docker-images repo (`other/docker-images`): same env fixes applied, REVIEWED-ACCEPTED, left UNCOMMITTED pending user decision on branch/commit.
