# Example — consumer bootstrap integration

How an L2 application embeds `io.github.dp-3510:core`: bootstrap the L0 runtime,
start the L2 layer through `LxAppStarterInt`, register consumer modules, builders
and factories, and place terminal commands. This mirrors the canonical layer
pattern in [Lx layers](../integration/lx-layers.md) and
[Lx modules and shared module registration](../integration/modules.md); see
[Getting started](../getting-started.md) for the zero-to-running overview.

## Prerequisites

Java 27 and the core dependency (`io.github.dp-3510:core:2.1.0`,
resolved from Maven Central — install core locally only when developing
core itself; see
[Getting started §2](../getting-started.md#2-create-the-application-project)).

> **Version note:** the `LxVariablesInt` / `VariablesModule` /
> `.variables(...)` API used below requires core `2.1.0` (published on
> Maven Central). On the `2.0.x` line the equivalents are
> `interfaces.environment.LxEnvironmentInt`, `tools.EnvironmentModule`,
> `ModuleManager.getEnvironment()`, and
> `CoreBootstrapModule.Builder.environment(...)`.

## 1. Bootstrap core and defer the terminal

`CoreBootstrapModule` is the preferred upper-layer facade: a fluent builder over
`CoreStarterModule`. `startTerminal(false)` leaves terminal startup to the
application so the L2 layer can register its modules and commands first:

```java
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class Main {

    public static void main(String[] args) {
        ProcessingResult<Boolean> coreResult = CoreBootstrapModule.builder()
            .appVersion("1.0.0")
            .startTerminal(false)
            .build()
            .start();

        if (!coreResult.getSuccess())
            return;

        // terminal exists but its input loop is not started yet
        ModuleManager.initTerminal();

        // L2 startup: register consumer modules and commands
        new L2AppStarter().processing();

        TerminalModule terminal = ModuleManager.getTerminal();
        if (terminal != null)
            terminal.start();
    }
}
```

`CoreBootstrapModule.Builder` also accepts `.variables(LxVariablesInt)` for
immutable injected configuration (`VariablesModule.of(values)` or
`VariablesModule.system()` — core `2.1.0` API; on `2.0.x` use
`.environment(EnvironmentModule.of(values))`) and `.property(key, value)` for
single overrides —
see [Getting started §5](../getting-started.md#5-use-immutable-variables-injection-in-tests-or-embedded-hosts).

## 2. The L2 starter — `LxAppStarterInt`

Each layer's starter first starts the lower layer(s) it depends on, then adds
its own modules. `processing()` returns `void`; progress is reported through
`ProcessingResult` log construction, and the layer boundary is marked with the
`<=== Lx ... LOGS ENDS HERE ===>` message:

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.lifecycle.LxAppStarterInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// application-specific classes below (FeedModule, L2CommandSetterModule,
// FeedStatusCommand) are placeholders for the consumer's own types
public class L2AppStarter implements LxAppStarterInt {

    @Override
    public void processing() {
        try {
            // an L1 SDK starter would run here first:
            // new L1AppStarter().processing();

            registerFeedModule();
            new L2CommandSetterModule().processing();

            ProcessingResult.success(LogStatus.MESSAGE, "<=== L2 APPLICATION LAYER LOGS ENDS HERE ===>");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the L2 application layer.", e);
        }
    }

    private void registerFeedModule() {
        // typed registration — the class itself is the key
        boolean registered = ModuleManager.addModule(FeedModule.class, new FeedModule());

        if (!registered)
            ProcessingResult.error(LogStatus.ERROR, "The [FeedModule] module is already registered.");
    }
}
```

## 3. Consume core modules through `ModuleManager`

After bootstrap, core modules resolve through the facade — prefer the named
getters (`getMainModule()`, `getExecutionManager()`, ...) and use
`requireModule`/`requireAdditionalModule` when absence is a caller-visible
failure:

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;

LxExecutionManagerInt manager = ModuleManager.getExecutionManager();

ProcessingResult<LxExecutionManagerInt> required =
    ModuleManager.requireModule(LxExecutionManagerInt.class);

if (!required.getSuccess())
    return; // ERROR result already logged
```

String-keyed additional modules use kebab-case keys and
`requireAdditionalModule(key, Type.class)` for typed retrieval — the full API
matrix is in [module-registry.md](../../core/module-registry.md#usage).

## 4. Register a builder and a factory

`ModuleBuilderControllerModule` builds core's own config modules through two
helper registries on the module registry:

- `ModuleManager.getBuilderRegistry()` — keyed `LxBuildableInt<?>` entries,
  `addBuilder`/`replaceBuilder`/`getBuilder`/`existBuilder`/`requireBuilder`;
- `ModuleManager.getModuleFactoryRegistry()` — keyed `LxModuleFactoryInt<?>`
  entries, `addFactory`/`replaceFactory`/`getFactory`/`existFactory`/
  `requireFactory`.

A consumer can register its own pair so the module is built from the live
`LxVariablesInt` and re-creatable on demand:

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.BuilderRegistry;
import io.github.dp3510.core.core.ModuleFactoryRegistry;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.modules.LxModuleFactoryInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class FeedModuleBuilder implements LxBuildableInt<FeedModule> {

    private static final String KEY = "feed-module";

    private final LxVariablesInt variables;

    public FeedModuleBuilder(LxVariablesInt variables) {
        this.variables = variables;
    }

    // add-or-refresh: an existing entry of a different class is preserved;
    // only same-class entries are replaced with the current variables
    public static void register(LxVariablesInt variables) {
        BuilderRegistry builders = ModuleManager.getBuilderRegistry();
        ModuleFactoryRegistry factories = ModuleManager.getModuleFactoryRegistry();

        FeedModuleBuilder builder = new FeedModuleBuilder(variables);

        if (builders != null) {
            if (!builders.existBuilder(KEY))
                builders.addBuilder(KEY, builder);
            else if (builders.getBuilder(KEY).getClass() == FeedModuleBuilder.class)
                builders.replaceBuilder(KEY, builder);
        }

        if (factories != null) {
            FeedModuleFactory factory = new FeedModuleFactory();

            if (!factories.existFactory(KEY))
                factories.addFactory(KEY, factory);
            else if (factories.getFactory(KEY).getClass() == FeedModuleFactory.class)
                factories.replaceFactory(KEY, factory);
        }
    }

    @Override
    public ProcessingResult<FeedModule> build() {
        try {
            ProcessingResult<String> endpointResult = this.variables.parseString("FEED_ENDPOINT");

            if (!endpointResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot build the feed module because [FEED_ENDPOINT] is not set.");

            return ProcessingResult.success(LogStatus.INFO, "The feed module was built.",
                new FeedModule(endpointResult.getData()));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the feed module.", e);
        }
    }
}

public class FeedModuleFactory implements LxModuleFactoryInt<FeedModule> {

    @Override
    public ProcessingResult<FeedModule> create() {
        try {
            // on-demand creation: resolve configuration through ModuleManager
            return ProcessingResult.success(LogStatus.INFO, "The feed module instance was created.",
                new FeedModule());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating the feed module.", e);
        }
    }
}
```

Invocation mirrors the core build loop: fetch the builder by key, call
`build()`, then place the result —

```java
BuilderRegistry builders = ModuleManager.getBuilderRegistry();
ProcessingResult<FeedModule> built = builders.getBuilder("feed-module").build();

if (built.getSuccess())
    ModuleManager.addModule(FeedModule.class, built.getData());
```

## 5. Register terminal commands

Commands are modules placed on the terminal after it exists. They implement
`LxCommandInt` — `processing(TerminalCommandInvocation) → ProcessingResult<Boolean>` — and
keep `fetchInteractiveInput()` at its `false` default when they never read stdin so they can run
alongside an active interactive command (interactive commands override it to `true`; the former
`LxNonInteractiveCommandInt` marker);
`$ help` itself can be replaced with `terminal.replaceCommand`:

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class L2CommandSetterModule {

    public void processing() {
        try {
            TerminalModule terminal = ModuleManager.getTerminal();

            if (terminal == null) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot place the L2 commands because the TERMINAL module is not available.");
                return;
            }

            ProcessingResult<Boolean> placed =
                terminal.placeCommand("$ feed-status", new FeedStatusCommand());

            if (!placed.getSuccess())
                ProcessingResult.error(LogStatus.ERROR, "Cannot place the [$ feed-status] command.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while placing the L2 terminal commands.", e);
        }
    }
}

public class FeedStatusCommand implements LxCommandInt {

    @Override
    public ProcessingResult<Boolean> processing(TerminalCommandInvocation invocation) {
        try {
            FeedModule feed = ModuleManager.getModule(FeedModule.class);

            if (feed == null)
                return ProcessingResult.error(LogStatus.WARNING, "The feed module is not registered.");

            return ProcessingResult.success(LogStatus.INFO, "Feed status reported.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [FeedStatusCommand].", e);
        }
    }

    @Override
    public boolean fetchInteractiveInput() {
        return false;   // never reads stdin — stays available while an interactive command runs
    }
}
```

Commands that take arguments should also declare them through
`fetchCommandDocs()` (`TerminalCommandDocs` / `TerminalCommandArgSpec`) — the
command-line parser validates supplied args against the spec, TAB completion
and `$ help` render from it, and undeclared args are rejected at parse time.
Commands invoked with supplied args pass through the approval gate unless `-y`
is supplied on the command line; see
[the terminal guide](../../operations/terminal.md) for the full command-line
contract (meta flags, `&&`/`&&*` chains, continuation, history).

## Expected bootstrap output

With default configuration the console shows the core bootstrap progress, then
the layer markers in order:

```text
<=== L0 CORE STARTED ===>
<=== L0 CORE LAYER LOGS ENDS HERE ===>
<=== L2 APPLICATION LAYER LOGS ENDS HERE ===>
```

A typical operator session then starts with `$ help` — see the
[terminal commands walkthrough](../../operations/examples/terminal-session.md).

## Related

- [Getting started](../getting-started.md) — minimal bootstrap from zero
- [Lx layers](../integration/lx-layers.md),
  [Lx modules and shared module registration](../integration/modules.md) —
  the layer model and registration conventions this example follows
- [Module registry and the fixed-root contract](../../core/module-registry.md) —
  typed/keyed stores, fixed-root protection, `storeModule` upsert
- [Universal registry and the log event pipeline](../../core/universal-registry.md) —
  consumer-owned `RegistryModule` stores and atomic mutation batches
- [Execution quickstart](../execution-quickstart.md) — running workloads on the
  execution engine after bootstrap

---

**Last verified:** 2.1.1-SNAPSHOT — 2027-01-02
