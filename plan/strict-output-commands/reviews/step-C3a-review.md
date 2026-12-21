# Review — step C3a (strict progress line builder)

- Step: C3a — strict progress line builder + percent-9 + ETA field
- Stage: impl, review round 1, 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilder.java` (full file + git diff)
- `core/src/test/java/io/github/dp3510/core/tools/progress/TerminalProgressLineBuilderTest.java` (full rewrite, 46 tests)
- `core/src/main/java/io/github/dp3510/core/terminal/tools/AnsiText.java` (padLeft/padRight/truncate/fetchVisibleLength, ANSI-aware)
- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalFooterLine.java` (contract)
- `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgress.java:1096-1110` (buildEmergencyFinalLine — known C3c scope)
- `plan/strict-output-commands/sections/progress-format.md` (normative spec)
- Reviewer-run: `mvn -B -ntp -f core/pom.xml test -Dtest=TerminalProgressLineBuilderTest` → **BUILD SUCCESS, Tests run: 46, Failures: 0, Errors: 0** (own evidence, first attempt, no flakes)

## Spec conformance verified

1. **Line grammar** — `processing()` (TerminalProgressLineBuilder.java:200) assembles exactly `NAME(24) SP [BAR] SP PCT(13)% SP ETA(9) SP DESC(D)`:
   - `buildNameText` (:268-278) truncates/pads to `PROGRESS_NAME_MAX_LENGTH=24` via ANSI-aware `AnsiText.truncate(..., '~')` + `padRight`.
   - Percent: `formatPercentDigits` (:228-238) `setScale(9, HALF_UP).toPlainString()` + `padLeft(..., 13)` + literal `%` — right-aligned fixed 9 decimals, never shifts (`    0.000000000%` … `  100.000000000%`).
   - `buildEtaField` (:332-386) returns exactly 9 chars: `~` + `formatEtaDuration` (`%02d:%02d:%02d`, hours clamped `>99 → "99:59:59"` at :394-395) or `~--:--:--` for every non-computable case (non-RUNNING, interrupted, percent<=0/>=100, no velocity, <1s remaining, exception). The old append-only-if-fits rule is deleted; the column is always reserved.
   - `buildDescriptionText` (:280-296) truncates/pads to the dynamic `descriptionWidth` with `~`.
   - Single-space separators; total visible width is `effectiveWidth` for every state (test `testLineWidthIsIdenticalAcrossStatesAndStatuses` sweeps widths {80,120,200} × percents {0,38,100} × 3 statuses).
2. **Width budget** — `effectiveWidth = min(max(terminalWidth - WRAP_SAFETY_MARGIN, MIN_LINE_WIDTH=71), MAX_LINE_WIDTH=120)` (:179) matches spec `min(max(tw-1,71),120)`. `resolveDescriptionWidth` (:257-266) implements `min(48, eff-53-10)` with the `<8 → 8` clamp; `barWidth = eff - FIXED_COLUMNS_OVERHEAD(53) - descWidth` (:182) ≥ `MIN_BAR_WIDTH=10` for all reachable inputs (eff≥71 ⇒ eff-53-10≥8; when desc hits the 48 cap, eff≥111 ⇒ bar≥10). Verified numerically: tw=80→eff 79, desc 16, bar 10; tw=120→eff 119, desc 48, bar 18; tw=200→eff 120, desc 48, bar 19 — all asserted by tests.
3. **STEPS/percent/validator** — `resolvePercentValue` STEPS divide scale raised 4→9 (:246); `formatPercentText` (:216-226) now fixed-9 via shared `formatPercentDigits`; STEPS validator invariant `calculateStepPercent` (:408-416) still scale-0 `RoundingMode.DOWN` vs int `state.getPercent()` — unchanged and still correct.
4. **Colored vs plain** — `buildColoredText` (:298-330) emits identical visible layout; color wraps only the filled `#` run and the 13 percent digits; ETA/name/desc uncolored in both. ANSI-aware `padRight` keeps `stripAnsi(colored).length() == plainText.length()` (test :201-208). `TerminalFooterLine` constructed with `visibleWidth = plainText.length()` and `allocatedVisibleWidth = lineWidth` (:207) — contract holds.
5. **Legacy constants** — `MAX_WIDTH_DIVISOR` (:16) and `FIXED_VISIBLE_OVERHEAD` (:23, with explanatory comment) are declared but have **no behavioral use inside the builder** (grep-verified). `TerminalProgress.buildEmergencyFinalLine` (TerminalProgress.java:1105-1109) still references `MIN_BAR_WIDTH`/`FIXED_VISIBLE_OVERHEAD`/`formatPercentText` — declared C3c scope.
6. **Style** — 4-space, brace/`catch`-on-new-line, one-param-per-line signatures, `ProcessingResult` returns on the public entry points, section comments, no Lombok/streams/var. Private helpers follow the pre-existing catch-and-log pattern of this class. Conformant.

## Findings

Blocking: none.

Non-blocking observations:

- `TerminalProgress.java:1109` — `buildEmergencyFinalLine` now produces `"[...] <padLeft-13-digits>% %"` because `formatPercentText` gained the `%` suffix while the call site still appends `" %"`. This is inside the known unfinished C3c path (old grammar + old constants), but C3c must remove the stray `" %"` append as well as the constant references; flagged so it is not missed.
- `resolveDescriptionWidth` MIN_DESCRIPTION_WIDTH clamp (:262-263) is unreachable (eff≥71 ⇒ eff-53-10≥8 always). Harmless and spec-mandated; kept for defensive clarity.
- Terminals narrower than 71 cols emit a 71-char line that wraps (`validateWidth` correctly reports failure in tests :351-369). This is the spec's normative clamp, not a defect.
- `TerminalProgressTest.java:380` still asserts the old `80/MAX_WIDTH_DIVISOR` width and `MAX_WIDTH_DIVISOR` remains referenced there — known cross-step fallout already logged in STATUS (C4/C3c scope), outside C3a acceptance.

## Re-review required?

No — no blocking findings. C3b/C3c proceed as planned.
