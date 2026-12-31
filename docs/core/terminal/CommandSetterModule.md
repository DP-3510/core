# CommandSetterModule

`io.github.dp3510.core.setters.CommandSetterModule` — registers the built-in terminal commands. It
implements `LxExecutableInt`: `execute()` resolves `ModuleManager.getTerminal()` and delegates to
`setBuildInCommands(LxTerminalInt)` (the `TerminalModule` constructor calls it automatically).

`setBuildInCommands` places the commands in three internal groups:

| Group | Commands |
|-------|----------|
| main | `$ help`, `$ clear`, `$ gc`, `$ start`, `$ stop`, `$ interrupt`, `$ terminate` |
| status | `$ all-stats`, `$ main-stats`, `$ rtm-stats`, `$ dbg-stats`, `$ ntw-stats`, `$ vlt-stats`, `$ cli-stats`, `$ sec-stats`, `$ prf-stats`, `$ mod-stats`, `$ log-sessions`, `$ log-audit`, `$ log-retention`, `$ exe-stats`, `$ exe-status`, `$ term-stats` |
| modules & secrets management | `$ var`, `$ var-get`, `$ var-set`, `$ rb-tools`, `$ rb-modules`, `$ ld-ntw-sec`, `$ rm-sec` |

`$ help` does NOT print this registration grouping verbatim: it renders logical type sections —
every `*-stats` command (from any layer) is consolidated into one Statistics table with a `Layer`
column naming the command's source layer, and all other commands group under their declared docs
group. Layers above core replace `$ help` / `$ all-stats` and add
their own commands through the `TerminalModule` API — see [terminal](./).

The legacy `Command_Setter` spelling was removed in `2.0.0` — use `CommandSetterModule` (see
[migration](../../guides/migration.md)).

Command names, scope codes, and the full registry of every `$` command are owned by
[reference/conventions/command-naming.md](../../reference/conventions/command-naming.md).

**Last verified:** 2.1.0-SNAPSHOT — 2026-12-30
