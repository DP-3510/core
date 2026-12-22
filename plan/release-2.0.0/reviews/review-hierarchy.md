# Review — W2 terminal hierarchy codification (round 1)

- Step: W2 — terminal output hierarchy codify + verify (per
  `plan/release-2.0.0/research-terminal-layout.md` orchestrator ruling)
- Stage: implementation review
- Review round: 1
- Date: 2026-12-22
- Verdict: **APPROVED**

## Evidence inspected

Files (all uncommitted on `main-dev`, shared tree with parallel waves):

- `core/src/main/java/io/github/dp3510/core/terminal/tools/ConsoleControllerModule.java`
  — diff: `terminalWidth` → `volatile` (:50), new package-private 5-arg ctor
  (:86-115) with `TerminalWidthProbeModule` injection seam, new public
  `refreshTerminalWidth()` (:927-943).
- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalInputStreamModule.java`
  — diff: delegating `refreshTerminalWidth()` (:243-248); erase/redraw
  composition re-read in full (:902-1046, :1184-1227).
- `core/src/test/java/io/github/dp3510/core/terminal/tools/ConsoleFooterHierarchyTest.java`
  — NEW, 469 lines, 6 tests; read in full.
- `core/src/test/java/io/github/dp3510/core/terminal/tools/ConsoleFooterCompositionTest.java`
  — diff: `StubTerminalWidthProbeModule` + 3 new tests; read in full.
- `core/src/main/java/io/github/dp3510/core/terminal/tools/TerminalWidthProbeModule.java`
  — read in full (pre-existing module, unchanged).
- Docs diffs: `docs/2.0.0/usage/terminal.md`, `docs/core/terminal/{README,
  ConsoleControllerModule,TerminalInputStreamModule,TerminalProgress}.md`;
  `docs/operations/terminal.md` diff inspected and belongs to the parallel
  docs-sweep wave, not W2.
- `plan/release-2.0.0/research-terminal-layout.md`, `STATUS.md`, `PLAN.md`.

Commands run by reviewer (own evidence):

- `cd core && mvn -q test -Dtest='ConsoleFooterHierarchyTest,
  ConsoleFooterCompositionTest,ConsoleFooterBlockTest,
  TerminalInputStreamModuleTest,TerminalWidthProbeModuleTest'` — BUILD OK;
  surefire reports: Hierarchy 6/6, Composition 29/29, Block 8/8,
  InputStream 33/33, WidthProbe 5/5 — 81 tests, 0 failures, 0 errors.
- `bash tools/docs/check-docs.sh` — "docs checks: OK" (641 files;
  markdownlint 0 issues, links OK, mermaid OK, freshness OK). SKIP lines are
  pre-existing stale index entries from the parallel env-var rename wave.
- `git diff` / `git status` scope inspection; `grep` for lambda syntax in the
  touched files (only `->` inside comments, none in code).

## Verification of the assignment's six checks

1. **Byte-order tests assert the invariant, not smoke.** The composite test
   (:227-234) asserts the exact emitted substring
   `"METRICS-ROW\nPROGRESS-ROOT\nPROGRESS-MID\nPROGRESS-LEAF\nalpha\navocado\n> a"`
   — metrics → progress root→leaf → completion rows → input row, in one byte
   run. The metrics-absent and block-absent tests each assert the surviving
   adjacency pair byte-exactly. The commit test asserts ordering
   (`lastIndexOf("PROGRESS-LEAF") < indexOf("FINAL-BAR") < lastIndexOf("METRICS-ROW")`)
   proving scrollback lands above the live region. Real assertions on real
   emitted bytes via piped input + captured `ORIGINAL_OUT`.

2. **refreshTerminalWidth correctness** (`ConsoleControllerModule.java:927-943`):
   - Probe failure or null data → early return of `widthResult`; `terminalWidth`
     untouched, zero output. Test
     `testRefreshTerminalWidthFailureKeepsPreviousWidth` proves width stays 80
     and capture is empty.
   - Width update + conditional repaint happen inside `synchronized (this)` —
     the same monitor every footer path uses (`CONSOLE_CONTROLLER` is `this`).
     Repaint only when `widthChanged && fetchFooterBlockDrawn()`; the
     same-width test proves no repaint bytes. `repaintFooterUnderLock` is only
     invoked under the lock, matching its contract.
   - `terminalWidth` is `volatile` — required, not decorative:
     `validateInputArgs`/`validateFooterBlock` read it *outside* the monitor
     (:145, :178) and `processing()` writes it unsynchronized during install
     (:205). All hot-path geometry reads (`fetchCursorColumn` math at
     TerminalInputStreamModule:932, :1195, :1400) run under the monitor.
   - The 5-arg ctor is package-private; `null` probe → executor-backed default
     identical to before; public 3-arg and package-private 4-arg ctors chain to
     it. No production path can inject a stub — seam does not leak.
   - Probe runs *outside* the lock (stty subprocess latency never stalls
     footer redraws); only the field update + repaint are locked. Sound.

3. **Erase math test validity.** `testWrappedInputRowEraseCountsEveryFooterRowAbove`
   types 90 chars + `"> "` prompt = 92 columns on an 80-col terminal.
   `appendEraseSequenceUnsafe` (TerminalInputStreamModule:918-945) computes
   `rowsAboveCursor = inputCursorRow(92/80=1) + drawnFooterRowCount(1 metrics +
   3 progress + 0 completion = 4) = 5` → emits `\r ESC[5A ESC[J`. The test
   asserts exactly `"\r" + "\u001B[" + "5A" + "\u001B[" + "J"` in the output.
   Math independently verified against the implementation; the test is valid
   and would catch an off-by-one in either direction.

4. **Docs match code.** Invariant wording "metrics → progress → completion →
   input" matches `appendRedrawSequenceUnsafe` order (:978-995). API name
   `refreshTerminalWidth()` matches on both modules. "No SIGWINCH hook" is
   accurate — no signal handling exists; docs correctly describe on-demand /
   host-polls usage. "Simple/non-TTY mode has no live hierarchy" holds:
   metrics render is guarded by `consoleStreamsInstalled` (:533) and no input
   reader exists without install. "Repaints a drawn footer under the console
   lock on change" matches code. Region diagram in
   `docs/2.0.0/usage/terminal.md` is accurate.

5. **Style.** Zero lambdas in new/changed code (anonymous `Runnable` used in
   test helper, matching repo convention). UPPER_SNAKE constants/fields
   throughout (`STUB…`, `EXPECTED…` style consistent with file). All fallible
   paths return `ProcessingResult` with `LogStatus`; no exceptions escape.
   Comments follow the established `// section` + rationale style.

6. **Scope.** W2 files exactly as assigned: 2 main files, 1 new test, 1 test
   modified, 5 doc files. Other dirty/untracked files in the tree belong to
   parallel waves (IMPL-A/B/C, docs sweep) — verified by content, not assumed.

## Findings

Blocking: none.

Non-blocking observations:

- `refreshTerminalWidth()` repaints using the *new* width for erase geometry
  while previously drawn rows (e.g. a wrapped input row) were laid out under
  the old width — a mid-wrap resize can leave erase math off by a row until
  the next full redraw. Inherent to an on-demand API with no resize event;
  documented behavior is honest ("call after detected resize"). Acceptable.
- Early return `widthResult.getData() == null` passes a success-with-null
  result through unchanged; `TerminalWidthProbeModule` can never produce that
  shape, so it is dead-defensive only.
- `docs/2.0.0/usage/terminal.md` and `docs/operations/terminal.md` contain
  edits from the parallel docs-sweep wave interleaved with W2's hierarchy
  section in the same file; per-wave commit splitting at publication must
  separate concerns (already the pipeline's publication-stage concern).

## Re-review

Not required — no changes requested.
