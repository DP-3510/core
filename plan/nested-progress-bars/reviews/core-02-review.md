# Review — CORE-02 (multi-row footer block geometry)

- Step: CORE-02 — Multi-row footer block geometry
- Stage: REVIEW / round 1
- Date: 2026-12-14
- Reviewer: independent reviewer (devin subagent)
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalFooterBlock.java` (new, 80 lines) — read in full.
- `git diff core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java` — full diff inspected (79 changed lines).
- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStream.java` lines 1–777 — full file read for erase/redraw/cursor bookkeeping context.
- `core/src/test/java/io/github/dp3510/core/terminal/tools/TerminalInputStreamTest.java` (new, 214 lines, 6 tests) — read in full.
- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalFooterLine.java` — confirmed `getColoredText()`/`getAllocatedVisibleWidth()` exist; `TerminalFooterBlock` mirrors its UPPER_SNAKE field style.
- `grep` for `footerLineDrawn|progressRowsDrawn|footerBlock|FooterBlock` across `core/src` — no leftover `footerLineDrawn` references; `ConsoleController` callers use the unchanged `fetchFooterBlockDrawn()` name.
- Verification run (own evidence): `cd /home/main/Projects/Repositories/own/sdks/core && mvn -B -ntp -f core/pom.xml -q test -Dtest='TerminalInputStreamTest,TerminalProgress*Test,TransientProgressFooterControllerTest'` — exit 0; surefire reports (fresh, 21:04): `TerminalInputStreamTest` 6/6 green, `TransientProgressFooterControllerTest` 13/13 green, all `TerminalProgress*Test` classes green, zero failures/errors.

## Acceptance criteria check

1. **`TerminalFooterBlock`** — PASS. Constructor validates null (`"Variable [lines] is null."`), empty, and per-element null (`"...[lines] contains a null line at index [i]."`), logging via `ProcessingResult.error` and falling back to `Collections.emptyList()`; lines copied into an unmodifiable `ArrayList` preserving root→leaf order; `getVisibleWidth()` returns max `getAllocatedVisibleWidth()`; `final class`, no javadoc, section comments, try/catch in validator — style-conformant.
2. **`TerminalInputStream` N progress rows** — PASS. `progressRowsDrawn` (int) fully replaces `footerLineDrawn` (boolean): constructor init, `fetchFooterBlockDrawn`, `hasDrawnFooterRowUnsafe`, `markFooterRowsErasedUnsafe`, legacy draw path (`progressRowsDrawn = 1`), and erase math (`drawnFooterRowCount + progressRowsDrawn`) are all consistent — verified no stragglers by grep. Erase math is correct for both branches: with input row, `rowsAboveCursor = inputCursorRow + drawnFooterRowCount`; without, `drawnFooterRowCount - 1` (cursor rests on last drawn row). N rows ⇒ N−1 additional `\n` separators ⇒ cursor ends on row N ⇒ cursor-up N−1 (or inputCursorRow + N) lands on the first block row. Verified by test asserting `\u001B[2A` for 3 rows and `\u001B[3A` when the input row sits below 3 progress rows.
3. **Redraw ordering** — PASS. `appendRedrawSequenceUnsafe` order preserved: metrics → caption → `appendProgressRowsUnsafe` → input prompt/buffer (`lineActive` branch unchanged).
4. **Null/empty block fallback** — PASS. `appendProgressRowsUnsafe` checks `block != null && !block.getLines().isEmpty()`; otherwise falls through to the legacy `fetchFooterLineActive() && fetchFooterLineColoredText() != null` path. An invalid-constructed block yields empty lines → same fallback. Covered by `testNullBlockFallsBackToSingleConsoleFooterLine`.
5. **Thread-safety** — PASS. `setFooterBlock`/`fetchFooterBlock` synchronize on `CONSOLE_CONTROLLER`, the same monitor guarding every `*Unsafe` redraw/erase path; `appendProgressRowsUnsafe` reads the field directly under that lock. A `setFooterBlock` during redraw serializes; `progressRowsDrawn` always reflects rows actually on screen because erase uses the old count before `markFooterRowsErasedUnsafe` resets it.
6. **Edge cases** — PASS. Block larger than previous: erase counts stale `progressRowsDrawn` before reset — correct. Shrink to 0: `setFooterBlock(null)` → legacy path or nothing — correct. `cursorAtLineStart` bookkeeping mirrors legacy (`false` whenever a footer row is emitted).
7. **Single-line backward compat** — PASS. Diff-verified: with `footerBlock == null`, the legacy branch is byte-for-byte the old logic with `footerLineDrawn = true` → `progressRowsDrawn = 1`; every consumer of the flag (`hasDrawnFooterRowUnsafe`, `fetchFooterBlockDrawn`, erase count) is equivalent for the 0/1 cases.
8. **Style** — PASS. 4-space indent, same-line braces, `catch`/`else` on new line, one-param-per-line signatures, section comments, UPPER_SNAKE fields matching `TerminalFooterLine`, no streams/lambdas/`var`/enhanced-for/javadoc. `setFooterBlock`/`fetchFooterBlock` are package-private accessors (allowed `ProcessingResult` exemption); `appendProgressRowsUnsafe` is a void `*Unsafe` helper consistent with the file's existing helpers.
9. **Test quality** — PASS. Real assertions on exact escape sequences (`\r\u001B[2A\u001B[J`, `\r\u001B[3A\u001B[J`), exact drawn output (`"progress-row-1\nprogress-row-2\nprogress-row-3"`), unmodifiable-list `assertThrows`, and an end-to-end piped-stream test driving a real reader thread. `awaitOutput` uses a 10 ms poll loop (necessary for the async reader), not a fixed sleep.

## Non-blocking observations

- `TerminalFooterBlock` counts every list element as a drawn row even when `getColoredText()` returns null. Geometry stays consistent (each element still occupies one terminal row via the `\n` separators), but a block whose lines are *all* null-colored would set `progressRowsDrawn > 0` and `cursorAtLineStart = false` while emitting nothing — a subsequent erase could move up over rows never drawn. Pathological only (`TerminalFooterLineValidator`/builders produce non-null text); worth a defensive note for CORE-05 when blocks are assembled.
- `setFooterBlock`/`fetchFooterBlock` are package-private with no production callers yet — consistent with the logged deviation (ConsoleController block APIs belong to CORE-03). No action needed.
- Untracked `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressDisplayController.java` and other modified files in the working tree belong to other initiatives/steps (progress-frontier-blink, perf-stats-session-file per STATUS evidence log) — outside CORE-02 scope; not a finding against this step, but the orchestrator should keep publication commits scoped.

## Re-review requirement

None — approved as-is.
