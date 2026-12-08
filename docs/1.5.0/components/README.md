# Components

Class-by-class reference for core 1.4.5.

| Component | Package | Role |
|-----------|---------|------|
| [CoreBootstrap](CoreBootstrap.md) | `core.main` | Preferred upper-layer bootstrap facade |
| [CoreStarter](CoreStarter.md) | `core.main` | Low-level bootstrap entry point — runs the bootstrap, sets the app version |
| [ModuleManager](ModuleManager.md) | `core.main` | Static registry holding every built module + app version |
| [CoreRuntimeStatus](CoreRuntimeStatus.md) | `core.main` | Immutable live runtime snapshot for diagnostics and service reports |
| [Configurations](Configurations.md) | `core.configs` | The five immutable configuration POJOs |
| [ModuleBuilderController](ModuleBuilderController.md) | `core.builders` | Orchestrates configuration and client builders |
| [HTTP clients](HttpClients.md) | `core.builders.clients` | The three `HttpClient` builders |
| [DataLoadController](DataLoadController.md) | `core.loaders` | Orchestrates secret loading |
| [SecretManager](SecretManager.md) | `core.secrets` | In-memory `char[]` secret store |
| [VaultServerAdapter](VaultServerAdapter.md) | `core.tools.adapters` | HTTP client for Vault KV v2 |
| [SslSetter](SslSetter.md) | `core.setters` | Spring `@Configuration` applying SSL to Tomcat |
| [ProcessingResult](ProcessingResult.md) | `core.tools.debugging` | Result wrapper and logger |
| [LogOutput](LogOutput.md) | `core.tools.debugging` | Synchronized replaceable log output boundary |
| [File logging](FileLogging.md) | `core.tools.debugging` | Run-specific persistent file logging, recovery, and lifecycle (since 1.5.0) |
| [ExceptionDiagnostics](ExceptionDiagnostics.md) | `core.tools.debugging` | Compact root-cause exception diagnostics (since 1.5.0) |
| [Parse](Parse.md) | `core.tools` | Env string -> typed value with validation |
| [Environment](Environment.md) | `core.tools` | Injectable immutable configuration source |
| [Sensitive](Sensitive.md) | `core.tools.security` | Output redaction marker for secret-bearing fields |
| [ShutdownController](ShutdownController.md) | `core.lifecycle` | Replaceable process-shutdown boundary |
| [CoreLifecycleStatus](CoreLifecycleStatus.md) | `core.lifecycle` | Immutable lifecycle state snapshot |
| [Output](Output.md) | `core.tools` | Human-readable variable and section formatter |
| [CallerUtil](CallerUtil.md) | `core.tools.debugging` | Caller and stack-frame location helper |
| [HttpRequestSender](HttpRequestSender.md) | `core.tools.other` | Retrying HTTP sender with timeouts |
| [CommandSetter](CommandSetter.md) | `core.setters` | Registers the built-in terminal commands |
| [ConsoleController](ConsoleController.md) | `core.terminal.tools` | Console stream gate (new in 1.3.0) |
| [TerminalInputStream](TerminalInputStream.md) | `core.terminal.tools` | Raw-mode line editor (new in 1.3.0) |
| [Terminal](../terminal/) | `core.terminal` | Interactive CLI, `TerminalCommandController`, and command input routing — documented separately |

## How they fit together

```
CoreStarter ──► ModuleBuilderController ──► *ConfigurationsBuilder ──► Environment/Parse
                     │                              │
                     │                              └──► ModuleManager.set*Configurations()
                     └──► *HttpClientBuilder ──────► ModuleManager.set*HttpClient()

CoreStarter ──► DataLoadController ──► *SecretsLoader ──► SecretManager
                                          │
                                          └──► VaultServerAdapter (when VAULT_USE=true)

Terminal.start() ──► ConsoleController ──► System.out/System.err gate
       │                       └──► TerminalInputStream ──► terminal input loop
       └──► terminal-thread ──► TerminalCommandController ──► command threads
                                      └──► CommandInputStream ──► ModuleManager.getScanner()
```
