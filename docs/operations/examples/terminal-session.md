# Example — terminal commands walkthrough

A guided operator session against a running core-based application. Every
command name below is verified against the `placeCommand` registrations in
`setters/CommandSetterModule.java` (`setMainCommands`, `setStatusCommands`,
`setModulesAndSecretsManagementCommands`); command implementations live under
`terminal/available_commands/`. Command mechanics — async dispatch, `$ interrupt`,
programmatic `invokeCommand` — are covered in [Terminal usage](../terminal.md).

Prerequisites: the application is running with the terminal started
(`CoreBootstrapModule...startTerminal(true)` or `ModuleManager.initTerminal()` +
`ModuleManager.getTerminal().start()`). The `$ log-*` commands additionally need
`FILE_LOGGING_ENABLED=true` and `FILE_LOGGING_BASE_DIRECTORY` set — see
[Getting started §9](../../guides/getting-started.md#9-enable-file-logging).

Captured output below is abbreviated and illustrative; section titles and
message texts match the command implementations.

## 1. Discover commands — `$ help`

```text
$ help

=== Commands ===

Main
  [$ help]        outputs all available commands.
  [$ clear]       clears terminal.
  [$ gc]          invokes the garbage collector and reports freed heap.
  [$ start]       sets business activity of application to true.
  [$ stop]        sets business activity of application to false.
  [$ interrupt]   interrupts active terminal command processing.
  [$ terminate]   stops application.

Statistics            (every *-stats command from every layer, one table)
  | Command         | Description                              | Layer |
  | [$ all-stats]   | outputs stats for all modules            | core  |
  | [$ main-stats]  | outputs main module stats                | core  |
  | [$ gpu-stats]   | outputs gpu-sdk runtime stats             | gpu-sdk |   <- when gpu-sdk is started
  | [$ ui-stats]    | outputs ui-sdk stats                      | ui-sdk |   <- when ui-sdk is started
  | [$ lab-stats]   | outputs lab stats                         | ui-component-lab | <- app-registered
  ... every other *-stats command lands here too, with its own Layer

Status
  [$ exe-status]     outputs live execution workload states.
  [$ log-sessions]   lists auditable root log-session directories.
  [$ log-audit]      interactively picks a log session and audits its log files.

Modules & secrets management
  [$ var]        lists variables visible to core.
  [$ var-get]    inspects one variable in detail.
  [$ var-set]   sets a variable value in the runtime register, creating it when missing.
  [$ var-sync]  persists runtime-edited variables back to the file layers.
  [$ rb-tools]   rebuilds tools used by core and the application.
  [$ rb-modules] rebuilds core modules from variables.
  [$ ld-ntw-sec] loads network secrets from variables or Vault.
  [$ rm-sec]     removes secrets from the secret manager.
```

Upper layers can add their own commands with
`terminal.placeCommand("$ kebab-name", command)` — see
[consumer bootstrap integration](../../guides/examples/consumer-bootstrap.md#5-register-terminal-commands).

## 2. Inspect runtime state — status commands

Status commands print strict `Output.printSection`/`printTable` blocks with
`[MODULE] => [STATUS]` rows (green loaded/active, red fallback/failed/missing,
yellow disabled/inactive/skipped).

```text
$ rtm-stats
Core runtime status
  LIFECYCLE          => STARTED
  APP_VERSION        => 1.0.0
  ...

$ main-stats
$ dbg-stats
$ ntw-stats
$ cli-stats
$ vlt-stats
$ sec-stats
```

Module and engine inspection:

```text
$ mod-stats        additional (string-keyed) module keys and typed modules
$ exe-stats        execution metrics totals + metrics series table
$ exe-status       live execution workload/task states
$ all-stats        every status section in one pass
```

`$ prf-stats` is a toggle, not a report: in enhanced terminal mode it starts or
stops the `PerformanceMonitorModule` footer row; in simple/non-TTY mode it prints
a one-shot performance snapshot — see
[core/terminal/TerminalProgress.md](../../core/terminal/TerminalProgress.md) and
[guides/performance-tuning.md](../../guides/performance-tuning.md).

## 3. Business activity and process control

```text
$ start
Business activity
  APPLICATION => ACTIVE

$ stop
Business activity
  APPLICATION => INACTIVE
```

`$ start`/`$ stop` flip `IS_APP_ACTIVE` through `LxAppActivityInt`
(`AppActivityControllerModule` watchdog propagates the flag to the execution
engine's cancellation token). `$ gc` prints a `Garbage collection` section with
freed-heap stats; `$ clear` clears the terminal; `$ terminate` stops the
application; `$ interrupt` interrupts the active command thread — details in
[Terminal usage](../terminal.md).

## 4. Audit log sessions — `$ log-sessions` / `$ log-audit`

`$ log-sessions` scans `FILE_LOGGING_BASE_DIRECTORY` for auditable run-session
folders and prints a table (`NAME`, `STARTED`, `SESSIONS`, `ACTIVE`, `FILES`,
`SIZE`):

```text
$ log-sessions
Log sessions
  NAME                          STARTED              SESSIONS  ACTIVE  FILES  SIZE
  my-app-2026.12.16-093000      2026-12-16 09:30:00  1         yes     14     182 KiB
```

With no sessions (or file logging disabled) it prints
`No auditable log sessions found in [<base directory>].` instead.

`$ log-audit` is interactive: with a single session it auto-selects; with
several it shows a numbered picker, then a date-session picker, then a log-file
multi-select:

```text
$ log-audit
Log audit
  Auditing session [my-app-2026.12.16-093000].
...
Log audit — my-app-2026.12.16-093000/2026.12.16-01
  <selected log file contents>
```

Typing `quit` (or EOF) at any picker aborts with `Log audit aborted by the user.`

## 5. Variables inspection and rebuilds

```text
$ var
<all variables visible to core>

$ var-get
Variable inspector. Type [quit] to cancel.
Enter the variable name:
MAIN_MODULE_APP_NAME
...

$ var-set
Variable editor. Type [quit] to cancel.
Enter the variable name:
DEBUGGING_MODULE_INFO_OUT_PUT
Current value:
DEBUGGING_MODULE_INFO_OUT_PUT = false
Enter the new variable value:
true
Variable [DEBUGGING_MODULE_INFO_OUT_PUT] was updated. Use [$ rb-modules] to rebuild modules.

$ rb-modules
Modules rebuild
  <per-module rebuild rows>

$ rb-tools
Core tools rebuild
  <tool rebuild rows>
```

`$ var-set` changes the runtime register only (RAM — it never writes a
file or the OS environment); `$ var-sync` is the explicit gesture that
persists runtime-edited keys into the app's file layers (spec-claimed
keys → the owning spec's overlay, unclaimed → `configs/runtime.conf`).
`$ rb-modules` rebuilds the config
modules that consume it (the `ModuleBuilderControllerModule` add-or-refresh
path). `$ ld-ntw-sec` and `$ rm-sec` manage the secret store — see
[secrets management](../../core/secrets-management.md).

## 6. Input rules worth remembering

- Bare names work: `help` and `$ help` resolve identically (one leading `$` is a
  cosmetic sigil); command names normalize to lowercase kebab keys. Input that is
  not a command and not consumed by an active interactive command prints
  `Input must start with a registered command name.` (empty trimmed input prints
  `Input is empty.`); a mid-chain segment whose command is unregistered fails with
  `chain segment [i/n] <name> failed: command is not registered.` — see
  [Terminal usage](../terminal.md).
- Lines may chain with `&&` (run next only on success) and `&&*` (run regardless);
  `-y` auto-approves supplied arguments, `--help` prints command docs,
  `--opt` prints a short argument summary and `--change-args` re-prompts
  argument approval. (The
  `The terminal command [<name>] does not exist.` warning only appears on the
  programmatic `invokeCommand` path.)
- Commands run on separate command threads; `$ interrupt` is cooperative —
  see [Terminal usage](../terminal.md#interruption).

## Related

- [Terminal usage](../terminal.md) — async execution, command types,
  interruption, progress output
- [core/terminal/](../../core/terminal/) — `CommandSetterModule`,
  `TerminalProgress`, console internals
- [Getting started §10](../../guides/getting-started.md#10-inspect-the-runtime) —
  the quick command reference
- [Logging and file-log audit](../../guides/logging-and-diagnostics.md) —
  where the audited sessions come from

---

**Last verified:** 2.1.0-SNAPSHOT — 2026-12-31
