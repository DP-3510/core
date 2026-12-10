# Terminal usage

## Asynchronous execution

Terminal commands run through `TerminalCommandController` on separate command threads. The input loop remains available while command output is being produced.

## Command types

- `LxCommandInt` — legacy/general command contract;
- `LxNonInteractiveCommandInt` — command that does not consume interactive input and may run while another command is active;
- `LxInterruptibleCommandInt` — command with a custom cooperative interruption hook;
- `LxCommandControllerInt` — replaceable command scheduling/controlling boundary.

## Interactive input

Input typed without `$` is routed to the active input-consuming command. When no input-consuming
command is active, input empty after trimming prints exactly `Input is empty.` and non-empty trimmed
input without `$` prints exactly `Input must start with [$] to invoke a terminal command.` Input beginning with `$` always takes
the terminal-command path through `Terminal.invokeCommand(...)`; an unknown name reports
`The terminal command [<normalized-name>] does not exist.` as a warning. Terminal history stores only
`$ ...` commands, not interactive input values.

## Interruption

```text
$ interrupt
```

Interrupts the active input-consuming/exclusive command thread and returns the terminal to command input. Java interruption is cooperative: command loops must check interruption or handle `InterruptedException`.

## Programmatic invocation

```java
terminal.invokeCommand("$ runtime-stats");
terminal.interruptActiveCommand();
```

`invokeCommand` is asynchronous and is the intended foundation for future REST/control-plane command invocation.

## Output isolation

`Output.printSection` and `Output.print` use the synchronized console boundary shared with operational logs. One formatted output block cannot be interrupted in the middle by a log line.

The raw-mode console stream that protects typed input is platform-dependent; simple mode does not
provide the same input redraw isolation. See [platform support](../platform-support.md).
