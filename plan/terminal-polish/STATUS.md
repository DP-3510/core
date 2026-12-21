# STATUS — terminal-polish

- initiative: `terminal-polish`
- STATUS: COMPLETED
- current stage: PUBLISHED
- last-updated: 2026-12-13
- work type: `dev`
- purpose branch: `dev`

## Execution log

- 2026-12-13 — tt-01 implementer: capped the progress line at
  `terminalWidth / 3` in `TerminalProgressLineBuilder.processing` via new
  public constant `MAX_WIDTH_DIVISOR = 3`
  (`effectiveWidth = max(MIN_TERMINAL_WIDTH, min(terminalWidth, max(1, terminalWidth / MAX_WIDTH_DIVISOR)))`).
  `MIN_TERMINAL_WIDTH` / `MIN_BAR_WIDTH` guarantees unchanged on narrow
  terminals; `ALLOCATED_VISIBLE_WIDTH <= terminalWidth` still holds.
  Updated width expectations in `TerminalProgressLineBuilderTest`,
  `TransientProgressFooterControllerTest`, `PreTerminalProgressRendererTest`,
  `ConsoleFooterCompositionTest`, `TerminalFooterLineValidatorTest`,
  `TerminalProgressTest`, and a stale comment in `CoreStarterProgressTest`.
- 2026-12-13 — tt-02 implementer: appended the scrollback-erase escape to
  the clear sequence so `$ clear` drops scrollback like GNU `clear` on
  xterm. `ConsoleController.clearConsole` now writes
  `"\u001B[H\u001B[2J\u001B[3J"` (footer erase-before / redraw-after
  unchanged); the `ClearCommand` simple-mode fallback now prints
  `"\033[H\033[2J\033[3J"`. Updated
  `ConsoleFooterCompositionTest.testClearConsoleWritesClearSequenceAndRedrawsFooter`
  to assert the full `ESC[H ESC[2J ESC[3J` sequence. No named constant or
  comment referenced the old sequence; no other clear-sequence emission
  sites exist.

## Verification evidence

- 2026-12-13 — tt-01: `mvn -B -ntp -f core/pom.xml clean verify` →
  BUILD SUCCESS, `Tests run: 323, Failures: 0, Errors: 0, Skipped: 0`.
  Capped expectations: width 80 → allocated 26 (`80/3`), width 90 → 30,
  width 30 → `MIN_TERMINAL_WIDTH` 13 wins, width 14 → 13.
- 2026-12-13 — tt-02: `mvn -B -ntp -f core/pom.xml clean verify` →
  BUILD SUCCESS, `Tests run: 323, Failures: 0, Errors: 0, Skipped: 0`.
  `testClearConsoleWritesClearSequenceAndRedrawsFooter` asserts the
  emitted output contains `ESC[H ESC[2J ESC[3J` and still ends with the
  redrawn footer line; `git diff` confirms both emission sites append
  `ESC[3J`. PTY scrollback spot-check deferred to tt-03.
- 2026-12-13 — reviewer (tt-01 + tt-02): independently re-ran
  `mvn -B -ntp -f core/pom.xml clean verify` → BUILD SUCCESS,
  `Tests run: 323, Failures: 0, Errors: 0, Skipped: 0`. Diff inspection
  confirms the exact plan formula at
  `TerminalProgressLineBuilder.java:166-167`, `MAX_WIDTH_DIVISOR = 3` at
  `:15`, `ESC[H ESC[2J ESC[3J` at `ConsoleController.java:609` and
  `ClearCommand.java:24` (only two emission sites per grep), and
  cap-verifying tests (26 @ w80, 30 @ w90, 13 floor @ w14/w30).
  Verdicts: `reviews/review-tt-01-tt-02.md`.

## Current stage summary

Small S-tier initiative; user request is precise enough to skip group
planning: (1) cap progress-bar line length at terminalWidth/3,
(2) `$ clear` must clear scrollback too (`ESC[3J`). Two implementation
steps run in parallel on disjoint files, then one reviewer, then PTY
verification. Publication requires an explicit user request.

## Step table

| id | stage | state | assigned agent | review state | notes |
| --- | --- | --- | --- | --- | --- |
| tt-01 | implementation | IMPLEMENTED | tt-01 implementer | APPROVED | Progress line capped at width/3; review: `reviews/review-tt-01-tt-02.md` |
| tt-02 | implementation | IMPLEMENTED | tt-02 implementer | APPROVED | `$ clear` drops scrollback; review: `reviews/review-tt-01-tt-02.md` |
| tt-03 | verify | DONE | orchestrator | - | Build + PTY check passed |

## Deviation log

- 2026-12-13 — S-tier: inline planning, no researcher/planner/critic
  subagents; independent reviewer retained per step.

- 2026-12-13 — tt-03 PTY verification (orchestrator): `script -qec` PTY
  harness at 80 cols — bootstrap bar renders ~26 cols
  (`[#############..] 92.31 %`, 15 bar cells + frame/percent ≈ 26);
  `$ clear` emits `ESC[H ESC[2J ESC[3J`; `$ terminate` exits cleanly.
  Transcript: /tmp/perf-polish-out.txt (ephemeral).

## Publication record

- 2026-12-13 — User explicitly requested commit+push+merge-to-main.
  Three commits on `dev` (`a62731a` bar cap, `5966365` real clear,
  `05f9ffd` tests), pushed `origin/dev`; `main` fast-forwarded
  `99c9fce..05f9ffd` and pushed to `origin/main`.
