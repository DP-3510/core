# STATUS — terminal-progress-preterminal

State: APPROVED (user approved design + dev+push in intake Q&A)

Work type: fix. Purpose branch: dev (core repo).

## Steps

| # | Step | State | Notes |
|---|------|-------|-------|
| 1 | Pre-terminal footer protocol + format change + tests | APPROVED | implementer subagent; review round 1 APPROVED; round-2 re-review of err-stream fix APPROVED (uncommitted) |
| 2 | Independent review | APPROVED | reviews/step1-review.md, reviews/step1-review-round2.md |
| 3 | Docs + CHANGELOG + commit/push dev | DONE | commits 9559f81 + cf1b2f7 pushed to origin/dev |

## Step 1 notes (implementer)

- New `core/tools/progress/TransientProgressFooterController.java`: process-wide
  single-owner footer controller. Lazily installs a `PrintStream` wrapper
  (`FooterAwareOutputStream`) over `System.out` on first `render()`; the wrapper
  intercepts app writes byte-wise, erases the footer row (`\r\u001B[K`) before a
  write while the footer is visible, redraws the stored footer body after every
  write ending in `\n` at line start, tracks `cursorAtLineStart` (`\n`/`\r` =
  column 0), and emits `\n` before a frame requested mid-line. `commit()` erases
  the footer, terminates a partial app line, marks the session committed, and
  restores `System.out` so `ConsoleController` later wraps the real stream
  (static `INSTALLED_WRAPPER` guard rejects a second install). Frames bypass the
  wrapper via `fetchRawStream()`/`ORIGINAL_STREAM`; app-side stream exposed via
  `fetchWrappedStream()`.
- `PreTerminalProgressRenderer` now delegates `render`/`commitFinal` to the
  controller (constructed only when `consoleAttached && targetStream != null`);
  `commitFinal` with an invalid/null line still deactivates the footer (mirrors
  the interactive lease release). `isLive()` semantics unchanged.
- `TerminalProgressLineBuilder`: format is now `[<filled><empty>] <NN>%`
  (no angle brackets); `FIXED_VISIBLE_OVERHEAD` 9 -> 7 (allocated width still
  `terminalWidth - WRAP_SAFETY_MARGIN`); final-state coloring is segmented —
  filled `#` cells + percent green on COMPLETED, red on INTERRUPTED/FAILED,
  live frames keep green cells + yellow percent; `.` cells and brackets
  uncolored. `TerminalProgress.buildEmergencyFinalLine` updated to the same
  format.
- Tests: new `TransientProgressFooterControllerTest` (10 tests: erase-before-
  write, redraw-after-newline, no mid-line draw, fresh-row frame, per-newline
  redraw, System.out wrap/restore, partial-line termination on commit,
  second-install rejection, inactive commit, null rejection, frame bypass);
  new `ConsoleFooterCompositionTest.testProgressFooterStaysOneRowAboveInputPrompt`
  proving the interactive footer stays one row above `> `; updated
  `TerminalProgressLineBuilderTest`, `PreTerminalProgressRendererTest`,
  `TerminalProgressTest`, `TerminalProgressControllerTest`,
  `CoreStarterProgressTest` for the new format; added
  `TestSupport.stripAnsiSequences` for ANSI-stripped output assertions.
- Fix round 1 (reviewer/orchestrator finding): `ProcessingResult` routes
  ERROR/EXCEPTION/SECURITY logs to `System.err`, which was unwrapped — those
  lines still corrupted the footer. `TransientProgressFooterController` now
  wraps BOTH `System.out` and `System.err` for the session (err stream captured
  at install, injectable via the 2-arg constructor for tests), sharing one
  WRITE_LOCK/footer state/cursor tracking; `commit()` restores both streams;
  the process-wide install guard still rejects a second session. New tests:
  err write erases+redraws like an out write, out/err share one cursor state,
  commit restores both streams. `docs/1.5.0/components/TerminalProgress.md`
  bullets corrected (err IS wrapped).
- Verification: `mvn -B -ntp -f core/pom.xml clean verify` -> BUILD SUCCESS,
  Tests run: 269, Failures: 0, Errors: 0, Skipped: 0 (baseline 256 + 13 new).
- Deviations/notes: app writes containing `\r` are treated as column 0
  per the plan's cursor-tracking rule; writes bypassing `System.out`/`System.err`
  entirely remain uncoordinated (documented limitation).

## Evidence gaps

- Interactive footer-above-prompt covered by
  `ConsoleFooterCompositionTest.testProgressFooterStaysOneRowAboveInputPrompt`.
- Real `docker attach` smoke test not runnable from this environment.

## Review evidence (round 1, reviewer-produced)

- `mvn -B -ntp -f core/pom.xml clean verify` -> BUILD SUCCESS,
  Tests run: 267, Failures: 0, Errors: 0, Skipped: 0 (independently re-run by
  reviewer, matches implementer claim).
- Verdict file: `plan/terminal-progress-preterminal/reviews/step1-review.md`
  (APPROVED; non-blocking observations: System.err unwrapped deviation to be
  documented in step 3, dead `throws IOException` on `writeRawBytes`,
  console-install overlap edge unreachable under designed lifecycle).

## Review evidence (round 2, reviewer-produced)

- Re-review of the post-round-1 correction wrapping BOTH `System.out` and
  `System.err` (uncommitted diff: `TransientProgressFooterController.java`,
  `TransientProgressFooterControllerTest.java`, `TerminalProgress.md`).
- `mvn -B -ntp -f core/pom.xml clean verify` -> BUILD SUCCESS,
  Tests run: 269, Failures: 0, Errors: 0, Skipped: 0 (independently re-run by
  reviewer, matches implementer claim).
- Verdict file: `plan/terminal-progress-preterminal/reviews/step1-review-round2.md`
  (APPROVED). Shared WRITE_LOCK/cursor state verified for both streams;
  `commit()` restores both `System.out`/`System.err` with foreign-stream guards;
  install guard intact; docs updated to match.
- Pending: the round-2 fix is uncommitted on `dev` and needs publication
  (commit + push) per the orchestrator's plan.
