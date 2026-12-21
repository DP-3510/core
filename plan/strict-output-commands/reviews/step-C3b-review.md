# Review — STEP C3b (caption machinery removal), round 1

- Step: C3b, stage EXECUTE, review round 1, date 2026-12-15.
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` / `git status` over the whole working tree (uncommitted C3b + concurrent C3c/C6b edits).
- `grep -rin caption core/src/main` → zero hits. `grep -rin caption core/src/test` → only description *strings* named `*-caption` in `TerminalProgressNestingTest` (lines 612-729), which are progress descriptions asserted in DESC-column output, not caption machinery.
- `interfaces/LxTerminalProgressRendererInt.java` — `renderCaption`/`clearCaption` removed; no `renderCaption`/`clearCaption`/`caption` references remain anywhere in `core/src` (main or test), including `LxTerminalProgressBlockRendererInt` implementors and test helpers `RecordingTerminalProgressRenderer`/`RecordingTerminalProgressBlockRenderer`.
- `tools/progress/TerminalProgress.java` — `captionHandled` flag, `renderCaptionOnce`, `buildCaptionLine`, `clearCaptionSafely` and all caption call sites deleted; live frames call `RENDERER.render` directly; every final path goes through `buildFooterLine` → `LINE_BUILDER.processing` so the strict grammar (incl. DESC column) reaches live AND final lines.
- `tools/progress/TerminalProgressDisplayController.java` — `captionOwnerSessionId`, `SessionFrame.captionLine`, `renderSessionCaption`, `clearSessionCaption` removed; collapsed `… +N more` row rebuilt via `TerminalProgressState` + `TerminalProgressLineBuilder.processing` → valid strict line (name `… +N more`, 0% bar, `0.000000000%`, `~--:--:--`, empty DESC).
- `tools/progress/TerminalProgressLineBuilder.java` — strict grammar implemented per spec: NAME(24)/DESC(D) via `AnsiText.truncate(...,'~')`+`padRight`, PCT `padLeft(setScale(9,HALF_UP).toPlainString(),13)+"%"`, ETA `buildEtaField` 9-char `~HH:MM:SS`/`~--:--:--` (99h cap), `effectiveWidth = min(max(w-1,71),120)`, `barWidth = w-53-descWidth`, `descWidth` budget rules, `MIN_BAR_WIDTH=10`. `MAX_WIDTH_DIVISOR`/`FIXED_VISIBLE_OVERHEAD` constants now deleted (C3c follow-through; no references remain).
- `terminal/tools/ConsoleController.java` — caption fields, `renderCaptionLine`/`commitCaptionLine`/`releaseCaptionLease`, `ACTIVE_CAPTION_OWNER`, `resolveCaptionOwner`, `fetchCaptionLine*` all removed.
- `terminal/tools/TerminalInputStream.java` — `captionLineDrawn` and all caption redraw/erase logic removed.
- `tools/progress/PreTerminalProgressRenderer.java` — caption scrollback write and `clearCaption` removed.
- T-0002 deadlock fixes PRESERVED (verified in diff): `ConsoleController.writeRawString` → `TerminalSessionCaptureController.captureDirectWriteQuietly`, `LogOutput.printStreamFailure` direct-warning paths, `fetchLeaseOwnerAlive` fail-safe `return true`; `TransientProgressFooterController` keeps the deferred-ProcessingResult-outside-lock pattern for WRITE_LOCK and INSTALL_LOCK.
- `terminal/tools/AnsiText.java` — `padLeft`, `truncate` (ANSI-aware, marker last char), `fetchVisibleLength` present; truncate semantics match spec.
- Style: `ProcessingResult<T>` returns, `LogStatus` usage, section comments, 4-space indent, param-per-line — conformant.

## Commands run (own evidence)

- `mvn -B -ntp -f core/pom.xml test -Dtest='TerminalProgress*,Console*,TransientProgress*,TerminalInputStream*,PreTerminal*,Nested*,Recording*,TerminalFooter*' -DfailIfNoTests=false`
  - Run 1: 261 tests, 1 error — `TerminalProgressTest...:807 Unresolved compilation problem: AnsiText` caught mid-edit (TerminalProgress.java was being rewritten by the concurrent C3c agent; import removed together with the last AnsiText use).
  - Run 2: compile blocked by unrelated in-flight `LogsAuditCommand.java` (untracked C6b file, static-context errors) — not C3b scope.
  - Run 3 (final, 01:03): **BUILD SUCCESS, Tests run: 261, Failures: 0, Errors: 0** — includes TerminalProgress*, Console*, TransientProgress*, TerminalInputStream*, PreTerminal*, Nested*, Recording*, TerminalFooter* classes.

## Findings

None blocking.

## Non-blocking observations

1. `TerminalProgressLineBuilder.formatPercentText` (package-private static, ~:213) now has no callers after C3c rerouted `buildEmergencyFinalLine` through `LINE_BUILDER.processing`; `formatPercentDigits` is the live path. Dead helper — harmless, may be intentional for tests.
2. Heavy concurrent editing during review (C3b/C3c/C6b in flight): two transient test/compile failures observed and resolved on retry; final run is green. Review reflects the tree state at 2026-12-15 01:03.
3. `TerminalProgressNestingTest` still uses `*-caption` strings as progress *descriptions* — cosmetic naming only, assertions verify they land in output.

## Re-review required?

No. C3b acceptance criteria are satisfied by the inspected diff and the green targeted test run.
