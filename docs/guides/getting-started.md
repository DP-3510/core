# Getting started with core from zero

This guide shows how to create a new Java application on `io.github.dp-3510:core:2.1.0` from an empty project to a running, configurable service.

## 1. What core provides

Core is the L0 runtime layer. It is a library, not an application server. It provides:

- immutable runtime `LxVariablesInt` configuration (named `LxEnvironmentInt` on the `2.0.x` line);
- main, debugging, file-logging, network, Vault, and HTTP-client modules;
- variables and Vault secret loading;
- secure HTTP clients and an explicit insecure trust-all fallback;
- synchronized operational logging through `ProcessingResult` and `LogOutputModule`;
- optional per-run file logging;
- compact root-cause exception diagnostics;
- an interactive asynchronous terminal with replaceable command modules;
- strict terminal output blocks and colored module-status summaries;
- live JVM performance metrics rendered as a load-colored footer row, toggled by `$ prf-stats`;
- shared module registration through `ModuleManager`;
- lifecycle state through `CoreLifecycleStatus` and runtime snapshots through `CoreRuntimeStatus`.

Core does not provide business logic, REST controllers, database access, or a mandatory web framework. Those belong to L1/L2 layers or the application.

## 2. Create the application project

A minimal Maven project needs Java 27 and the core dependency:

```xml
<properties>
    <maven.compiler.release>27</maven.compiler.release>
</properties>

<dependency>
    <groupId>io.github.dp-3510</groupId>
    <artifactId>core</artifactId>
    <version>2.1.0</version>
</dependency>
```

The released `2.1.x` artifact resolves from Maven Central. Install core locally only when developing
core itself:

```bash
mvn -B -ntp -f core/pom.xml clean install
```

Run the command from the core repository clone root. The Maven module is the `core/` child of that
clone root, so no additional nested directory change is needed.

## 3. Create the application entry point

The simplest application bootstraps core and then starts its own logic:

```java
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class Main {
    public static void main(String[] args) {
        ProcessingResult<Boolean> coreResult = CoreBootstrapModule.builder()
            .appVersion("1.0.0")
            .startTerminal(true)
            .build()
            .start();

        if (!coreResult.getSuccess()) {
            return;
        }

        // Start application-specific processing here.
    }
}
```

`startTerminal(true)` initializes and starts the interactive terminal after a successful core bootstrap. If the application has its own lifecycle, start the terminal separately:

```java
import io.github.dp3510.core.core.ModuleManager;

ModuleManager.initTerminal();
ModuleManager.getTerminal().start();
```

Since `2.0.0` bootstrap shows a `core-bootstrap` progress bar while it runs: a full-width
transient line on a real terminal before the terminal starts, and a single final colored bar printed
directly to standard output in non-interactive output (the `ProcessingResult` message carries only the
stats). See [core/terminal/TerminalProgress.md](../core/terminal/TerminalProgress.md).

## 4. Start with zero variables configuration

Core has safe defaults. With no variables it can perform a basic bootstrap. For a full operational service, set at least:

```bash
MAIN_MODULE_CORE_AUTO_START=true
MAIN_MODULE_IS_APP_ACTIVE=false
MAIN_MODULE_APP_NAME=my-application
```

Important feature-specific values are required only when the feature is enabled. For example, file logging requires `FILE_LOGGING_BASE_DIRECTORY` only when `FILE_LOGGING_ENABLED=true`.

## 5. Use immutable variables injection in tests or embedded hosts

> **Requires core `2.1.0`** (published on Maven Central — the `VariablesModule` /
> `LxVariablesInt` API and the `.variables(...)` builder method do not exist on
> the `2.0.x` line; there the equivalent is `EnvironmentModule` /
> `LxEnvironmentInt` with `CoreBootstrapModule.Builder.environment(...)`).

Applications and tests do not need to mutate process variables:

```java
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.tools.VariablesModule;

import java.util.HashMap;
import java.util.Map;

Map<String, String> values = new HashMap<>();
values.put("MAIN_MODULE_CORE_AUTO_START", "false");
values.put("MAIN_MODULE_APP_NAME", "test-app");
values.put("MAIN_MODULE_IS_APP_ACTIVE", "false");

CoreBootstrapModule.builder()
    .appVersion("test")
    .variables(VariablesModule.of(values))
    .startTerminal(false)
    .build()
    .start();
```

At runtime, an existing variable can be edited through `$ var-set`, after which `$ rb-modules` rebuilds modules that depend on it.

## 6. Add application modules correctly

Core shared state lives in `ModuleManager`. Prefer typed module registration for upper-layer contracts:

```java
public interface MyServiceInt {
    void processing();
}

public class MyService implements MyServiceInt {
    @Override
    public void processing() {
        // implementation
    }
}
```

```java
import io.github.dp3510.core.core.ModuleManager;

MyService service = new MyService();
ModuleManager.addModule(MyServiceInt.class, service);

MyServiceInt loaded = ModuleManager.getModule(MyServiceInt.class);
```

Use string-keyed additional modules only for legacy or dynamic integration points. New code should prefer typed registration.

## 7. Add terminal commands

Terminal commands are modules implementing `LxCommandInt`. The command body is
`processing(TerminalCommandInvocation) → ProcessingResult<Boolean>` — the boolean data is the
truthful success signal that gates `&&` chain successors:

```java
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class PingCommand implements LxCommandInt {
    @Override
    public ProcessingResult<Boolean> processing(TerminalCommandInvocation invocation) {
        System.out.println("pong");
        return ProcessingResult.successWithoutOutput(LogStatus.INFO,
            "Ping processed.", true);
    }

    @Override
    public boolean fetchInteractiveInput() {
        return false;   // never reads stdin — stays available while an interactive command runs
    }
}
```

Register the command after the terminal exists:

```java
TerminalModule terminal = ModuleManager.getTerminal();
if (terminal != null) {
    terminal.placeCommand("$ ping", new PingCommand());
}
```

Declare argument specs via `fetchCommandDocs()` when the command takes arguments — the engine
then binds `--name value` / `--name=value` / `-a value` / positional forms, rejects undeclared
arguments at parse time, and renders `--help` plus the approval prompt for supplied args.
The `fetchInteractiveInput()` interface default is `false`: commands that never read input
inherit it, and commands that DO read stdin MUST override it to `true` to occupy the single
interactive slot; the former `LxNonInteractiveCommandInt`/`LxInterruptibleCommandInt` markers
were removed — non-interactive behavior is `fetchInteractiveInput()==false` and interruption is
the standard cooperative `Thread.interrupt()` path plus the `interrupt()` hook.

Do not execute long-running work on the terminal input thread. Core already starts commands on
separate command threads, and `&&`/`&&*` chains run sequentially on a dedicated chain thread.
Cooperative cancellation is available through thread interruption; long-running commands should
check `Thread.currentThread().isInterrupted()` or override `interrupt()` for custom cleanup.

Programmatic invocation takes an immutable invocation snapshot and bypasses parsing and approval:

```java
terminal.invokeCommand(
    new TerminalCommandInvocation("ping-1", "ping",
        java.util.Map.of(), true, "ping"));
terminal.interruptActiveCommand();
```

## 8. Return operational status with ProcessingResult

Core operational methods should report status instead of throwing or silently ignoring failure:

```java
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public ProcessingResult<Boolean> execute() {
    try {
        // work
        return ProcessingResult.success(LogStatus.MESSAGE, "Processing completed.", true);
    }
    catch (Exception e) {
        return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing.", e);
    }
}
```

Constructing a `ProcessingResult` emits the operational log when that status is enabled. Exception results automatically include compact root-cause diagnostics.

## 9. Enable file logging

File logging is disabled by default. A minimal explicit configuration is:

```bash
FILE_LOGGING_ENABLED=true
FILE_LOGGING_BASE_DIRECTORY=./logs
FILE_LOGGING_MODE=ALL_IN_ONE
FILE_LOGGING_ALL_IN_ONE_FILE_NAME=core.log
```

The process user must have permission to create and write below the configured base directory.
`./logs` is a neutral relative example, not a required host path.

Per-type mode writes separate files:

```bash
FILE_LOGGING_MODE=PER_TYPE
```

Mixed mode writes each enabled status both to its per-type file and to the all-in-one file:

```bash
FILE_LOGGING_MODE=MIXED
```

Each run creates one app-session folder `<app-slug>-<yyyy.MM.dd>-<runIndex>` below the base directory (the slug derives from `MAIN_MODULE_APP_NAME`, falling back to `app`). Inside it, the active date-session folder is named `current-run` (collision variants are `current-run-2`, `current-run-3`, and so on). Graceful shutdown renames the date-session folder to `yyyy.MM.dd-NN`, using the run start date and a sequence index of at least two digits, zero-padded below 10. An interrupted run recovered on the next startup — including legacy `<run>` children left by older versions — is renamed to `!yyyy.MM.dd-NN`. Per-task logs go to a `tasks/` subdirectory of the date-session folder when `FILE_LOGGING_TASK_LOGS_ENABLED=true` (the default).

## 10. Inspect the runtime

Useful terminal commands:

```text
$ rtm-stats       live runtime and module integration summary
$ main-stats      core/application configuration
$ dbg-stats       console and file-output configuration
$ ntw-stats       TLS/network configuration
$ cli-stats       HTTP-client configuration and module state
$ vlt-stats       Vault configuration
$ prf-stats       toggles the live performance metrics row
$ mod-stats       registered additional and typed modules
$ all-stats       all status sections
$ log-sessions   lists auditable log-session directories
$ log-audit      interactively picks a log session and audits its log files
$ exe-stats      execution metrics stats
$ exe-status     live execution workload states
$ term-stats     every effective TERMINAL_* configuration value
$ var            lists variables visible to core        (core 2.1.0; 2.0.x: $ env)
$ var-get        inspects one variable in detail        (core 2.1.0; 2.0.x: $ env-var)
$ var-set        sets a variable value, creating it when missing  (core 2.1.0; 2.0.x: $ env-edit)
$ help           registered core commands
```

Statuses use the reusable form `[MODULE] => [STATUS]`. Green means loaded/active, red means fallback/failed/missing, and yellow means disabled/inactive/skipped.

## 11. Recommended layer structure

A core-based application should be layered:

```text
L0 core             bootstrap, configuration, secrets, terminal, output, logging
L1 integration SDK  external-service integration modules
L2 application      business configuration, modules, commands, processing
```

L2 must not reimplement core configuration, terminal control, logging, or HTTP-client construction. It consumes those abstractions through `ModuleManager` and public core contracts.
**Last verified:** 2.1.1-SNAPSHOT — 2027-01-02
