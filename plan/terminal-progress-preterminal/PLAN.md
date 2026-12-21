# terminal-progress-preterminal — fix transient progress bar corrupting logs

## Task

On `dev` in `core`. The pre-terminal progress renderer draws transient
`\r<frame>\r` frames directly into `System.out` while bootstrap logs stream.
Because log writes do not know about the bar row, frames overwrite log text and
log text overwrites the bar — the mangled `#####…[MESSAGE] #####…] 23%>` lines
seen in `docker attach` output.

## Required behavior (user-approved)

1. **Pre-terminal** (console not yet interactive): the bar lives on the bottom
   line — the same line the future `>` prompt will use — and is updated in
   place. It must never corrupt or be corrupted by application log output.
2. **Interactive** (console streams installed): the `>` input stays on the
   lowest line; the bar stays exactly one line above it (existing footer
   protocol already does this — verify, do not regress).
3. **Format**: `<[#####....] 23%>` becomes `[#####....] 23%` (drop `<` `>`).
4. **Completion**: when each task finishes, one generic output line is printed
   through the normal log path (not the footer). On that line the filled `#`
   cells and the percent number are **green on success** and **red on
   failure/interruption**; empty `.` cells and brackets stay uncolored. No
   angle brackets.
5. File logging keeps plain-text milestone lines only (frames never hit the
   file sink — preserve this).

## Root cause

`PreTerminalProgressRenderer.render()` writes `\r + colored + padding + \r`
frames via `LogOutput.printCommandOutput`/`TARGET_STREAM.print` with no
coordination with application output. `LogOutput`'s console sink writes log
lines to the same `System.out`; nothing erases the bar before a log write or
redraws it after, so the two collide on the last terminal row.

## Design

Introduce a **pre-terminal footer controller** (working name
`TransientProgressFooterController`) that owns a single bottom-row footer slot
and wraps `System.out` for the lifetime of a live pre-terminal progress
session:

- On install: saves the current `System.out`, installs a `PrintStream` wrapper.
- The wrapper intercepts every app write (byte-level), tracks
  `cursorAtLineStart` (last byte `\n`, treating `\r` as column 0), and applies
  the footer protocol:
  - before an app write while the footer is visible: erase the footer row
    (`\r` + erase-to-end-of-line), then write the app bytes;
  - after a write that ends with `\n` while the footer is visible: redraw the
    footer on the new bottom row;
  - mid-line app writes: the footer is drawn only at line start; if a frame is
    requested while `cursorAtLineStart == false`, emit `\n` first so the bar
    always owns a dedicated bottom row.
- `render(coloredText, allocatedWidth)`: update stored footer text and draw or
  redraw in place; ends each frame at column 0 (`\r`) like today.
- `commit()`: erase the footer row, mark inactive, and restore `System.out` to
  the saved original so the later `ConsoleController` install wraps the real
  stream (no double-wrap).
- All wrapper state mutations and frame writes are serialized on one lock;
  the controller must expose the raw underlying stream so frames bypass the
  wrapper (same pattern as `ConsoleController.writeRawString`).
- Single active footer owner at a time (reuse the lease idea; simplest: the
  controller is a process-wide singleton in `ModuleManager` or a static holder
  — implementer picks the smallest correct wiring consistent with core style).

`PreTerminalProgressRenderer` then delegates `render`/`commitFinal` to this
controller instead of writing frames itself. `isLive()`/`consoleAttached`
semantics unchanged: no console → no wrapper, no frames.

`TerminalProgressLineBuilder`: change plain/colored formats to
`[<filled><empty>] <NN>%` and recompute `FIXED_VISIBLE_OVERHEAD` /
`allocatedVisibleWidth` so the visible width still fits `terminalWidth`
(including `WRAP_SAFETY_MARGIN`). Final-state coloring: filled cells +
percent number green on COMPLETED, red on INTERRUPTED/FAILED (empty cells and
brackets uncolored); live frames keep green cells + yellow percent, red on
unsuccessful. Update all affected tests
(`TerminalProgressLineBuilderTest`, renderer tests, controller/runner tests,
`CoreBootstrapProgress*` tests, `TerminalProgressModuleWiringTest`).

Interactive path (`InteractiveTerminalProgressRenderer` + `ConsoleController`)
needs no protocol change; it inherits the new line format automatically. Add
or adjust a test proving the footer stays one row above the input line.

## Steps

1. `fix/preterminal-footer-protocol` — implement
   `TransientProgressFooterController` (name may follow core conventions),
   wire `PreTerminalProgressRenderer` to it, format change in
   `TerminalProgressLineBuilder`, update/extend unit tests. Verify:
   `mvn -B -ntp -f core/pom.xml clean verify` (256-test baseline).
2. Independent review of step 1; fix loop until approved.
3. Docs: update `docs/1.5.0/components/TerminalProgress.md` (behavior +
   format), `CHANGELOG.md` entry under Unreleased. Commit(s) on `dev`, push
   `origin dev` at the end (user approved dev + push).

## Verification

- Unit tests for the wrapper protocol: footer erased before app write,
  redrawn after newline-terminated write, no draw mid-line, commit restores
  `System.out`, frames bypass wrapper, format has no `<>`.
- Full `clean verify` green.
- Manual smoke (if feasible): run a core consumer/example and observe the bar
  glued at the bottom line during bootstrap, then above `>` after terminal
  enable.

## Publication

Purpose branch `dev` (work type `fix`). Commit message style: short capitalized
sentence ending with a period. Push `origin dev` once at the end.
