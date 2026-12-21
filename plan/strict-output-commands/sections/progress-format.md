# Section — Strict progress bar format (core)

## Goal

Every live and final progress line renders as ONE strict fixed-width row:

```
<name> [<bar>] <percent>% <eta> <description>
```

Columns never shift between frames, between sibling bars, or between nested
bars. All widths are deterministic functions of terminal width and documented
constants — never of value lengths.

## Line grammar (normative)

```
NAME(24) SP [ BAR(W) ] SP PCT(13) % SP ETA(9) SP DESC(D)
```

| column | width | content |
| --- | --- | --- |
| NAME | 24 | `state.getProgressName()`, left-aligned, space-padded; truncated to 24 with last char replaced by `~` when longer |
| BAR | W | `[` + filled `#` + empty `.` + `]`; W = barCells + 2 brackets; blink frontier cell rule unchanged |
| PCT | 13 + `%` | percent with EXACTLY 9 decimals, `BigDecimal.setScale(9, HALF_UP).toPlainString()`, LEFT-padded with spaces to 13 chars (right-aligned number), then literal `%`. Examples: `    0.000000000%`, `   99.123456789%`, `  100.000000000%` |
| ETA | 9 | `~HH:MM:SS` when computable, `~--:--:--` otherwise; hours capped at 99 (`~99:59:59` max) so width never grows |
| DESC | D | `state.getProgressDescription()`, left-aligned, space-padded; truncated to D with last char `~` when longer |

Single spaces separate columns. No column content may contain characters that
break alignment (name/description are sanitized of control chars already;
internal spaces allowed and counted).

## Width budget

Constants (in `TerminalProgressLineBuilder`):

- `PROGRESS_NAME_MAX_LENGTH = 24`
- `PROGRESS_DESCRIPTION_MAX_LENGTH = 48`
- `PROGRESS_PERCENT_WIDTH = 13` (digits before `%`)
- `PROGRESS_ETA_WIDTH = 9`
- `FIXED_COLUMNS_OVERHEAD = NAME + 1 + 2 + 1 + PCT+1(%) + 1 + ETA + 1` = 24+1+2+1+14+1+9+1 = 53
- `MIN_BAR_WIDTH = 10` (was 3 — strict table needs a usable bar)
- `MIN_LINE_WIDTH = FIXED_COLUMNS_OVERHEAD + MIN_BAR_WIDTH + MIN_DESC_WIDTH(8)` = 71
- `MAX_LINE_WIDTH = 120` (cap so bars never become absurdly wide)

`effectiveWidth = clamp(terminalWidth - WRAP_SAFETY_MARGIN, MIN_LINE_WIDTH, MAX_LINE_WIDTH)`
— i.e. `min(max(terminalWidth-1, 71), 120)`. The old `MAX_WIDTH_DIVISOR = 3`
cap is REMOVED (it existed to keep bars narrow; the strict table replaces it).

Budget allocation inside `effectiveWidth`:

1. `barWidth = effectiveWidth - FIXED_COLUMNS_OVERHEAD - descWidth`
2. `descWidth = min(PROGRESS_DESCRIPTION_MAX_LENGTH, effectiveWidth - FIXED_COLUMNS_OVERHEAD - MIN_BAR_WIDTH)`
3. If `descWidth < 8`, clamp to 8 and let `barWidth` absorb the remainder
   (still >= MIN_BAR_WIDTH as long as `effectiveWidth >= MIN_LINE_WIDTH`).

On an 80-col terminal: effectiveWidth=79 → descWidth=min(48, 79-53-10=16)=16,
barWidth=10. At >=131 cols: desc=48, bar grows up to the 120 cap.
Bar stays modest; description gets its full 48. This is intentional: strict
columns beat long bars.

Truncation marker: `~` (single char, ASCII). Documented in docs.

## Percent precision — NO state-model change required

- PERCENT mode: `state.getPercent()` is int → renders `N.000000000%`. Correct
  and strict: `updatePercent(int)` callers cannot express fractions anyway.
- STEPS mode: `resolvePercentValue` already returns BigDecimal — raise divide
  scale from 4 to 9 (`TerminalProgressLineBuilder.java:228`) and
  `formatPercentText` becomes fixed-9 (`setScale(9, HALF_UP)`, NO
  `stripTrailingZeros`, then `padLeft` to 13).
- The STEPS-mode validator invariant at `TerminalProgressLineBuilder.java:111-115`
  compares int percent (scale-0) — unchanged, still valid.
- `previousPercent`/ETA math unchanged.

Decision: NO changes to `TerminalProgressState`, `LxTerminalProgressInt`,
`TerminalProgress`, `LxTerminalProgressControllerInt`. 9-decimal display is a
pure rendering concern.

## ETA column

`buildEtaSuffix` → replaced by `buildEtaField(state, percentValue)` returning
exactly 9 chars: `~HH:MM:SS` (existing velocity/max-average logic unchanged;
`formatEtaDuration` must clamp hours at 99 → `99:59:59`) or `~--:--:--` when
ETA not computable / not RUNNING / interrupted / percent<=0 / percent>=100.
The "append only if fits" rule is DELETED — the column is always reserved.

## Description column — caption machinery fully removed

The caption row exists in MORE places than the display controller; ALL must go:

- `TerminalProgress.buildCaptionLine` (:993-1031), `renderCaptionOnce`
  (:958-991) and caption calls into the renderer.
- `LxTerminalProgressRendererInt` (or whichever interface declares
  `renderCaption`/`clearCaption` — verify exact interface, ~:18-22) — remove
  methods; fix ALL implementations: `InteractiveTerminalProgressRenderer`,
  `PreTerminalProgressRenderer`, `SimpleTerminalProgressRenderer`,
  `NestedTerminalProgressSessionRenderer`, and TEST helpers
  `RecordingTerminalProgressRenderer` / `RecordingTerminalProgressBlockRenderer`.
- `TerminalProgressDisplayController` caption ownership
  (`captionOwnerSessionId` :47, caption frame fields, methods :277-343).
- `ConsoleController` — `renderCaptionLine`, `commitCaptionLine`,
  `releaseCaptionLease`, caption fields (:60-61, :709-900 area).
- `TerminalInputStream` — `captionLineDrawn` redraw logic (:37, :591-704).
- Tests touching captions: `ConsoleFooterCompositionTest`,
  `TerminalProgressRendererBehaviorTest`, plus any caption assertions in
  `TerminalProgressNestingTest`/`TerminalProgressDisplayControllerTest`.

`getProgressDescription()` moves INTO the live line (DESC column) and into
every final line. `PreTerminalProgressRenderer` caption write (:226-232)
removed.

## Nested bars

Flat strict rows, root→leaf, unchanged ordering and `… +N more` collapse
(`MAX_VISIBLE_PROGRESS_ROWS = 8`). Collapsed summary row rebuilt as a valid
strict line: name=`… +N more`, empty bar, `0.000000000%`, `~--:--:--`, empty
desc. No depth indentation.

## Files to change

1. `tools/progress/TerminalProgressLineBuilder.java` — rewrite `processing()`
   column assembly; `buildColoredText` same grammar; new constants;
   remove `MAX_WIDTH_DIVISOR`/`FIXED_VISIBLE_OVERHEAD`; `formatPercentText`
   fixed-9; `resolvePercentValue` scale 4→9; delete `buildEtaSuffix`, add
   `buildEtaField`; add truncate/padLeft helpers.
2. `terminal/tools/AnsiText.java` — add `padLeft(String,int)` and
   `truncate(String,int,char)` (visible-length aware).
3. `tools/progress/TerminalProgress.java` — remove caption path; final +
   emergency lines emit new grammar.
4. Renderer interface + ALL impls (incl. test helpers) — remove caption
   methods.
5. `tools/progress/TerminalProgressDisplayController.java` — remove caption
   ownership; collapsed row → strict line.
6. `tools/progress/PreTerminalProgressRenderer.java` — remove caption write.
7. `terminal/tools/ConsoleController.java` — remove caption lease/line API.
8. `terminal/tools/TerminalInputStream.java` — remove caption redraw logic.
9. Tests: rewrite progress line-builder tests; update
   `TerminalProgressNestingTest`, `ConsoleFooterBlockTest`,
   `TerminalProgressDisplayControllerTest`,
   `NestedTerminalProgressSessionRendererTest`, `CoreStarterProgressTest`
   (known ETA flake — verify), `ConsoleFooterCompositionTest`,
   `TerminalProgressRendererBehaviorTest`, `TerminalProgressControllerTest`,
   `TerminalInputStreamTest`, recording-renderer helpers.

## Acceptance per sub-step

- P1 constants + AnsiText helpers + line-builder rewrite → unit tests for
  column widths, truncation, fixed-9 percent, ETA field at 80/120/200 cols.
- P2 caption removal across ALL listed files → compile + nesting/footer tests.
- P3 final/emergency/collapsed lines same grammar → format assertions.
- P4 `mvn -B -ntp -f core/pom.xml clean verify` green.
