# Components

Class-by-class reference for core `1.5.1-beta-01-SNAPSHOT`.

| Component | Package | Role |
|-----------|---------|------|
| [CoreBootstrap](CoreBootstrap.md) | `io.github.dp3510.core.main` | Preferred upper-layer bootstrap facade |
| [CoreStarter](CoreStarter.md) | `io.github.dp3510.core.main` | Low-level bootstrap entry point — runs the bootstrap, sets the app version |
| [ModuleManager](ModuleManager.md) | `io.github.dp3510.core.main` | Static registry holding every built module + app version |
| [CoreRuntimeStatus](CoreRuntimeStatus.md) | `io.github.dp3510.core.main` | Immutable live runtime snapshot for diagnostics and service reports |
| [Configurations](Configurations.md) | `io.github.dp3510.core.configs` | The seven configuration objects, including file-logging and performance configuration |
| [ModuleBuilderController](ModuleBuilderController.md) | `io.github.dp3510.core.builders` | Orchestrates configuration and client builders |
| [HTTP clients](HttpClients.md) | `io.github.dp3510.core.builders.clients` | The three `HttpClient` builders |
| [DataLoadController](DataLoadController.md) | `io.github.dp3510.core.loaders` | Orchestrates secret loading |
| [SecretManager](SecretManager.md) | `io.github.dp3510.core.secrets` | In-memory `char[]` secret store |
| [VaultServerAdapter](VaultServerAdapter.md) | `io.github.dp3510.core.tools.adapters` | HTTP client for Vault KV v2 |
| [SslSetter](SslSetter.md) | `io.github.dp3510.core.setters` | Spring `@Configuration` applying SSL to Tomcat |
| [ProcessingResult](ProcessingResult.md) | `io.github.dp3510.core.tools.debugging` | Result wrapper and logger |
| [LogOutput](LogOutput.md) | `io.github.dp3510.core.tools.debugging` | Synchronized replaceable log output boundary |
| [File logging](FileLogging.md) | `io.github.dp3510.core.tools.debugging` | Run-specific persistent file logging, recovery, and lifecycle (since 1.5.0) |
| [ExceptionDiagnostics](ExceptionDiagnostics.md) | `io.github.dp3510.core.tools.debugging` | Compact root-cause exception diagnostics (since 1.5.0) |
| [Parse](Parse.md) | `io.github.dp3510.core.tools` | Env string -> typed value with validation |
| [Environment](Environment.md) | `io.github.dp3510.core.tools` | Injectable immutable configuration source |
| [Sensitive](Sensitive.md) | `io.github.dp3510.core.tools.security` | Output redaction marker for secret-bearing fields |
| [ShutdownController](ShutdownController.md) | `io.github.dp3510.core.lifecycle` | Replaceable process-shutdown boundary |
| [CoreLifecycleStatus](CoreLifecycleStatus.md) | `io.github.dp3510.core.lifecycle` | Immutable lifecycle state snapshot |
| [Output](Output.md) | `io.github.dp3510.core.tools` | Human-readable variable and section formatter |
| [CallerUtil](CallerUtil.md) | `io.github.dp3510.core.tools.debugging` | Caller and stack-frame location helper |
| [HttpRequestSender](HttpRequestSender.md) | `io.github.dp3510.core.tools.other` | Retrying HTTP sender with timeouts |
| [CommandSetter](CommandSetter.md) | `io.github.dp3510.core.setters` | Registers the built-in terminal commands |
| [ConsoleController](ConsoleController.md) | `io.github.dp3510.core.terminal.tools` | Console stream gate (new in 1.3.0) |
| [TerminalInputStream](TerminalInputStream.md) | `io.github.dp3510.core.terminal.tools` | Raw-mode line editor (new in 1.3.0) |
| [Terminal progress](TerminalProgress.md) | `io.github.dp3510.core.tools.progress` | Reusable progress sessions, renderers, runner, and command adapter (since 1.5.1-beta) |
| [Performance monitor](PerformanceMonitor.md) | `io.github.dp3510.core.tools.performance` | Live JVM metrics snapshot, footer line builder, and 1-second refresh monitor (since 1.5.1-beta) |
| [Terminal](../terminal/) | `io.github.dp3510.core.terminal` | Interactive CLI, `TerminalCommandController`, and command input routing — documented separately |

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
