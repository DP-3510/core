# CommandSetter

`io.github.dp3510.core.setters.CommandSetter` — registers the built-in terminal commands on a fresh `Terminal`
(constructor of `Terminal` calls it automatically). The legacy `Command_Setter` spelling remains
available as a compatibility subclass. Since 1.3.0 registration is grouped:

| Group method | Commands |
|--------------|----------|
| `setMainCommands` | `$ help`, `$ clear`, `$ gc`, `$ start`, `$ stop`, `$ interrupt`, `$ terminate` |
| `setStatusCommands` | `$ all-stats`, `$ main-stats`, `$ rtm-stats`, `$ dbg-stats`, `$ ntw-stats`, `$ vlt-stats`, `$ cli-stats`, `$ sec-stats`, `$ allsec-stats`, `$ prf-stats`, `$ mod-stats`, `$ log-audit` |
| `setConfigurationsAndSecretsManagmentCommands` | `$ env`, `$ env-var`, `$ env-edit`, `$ rb-tools`, `$ rb-config`, `$ ld-ntw-sec`, `$ rm-sec` |

`$ help` prints the same grouping. Layers above core replace `$ help` / `$ all-stats` and add
their own commands through the `Terminal` API — see [terminal](../terminal/).
