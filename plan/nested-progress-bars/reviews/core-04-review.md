# Review — CORE-04 (round 1)

- Step: CORE-04 — Pre-terminal multi-line footer (`TransientProgressFooterController`)
- Stage: EXECUTE → REVIEW
- Review round: 1
- Date: 2026-12-14
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/tools/progress/TransientProgressFooterController.java` (full file re-read, lines 1–528) and `core/src/test/java/io/github/dp3510/core/tools/progress/TransientProgressFooterControllerTest.java` (+213 lines, 8 new tests).
- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalFooterBlock.java` (CORE-02 artifact, read for contract: `getLines()` root→leaf, `getVisibleWidth()` = max `getAllocatedVisibleWidth()`).
- `git diff` of `TerminalInputStream.java` (CORE-02) for comparison of multi-row cursor handling.
- Plan contract: `plan/nested-progress-bars/sections/core-nested-bars.md` CORE-04 row + §2 (`TransientProgressFooterController`: "frame body becomes a line list; erase sequence + cursor math track footer height").
- Reviewer-run verification: `mvn -B -ntp -f core/pom.xml test -Dtest='TransientProgressFooterControllerTest,TerminalInputStreamTest,TerminalProgress*Test'` → **BUILD SUCCESS**, 172 tests, 0 failures/errors (TransientProgressFooterControllerTest 21/21). Matches implementer evidence.

## What is correct

- **Single-line byte compatibility**: `render(TerminalFooterLine)` delegates via `new TerminalFooterBlock(List.of(footerLine))`; block width = the line's `getAllocatedVisibleWidth()`, padding = `allocated - visible` — identical to the legacy formula; one-row body has no `\r\n`; N=1 erase returns legacy `"\r\u001B[K"`. Byte-identical. ✔
- **Erase math for N rows**: `fetchFooterEraseSequence()` returns `"\r" + ESC[<N-1>A + ESC[J` for N>1. After a frame the cursor rests at column 0 of the last footer row (frame ends with `\r`), so climbing N−1 rows and `ESC[J]` clears the whole block — correct in `commit()` (line 248) and `writeAppChunk` (line 376). ✔
- **Shrink transitions**: geometry-change guard (lines 202–206) erases with the OLD `footerRowCount` before counters are updated — stale rows cleared before repaint. Growing transitions (1→N) also take this path since row count differs. ✔
- **`writeAppChunk` erase→write→redraw**: unchanged structure; `redrawFooterUnderLock` paints the stored multi-line `footerBody` downward from a fresh line-start cursor — correct for N rows because the erase already positioned the cursor at the top slot. ✔
- **Mid-line skip**: `!cursorAtLineStart` → frame skipped, `footerBody` retained, repainted on next `\n`-terminated app write; `sessionCommitted` double-checked inside `WRITE_LOCK`; `commit()` ordering (erase → partial-line `\n` → reset counters → `sessionCommitted` → `restoreInstalledStreams` outside lock) preserved; `INSTALLED_WRAPPER` single INSTALL_LOCK guard, `captureDirectWrite` forwarding in `writeRaw`, `FooterAwareOutputStream` delegation all untouched. ✔
- **Locking**: `footerRowCount`/`footerWidth`/`footerBody`/`footerVisible` are only touched under `WRITE_LOCK` (or read there via `fetchFooterEraseSequence`), consistent with the existing non-volatile field design. ✔
- **Style**: validators after getters/setters, `ProcessingResult<T>` returns, indexed loops, params one-per-line, section comments, English messages with periods. `renderFooterBlock` naming deviation (vs `render` overload) is justified in STATUS.md — `render(null)` ambiguity — and is the minimal sensible resolution. ✔

## Blocking finding

### B1 — Same-geometry repaint of an N>1 footer paints rows at the wrong cursor position

`TransientProgressFooterController.java` lines 202–210 (and identically the stored-body repaint contract): when `footerVisible` is true and row count/width are unchanged, the code writes `"\r" + footerBody + "\r"` with **no cursor repositioning**.

Cursor trace for a 2-row block (body = `R0\r\nR1`):

- First frame `\r R0 \r\n R1 \r` leaves the cursor at column 0 of the **last** footer row.
- Second same-geometry frame writes `\r` (still on the last row), then `R0'` **overwrites the last row**, `\r\n` moves to a **new line below the footer**, `R1'` is painted there.

Net effect on a real terminal: the top footer row keeps the stale previous frame, the middle row shows the new root line, and a new line appears below the footer — the block visually shifts/grows on every progress tick. Same-geometry repaint is the hot path (every frame of a live nested session), so this breaks the step's core deliverable: "cursor math must track footer height" (plan §2) — erase and commit math were updated, repaint math was not.

`testSameGeometryFooterBlockRepaintWritesInPlace` cannot catch this: it asserts byte-equality of two concatenated frames into a `ByteArrayOutputStream`, which encodes no cursor position. The expected bytes for a correct in-place repaint must include the climb, e.g. `"\r" + ESC[<N-1>A + body + "\r"` (no `ESC[J` needed — same geometry means every cell is overwritten by padded rows).

**Required change** (implementer, not reviewer): in `renderFooterBlock`, when `footerVisible && !geometryChanged && footerRowCount > 1`, emit the cursor-up climb before the body (or equivalently always erase-then-repaint for N>1). Add/adjust a byte-exact test asserting the climb sequence on same-geometry multi-row repaint. Single-row path must remain byte-identical.

## Non-blocking observations

- `fetchFooterEraseSequence` uses `String.format` per call — fine at this cadence; a precomputed `StringBuilder` would match the zero-alloc style elsewhere but is not required.
- `buildFooterBodyUnsafe` null-checks `footerLine` though `TerminalFooterBlock`'s constructor already rejects null lines — harmless defensive code.
- After a geometry-change erase, if `buildFooterBodyUnsafe`/`writeRaw` threw before counters update, `footerRowCount`/`footerWidth` stay stale while `footerVisible=false`; the next render would emit one redundant (harmless) erase. Exception-path edge only.
- Deviation-log note is accurate: CORE-05 must route pre-terminal frames through `renderFooterBlock` (e.g. `PreTerminalProgressRenderer` passthrough) — correctly flagged as a CORE-05 dependency, not a CORE-04 gap.

## Verification evidence produced by this review

- `mvn -B -ntp -f core/pom.xml test -Dtest='TransientProgressFooterControllerTest,TerminalInputStreamTest,TerminalProgress*Test'` → BUILD SUCCESS, Tests run: 172, Failures: 0, Errors: 0 (reviewer-run, 2026-12-14).

## Re-review

Required after fix: re-check B1 fix bytes (climb sequence correctness for N=2..N, single-row unchanged) and the new/updated byte-exact test; focused suite re-run.
