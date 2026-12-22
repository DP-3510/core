# TerminalInputStreamModule

`io.github.dp3510.core.terminal.tools.TerminalInputStreamModule` — the raw-mode line editor, new in 1.3.0. An
`InputStream` that owns `System.in` and feeds the standard `Scanner` placed in
`ModuleManager`, so every existing interactive command keeps working unchanged.

## Editing

| Key | Action |
|-----|--------|
| printable chars | insert at cursor, echo |
| `Backspace` / `Delete` | remove before / at cursor |
| arrows left / right | move cursor |
| `Home` / `End`, `Ctrl+A` / `Ctrl+E` | jump to line start / end |
| `Ctrl+U` | clear from line start to cursor |
| `Ctrl+C` | clear the line (signal handling stays with the TTY) |
| `Tab` | complete the token under the cursor — command names at command position, declared arg flags and meta-flag tokens after a resolvable command name; ambiguous matches list candidates above the input row |
| `Enter` (`\n` or `\r`) | submit the line to the `Scanner` — a buffer ending in `\` defers the submit and continues on the next line under the same prompt |
| arrow up / down | command history (`TERMINAL_HISTORY_MAX_SIZE`, default 100; logical lines stored as typed — bare names, `$` aliases and chains — skipping consecutive duplicates, interactive-command answers and approval answers) |

UTF-8 multi-byte input is decoded properly (split sequences across reads are tolerated within
`TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS`, default 100 ms), and a `\r\n` pair submits only one line.

## Contract

`read()` blocks until a full line is submitted, then hands out the line's bytes (including the
`\n`). Because `Scanner` wraps it, `hasNextLine()` / `nextLine()` behave exactly as before —
one line per call, typed-ahead input queues up.

`Scanner(System.in)` is replaced only when the console controller installs; otherwise the
original scanner stays.

## Footer composition

Every repaint composes the live region in one fixed order — metrics row, progress rows
(root→leaf), TAB-completion rows, then the `> ` input row — anchored at the bottom of the screen
with scrollback above it. The erase geometry counts every drawn row, including input rows wrapped
by the terminal width, so scrollback is never corrupted. This ordering is a codified invariant
verified by byte-level tests (`ConsoleFooterHierarchyTest`). `refreshTerminalWidth()` re-probes
`stty size` on demand — there is no SIGWINCH hook, so call it after a detected resize or on a
timer to keep erase geometry and footer validation correct.

## Stop support

The raw source is wrapped in `InterruptibleInputStreamModule`, which polls `available()` under a lock
instead of blocking forever. `close()` ends only the reading session — the shared console input
stays open — wakes the pending `read()` so it returns `-1`, and `reopen()` re-arms the stream for
the next terminal start. This is what lets `TerminalModule.stop()` end the read loop deterministically.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
