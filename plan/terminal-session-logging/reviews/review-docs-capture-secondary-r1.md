# Review — docs-capture-secondary (round 1)

- Step: `docs-capture-secondary` (docs stage)
- Review round: 1 — 2026-12-12
- Verdict: **APPROVED** (orchestrator status token: REVIEWED-ACCEPTED)

## Evidence inspected

- `git diff docs/1.5.0/components/LogOutput.md` — only file changed by this step.
- `docs/1.5.0/components/LogOutput.md` full re-read (35 lines).
- `docs/1.5.0/components/TerminalInputStream.md` full re-read (29 lines).
- `docs/1.5.0/components/ConsoleController.md` full re-read (41 lines).
- `docs/1.5.0/architecture/README.md` lines 50-94 and 180-186 (boot phases, file-logging step, progress/footer paragraphs).
- `core/src/main/java/io/github/dp3510/core/tools/debugging/LogOutput.java:58-64` — `printCommandOutput` writes only `System.out.print(output)` under `OUTPUT_LOCK`; never touches `FILE_SINK`.
- `core/src/main/java/io/github/dp3510/core/configs/FileLoggingConfigurations.java:33-34` — `FILE_LOGGING_TERMINAL_CAPTURE` default `true`, `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` default `"terminal-session.log"`.
- Prior accepted reviews: `reviews/review-terminal-io-capture-hooks-r1.md`, `reviews/review-file-logging-lifecycle-wiring-r1.md` (capture wrapper on `System.out`/`System.err`; start/stop inside `FileLoggingController`).
- Greps run by reviewer: `grep -rn 'never reaches log files\|does not write the block\|bypass file logging\|console-only' docs/1.5.0/` → remaining hits only in `TerminalProgress.md:111,195` and `FileLogging.md:53` (both owned by `docs-progress-capture`, steps-core) — `LogOutput.md` clean.

## Acceptance check

1. **LogOutput.md no longer claims unconditional "never reaches log files"** — PASS. New text (lines 30-35): "never reaches the `FileLogSink` status files" (scoped to status files, matching `printCommandOutput` → `System.out` only, `LogOutput.java:58-64`) plus explicit mirror clause: "the same bytes are still mirrored into the session log `terminal-session.log` inside the run directory" when `FILE_LOGGING_TERMINAL_CAPTURE` (default `true`) is active, "because the capture wrapper sits on `System.out`/`System.err` below this boundary". Links `[File logging](FileLogging.md)` twice (lines 28, 35). Defaults match `FileLoggingConfigurations.java:33-34`.
2. **Three adjacent docs re-verified; edits only where behavior changed** — PASS. All three files unchanged in the worktree (`git status` shows no modification). Re-read confirms no stale statements:
   - `TerminalInputStream.md` describes only the raw-mode line-editor/`Scanner` contract; input capture lives in `Terminal.processTerminalInput` (per accepted `terminal-io-capture-hooks` review) and is not contradicted here.
   - `ConsoleController.md` describes the output gate and footer composition; capture hooks are internal to `writeRawString`/`writeRaw` paths — stated external behavior unchanged.
   - `architecture/README.md` boot Phase 1 step 4 ("Create a `FileLoggingController` ... and start it") remains accurate — capture start/stop is internal to `FileLoggingController` per accepted `file-logging-lifecycle-wiring`.
3. **Accuracy vs REVIEWED-ACCEPTED `terminal-io-capture-hooks`** — PASS. `printCommandOutput` emits via `System.out.print`; with capture active `System.out` is the capture-wrapped stream, so bytes are mirrored to `terminal-session.log` (ANSI-stripped per accepted controller). The doc's causal claim ("capture wrapper sits on System.out/System.err below this boundary") matches the accepted wiring.

## Findings

Blocking: none.

Non-blocking observations:
- `docs/1.5.0/components/FileLogging.md:53` still states `printCommandOutput` "is console-only and never reaches log files" — now factually stale post-capture. This file is owned by `docs-progress-capture` (steps-core), which has NOT yet run (no diff on the file). Orchestrator must ensure that step fixes line 53 before publication; already flagged by the implementer in STATUS.md step log.
- `TerminalProgress.md:111,195` "bypass file logging" claims are likewise owned by `docs-progress-capture` and pending that step.

## Follow-up

No further review pass required for this step. Recommend orchestrator verify `docs-progress-capture` covers the `FileLogging.md:53` fix.
