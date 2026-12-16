# Terminal usage

## Asynchronous execution

Terminal commands run through `TerminalCommandControllerModule` on separate command threads. The input loop remains available while command output is being produced.

## Command types

- `LxCommandInt` — terminal command contract (`void processing()` plus the `execute()` bridge);
- `LxNonInteractiveCommandInt` — command that does not consume interactive input and may run while another command is active;
- `LxInterruptibleCommandInt` — command with a custom cooperative interruption hook;
- `LxCommandControllerInt` — replaceable command scheduling/controlling boundary.

## Interactive input

Input typed without `$` is routed to the active input-consuming command. When no input-consuming
command is active, input empty after trimming prints exactly `Input is empty.` and non-empty trimmed
input without `$` prints exactly `Input must start with [$] to invoke a terminal command.` Input beginning with `$` always takes
the terminal-command path through `TerminalModule.invokeCommand(...)`; an unknown name reports
`The terminal command [<normalized-name>] does not exist.` as a warning. Terminal history stores only
`$ ...` commands, not interactive input values.

## Interruption

```text
$ interrupt
```

Interrupts the active input-consuming/exclusive command thread and returns the terminal to command input. Java interruption is cooperative: command loops must check interruption or handle `InterruptedException`.

## Programmatic invocation

```java
terminal.invokeCommand("$ rtm-stats");
terminal.interruptActiveCommand();
```

`invokeCommand` is asynchronous and is the intended foundation for future REST/control-plane command invocation.

## Progress output

Core provides a reusable terminal progress module (`io.github.dp3510.core.tools.progress`) that renders a
strict fixed-width `NAME [bar] PCT% ETA DESC` line for long-running work. Two ready-made compositions cover the common
cases:

- `TerminalProgressRunnerModule` (`tools.progress`) for synchronous compositions: it starts a step-based session
  through `ModuleManager.getTerminalProgressController()`, runs an `LxProgressTaskInt`, and
  finalizes exactly once — interrupted work finalizes red as `INTERRUPTED`, failed work as `FAILED`,
  successful work as `COMPLETED`.
- `TerminalProgressCommandAdapter` (`terminal.tools`) for `$` commands: register the adapter itself as the
  command and `$ interrupt` produces the correct red interrupted final state without changing the
  interruption mechanics.

In enhanced terminal mode the recomposed console footer holds the `> ` input row, the live progress
row above it, and an optional performance metrics row above the progress row; pre-terminal bootstrap
frames are best-effort transient output; simple/non-TTY mode shows no live
frames — on completion the final bar is printed directly to standard output as a single colored line
while the `ProcessingResult` message carries only the stats. File logs always strip ANSI colors, and when
file logging is enabled the session mirror records console output and submitted input — see
[core/logging/FileLogging.md](../core/logging/FileLogging.md) and
[core/terminal/TerminalProgress.md](../core/terminal/TerminalProgress.md) for the authoritative capture
contract and the full progress contract, renderer selection, state model, and limitations. Legacy
commands gain no progress automatically.

The metrics row is toggled by `$ prf-stats`: in enhanced mode the command
starts or stops a `PerformanceMonitorModule` that refreshes the row once per second, and in simple/non-TTY
mode it prints a one-shot `Output.printSection` performance snapshot instead — see
[core/performance/PerformanceMonitorModule.md](../core/performance/PerformanceMonitorModule.md).

## Output isolation

`Output.printSection` and `Output.print` use the synchronized console boundary shared with operational logs. One formatted output block cannot be interrupted in the middle by a log line.

The raw-mode console stream that protects typed input is platform-dependent; simple mode does not
provide the same input redraw isolation. See [platform support](platform-support.md).
**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
