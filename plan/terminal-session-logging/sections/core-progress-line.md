# Section — core progress line (full width + final println)

Scope: `TerminalProgressLineBuilder`, `TerminalFooterLineValidator`, `TerminalProgress`.
Evidence: `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilder.java:165-178`,
`core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgress.java:446-490`,
`core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalFooterLineValidator.java:73-99`.

## 1. Full-width progress line

### Current behavior

`TerminalProgressLineBuilder.processing` shrinks the bar to ~1/4 of the terminal:

```java
int barWidth = Math.max(MIN_BAR_WIDTH, (effectiveWidth - FIXED_VISIBLE_OVERHEAD - WRAP_SAFETY_MARGIN) / 4);
int allocatedVisibleWidth = FIXED_VISIBLE_OVERHEAD + barWidth;
```

(`TerminalProgressLineBuilder.java:166,170`). `TerminalFooterLineValidator.validateWidth`
then rejects any `allocatedVisibleWidth >= terminalWidth`, so today the line can never
reach the full width by design (`TerminalFooterLineValidator.java:88-91`).

### Required change

The whole `[###...] NN.NN %` line — including padding — must occupy exactly the
terminal width. Implement inside `processing(...)`:

1. Keep `effectiveWidth = Math.max(MIN_TERMINAL_WIDTH, terminalWidth)` unchanged.
2. Change `barWidth` to use the full budget (remove `/ 4`):

   ```java
   int barWidth = Math.max(MIN_BAR_WIDTH, effectiveWidth - FIXED_VISIBLE_OVERHEAD - WRAP_SAFETY_MARGIN);
   ```

   Width budget check: `plainText` visible length = `barWidth` + `FIXED_VISIBLE_OVERHEAD`
   at worst (percent text max is `100.00`-style 5 chars → overhead 10 = `FIXED_VISIBLE_OVERHEAD`),
   so `plainText.length() <= effectiveWidth - WRAP_SAFETY_MARGIN < terminalWidth` for
   `terminalWidth >= MIN_TERMINAL_WIDTH`. `FIXED_VISIBLE_OVERHEAD = 10`,
   `WRAP_SAFETY_MARGIN = 1`, `MIN_BAR_WIDTH = 3`, `MIN_TERMINAL_WIDTH = 13` stay unchanged.
3. After building `plainText` and `coloredText` (unpadded), pad BOTH to the target line
   width so every consumer (pre-terminal footer padding, interactive footer raw write,
   final println) emits a full-width row:

   ```java
   int lineWidth = Math.max(plainText.length(), Math.min(effectiveWidth, terminalWidth));
   ```

   - `terminalWidth >= 13`: `effectiveWidth == terminalWidth`, `plainText.length() < terminalWidth`,
     so `lineWidth == terminalWidth` → exact full width.
   - `terminalWidth < 13`: `effectiveWidth == 13`, `lineWidth == max(plainText.length(), terminalWidth)`
     which exceeds `terminalWidth` → `validateWidth` rejects downstream exactly like today
     (no regression; narrow terminals already fall back via `fetchFinalMessageLine` /
     `deactivateLiveFrameSafely`).
4. Pad `plainText` and `coloredText` on the right with spaces to `lineWidth` via a new
   `private String padRight(String text, int width)` helper in the `// TOOLS` section
   (plain loop, DP-3510 style). For `coloredText`, append the spaces AFTER the final
   `RESET` — `TerminalFooterLineValidator.containsOnlyColorSequences` accepts plain
   space characters (`TerminalFooterLineValidator.java:125-161`).
5. Construct `TerminalFooterLine` with `visibleWidth = lineWidth` and
   `allocatedVisibleWidth = lineWidth` (validator requires `visibleWidth == plainText.length()`
   and `allocatedVisibleWidth >= visibleWidth`; after padding both equal `lineWidth`).
6. `TransientProgressFooterController.render` computes
   `paddingWidth = max(0, allocatedVisibleWidth - visibleWidth)` → becomes `0`; footer body
   is already full width. No change needed there.

### Validator change

`TerminalFooterLineValidator.validateWidth` must allow exact fit:

```java
if (footerLine.getAllocatedVisibleWidth() > terminalWidth) { ... }
```

(change `>=` to `>` at `TerminalFooterLineValidator.java:88`; keep the error message,
it still reads correctly — "does not fit terminal width" for the exceeding case.)
This affects `ConsoleController.validateInputArgs` and `PreTerminalProgressRenderer`
identically — equality is now a legal exact-fit frame.

### Exact-width wrap-pending analysis (interactive footer path)

Critic finding: a footer row of exactly `terminalWidth` visible chars puts the terminal
in wrap-pending (deferred wrap) state, and `TerminalInputStream.eraseFooterUnsafe`
(`TerminalInputStream.java:518-546`) assumes the footer occupies exactly ONE row
(`rowsAboveCursor++` when `footerLineDrawn`, `:528-529`).

Analysis per render path:

- **Pre-terminal** (`TransientProgressFooterController.render`, `:148`): footer is
  written as `"\r" + footerBody + "\r"` — the trailing `\r` returns the cursor before
  any wrap can materialize. Exact fit is unconditionally safe.
- **Interactive** (`TerminalInputStream.redrawFooterUnsafe`, `:544-557`): the padded
  `footerLineColoredText` is written BARE (no trailing `\r`), then — whenever an input
  line is active — `"\n"` + prompt+buffer follows (`:551-555`). The byte after the
  full-width footer text is always the `\n` control character. On deferred-wrap
  terminals (xterm, VTE, Windows Terminal, essentially all modern emulators) a control
  byte does not materialize the pending wrap: `\n` moves down exactly one row, so the
  footer still occupies one row and the erase math stays correct. The pending wrap only
  materializes on the next PRINTABLE byte, which lands at column 0 of the following
  row — which is where the input line begins anyway.
- When NO input line is active, the footer is written bare and the pending wrap
  persists until the next output; the next printable byte wraps to the next row,
  which again matches the single-row assumption (the wrap produces the row the next
  content needs, not an extra footer row).

Conclusion: exact fit is kept (the requirement is literally "line length = terminal
width"; a `width - 1` margin would be indistinguishable visually but would violate the
stated contract). The single-row assumption in `eraseFooterUnsafe` is preserved on
deferred-wrap terminals. ACCEPTED RESIDUAL RISK: terminals with immediate-wrap
display (rare/non-mainstream) could wrap the footer onto two rows and skew the erase
count — documented here as a known edge; the implementer must NOT "fix" it by
reintroducing a width margin (that would break the full-width requirement and the
`allocatedVisibleWidth == terminalWidth` contract). Manual smoke check on a real
terminal is part of the docs/verification notes.

### Emergency fallback

`TerminalProgress.buildEmergencyFinalLine` (`TerminalProgress.java:825-834`) already uses
`DEFAULT_TERMINAL_WIDTH - FIXED_VISIBLE_OVERHEAD - WRAP_SAFETY_MARGIN` without `/4`, i.e.
it is already full-width-shaped. No change required; verify in tests.

## 2. Final bar printed directly + stats-only ProcessingResult message

### Current behavior

`TerminalProgress.completeWithMode` (`TerminalProgress.java:403-490`):

1. Builds `finalState`, deactivates the live frame (`renderState(finalState, true, commitFooterLine)`
   or `deactivateLiveFrameSafely()`).
2. Computes `finalColoredLine` (line 466) and `finalBarMessage`
   = `"Final state: " + coloredLine + "; completed [x], skipped [y], total [z]."` (line 469, 556-561).
3. Emits TWO `ProcessingResult`s whose constructors print to console AND file sink:
   first `finalComment` (e.g. `"... completed."`), then `finalBarMessage` — the colored bar
   is embedded inside the second message.

### Required change

After `finalColoredLine` is computed (line 466) and BEFORE the two `ProcessingResult`
emissions, emit the bar directly and persist it file-only:

```java
System.out.println(finalColoredLine);
LogOutput.print(finalColoredLine, false, null, false);
```

- `System.out.println(finalColoredLine)` — one colored line through whatever
  `System.out` wrapper chain is active (console protocol, session capture). This is the
  required "System.out-style println". It runs after footer deactivation/commit, so the
  cursor is at a line start in every renderer mode.
- `LogOutput.print(finalColoredLine, false, null, false)` — `consoleOutput=false` routes
  ONLY to `FILE_SINK` with `logStatus == null` → status-less path always writes to the
  ALL_IN_ONE file (`LogOutput.java:81-94`, `FileLogSink.java:63-73,109-130`);
  `FileLogSink.stripConsoleColors` reduces it to the plain `[###...] NN.NN %` text.
  This guarantees requirement "final output persisted to file logs" even when terminal
  session capture is disabled. The session-capture file also receives the line via the
  `System.out` wrapper — different files, no duplication inside one file.
- Add import `io.github.dp3510.core.tools.debugging.LogOutput` to `TerminalProgress.java`
  (import section `// own`, alphabetical with existing `ProcessingResult` import).

### Second ProcessingResult message

Change `buildFinalBarMessage` (`TerminalProgress.java:556-561`) to drop the embedded
colored line and keep the stats shape:

```java
private String buildFinalBarMessage(
    TerminalProgressState finalState
) {
    return "Final state: completed [" + finalState.getCompletedSteps() + "], skipped [" + finalState.getSkippedSteps() + "], total [" + finalState.getTotalSteps() + "].";
}
```

- Remove the now-unused `finalColoredLine` parameter; update the call site at line 469.
- Keep the `"Final state:"` prefix — existing tests asserting `startsWith("Final state:")`
  and `countOccurrences(output, "Final state:") == 1` keep passing because the println'd
  bar line contains no `"Final state:"` text.
- The message still flows through `ProcessingResult` → console + file sink (MESSAGE
  status), so the stats line is persisted to the all-in-one file as before.
- Applies uniformly to COMPLETED / INTERRUPTED / FAILED branches (lines 471-485).

### Ordering summary inside `completeWithMode`

1. `finalColoredLine` computed (existing line 466).
2. NEW: `System.out.println(finalColoredLine);`
3. NEW: `LogOutput.print(finalColoredLine, false, null, false);`
4. Existing: `finalComment` ProcessingResult, then `finalBarMessage` ProcessingResult
   (now stats-only).

## 3. Test impact (implemented in the tests step)

- `TerminalProgressLineBuilderTest` — width/allocation expectations change to full width.
- `TerminalProgressTest`:
  - `testFinalBarMessageContainsColoredBarWithoutCursorControl` (line 344) asserts the
    MESSAGE contains `\u001B` — must be rewritten: message is now stats-only; assert the
    captured `System.out` contains the colored bar line instead.
  - Tests using `TestSupport.fetchCapturedText(captured)` will now also see the println'd
    bar line — `"Final state:"` counts stay 1; any exact line-count assertions need review.
- `TerminalFooterLineValidator`-related tests (e.g. `ConsoleFooterCompositionTest`,
  `TransientProgressFooterControllerTest`, `PreTerminalProgressRendererTest`) — add/adjust
  a case where `allocatedVisibleWidth == terminalWidth` is accepted.
- `CoreStarterProgressTest` — verify bootstrap progress completion still passes; the
  println adds one captured line.
