# CommandSetter

`io.github.dp3510.core.setters.CommandSetter` — registers the built-in terminal commands on a fresh `Terminal`
(constructor of `Terminal` calls it automatically). The legacy `Command_Setter` spelling remains
available as a compatibility subclass. Since 1.3.0 registration is grouped:

| Group method | Commands |
|--------------|----------|
| `setMainCommands` | `$ help`, `$ clear`, `$ gc`, `$ start`, `$ stop`, `$ interrupt`, `$ terminate` |
| `setStatusCommands` | `$ all-stats`, `$ main-stats`, `$ runtime-stats`, `$ debugging-stats`, `$ network-stats`, `$ vault-stats`, `$ clients-stats`, `$ secrets-stats`, `$ perf-stats` |
| `setConfigurationsAndSecretsManagmentCommands` | `$ edit-env-var`, `$ rebuild-tools`, `$ rebuild-config`, `$ modules-stats`, `$ load-network-secrets`, `$ remove-secrets` |

`$ help` prints the same grouping. Layers above core replace `$ help` / `$ all-stats` and add
their own commands through the `Terminal` API — see [terminal](../terminal/).
