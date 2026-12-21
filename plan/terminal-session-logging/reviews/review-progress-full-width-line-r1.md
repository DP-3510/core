# Review — progress-full-width-line (round 1)

- Step id: `progress-full-width-line`
- Stage: implementation
- Review round: 1
- Date: 2026-12-12
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- `git diff` on the three step files:
  - `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilder.java`
  - `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalFooterLineValidator.java`
  - `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgress.java`
- Contract: `plan/terminal-session-logging/sections/core-progress-line.md` (read fully).
- Acceptance criteria: `plan/terminal-session-logging/sections/steps-core.md`.
- Consumers: `TerminalFooterLineValidator.java` (full read), `TerminalFooterLine.java`,
  `TransientProgressFooterController.java:145-146`, `ConsoleController.java:256`,
  `LogOutput.java:81-95`.
- Commands run by reviewer:
  - `cd core && mvn -q compile` → exit 0, no output.
  - Empirical probe (`/tmp/probe/Probe.java`, compiled against `core/target/classes`)
    calling `TerminalProgressLineBuilder.processing` at widths 13/20/40/80/120 and
    ANSI-stripping `coloredText`.

## Findings

### BLOCKING — F1: `coloredText` is never actually padded to `lineWidth`

`TerminalProgressLineBuilder.java:179` calls `padRight(coloredText, lineWidth)`, but
`padRight` (`:256-265`) measures `String.length()`, which counts ANSI escape bytes.
`coloredText` carries ~9–18 extra bytes of SGR sequences, so `coloredText.length()`
already exceeds `lineWidth` in every case and `padRight` appends zero spaces.

Empirical evidence (probe output, ANSI-stripped via `\u001B\[[0-9;]*m`):

```
tw=13  plainLen=13  visibleW=13  allocW=13  coloredStrippedLen=10  coloredRawLen=28
tw=20  plainLen=20  visibleW=20  allocW=20  coloredStrippedLen=16  coloredRawLen=34
tw=40  plainLen=40  visibleW=40  allocW=40  coloredStrippedLen=36  coloredRawLen=54
tw=80  plainLen=80  visibleW=80  allocW=80  coloredStrippedLen=76  coloredRawLen=94
tw=120 plainLen=120 visibleW=120 allocW=120 coloredStrippedLen=116 coloredRawLen=134
```

The ANSI-stripped width of `coloredText` is 3–4 columns short of `lineWidth` at every
terminal width. This violates the acceptance criterion "both plainText and coloredText
padded to that width" and the section contract "the whole `[###...] NN.NN %` line —
including padding — must occupy exactly the terminal width": the actually rendered
footer text is what is written (`TransientProgressFooterController.java:145-146`
computes `paddingWidth = allocatedVisibleWidth - visibleWidth = 0` and appends nothing),
so the emitted line is short of full width.

Required fix direction (for the implementer, not applied by reviewer): `padRight` must
pad based on the VISIBLE width of `coloredText` (e.g. pad `lineWidth - visibleLength`
spaces, where visible length excludes ANSI sequences, or build the padding from the
unpadded `plainText` length before ANSI codes are added). Spaces must still be appended
after the final `RESET`/`" %"` suffix so `containsOnlyColorSequences` keeps passing.

### Verified OK (no action needed)

- `/4` shrink removed: `TerminalProgressLineBuilder.java:166` uses the full budget.
- `lineWidth` formula matches contract exactly: `:177`
  `Math.max(plainText.length(), Math.min(effectiveWidth, terminalWidth))`.
- `plainText` padding works (plainLen == lineWidth == terminalWidth for tw ≥ 13).
- `TerminalFooterLine` constructed with `visibleWidth = plainText.length()` and
  `allocatedVisibleWidth = lineWidth` (`:181`); validator requires
  `visibleWidth == plainText.length()` and `allocated >= visible` — consistent.
- `padRight` helper exists in `// TOOLS` section (`:256`), DP-3510 formatting OK.
- `TerminalFooterLineValidator.validateWidth`: `>=` → `>` at `:88`, error message
  unchanged.
- `TerminalProgress.completeWithMode`: `System.out.println(finalColoredLine)` +
  `LogOutput.print(finalColoredLine, false, null, false)` inserted immediately after
  `finalColoredLine` is computed and before both `ProcessingResult` emissions
  (`TerminalProgress.java` ~`:469-471`); `LogOutput` import added in `// own` section.
  `LogOutput.print` 4-arg signature confirmed (`LogOutput.java:81-95`):
  `consoleOutput=false` routes only to `FILE_SINK` with `logStatus=null`.
- `buildFinalBarMessage` is stats-only `"Final state: completed [x], skipped [y], total [z]."`,
  `finalColoredLine` parameter dropped, call site updated; applies to all three
  status branches.
- No width margin reintroduced (wrap-pending analysis respected).
- `buildEmergencyFinalLine` still full-width-shaped; now uses `formatPercentText`.
- `cd core && mvn -q compile` → exit 0 (reviewer-run).

## Non-blocking observations

- The cumulative `git diff` for these three files also contains percent-format changes
  (`FIXED_VISIBLE_OVERHEAD` 7→10, `resolvePercentValue`, `formatPercentText`,
  `NN.NN %` format, single line color, `buildEmergencyFinalLine` update). These belong
  to the `terminal-progress-output` initiative's scope (see
  `plan/terminal-progress-output/` and `docs-and-publication.md:45,59`), not to this
  step — the worktree is shared across initiatives. Not counted against this step, but
  the orchestrator should keep commit splitting by concern at publication.
- Test files are modified in the worktree (`TerminalProgressLineBuilderTest`,
  `TerminalProgressTest`, etc.) — consistent with the separate `tests-progress-line`
  step; not attributed to this step.
- `padRight`'s `while (length() < width)` loop is fine for `plainText`; once F1 is
  fixed, consider whether a shared visible-width-aware helper is cleaner — implementer's
  choice.

## Re-review

Another review pass IS required after the F1 fix (re-run probe or equivalent check that
ANSI-stripped `coloredText` length equals `lineWidth`).
