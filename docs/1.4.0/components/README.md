# Components

Class-by-class reference for core 1.3.0.

| Component | Package | Role |
|-----------|---------|------|
| [CoreStarter](CoreStarter.md) | `core.main` | The single entry point — runs the bootstrap, sets the app version |
| [ModuleManager](ModuleManager.md) | `core.main` | Static registry holding every built module + app version |
| [Configurations](Configurations.md) | `core.configs` | The five immutable configuration POJOs |
| [ModuleBuilderController](ModuleBuilderController.md) | `core.builders` | Orchestrates configuration and client builders |
| [HTTP clients](HttpClients.md) | `core.builders.clients` | The three `HttpClient` builders |
| [DataLoadController](DataLoadController.md) | `core.loaders` | Orchestrates secret loading |
| [SecretManager](SecretManager.md) | `core.secrets` | In-memory `char[]` secret store |
| [VaultServerAddapter](VaultServerAddapter.md) | `core.tools.adapters` | HTTP client for Vault KV v2 |
| [SslSetter](SslSetter.md) | `core.setters` | Spring `@Configuration` applying SSL to Tomcat |
| [ProcessingResult](ProcessingResult.md) | `core.tools.debugging` | Result wrapper and logger |
| [Parse](Parse.md) | `core.tools` | Env string -> typed value with validation |
| [Output](Output.md) | `core.tools` | Human-readable variable and section formatter |
| [CallerUtil](CallerUtil.md) | `core.tools.debugging` | Stack-trace helper (see known-issues.md) |
| [HttpRequestSender](HttpRequestSender.md) | `core.tools.other` | Retrying HTTP sender with timeouts |
| [Command_Setter](Command_Setter.md) | `core.setters` | Registers the built-in terminal commands |
| [ConsoleController](ConsoleController.md) | `core.terminal.tools` | Console stream gate (new in 1.3.0) |
| [TerminalInputStream](TerminalInputStream.md) | `core.terminal.tools` | Raw-mode line editor (new in 1.3.0) |
| [Terminal](../terminal/) | `core.terminal` | Interactive CLI — documented separately |

## How they fit together

```
CoreStarter ──► ModuleBuilderController ──► *ConfigurationsBuilder ──► Parse
                     │                              │
                     │                              └──► ModuleManager.set*Configurations()
                     └──► *HttpClientBuilder ──────► ModuleManager.set*HttpClient()

CoreStarter ──► DataLoadController ──► *SecretsLoader ──► SecretManager
                                          │
                                          └──► VaultServerAddapter (when VAULT_USE=true)

Terminal.start() ──► ConsoleController ──► System.out/System.err gate
       │                       └──► TerminalInputStream ──► ModuleManager.getScanner()
       └──► terminal-thread ──► Command_Setter registered commands
```
