# Review — docs-progress-secondary (round 1)

- Step id: `docs-progress-secondary`
- Stage: docs
- Review round: 1
- Date: 2026-12-12
- Verdict: **APPROVED** (REVIEWED-ACCEPTED)

## Evidence inspected

- Diffs (`git diff`) of all five touched files:
  - `docs/1.5.0/terminal/README.md` (progress section, ~lines 203-224)
  - `docs/1.5.0/usage/terminal.md` ("Progress output" section)
  - `docs/1.5.0/getting-started.md` (~lines 82-85)
  - `docs/1.5.0/known-issues.md` (simple-mode + file-logging bullets)
  - `README.md` (feature bullet, line ~61)
- Reviewer-run greps (this session):
  - `grep -rn '38%' docs/ README.md` → exit 1, zero hits.
  - `grep -rn 'final colored .ProcessingResult\|ProcessingResult.*line\|bypass file logging\|never reaches log files\|console-only'` on the five touched files → exit 1, zero hits.
- Implementation cross-check (REVIEWED-ACCEPTED code):
  - `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgress.java:469` — `System.out.println(finalColoredLine)` prints the final bar directly to stdout; `:473-489` — returned `ProcessingResult` message is `buildFinalBarMessage` = `"Final state: completed [x], skipped [y], total [z]."` (stats-only, matches `terminal/README.md` wording verbatim).
  - `TerminalProgressLineBuilder.java:165-179` — bar padded via ANSI-aware `padRight`/`fetchVisibleLength` to `lineWidth` derived from detected `terminalWidth`; `formatPercentText` (:190-197) emits up to two decimals (`setScale(2).stripTrailingZeros()`), consistent with docs' "up to two decimals" phrasing.
  - `TerminalProgressLineBuilder.java:228-242` — running state colors `#` cells + percent yellow; COMPLETED green; INTERRUPTED/FAILED red — matches new `terminal/README.md` wording.
  - `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java:101-107` — capture gated on `FILE_LOGGING_TERMINAL_CAPTURE`, best-effort.
  - `TransientProgressFooterController.java:377` / `ConsoleController.java:428` — `writeRaw`/`writeRawString` route through `TerminalSessionCaptureController.captureDirectWrite`, so live footer frames and console output are mirrored to `terminal-session.log`; submitted input recorded via `Terminal.recordTerminalSessionInput` (prior accepted step).

## Acceptance criteria check

1. `grep -rn '38%' docs/ README.md` → no hits. **PASS** (reproduced).
2. No claim that the final bar is embedded in / printed as a `ProcessingResult` message in touched files. **PASS** — all five files now state direct-stdout single colored line + stats-only `ProcessingResult` message; grep for stale phrasings clean.
3. "bypass file logging" statements defer to FileLogging.md/TerminalProgress.md. **PASS** — `known-issues.md` bullet rewritten to describe the session mirror and explicitly defers to `components/FileLogging.md` + `components/TerminalProgress.md`; `terminal/README.md` and `usage/terminal.md` carry the same deferral links; `getting-started.md` links `TerminalProgress.md`.
4. Technical accuracy: full-width `NN.NN %` line, direct stdout final bar, stats-only message, session mirror — all verified against code as above. **PASS**.

## Findings

- No blocking findings.

## Non-blocking observations

- `docs/1.5.0/terminal/README.md:206` — the example span `` `[####...] 38.46 %>` `` has a stray trailing `>` and lacks the opening `<` used by the sibling pages' `<[####....] 38.46 %>`-style notation (and the actual rendered line has no angle brackets at all). Cosmetic inconsistency only; does not violate any acceptance criterion.
- Percent wording: docs say "up to two decimals" (terminal/README.md) — accurate, since `formatPercentText` strips trailing zeros (e.g. `38` or `38.5` possible). The `38.46 %` examples in `README.md`/`usage/terminal.md` are illustrative and correct.

## Follow-up

No further review pass required for this step.
