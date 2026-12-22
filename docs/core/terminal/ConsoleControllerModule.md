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

Since `2.0.0-beta-01-SNAPSHOT` the gate also owns the interactive footer: up to two live rows — an
optional performance metrics row and the progress row — are composed above the `> ` input row into one
footer block that is erased and redrawn atomically with input, so neither row ever breaks typed input.
The metrics row lives in its own slot (`metricsLineColoredText`/`metricsLineActive`) under an
independent owner lease (`renderMetricsLine`/`commitMetricsLine`/`releaseMetricsLease`), so it can
appear and disappear independently of a progress session — see
[PerformanceMonitorModule](../performance/PerformanceMonitorModule.md). Both leases liveness-check their recorded owner through
the `interfaces/LxTerminalLeaseOwnerInt` contract (`isLeaseOwnerAlive()`): a provably dead owner has
its stale lease reclaimed automatically with a `WARNING`, so a dead renderer or monitor can never
wedge the footer. The block is recomposed on every change and each repaint — erase, footer rows,
and cursor restore — is emitted as one batched write; it is not a permanently fixed scroll-region
row. See [Terminal progress](TerminalProgress.md).

## Other API

- `setWaitingForCommand(boolean)` — prompt visibility, toggled by the `TerminalModule` loop;
- `restoreConsole()` — manual restore (also used by the shutdown hook); a manual restore removes the
  hook first, so it cannot restore the console a second time at JVM exit;
- `writeRawString(String)` — direct write used by the input editor (internal, lock-held);
- `fetchTerminalInputStream()`, `fetchInputPrompt()`, `fetchTerminalWidth()`.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
