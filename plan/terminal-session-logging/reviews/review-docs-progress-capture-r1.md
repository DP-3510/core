# Review — docs-progress-capture (round 1)

- Step: `docs-progress-capture` (stage: docs), initiative `plan/terminal-session-logging`
- Date: 2026-12-12
- Verdict: **APPROVED** (REVIEWED-ACCEPTED)

## Evidence inspected

- `git diff docs/1.5.0/components/TerminalProgress.md docs/1.5.0/components/FileLogging.md`
  (only files this step owns; other modified docs belong to previously accepted steps).
- Code cross-checks (all reviewer-run greps/reads):
  - `core/.../tools/progress/TerminalProgress.java:466-470` — `System.out.println(finalColoredLine)`
    followed by `LogOutput.print(finalColoredLine, false, null, false)`; `:563`
    `buildFinalBarMessage` returns `"Final state: completed [x], skipped [y], total [z]."` and is
    the message of the single returned `ProcessingResult` for COMPLETED/INTERRUPTED/FAILED
    (`:475-488`). Stats-only, no ANSI — matches doc.
  - `TerminalProgressLineBuilder.java:167-175,190-214,222-241` — whole line padded to terminal
    width (ANSI-aware padding verified in progress-full-width-line r2); `formatPercentText`
    `setScale(2).stripTrailingZeros()` → "up to two decimals"; step counters used only in
    `STEPS` mode; running color YELLOW for `#` cells + percent, COMPLETED GREEN,
    INTERRUPTED/FAILED RED — matches updated color bullets.
  - `FileLogSink.java:76,152` `stripConsoleColors` — file logs get plain-text final bar even
    without session capture.
  - `LogOutput.printCommandOutput` → `System.out` only (verified in docs-capture-secondary r1,
    `LogOutput.java:58-64`) — FileLogging.md:55 correction accurate.
  - `TerminalSessionCaptureController.java:259-263` `[user-input:<kind>]` records;
    `Terminal.java:278-282` kinds `command`/`command-answer`/`invalid`; `:402-406` write failure
    reported once via `System.err.println` and `writerFailed` stops further session writes.
  - `FileLoggingController.java:102-105` capture gated on `FILE_LOGGING_TERMINAL_CAPTURE`, started
    with `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` inside run dir; `stopInternal` (`:362-384`)
    stops capture before sink close and `renameRunDirectoryForFinish` — "closed before run folder
    renamed" accurate.
  - `FileLoggingConfigurations.java:33-34` defaults `true`/`terminal-session.log`;
    `FileLoggingConfigurationsBuilder.java:51-58` filename rules (non-empty, no `/`/`\`, not
    `.`/`..`) + must-differ-from `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`;
    `FileLoggingConfigurations.java:77-88` `hasSameLifecycleSettings` includes both new vars →
    `$ rebuild-conf` restart claim accurate.
- Greps run by reviewer:
  - `grep -n "console-only\|embeds the\|bypass file logging\|never reaches"` on both files →
    only the corrected scoped phrasing at FileLogging.md:55 remains.
  - Repo-wide `grep -rn "console-only\|never reaches log files\|embeds the colored" docs/1.5.0/`
    excluding the two owned files → zero hits.

## Acceptance criteria check

- TerminalProgress.md describes full-width line and direct final println + stats-only final
  message — satisfied (visual-contract paragraph, live-frame bullets, rewritten "Final output"
  section, updated Limitations bullet).
- FileLogging.md documents `FILE_LOGGING_TERMINAL_CAPTURE`,
  `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`, `terminal-session.log` mirror semantics,
  verbatim-input security note, and opt-out — satisfied (env block + new "Terminal session
  capture" section + lifecycle list update + module list).
- Required fixes: stale `FileLogging.md:53` "console-only and never reaches log files" claim
  corrected; "embeds the colored final bar" wording removed — confirmed.
- Session-capture content checklist: log location (`<run>` dir), ANSI/control stripping with
  `\r` frames as lines, `[user-input:<kind>]` kinds, verbatim-secrets warning + `=false` opt-out,
  filename rules + collision rejection, `$ rebuild-conf` restart, best-effort failure — all
  present and accurate vs code.

## Findings

None blocking.

## Non-blocking observations

- FileLogging.md says a capture write failure means "capture stops"; code keeps streams
  pass-through and only stops recording (`writerFailed` guard). Semantically equivalent for the
  operator; no change required.
- FileLogging.md does not state the `MIN_TERMINAL_WIDTH` clamp value; pre-existing doc style,
  out of scope.

## Follow-up

No further review pass required for this step.
