# Review — CORE-04 (round 2)

- Step: CORE-04 — Pre-terminal multi-line footer (`TransientProgressFooterController`)
- Stage: EXECUTE → REVIEW (re-review after fix)
- Review round: 2
- Date: 2026-12-14
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/tools/progress/TransientProgressFooterController.java` — full file re-read (lines 1–583), focus on `renderFooterBlock` frame-prefix logic (lines 195–228), `fetchFooterEraseSequence` (494–499), `redrawFooterUnderLock` (501–511), `writeAppChunk` (411–449), `commit`/`hideFooter` (253–336).
- `core/src/test/java/io/github/dp3510/core/tools/progress/TransientProgressFooterControllerTest.java` — full file re-read (740 lines, 22 tests); helpers `buildExpectedBlockBody`/`buildExpectedBlockFrame`/`buildExpectedBlockRepaintFrame`/`buildExpectedBlockEraseSequence` (lines 51–94).
- Round-1 verdict `reviews/core-04-review.md` finding B1; contract `sections/core-nested-bars.md` CORE-04 row; STATUS.md evidence log.
- Reviewer-run verification: `mvn -B -ntp -f core/pom.xml -q test -Dtest='TransientProgressFooterControllerTest,TerminalInputStreamTest,TerminalProgress*Test,ConsoleFooterBlockTest'` → exit 0; surefire reports freshly written 21:12–21:13, all 0 failures/errors. `TransientProgressFooterControllerTest` 22/22, `ConsoleFooterBlockTest` 8/8, `TerminalInputStreamTest` 6/6, all `TerminalProgress*Test` green.

## B1 fix verification — cursor trace

Fix at lines 217–219: `framePrefix = "\r"`, plus `ESC[<N-1>A` only when `this.footerVisible && newRowCount > 1`.

- **Same-geometry N>1 repaint (the B1 hot path)**: after a frame the cursor rests at column 0 of the **last** footer row (trailing `\r`). Next frame emits `\r` (no-op at col 0) + `ESC[<N-1>A` → cursor climbs to the **first** footer row → body repaints all N padded rows downward via `\r\n` → trailing `\r` returns to last-row col 0. Correct for N=2..N; uses `newRowCount` which equals `footerRowCount` because the geometry-change guard already excluded any mismatch. ✔
- **N=1 same-geometry repaint**: `newRowCount > 1` false → prefix is `"\r"` only → byte-identical to the pre-fix unconditional `"\r" + body + "\r"`. ✔
- **First frame**: `footerVisible == false` → `"\r"` only → byte-identical. ✔
- **Geometry-change frame**: erase sequence (`\r ESC[<oldN-1>A ESC[J]`) already positions the cursor at column 0 of the first row and sets `footerVisible = false` (line 207) → prefix `"\r"` only → byte-identical; no double-climb. ✔
- **`redrawFooterUnderLock`** (app-write redraw, line 508): unchanged `"\r" + footerBody + "\r"` — correct because `writeAppChunk` erases first (climb + `ESC[J]`), leaving the cursor at the first footer row before the redraw. No climb needed there; none added. ✔
- **`commit` / `hideFooter` / shrink transitions**: untouched; height-aware erase still uses stored `footerRowCount`. ✔

## Byte-equivalence check

The only behavioral delta vs round-1 code is the conditional climb. Every path where `footerVisible` is false (first frame, post-erase repaint, post-hide) or `newRowCount == 1` produces exactly the old bytes. `testSingleLineRenderMatchesSingleRowBlockBytes` (lines 709–728) still asserts two consecutive single-line renders are byte-identical `frame + frame`. ✔

## Test assertions actually verify the climb

- `buildExpectedBlockRepaintFrame` (lines 78–85) builds `"\r" + ESC[<N-1>A + body + "\r"` — byte-exact, not just `contains`.
- `testSameGeometryFooterBlockRepaintWritesInPlace` (3-row): full-output `assertEquals` plus explicit `contains("\r\u001B[2A")` and `assertFalse(contains("\u001B[J"))` — proves climb present and no erase on same-geometry repaint.
- `testSameGeometryTwoRowFooterBlockRepaintClimbsOneRow` (new): asserts `\r\u001B[1A` for N=2.
- First-frame frames still use `buildExpectedBlockFrame` (no climb), so the tests distinguish first-frame vs repaint bytes. ✔

## Findings

None blocking. B1 is resolved exactly as required in round 1 ("emit the cursor-up climb before the body … single-row path must remain byte-identical").

## Non-blocking observations

- `String.format("\u001B[%dA", ...)` allocates per repaint — same pattern already used by `fetchFooterEraseSequence`; acceptable at frame cadence.
- The climb is emitted via a mutable `framePrefix` local rather than a helper; readable and minimal.
- Unrelated uncommitted CORE-05 files exist in the worktree (per assignment, ignored).

## Re-review

Not required. Step is approved; CORE-05 may proceed (it must call `renderFooterBlock`, per deviation log).
