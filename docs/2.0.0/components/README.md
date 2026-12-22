# Components

Class-by-class reference for core `2.0.0-beta-01-SNAPSHOT`.

| Component | Package | Role |
|-----------|---------|------|
| [CoreBootstrapModule](CoreBootstrapModule.md) | `io.github.dp3510.core.core` | Preferred upper-layer bootstrap facade |
| [CoreStarterModule](CoreStarterModule.md) | `io.github.dp3510.core.core` | Low-level bootstrap entry point — runs the bootstrap, sets the app version |
| [ModuleManager](ModuleManager.md) | `io.github.dp3510.core.core` | Static registry holding every built module + app version |
| [CoreRuntimeStatus](CoreRuntimeStatus.md) | `io.github.dp3510.core.core` | Immutable live runtime snapshot for diagnostics and service reports |
| [Modules](Modules.md) | `io.github.dp3510.core.modules` | The twelve configuration objects, including execution, file-logging and performance configuration |
| [ModuleBuilderControllerModule](ModuleBuilderControllerModule.md) | `io.github.dp3510.core.builders` | Orchestrates configuration and client builders |
| [HTTP clients](HttpClients.md) | `io.github.dp3510.core.builders.clients` | The three `HttpClient` builders |
| [DataLoadControllerModule](DataLoadControllerModule.md) | `io.github.dp3510.core.loaders` | Orchestrates secret loading |
| [SecretManagerModule](SecretManagerModule.md) | `io.github.dp3510.core.secrets` | In-memory `char[]` secret store |
| [VaultServerAdapterModule](VaultServerAdapterModule.md) | `io.github.dp3510.core.tools.adapters` | HTTP client for Vault KV v2 |
| [SslSetterModule](SslSetterModule.md) | `io.github.dp3510.core.setters` | Spring `@Configuration` applying SSL to Tomcat |
| [ProcessingResult](ProcessingResult.md) | `io.github.dp3510.core.tools.debugging` | Result wrapper and logger |
| [LogOutputModule](LogOutputModule.md) | `io.github.dp3510.core.tools.debugging` | Synchronized replaceable log output boundary |
| [File logging](FileLogging.md) | `io.github.dp3510.core.tools.debugging` | Run-specific persistent file logging, recovery, and lifecycle (since 1.5.0) |
| [Task logging](TaskLogging.md) | `io.github.dp3510.core.tools.debugging` | Per-task `<slug>.log` / `<slug>.perf.log` files under `tasks/` — markers, formats, engine emission (since 2.0.0-beta-01) |
| [ExceptionDiagnostics](ExceptionDiagnostics.md) | `io.github.dp3510.core.tools.debugging` | Compact root-cause exception diagnostics (since 1.5.0) |
| [Parse](Parse.md) | `io.github.dp3510.core.tools` | Env string -> typed value with validation |
| [EnvironmentModule](EnvironmentModule.md) | `io.github.dp3510.core.tools` | Injectable immutable configuration source |
| [Sensitive](Sensitive.md) | `io.github.dp3510.core.tools.security` | Output redaction marker for secret-bearing fields |
| [ShutdownControllerModule](ShutdownControllerModule.md) | `io.github.dp3510.core.lifecycle` | Replaceable process-shutdown boundary with survivable-mode suppression |
| [TerminalKeepAliveModule](TerminalKeepAliveModule.md) | `io.github.dp3510.core.lifecycle` | Single-flight non-daemon terminal keep-alive shared by failsafe and shutdown suppression |
| [CoreLifecycleStatus](CoreLifecycleStatus.md) | `io.github.dp3510.core.lifecycle` | Immutable lifecycle state snapshot |
| [Output](Output.md) | `io.github.dp3510.core.tools` | Human-readable variable and section formatter |
| [CallerUtil](CallerUtil.md) | `io.github.dp3510.core.tools.debugging` | Caller and stack-frame location helper |
| [NetworkRequestSenderModule](NetworkRequestSenderModule.md) | `io.github.dp3510.core.tools.network` | Fixed-root `LxNetworkClientInt` — retrying HTTP egress with stage-classified errors |
| [NetworkRequestStage](NetworkRequestStage.md) | `io.github.dp3510.core.tools.network` | Failure-stage vocabulary used in classified network errors |
| [Network adapter](../network/) | `io.github.dp3510.core.tools.network` | Consumer guide: contract, configuration, error model, progress — documented separately |
| [ExecutionModule](ExecutionModule.md) | `io.github.dp3510.core.modules` | Immutable `EXECUTION_MODULE_*` configuration POJO |
| [ExecutionManagerModule](ExecutionManagerModule.md) | `io.github.dp3510.core.execution` | `LxExecutionManagerInt` facade — register/run/cancel/await workloads |
| [ExecutionWorkerPoolModule](ExecutionWorkerPoolModule.md) | `io.github.dp3510.core.execution` | Bounded worker pool + permit model (`WorkerPoolInt`) |
| [ExecutionSchedulerModule](ExecutionSchedulerModule.md) | `io.github.dp3510.core.execution` | Run/task-run bookkeeping (`ExecutionSchedulerInt`) + task schedulers |
| [CycleControllerModule](CycleControllerModule.md) | `io.github.dp3510.core.execution` | Cycle-loop driver for `LxCycleProcessorInt` workloads (`CycleControllerInt`) |
| [ExecutionCancellationTokenModule](ExecutionCancellationTokenModule.md) | `io.github.dp3510.core.execution` | Cancellation-token factory + token model (`LxCancellationTokenInt`) |
| [ExecutionMetricsRegistryModule](ExecutionMetricsRegistryModule.md) | `io.github.dp3510.core.execution` | Headless metrics registry (`LxExecutionMetricsInt`) behind `$ exe-stats` |
| [ExecutionProfileResolverModule](ExecutionProfileResolverModule.md) | `io.github.dp3510.core.execution` | task > workload > defaults > clamps profile resolution (`ConfigurationResolverInt`) |
| [AppActivityControllerModule](AppActivityControllerModule.md) | `io.github.dp3510.core.execution` | `IS_APP_ACTIVE` signal layer + watchdog (`LxAppActivityInt`) |
| [LifecycleControllerModule](LifecycleControllerModule.md) | `io.github.dp3510.core.execution` | Per-run lifecycle state machine (`LifecycleControllerInt`) |
| [Execution strategies](ExecutionStrategies.md) | `io.github.dp3510.core.execution` | Data/execution strategy modules, schedulers, and internal helpers |
| [Execution framework](../execution/) | `io.github.dp3510.core.execution` | Consumer guide: contracts, configuration, strategies, cancellation — documented separately |
| [CommandSetterModule](CommandSetterModule.md) | `io.github.dp3510.core.setters` | Registers the built-in terminal commands |
| [ConsoleControllerModule](ConsoleControllerModule.md) | `io.github.dp3510.core.terminal.tools` | Console stream gate (new in 1.3.0) |
| [TerminalInputStreamModule](TerminalInputStreamModule.md) | `io.github.dp3510.core.terminal.tools` | Raw-mode line editor (new in 1.3.0) |
| [Terminal progress](TerminalProgress.md) | `io.github.dp3510.core.tools.progress` | Reusable progress sessions, renderers, runner, and command adapter (since 1.5.1-beta) |
| [Performance monitor](PerformanceMonitorModule.md) | `io.github.dp3510.core.tools.performance` | Live JVM metrics snapshot, footer line builder, and 1-second refresh monitor (since 1.5.1-beta) |
| [Terminal](../terminal/) | `io.github.dp3510.core.terminal` | Interactive CLI, `TerminalCommandControllerModule`, and command input routing — documented separately |

## How they fit together

```
CoreStarterModule ──► ModuleBuilderControllerModule ──► *ModuleBuilder ──► EnvironmentModule/Parse
                     │                              │
                     │                              └──► ModuleManager.set*Module()
                     └──► *HttpClientBuilder ──────► ModuleManager.set*HttpClient()

CoreStarterModule ──► DataLoadControllerModule ──► *SecretsLoader ──► SecretManagerModule
                                          │
                                          └──► VaultServerAdapterModule (when VAULT_MODULE_USE=true)

TerminalModule.start() ──► ConsoleControllerModule ──► System.out/System.err gate
       │                       └──► TerminalInputStreamModule ──► terminal input loop
       └──► terminal-thread ──► TerminalCommandControllerModule ──► command threads
                                      └──► CommandInputStreamModule ──► ModuleManager.getScanner()
```
