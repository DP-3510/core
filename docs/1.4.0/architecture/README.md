# Architecture

Core is the **L0** layer. Layers above it (integration SDKs, applications) call
`CoreStarter.processing()` first, then read everything they need from `ModuleManager`.

## Package layout

```
core.main           CoreStarter (entry point), ModuleManager (static registry)
core.configs        The five immutable configuration POJOs
core.builders       ModuleBuilderController + env-configuration builders + http client builders
core.loaders        DataLoadController + secret loaders (env and remote/vault)
core.secrets        SecretManager (in-memory char[] store)
core.setters        Command_Setter (terminal commands), SslSetter (Spring SSL wiring)
core.terminal       Terminal + built-in commands
core.terminal.tools ConsoleController, TerminalInputStream (console stream, since 1.3.0)
core.interfaces     LxCommandInt (used), LxAppStarterInt / LxDataLoadControllerInt /
                    LxModuleBuilderControllerInt (shape contracts, see known-issues.md)
core.tools          Parse, Output, debugging (ProcessingResult, CallerUtil),
                    other (HttpRequestSender), adapters (VaultServerAddapter)
core.processing     ProcessingController (business activity service loop)
```

## Boot phases

`CoreStarter.processing()` runs in two phases:

**Phase 1 — always.**
`ModuleBuilderController.builBasicConfigModules()` builds `DebuggingConfigurations` and
`MainConfigurations` from environment variables, and `buildBasicTools()` installs an
`ObjectMapper` and a `Scanner(System.in)` into `ModuleManager`. If any required variable of a
builder is missing, that module keeps its no-arg defaults (`ARE_SET = false`).

**Phase 2 — only when `CORE_AUTO_START=true`.**
`buildAdditionalConfigModules()` (vault, network, clients), `buildHttpClients()`,
`DataLoadController.loadEnvSecrets()` + `loadRemoteSecrets()`, then `buildHttpClients()` again
so clients see the loaded secrets.

If Phase 1 fails (missing variables), `CORE_AUTO_START` stays `false` and Phase 2 is silently
skipped — check `ModuleManager.getMainConfigurations().ARE_SET` after bootstrap.

## Conventions

- **`ProcessingResult<T>`** is the universal return type. Constructing one logs it, so a result
  that is not consumed is the normal way to log. No exceptions are thrown across module
  boundaries, no logger library is used.
- **Configurations** are immutable POJOs with `public final` fields, a no-arg constructor with
  defaults (`"not-set"`, `false`, `0`, `ARE_SET = false`) and a full constructor with
  `ARE_SET = true`.
- **Builders** parse each env var via `core.tools.Parse.toX(...)`, check every result and return
  `null` if any failed — one missing variable discards the whole module.
- **Human-readable output** is built through `core.tools.Output`; it formats arrays, collections,
  maps and objects as bounded, aligned trees. Built-in terminal commands use the same formatter for
  their sections.

## Threads

| Thread | Started by | Role |
|--------|-----------|------|
| `main` | application | runs `CoreStarter.processing()`, application logic |
| `terminal-thread` | `Terminal.start()` | non-daemon; runs the command loop, keeps the JVM alive |
| `console-restore-hook` | `ConsoleController` (JVM shutdown hook) | restores TTY settings and the original `System.out`/`System.err` |

The terminal loop owns `System.in` through `TerminalInputStream`. All application output
(including logs from any thread) goes through the console gate and can never interleave with the
line being typed — see [terminal/](../terminal/).

## App version

Since `1.3.0` the application version is code-provided, not env-provided:

```java
new CoreStarter("2.5.0").processing();   // sets ModuleManager.APP_VERSION
ModuleManager.setAppVersion("2.5.0");     // or set it manually at any time
ModuleManager.getAppVersion();            // -> "2.5.0", "not-set" by default
```
