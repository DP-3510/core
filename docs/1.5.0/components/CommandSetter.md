# CommandSetter

`io.github.dp3510.core.setters.CommandSetter` — registers the built-in terminal commands on a fresh `Terminal`
(constructor of `Terminal` calls it automatically). The legacy `Command_Setter` spelling remains
available as a compatibility subclass. Since 1.3.0 registration is grouped:

| Group method | Commands |
|--------------|----------|
| `setMainCommands` | `$ help`, `$ clear`, `$ start`, `$ stop`, `$ interrupt`, `$ terminate` |
| `setStatusCommands` | `$ all-stats`, `$ main-stats`/`$ stats`, `$ runtime-stats`/`$ run-stats`, `$ debugging-stats`/`$ dbg-stats`, `$ network-stats`/`$ ntw-stats`, `$ vault-stats`/`$ vlt-stats`, `$ clients-stats`/`$ clnts-stats`/`$ clnt-stats`, `$ all-secrets-stats`/`$ secrets-stats`/`$ src-stats` |
| `setConfigurationsAndSecretsManagmentCommands` | `$ edit-env`/`$ edit-env-var`, `$ rebuild-tools`, `$ rebuild-conf`, `$ add-modules-stats`, `$ load-ntw-secrets`, `$ remove-secrets` |

`$ help` prints the same grouping. Layers above core replace `$ help` / `$ all-stats` and add
their own commands through the `Terminal` API — see [terminal](../terminal/).
