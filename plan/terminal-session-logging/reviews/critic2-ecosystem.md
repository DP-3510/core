# Critic verdict (round 2) — ecosystem / code correctness

- Lens: ECOSYSTEM/CODE CORRECTNESS (round-2 re-verification of round-1 findings)
- Plan reviewed: `plan/terminal-session-logging/` PLAN.md + all `sections/` + `research/`,
  revised after `reviews/critic-ecosystem.md` (CHANGES) and `reviews/critic-completeness.md`
  (CHANGES_REQUESTED). Repo verified: `/home/main/Projects/Repositories/own/sdks/core`.
- Verdict: **APPROVE**

## Per-finding resolution status

### 1. `writeRawBytes` double-capture hook — RESOLVED

- `sections/terminal-session-capture.md` §6 (lines 322-361) now scopes `captureDirectWrite`
  to `ConsoleController.writeRawString` and `TransientProgressFooterController.writeRaw`
  ONLY, with an explicit "`writeRawBytes` must NOT be hooked (double-capture)" subsection
  (lines 340-352) that reproduces the round-1 footer-first-ordering analysis
  (`ORIGINAL_STREAM` = pre-capture plain stream → `!isActiveCaptureStream` guard does not
  skip → second copy; plus split-UTF-8 mojibake on single-byte chunks).
- Verified against real code: `writeRawBytes` is called only from `writeAppChunk`
  (`TransientProgressFooterController.java:304,314`), `writeRaw` at `:367-375`,
  `writeRawBytes` at `:377-387`, `FooterAwareOutputStream.write(int)` → single-byte chunk
  at `:414-417`. Line references in the section are accurate.
- `steps-core.md` `terminal-io-capture-hooks` acceptance (lines 139-142) restates the
  exclusion; `tests-session-capture` acceptance (lines 189-193) adds the required
  footer-first-ordering regression test asserting each app line lands EXACTLY ONCE.

### 2. Exact-width footer vs `redrawFooterUnsafe`/`eraseFooterUnsafe` — RESOLVED

- New "Exact-width wrap-pending analysis" in `sections/core-progress-line.md` §1
  (lines 79-113) addresses the interactive path specifically: `redrawFooterUnsafe`
  writes `footerLineColoredText` BARE (`TerminalInputStream.java:546` — verified) then
  conditionally `"\n"` + prompt+buffer (`:551-555` — verified); `eraseFooterUnsafe`
  assumes one row via `rowsAboveCursor++` when `footerLineDrawn` (`:518-541`,
  specifically `:528-529` — verified).
- The analysis is technically sound: on deferred-wrap terminals (xterm/VTE/Windows
  Terminal — the correct characterization of essentially all modern emulators) a control
  byte does not materialize the pending wrap, so `\n` moves down exactly one row and the
  single-row erase math holds; the wrap only materializes on the next printable byte,
  which lands at column 0 of the following row where input content begins anyway.
  Pre-terminal path is unconditionally safe (`"\r"+body+"\r"` at
  `TransientProgressFooterController.java:148` — verified).
- Residual risk on immediate-wrap terminals is explicitly ACCEPTED and documented
  (lines 108-113), with an explicit prohibition on reintroducing a width margin (would
  violate the `allocatedVisibleWidth == terminalWidth` contract) and a manual real-
  terminal smoke check named as part of verification notes. This satisfies the
  round-1 "required change" option (a): document the assumption + require
  real-terminal verification. `validateWidth` `>=`→`>` change is confined to
  `TerminalFooterLineValidator.java:88` (verified `>=` present today); the plan
  correctly notes `allocatedVisibleWidth == terminalWidth` is now a legal exact-fit
  frame for all three validator callers.

### 3. Session file name vs all-in-one name collision — RESOLVED

- `sections/terminal-session-capture.md` §4 (lines 248-252) specifies rejecting
  `sessionFileName.equals(allInOneFileName)` with a concrete DP-style error message,
  correctly reasoning that `FileLogSink.fetchWriter` (`FileLogSink.java:138-150` —
  APPEND `BufferedWriter`, verified pattern) and the capture `BufferedWriter` are
  independent writers.
- `steps-core.md` `file-logging-config-surface` acceptance (lines 77-78) carries the
  rejection as a hard requirement, and `tests-session-capture` acceptance
  (lines 195-197) requires a failing-validation test for the equal-names config.

### 4. `captureDirectWrite` single normative signature — RESOLVED

- `terminal-session-capture.md` §2 (lines 96-102) now reads as one clean contract:
  `public static ProcessingResult<Boolean> captureDirectWrite(PrintStream targetStream,
  String text, boolean errorStream)` — self-logging, callers may ignore the result.
  The round-1 "void-equivalent / actually spec it as..." drafting artifact is gone.
  Consistent with `FileLoggingController.ACTIVE_CONTROLLER` volatile-static pattern
  (verified `FileLoggingController.java:25`).

### 5. `FileLoggingIntegrationTest` constructor call-site fix — RESOLVED

- `steps-core.md` `file-logging-config-surface` now lists
  `FileLoggingIntegrationTest.java` in `touches` (line 66) and `outputs` (line 69),
  with acceptance bullets requiring the three full-constructor call sites (~lines 104,
  298, 339 — verified: exactly three `new FileLoggingConfigurations(` full-ctor calls at
  those lines; line 35 is the no-arg ctor) to be updated in the SAME step, plus
  `cd core && mvn -q test-compile` as an explicit acceptance command (line 82) —
  closing the gap where `mvn -q compile` alone would pass while tests are broken.
  `tests-session-capture` still owns the behavioral capture assertions on the same file;
  sequential (not parallel) overlap is legal per the step schema.

### 6. Step ids canonical; docs ownership; env-var docker ownership — RESOLVED

- `steps-core.md` lines 3-10 declare its ids CANONICAL and name
  `docs-progress-capture` the SOLE owner of `TerminalProgress.md`/`FileLogging.md`.
- `docs-and-publication.md` uses only real ids throughout
  (`docs-progress-secondary`, `docs-capture-secondary`, `docs-arguments-env-vars`,
  `docker-env-template-sync`, `docker-env-session-vars`, `docker-images-sync`,
  `expl-expectations-verify`) with `depends_on` referencing actual step ids only —
  the round-1 placeholder ids (`impl-progress-line`, `impl-final-bar-direct`,
  `impl-session-capture`) and the fake
  `user-decision-on-docker-images-publication` dependency are gone; the docker-images
  repo decision is now modeled as `STATE: BLOCKED` (line 247-248).
- Docs `touches` are disjoint from the two steps-core-owned files by explicit ownership
  boundary (docs-and-publication.md lines 7-12); secondary pages defer to the canonical
  pages rather than re-specifying.
- New env vars have owned edits: `docker-env-session-vars` appends both
  `FILE_LOGGING_TERMINAL_*` vars to core `docker/java-21/core-env/debugging.env.example`
  with `depends_on: [file-logging-config-surface, docker-env-template-sync]`;
  `docker-images-sync` covers `java-21/core-env/debugging.env` in docker-images with
  `depends_on: [file-logging-config-surface, docker-env-session-vars]` (transitively
  covers `docker-env-template-sync`). Touches on `debugging.env.example` between
  `docker-env-template-sync` and `docker-env-session-vars` are sequential via
  `depends_on`, explicitly noted (line 213). Verified the target files exist
  (`docker/java-21/core-env/debugging.env.example`, `add-env/infr.env.example` with the
  stray `root@main-HP-Notebook` line at ~line 16 — confirmed present).
- Dependency graph in steps-core (lines 224-233) is acyclic; the claimed parallel pair
  `progress-full-width-line` ∥ `file-logging-config-surface` has disjoint touches.

### 7. Publication split progress-line vs session-capture — RESOLVED

- `docs-and-publication.md` lines 124-139 define an 8-commit split:
  `impl-progress` / `impl-capture-config` / `impl-capture-wiring` / `tests-progress` /
  `tests-capture` / `docs-progress` / `docs-capture` / `docker-config`.
- `steps-core.md` lines 12-17 carries a matching publication note splitting
  implementation commits by concern. Core version correctly unchanged; `dev` branch;
  push only after review; docker-images publication gated on user decision.

### 8. `SessionCapturePrintStream` auto-flush + `restoreConsole` edge — RESOLVED

- `terminal-session-capture.md` §2 (lines 109-114) specifies `super(stream, true)`
  autoFlush matching the existing wrapper convention (verified
  `new PrintStream(..., true)` at `ConsoleController.java:128`), plus
  `SessionCaptureOutputStream.flush()` flushing pending decoded text and the session
  writer.
- The `ConsoleController.restoreConsole` shutdown edge is documented at §3
  (lines 215-221): unconditional `System.setOut(ORIGINAL_OUT)` (verified
  `ConsoleController.java:160`) can restore an INACTIVE previous-run capture stream
  after a file-logging restart; output keeps working as pass-through, only late
  capture is lost. Documented as an accepted limitation — matches round-1's
  "acceptable, worth a documented limitation" assessment.

## Residual observations (non-blocking)

- The "manual smoke check on a real terminal" named in core-progress-line.md §1
  (line 113) is not carried into any step's `acceptance` list or the docs steps —
  it lives only in the design section. LOW: recommend the implementer fold it into
  `tests-progress-line`/docs verification notes, but the plan's intent is clear.
- `STATUS.md` contains a duplicated `## Review log` heading (lines 35 and 39) —
  cosmetic; this verdict is appended under the second occurrence.
- `docs-progress-capture.depends_on` omits `tests-progress-line` (depends on
  `progress-full-width-line` + `tests-session-capture`); test-only step, so docs
  correctness is not gated on it — acceptable.

## Open questions / unverified assumptions

- Immediate-wrap terminal behavior remains an accepted documented risk (per plan);
  no fleet data exists to quantify it — carried as plan-documented edge, not a blocker.
- Verbatim secret capture remains an open user-gate question (PLAN.md open question 1)
  — appropriately surfaced, not silently decided.

## Conclusion

All eight round-1 findings (ecosystem findings 1-4 + completeness findings F1-F5
subsumed by the same revision) are RESOLVED with accurate code references and
implementable contracts. The plan is sound for the ecosystem/code-correctness lens.
