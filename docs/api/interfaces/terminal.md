# Terminal contracts

**Source:** `io.github.dp3510.core.interfaces.terminal`
**Audience:** command authors, progress-renderer implementers
**Built-in implementations:** `TerminalModule` (command + meta-flag registry/dispatch),
`TerminalProgressControllerModule` + renderer modules under
`tools/progress/**`, `PerformanceMonitorModule` + `PerformanceLineBuilderModule`
(tools/performance)

## `LxTerminalInt`

```java
public interface LxTerminalInt {
    public LxCommandInt fetchCommand(String commandName);
    public List<String> fetchCommandNames();
    public ProcessingResult<Boolean> placeCommand(String commandName, LxCommandInt implementation);
    public ProcessingResult<Boolean> replaceCommand(String commandName, LxCommandInt implementation);
    public ProcessingResult<Boolean> removeCommand(String commandName);
    public ProcessingResult<Boolean> invokeCommand(TerminalCommandInvocation invocation);
    public ProcessingResult<Boolean> placeMetaFlag(LxTerminalMetaFlagInt metaFlag);
    public List<LxTerminalMetaFlagInt> fetchMetaFlags();
    public ProcessingResult<Boolean> interruptActiveCommand();
    public boolean hasActiveInputCommand();
    public boolean fetchTerminalEnabled();
}
```

Command registry + meta-flag registry + dispatcher implemented by `TerminalModule`.
Command names are normalized before lookup: surrounding whitespace and casing are normalized,
ONE leading `$` (and any whitespace after it) is stripped as a cosmetic legacy alias, and the
canonical registry key is the bare lowercase kebab name — `$ help`, `$help`, ` help ` and `HELP`
all resolve to `help`. Registration additionally enforces the kebab/reserved-name rule
(`[a-z0-9][a-z0-9-]*`, no collision with a registered meta-flag token). `placeCommand` registers
under a free name (an existing registration is kept silently), `replaceCommand` swaps the
command (success is reported even when the name was not previously registered),
`fetchCommandNames()` returns an immutable sorted snapshot of canonical names for registry-driven
`help` and tab completion, `placeMetaFlag`/`fetchMetaFlags` manage the meta-flag registry
(`-y`, `--help`, `--opt`, `--change-args` are the built-ins), and
`invokeCommand(TerminalCommandInvocation)` dispatches an immutable invocation snapshot — a
trusted programmatic bypass that never parses a command line and never runs the approval flow.
Obtain the concrete module via `ModuleManager.getTerminal()` (returns `TerminalModule`, which
implements this contract).

**Usage** — the registration pattern in `setters/CommandSetterModule.java`:

```java
TerminalModule terminal = ModuleManager.getTerminal();
if (terminal == null)
    return;

terminal.placeCommand("$ help", new HelpCommand());
terminal.placeCommand("$ gc", new GcCommand());
terminal.replaceCommand("$ help", new L2HelpCommand());   // layer override
```

## `LxTerminalProgressRendererInt`

```java
public interface LxTerminalProgressRendererInt {
    public ProcessingResult<Boolean> render(TerminalFooterLine footerLine);
    public ProcessingResult<Boolean> commitFinal(TerminalFooterLine footerLine);
    public boolean isLive();
    public int fetchTerminalWidth();
    public String fetchRendererName();
}
```

Per-session footer renderer contract: `render` pushes one live footer line,
`commitFinal` writes the terminal state once when the session ends. Implemented
by the renderer modules under `tools/progress/` (simple, interactive,
nested-session, pre-terminal variants) selected by
`LxTerminalProgressRendererResolverInt`.

## `LxTerminalProgressBlockRendererInt`

```java
public interface LxTerminalProgressBlockRendererInt extends LxTerminalProgressRendererInt {
    public ProcessingResult<Boolean> renderFooterBlock(TerminalFooterBlock footerBlock);
    public ProcessingResult<Boolean> clearFooterBlock();
}
```

Block-capable extension used by the composite display controller: pushes whole
footer *blocks* (multiple lines) instead of single lines, and `clearFooterBlock`
erases the live frame without ending the renderer session. Per-session facades
keep the single-line `LxTerminalProgressRendererInt` surface while the display
pushes blocks through this contract. Implemented by the block-capable
renderers (`SimpleTerminalProgressRendererModule`,
`InteractiveTerminalProgressRendererModule`,
`PreTerminalProgressRendererModule`) and consumed by
`TerminalProgressDisplayControllerModule`.

## `LxTerminalProgressRendererResolverInt`

```java
public interface LxTerminalProgressRendererResolverInt {
    public ProcessingResult<LxTerminalProgressRendererInt> processing();
    public default ProcessingResult<LxTerminalProgressRendererInt> processing(
        TerminalProgressDisplayControllerModule displayController
    ) {
        return processing();
    }
}
```

Selects the renderer implementation for the current terminal capabilities.
The display-controller-aware overload defaults to delegating to the no-arg
`processing()`, so implementations that do not support nested sessions keep
compiling unchanged. Implemented by `TerminalProgressRendererResolverModule`.

## `LxMetricsRowProviderInt`

```java
public interface LxMetricsRowProviderInt {
    public ProcessingResult<TerminalFooterLine> fetchMetricsRow(int terminalWidth);
}
```

Supplies one footer metrics row for a given terminal width. Implemented by
`PerformanceMonitorModule`; consumed by the footer composition when live perf
stats are enabled.

## `LxMetricsLineBuilderInt`

```java
public interface LxMetricsLineBuilderInt {
    public ProcessingResult<TerminalFooterLine> build(PerformanceMetrics metrics, int terminalWidth);
}
```

Builds a `TerminalFooterLine` from a `PerformanceMetrics` snapshot.
Implemented by `PerformanceLineBuilderModule`.

## `LxTerminalLeaseOwnerInt`

```java
public interface LxTerminalLeaseOwnerInt {
    public boolean isLeaseOwnerAlive();
}
```

Liveness probe for whoever currently owns the interactive terminal renderer —
used so a stale owner (e.g. a dead monitor) does not block renderer takeover.
Implemented by `PerformanceMonitorModule`.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
