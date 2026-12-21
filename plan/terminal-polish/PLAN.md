# terminal-polish

- created: 2026-12-13
- last-updated: 2026-12-13
- STATUS: APPROVED (small S-tier change; user request is precise)

## 1. Goal

Two terminal surface tweaks requested by the user:

1. Cap the progress bar's maximum line length at one third of terminal
   width (`TerminalProgressLineBuilder`).
2. Make `$ clear` really clear the terminal, including the scrollback
   buffer — emit `ESC[3J` in addition to `ESC[H` + `ESC[2J` in both the
   enhanced path (`ConsoleController.clearConsole`) and the simple-mode
   fallback (`ClearCommand`).

## 2. Scope / non-goals

- Change only the line-width cap and the clear sequence (+ tests).
- No API changes, no version bump, no new commands.
- `n`th-width behavior for the metrics row is unaffected.

## 3. Constraints

- `TerminalProgressLineBuilder.processing` currently computes
  `effectiveWidth` from the raw terminal width; cap it at
  `terminalWidth / 3` (min 1). `MIN_TERMINAL_WIDTH`,
  `MIN_BAR_WIDTH`, `FIXED_VISIBLE_OVERHEAD`, `WRAP_SAFETY_MARGIN`
  semantics must still hold on narrow terminals.
- `clearConsole` currently writes `\u001B[H\u001B[2J`; the simple fallback
  writes `\033[H\033[2J`. Real `clear` on Linux also drops scrollback:
  append `\u001B[3J` / `\033[3J`.
- Footer block must be erased before the clear and redrawn after —
  `clearConsole` already does this.
- DP-3510 style; `ProcessingResult` semantics unchanged.

## 4. Steps

- tt-01 (implementation): cap progress line at `terminalWidth/3`; update
  affected builder/composition tests.
- tt-02 (implementation): append scrollback clear in `clearConsole` and
  the `ClearCommand` fallback; update/add tests.
- tt-03 (verify): `mvn -B -ntp -f core/pom.xml clean verify` green +
  PTY spot-check (bar ≈ 26 cols on an 80-col terminal; `$ clear` emits
  `ESC[H ESC[2J ESC[3J` and scrollback is dropped).

## 5. Verification

`mvn -B -ntp -f core/pom.xml clean verify`; PTY harness under
`script -qec` (proven pattern from the performance-tracker initiative).

## 6. Publication

Work type `dev`; purpose branch `dev`. Publication only on explicit
request.
