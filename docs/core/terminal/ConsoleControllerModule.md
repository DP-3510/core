# ConsoleControllerModule

`io.github.dp3510.core.terminal.tools.ConsoleControllerModule` — the console stream gate, new in 1.3.0. One instance
is created by `TerminalModule.start()`.

## processing()

Installs the isolated console — only with an interactive TTY (`System.console() != null`):

1. saves the current TTY mode (`stty -g`) and switches to `stty -icanon -echo`
   (line editing moves into `TerminalInputStreamModule`; `Ctrl+C` etc. stay active);
2. reads the terminal width (`stty size`; the controller's own fallback stays `80` columns when no
   TTY width can be read — progress-bar layout uses separate env-overridable
   `TERMINAL_PROGRESS_*` width defaults, see [Terminal progress](TerminalProgress.md));
3. redirects `System.out` and `System.err` through the gate;
4. registers a shutdown hook restoring the TTY mode and the original streams.

Without a TTY (tests, CI, piped input) it returns a `WARNING` result and nothing is installed —
the terminal keeps working in simple mode exactly like before 1.3.0.

## The gate

Every output chunk (a log line, command output) goes through `writeChunk(...)` under one lock:

1. erase the input line currently on screen (`\r`, cursor up, `\u001B[J`);
2. write the output to the original stream;
3. if the chunk ended with a newline, redraw the prompt + everything typed so far below it.

Output without a trailing newline is left as-is on screen; the next typed
character first drops to a fresh line, so nothing is ever lost.

Since `2.0.0` the gate also owns the interactive footer: a fixed-order live region
anchored at the bottom of the screen, erased and redrawn atomically with input, so neither row ever
breaks typed input. Top to bottom the region holds the optional performance metrics row, the progress
rows (a `TerminalFooterBlock` renders N rows root→leaf; a single line is a one-row block), the
transient TAB-completion rows, and the `> ` input row — the invariant **metrics → progress →
completion → input** is composed by `TerminalInputStreamModule`'s single redraw path and verified by
byte-level ordering tests (`ConsoleFooterHierarchyTest`). Scrollback — log lines, committed final
bars, submitted commands — always stays above the region; the erase geometry counts every drawn row,
including input rows wrapped by the terminal width. The block is not a permanently fixed
scroll-region row.
The metrics row lives in its own slot (`metricsLineColoredText`/`metricsLineActive`) under an
independent owner lease (`renderMetricsLine`/`commitMetricsLine`/`releaseMetricsLease`), so it can
appear and disappear independently of a progress session — see
[PerformanceMonitorModule](../performance/PerformanceMonitorModule.md). Both leases liveness-check their recorded owner through
the `interfaces/LxTerminalLeaseOwnerInt` contract (`isLeaseOwnerAlive()`): a provably dead owner has
its stale lease reclaimed automatically with a `WARNING`, so a dead renderer or monitor can never
wedge the footer. See [Terminal progress](TerminalProgress.md).

## Other API

- `setWaitingForCommand(boolean)` — prompt visibility, toggled by the `TerminalModule` loop;
- `restoreConsole()` — manual restore (also used by the shutdown hook); a manual restore removes the
  hook first, so it cannot restore the console a second time at JVM exit;
- `writeRawString(String)` — direct write used by the input editor (internal, lock-held);
- `refreshTerminalWidth()` — on-demand `stty size` re-probe returning the new width as a
  `ProcessingResult<Integer>`; there is no SIGWINCH hook, so hosts that detect a resize (or poll on
  a timer) call it — a changed width repaints a drawn footer under the console lock so erase
  geometry stays correct. Also reachable as `TerminalInputStreamModule.refreshTerminalWidth()`.
  Core ships an opt-in built-in watcher (`TerminalWidthWatcherModule`, engaged by
  `TerminalModule.start()` when `TERMINAL_WIDTH_WATCH_ENABLED=true`) that polls the same probe on
  a bounded daemon thread and calls this hook on change — see
  [../../reference/configuration/variables/terminal/TERMINAL_WIDTH_WATCH_ENABLED.md](../../reference/configuration/variables/terminal/TERMINAL_WIDTH_WATCH_ENABLED.md);
- `fetchTerminalInputStream()`, `fetchInputPrompt()`, `fetchTerminalWidth()`.

**Last verified:** 2.0.0 — 2026-12-23
