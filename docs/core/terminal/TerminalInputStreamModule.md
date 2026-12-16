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
| `Enter` (`\n` or `\r`) | submit the line to the `Scanner` |
| arrow up / down | command history (100 entries, duplicates skipped) |

UTF-8 multi-byte input is decoded properly, and a `\r\n` pair submits only one line.

## Contract

`read()` blocks until a full line is submitted, then hands out the line's bytes (including the
`\n`). Because `Scanner` wraps it, `hasNextLine()` / `nextLine()` behave exactly as before —
one line per call, typed-ahead input queues up.

`Scanner(System.in)` is replaced only when the console controller installs; otherwise the
original scanner stays.

## Stop support

The raw source is wrapped in `InterruptibleInputStreamModule`, which polls `available()` under a lock
instead of blocking forever. `close()` ends only the reading session — the shared console input
stays open — wakes the pending `read()` so it returns `-1`, and `reopen()` re-arms the stream for
the next terminal start. This is what lets `TerminalModule.stop()` end the read loop deterministically.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
