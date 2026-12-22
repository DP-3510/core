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

=== CORE commands ===

Main
  [$ help]        outputs all available commands.
  [$ clear]       clears terminal.
  [$ gc]          invokes the garbage collector and reports freed heap.
  [$ start]       sets business activity of application to true.
  [$ stop]        sets business activity of application to false.
  [$ interrupt]   interrupts active terminal command processing.
  [$ terminate]   stops application.

Status
  [$ all-stats]   outputs all modules.
  [$ main-stats]  outputs main modules.
  [$ rtm-stats]   outputs live core runtime status.
  [$ dbg-stats]   outputs debugging modules.
  [$ ntw-stats]   outputs network modules.
  [$ vlt-stats]   outputs vault modules.
  [$ cli-stats]   outputs clients modules.
  [$ sec-stats]   outputs secrets status.
  [$ prf-stats]   toggles the live performance metrics row.
  [$ mod-stats]   shows all keys in the additional modules map.
  [$ exe-stats]   outputs execution metrics stats.
  [$ exe-status]  outputs live execution workload states.
  [$ term-stats]  outputs every effective TERMINAL_* configuration value.
  [$ log-sessions]  lists auditable root log-session directories.
  [$ log-audit]     interactively picks a log session and audits its log files.

Modules & secrets management
  [$ env]        lists environment variables visible to core.
  [$ env-var]    inspects one environment variable in detail.
  [$ env-edit]   edits a runtime environment variable value.
  [$ rb-tools]   rebuilds tools used by core and the application.
  [$ rb-modules] rebuilds core modules from environment.
  [$ ld-ntw-sec] loads network secrets from environment or Vault.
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

## 5. Environment inspection and rebuilds

```text
$ env
<all environment variables visible to core>

$ env-var
Environment variable inspector. Type [quit] to cancel.
Enter the environment variable name:
MAIN_MODULE_APP_NAME
...

$ env-edit
Environment variable editor. Type [quit] to cancel.
Enter the environment variable name:
DEBUGGING_MODULE_INFO_OUT_PUT
Current value:
DEBUGGING_MODULE_INFO_OUT_PUT = false
Enter the new environment variable value:
true
Environment variable [DEBUGGING_MODULE_INFO_OUT_PUT] was updated. Use [$ rb-modules] to rebuild modules.

$ rb-modules
Modules rebuild
  <per-module rebuild rows>

$ rb-tools
Core tools rebuild
  <tool rebuild rows>
```

`$ env-edit` only changes the runtime value; `$ rb-modules` rebuilds the config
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

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
