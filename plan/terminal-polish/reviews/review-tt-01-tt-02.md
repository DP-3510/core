# Review — tt-01, tt-02

- initiative: `terminal-polish`
- steps: tt-01 (progress line width cap), tt-02 (`$ clear` drops scrollback)
- stage: implementation
- review round: 1
- date: 2026-12-13
- reviewer: independent reviewer

## Verdicts

| step | verdict |
| --- | --- |
| tt-01 | APPROVED |
| tt-02 | APPROVED |

## Evidence inspected

- `git diff` on the working tree (branch `dev`, uncommitted implementation
  output):
  - `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilder.java`
  - `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleController.java`
  - `core/src/main/java/io/github/dp3510/core/terminal/available_commands/main/ClearCommand.java`
  - 7 updated test files.
- Full files read: `TerminalProgressLineBuilder.java` (310 lines),
  `TerminalFooterLineValidator.java` (162 lines),
  `ConsoleController.java` (`clearConsole` context, lines 601-632),
  `ClearCommand.java` (31 lines),
  `ConsoleFooterCompositionTest.java` (clear test, lines 288-305).
- `grep "2J|3J|\[H"` across `core/src` — only two clear-sequence
  emission sites exist (`ConsoleController.java:609`,
  `ClearCommand.java:24`); both append `ESC[3J`. Remaining matches are a
  malicious-progress-name test fixture (`TerminalProgressTest:741`),
  a sanitizer test (`TerminalProgressControllerTest:142`), and an
  unrelated `[HelpCommand]` log string.
- Reviewer-produced verification: `mvn -B -ntp -f core/pom.xml clean
  verify` → BUILD SUCCESS, `Tests run: 323, Failures: 0, Errors: 0,
  Skipped: 0` (reproduced independently, not reused from implementer
  report).

## Findings — tt-01

- Formula verified exactly at `TerminalProgressLineBuilder.java:166-167`:
  `maxLineWidth = Math.max(1, terminalWidth / MAX_WIDTH_DIVISOR)`;
  `effectiveWidth = Math.max(MIN_TERMINAL_WIDTH, Math.min(terminalWidth,
  maxLineWidth))`. Matches the approved plan formula
  `max(MIN, min(w, max(1, w/3)))`.
- `MAX_WIDTH_DIVISOR = 3` is a named `public static final int` constant
  (`:15`), placed in the `// VARIABLES` block — no magic number.
- Invariants hold: `barWidth = Math.max(MIN_BAR_WIDTH, effectiveWidth -
  FIXED_VISIBLE_OVERHEAD - WRAP_SAFETY_MARGIN)` unchanged;
  `lineWidth = Math.max(plainText.length(), Math.min(effectiveWidth,
  terminalWidth))` keeps `allocatedVisibleWidth <= terminalWidth` in all
  regimes where the MIN floor does not dominate; on `terminalWidth <
  MIN_TERMINAL_WIDTH` the floor produces the identical pre-change
  `MIN_BAR_WIDTH`/13-wide line, so `MIN_TERMINAL_WIDTH` semantics are
  preserved exactly. `TerminalFooterLineValidator.validateWidth`
  (allocated <= width) still passes — confirmed by tests and the build.
- Tests verify the cap substantively, not trivially:
  - `TerminalProgressLineBuilderTest`: exact-shape assertions at width
    80 expect allocated/visible 26 with a 15-cell bar
    (`testLineIsCappedAtOneThirdOfTerminalWidth` uses
    `80 / MAX_WIDTH_DIVISOR` and asserts literal 15/26); new
    `testWidthNinetyScalesWithTheThirdCap` asserts 30 on width 90; new
    `testNarrowTerminalKeepsMinimumWidthGuarantee` asserts the
    `MIN_TERMINAL_WIDTH` floor wins on width 30 (30/3=10 < 13);
    `testWidthFourteenUsesMinimumBar` asserts 13 allocated on width 14
    with `validateWidth(line, 14)` true.
  - `TerminalFooterLineValidatorTest`: new
    `testCappedProgressLineFitsWithinTerminalWidth` (allocated 26,
    validateWidth true at 26, false at 25) plus exact-fit floor case at
    width 13.
  - `TransientProgressFooterControllerTest`,
    `PreTerminalProgressRendererTest`, `TerminalProgressTest`,
    `ConsoleFooterCompositionTest`, `CoreStarterProgressTest`: width
    expectations updated from 80 to 26 (or `80 / MAX_WIDTH_DIVISOR`);
    stale "full-width" comments/names corrected.

## Findings — tt-02

- `ConsoleController.clearConsole` (`:609`) writes
  `"\u001B[H\u001B[2J\u001B[3J"` — full three-part sequence. Footer
  erase-before (`:606-607`, `eraseFooterUnderLock` when block drawn) and
  redraw-after (`:610-611`, `markCursorAtLineStart` +
  `redrawFooterUnderLock`) preserved unchanged.
- `ClearCommand.java:24` simple-mode fallback prints
  `"\033[H\033[2J\033[3J"` — same three-part sequence.
- No other clear-sequence emission site was missed (grep evidence
  above).
- `ConsoleFooterCompositionTest.testClearConsoleWritesClearSequenceAndRedrawsFooter`
  now asserts the emitted output contains `ESC[H ESC[2J ESC[3J` and
  still `endsWith` the redrawn footer colored text — covers both the
  new sequence and the redraw-after guarantee. The erase-before branch
  is exercised by the same test (a footer line is rendered before
  `clearConsole`).

## Non-blocking observations

- None.

## DP-3510 style conformance

- All touched production lines conform: named UPPER_SNAKE constant,
  `Math.max`/`Math.min` consistent with existing code, 4-space indent,
  same-line braces, `catch`/`else` on new lines, try/catch wrappers
  with `ProcessingResult.error(LogStatus.EXCEPTION, ..., e)`,
  `System.out` only for the interactive fallback path (pre-existing
  pattern), sentence-cased log messages ending with a period. No
  streams/lambdas/var/records introduced.

## Scope check

- Diff is exactly the planned touch domain: one production file for
  tt-01 (+ its tests), two production files for tt-02 (+ one test). No
  scope creep, no API changes, no version bump — matches PLAN.md §2.

## Next action

- No correction loop required. Proceed to tt-03 (PTY spot-check per
  PLAN.md §5). No further review pass needed for these steps.
