# CommandSetterModule

`io.github.dp3510.core.setters.CommandSetterModule` — registers the built-in terminal commands. It
implements `LxExecutableInt`: `execute()` resolves `ModuleManager.getTerminal()` and delegates to
`setBuildInCommands(LxTerminalInt)` (the `TerminalModule` constructor calls it automatically).

`setBuildInCommands` places the commands in three internal groups:

| Group | Commands |
|-------|----------|
| main | `$ help`, `$ clear`, `$ gc`, `$ start`, `$ stop`, `$ interrupt`, `$ terminate` |
| status | `$ all-stats`, `$ main-stats`, `$ rtm-stats`, `$ dbg-stats`, `$ ntw-stats`, `$ vlt-stats`, `$ cli-stats`, `$ sec-stats`, `$ prf-stats`, `$ mod-stats`, `$ log-sessions`, `$ log-audit`, `$ exe-stats`, `$ exe-status`, `$ term-stats` |
| modules & secrets management | `$ env`, `$ env-var`, `$ env-edit`, `$ rb-tools`, `$ rb-modules`, `$ ld-ntw-sec`, `$ rm-sec` |

`$ help` prints the same grouping. Layers above core replace `$ help` / `$ all-stats` and add
their own commands through the `TerminalModule` API — see [terminal](./).

The legacy `Command_Setter` spelling was removed in `2.0.0` — use `CommandSetterModule` (see
[migration](../../guides/migration.md)).

Command names, scope codes, and the full registry of every `$` command are owned by
[reference/conventions/command-naming.md](../../reference/conventions/command-naming.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
