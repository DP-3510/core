# Review — step 1 re-review: err-stream footer wrapping fix

- Step: 1 (`fix/preterminal-footer-protocol` implementation, post-round-1 correction)
- Stage: independent re-review, round 2
- Date: 2026-12-12
- Reviewer: independent reviewer subagent
- Scope of this round: uncommitted changes only —
  `core/src/main/java/io/github/dp3510/core/tools/progress/TransientProgressFooterController.java`,
  `core/src/test/java/io/github/dp3510/core/tools/progress/TransientProgressFooterControllerTest.java`,
  `docs/1.5.0/components/TerminalProgress.md` (3 files, +159/-39). All other step-1
  files were approved in round 1 (`reviews/step1-review.md`) and are unchanged.

## Verdict: APPROVED

## Evidence inspected

- `git status` / `git diff` of the working tree on `dev` (only the 3 files above
  modified; no commits made by me).
- Full re-read of `TransientProgressFooterController.java` (432 lines) after the
  change, plus the diff of both other files.
- Verified the motivating defect is real: `ConsoleLogSink.java:13-14` sends
  `errorStream=true` logs to `System.err.println`, and `ProcessingResult` routes
  ERROR/EXCEPTION/SECURITY through that path — so round-1 observation 1 was a
  genuine corruption vector, now closed.
- Verification I produced myself:
  `mvn -B -ntp -f core/pom.xml clean verify` -> **BUILD SUCCESS**,
  `Tests run: 269, Failures: 0, Errors: 0, Skipped: 0`
  (matches the implementer's claim; +2 tests vs round-1's 267).

## Requested verification points

1. **err writes erase+redraw identically to out writes** — SATISFIED.
   `FooterAwareOutputStream` now carries a `TARGET_STREAM`; both the out and err
   wrappers funnel into the same `writeAppChunk(PrintStream targetStream, ...)`,
   which runs entirely under the single `WRITE_LOCK` and mutates the shared
   `footerVisible` / `cursorAtLineStart` / `footerBody` state. Erase
   (`\r\u001B[K`), app bytes, and the post-newline `\r<body>\r` redraw are all
   written to `targetStream` — correct, because both streams share one physical
   terminal cursor and all interleaving is serialized on `WRITE_LOCK`. Frames
   still bypass both wrappers via `writeRaw(ORIGINAL_STREAM, ...)`.
2. **commit() restores both streams, no double-wrap, install guard intact** —
   SATISFIED. `restoreInstalledStreams()` clears `INSTALLED_WRAPPER` only when it
   equals this session's wrapper, restores `System.out` only when it still equals
   `wrappedStream`, and symmetrically restores `System.err` only when it still
   equals `wrappedErrStream` (no clobber of a foreign stream). The err
   `FooterAwareOutputStream` wraps `originalErrStream` directly — never the out
   wrapper — so no wrapper-of-wrapper. `INSTALLED_WRAPPER` is still set under
   `INSTALL_LOCK` and still rejects a second session while live.
3. **Layout contract unchanged** — SATISFIED. Frame rendering, mid-line `\n`
   guard, and commit-time partial-line termination are byte-identical to round 1,
   only re-parameterized by `targetStream`. Interactive path untouched.
4. **Format `[bar] NN%`, final-line coloring** — unchanged by this diff; round-1
   approval stands.
5. **`mvn clean verify` green** — SATISFIED (evidence above, produced by me).
6. **DP-3510 style** — SATISFIED. Section comments kept, `ProcessingResult<T>`
   everywhere, validators unchanged, no lambdas/streams/`var`, 4-space LF.
   New tests follow the established test idioms; `System.err` is saved/restored
   in `finally` blocks alongside `System.out`.

## Scrutiny notes

- **Mixed-stream partial lines**: shared cursor state is the correct model —
  `out.print("partial")` followed by `err.println("done")` yields one physical
  line `partialdone`, proven by `testOutAndErrStreamsShareOneCursorState`.
- **Injected-stream sessions**: when `ORIGINAL_STREAM != System.out`,
  `wrapsConsoleOut` is false so neither global stream is replaced and
  `INSTALLED_WRAPPER` stays null — deliberate per the code comment ("global
  streams are only replaced when the session owns the real console output
  stream") and unreachable in production (`PreTerminalProgressRenderer` always
  passes `System.out`). `System.setErr` is correctly nested inside the
  `wrapsConsoleOut` branch: err is only globally wrapped when out is.
- **Null-safety**: `originalErrStream` defaults to `System.err` inside
  `ensureInstalled` before any wrapper is built; `restoreInstalledStreams` is
  only reachable after `wrapperInstalled`, so both streams are non-null there.
- **Test coverage of the fix**: three new/extended tests cover err erase+redraw,
  shared cursor state across streams, and out+err wrap/restore on commit —
  exactly the defect surface.

## Non-blocking observations

1. `fetchRawErrStream()` / `fetchWrappedErrStream()` are test-only API surface
   (no production callers); consistent with the existing test-only getters, so
   no action needed.
2. The dead `throws IOException` on `writeRawBytes` noted in round 1 remains —
   still a trivial nit, unchanged by this diff.
3. `docs/1.5.0/components/TerminalProgress.md` was updated in this diff to state
   err IS wrapped and to document the bypass-limitation accurately; the
   round-1 follow-up is discharged. Note the doc change is currently
   uncommitted together with the code fix.

## Follow-up

No further review pass required for step 1. The uncommitted fix (controller +
tests + doc bullets) is approved as-is; it should be committed/pushed together
with or as a follow-up to the already-published step-3 commits per the
orchestrator's publication plan.
