# Review — STEP C2 (strict table tool)

- Step: C2 — AnsiText helpers (padLeft/truncate) + Output.formatTable/printTable
- Stage: impl → review, round 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` of the four in-scope files (working tree, uncommitted):
  - `core/src/main/java/io/github/dp3510/core/terminal/tools/AnsiText.java` (+padLeft, +truncate)
  - `core/src/main/java/io/github/dp3510/core/tools/Output.java` (+TABLE_MAX_COLUMN_LENGTH=60, +printTable, +formatTable, +formatTableCell, +appendTableRow, +appendTableSeparator)
  - `core/src/test/java/io/github/dp3510/core/tools/OutputTest.java` (+7 tests)
  - `core/src/test/java/io/github/dp3510/core/terminal/tools/AnsiTextTest.java` (+6 tests — prompt said +7; actual diff adds 6 @Test methods; count discrepancy only, coverage is adequate)
- Spec: `plan/strict-output-commands/sections/commands-and-output.md` "Strict table tool" (lines ~62–90) and PLAN.md step table.
- Other modified files in the tree (ConsoleController, FileLogSink, LogOutput, TerminalSessionCaptureController, TransientProgressFooterController, TerminalSessionCapture*Test) belong to the concurrent T-0002 agent — outside C2 scope, not reviewed.
- Verification run by reviewer: `mvn -B -ntp -f core/pom.xml test -Dtest='OutputTest,AnsiTextTest'` → BUILD SUCCESS, Tests run: 35, Failures: 0, Errors: 0 (OutputTest 22, AnsiTextTest 13). Matches implementer's STATUS evidence.

## Acceptance criteria check

- Bordered `| col | col |`, `-` header separator, identical row widths: PASS — `appendTableRow` emits `' ' + padRight(cell, w) + " |"` per column; `appendTableSeparator` emits `'-'×(w+2)`; identical-width and ANSI-visible-width equality are asserted by tests.
- Column width = max(header, cells) visible length, capped 60, `~` truncation: PASS — cells are pre-truncated by `formatTableCell` to `TABLE_MAX_COLUMN_LENGTH` visible chars via `AnsiText.truncate(..., '~')`, so every column width ≤ 60; width computed with `AnsiText.fetchVisibleLength` only.
- ANSI-aware widths: PASS — verified `fetchVisibleLength`/`padRight`/`truncate` all skip ESC…'m' sequences; no path counts raw escape bytes toward width. Truncate keeps prefix sequences, appends marker, then re-appends trailing sequences so RESET survives (test asserts GREEN…abc~…RESET, visible length 4).
- null/empty → space: PASS (`formatTableCell` returns `" "`; appendTableRow also defaults missing cells to `" "`).
- Title `=== Title ===`: PASS via existing `normalizeSectionName` + `fetchSectionLine` (72-col rule, same as `formatSection`).
- Null-safety: null headers → error log + fallback text; null rows → treated as empty; null row elements → empty row; empty everything → `<empty>`. All tested.
- Style: ProcessingResult error logging, index loops, no streams/lambdas/var, section comments, brace-less single-statement ifs, one-param-per-line signatures — conforms to DP-3510 style. `formatTable` catch returns fallback string, mirroring `formatSection`.

## Findings

Blocking: none.

Non-blocking observations:

1. **Redaction semantics are per-cell content heuristic** (`Output.java` ~line 749: `isSensitiveName(cell)` on the raw cell value). A cell containing a sensitive-looking *name* (e.g. env var `API_TOKEN` in a NAME column) renders `<redacted>`, while an opaque secret *value* renders raw. This satisfies the table spec's letter ("sensitive names redacted via existing private isSensitiveName … implementer picks") but conflicts with the `$ env` spec (NAME raw; VALUE redacted by `isSensitiveName(name)`) — C5 will produce `<redacted>` in the NAME column for exactly the vars that need it. Orchestrator should resolve before C5 (options: opt-out flag, callers pre-redact and tool redaction removed/scoped, or accept deviation). Over-redaction direction is safe (no leak), so not blocking for C2.
2. `formatTableCell` flattens only `\n`/`\r`; `\t` and other control chars pass through unescaped — a tab renders wider than its counted width of 1, breaking the identical-visible-width guarantee for such cells. Edge case; consider routing residual control chars through `escapeText`-style handling.
3. `AnsiText.truncate`/`fetchVisibleLength` recognize only ANSI sequences terminated by `'m'`; other CSI sequences (e.g. `ESC[K`) are treated as swallowing subsequent chars. Consistent with the pre-existing `fetchVisibleLength` contract; all `AnsiText` constants are SGR (`…m`). Edge case only.
4. `AnsiText.padLeft` NPEs on null text (same as existing `padRight`); currently unused by `formatTable`. Harmless.
5. Header line renders `=== Title ` + `=` padding to column 72 rather than a literal short `=== Title ===`; matches existing `formatSection` convention — assumed intended.

## Recommendation

Approve C2. No re-review required. Carry observation 1 forward to C5 planning; observations 2–4 optional follow-ups.
