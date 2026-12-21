# progress-frontier-blink

- created: 2026-12-14
- last-updated: 2026-12-14
- STATUS: APPROVED (small S-tier change; user picked Java blink over ANSI)

## 1. Goal

The progress bar's frontier cell — the first not-yet-filled cell right
after the `#` run — blinks between `#` and `.` on a timer while the bar
is live, marking the position where progress is heading. Implemented in
Java (scheduled re-render), not ANSI escape codes.

## 2. Scope / non-goals

- Change only the live-frame rendering path: `TerminalProgress` gains a
  blink phase + driver; `TerminalProgressLineBuilder` renders the
  frontier cell from that phase.
- No API changes, no new commands, no version bump.
- Final frames (`commitFinal` permanent scrollback line) cannot blink —
  accepted limitation of the Java approach; they show a steady `#`
  frontier when not full.
- No blink when the bar is full (no frontier cell) or the renderer is
  not live.

## 3. Constraints

- Blink only while `state.getStatus() == RUNNING` and the state is not
  final; the driver must stop on every `complete*()` path.
- Blink period ~500 ms toggle; use a daemon thread so it never blocks
  JVM shutdown.
- The frontier cell exists only when `filledCells < barWidth`.
- Plain text and colored text both show the frontier cell as `#`/`.`
  (user decision: plain shows `#` too, matching the visible frame).
- Existing dedup (`lastRenderedColoredText`) keeps working — alternating
  frames differ, identical frames are skipped for free.
- DP-3510 style: `ProcessingResult<T>` returns, try/catch everywhere,
  validators return boolean, no lambdas/streams/`var`, parameters one
  per line.

## 4. Steps

- pfb-01 (implementation): add blink phase plumbing —
  `TerminalProgressLineBuilder` accepts/renders frontier cell from a
  phase flag; `TerminalProgress` owns a volatile blink phase, a daemon
  blink driver thread (~500 ms), starts it on first live render and
  stops it when the state becomes final; frontier `#`/`.` alternation
  in both plain and colored text.
- pfb-02 (tests): update `TerminalProgressLineBuilderTest` /
  `TerminalProgressTest` expectations for the frontier cell; add
  coverage for phase toggling and final-state stop.
- pfb-03 (verify): `mvn -B -ntp -f core/pom.xml clean verify` green.

## 5. Verification

`mvn -B -ntp -f core/pom.xml clean verify` (same command used by the
terminal-polish initiative). Optional PTY spot-check that the frontier
cell alternates.

## 6. Publication

Work type `dev`; purpose branch `dev` (current branch). Publication
only on explicit user request.
