# Terminal command contracts

**Source:** `io.github.dp3510.core.interfaces.commands`
**Audience:** terminal command authors
**Built-in implementations:** 29 commands under
`terminal/available_commands/**`, dispatched by `TerminalCommandControllerModule`
through the `terminal/engine/` command-line parser, approval controller and chain executor

## `LxCommandInt`

```java
public interface LxCommandInt extends LxExecutableInt {
    public default TerminalCommandDocs fetchCommandDocs();

    public ProcessingResult<Boolean> processing(TerminalCommandInvocation invocation);

    public default ProcessingResult<Boolean> interrupt();

    public default boolean fetchInteractiveInput();   // default false since 2.0.0

    public default boolean fetchSecretInputExpected();        // c-05: next awaited line is secret
    public default void consumeSecretInputExpected();         // c-05: consume-once hook

    // execute() / execute(invocation) adapt processing(invocation)
    // for non-terminal LxExecutableInt callers
}
```

The terminal dispatch contract is
`processing(TerminalCommandInvocation) → ProcessingResult<Boolean>`: the method receives the
immutable, approved invocation snapshot (normalized command name, ordered raw argument map,
approval flag, raw/masked source segment) and its `data` value is the truthful success signal
that gates `&&` chain successors (`data=true` = completed successfully). Implementations wrap
the body in try/catch by convention and report failures through `ProcessingResult`.

- `fetchCommandDocs()` declares the command's group, descriptions, argument specs
  (`TerminalCommandArgSpec`, incl. `sensitive` values that are masked as `***` in approval
  rendering, `--change-args` echoes, `--help` examples and session capture) and examples —
  it feeds `$ help`, `--help`/`--opt`, approval rendering and `Tab` completion.
- `fetchInteractiveInput()` (default `false` since the 2.0.0 BC break) declares whether the
  command may occupy the single interactive-input slot and read stdin via the controller's
  input stream. Interactive commands MUST override to `true`; commands that never read input
  inherit the safe default.
- `interrupt()` is the cooperative interrupt hook invoked by the controller after `$ interrupt`
  interrupts the command thread; the default is a no-op success.
- `fetchSecretInputExpected()`/`consumeSecretInputExpected()` (c-05) are the per-prompt secret
  markers: return `true` from `fetchSecretInputExpected()` immediately BEFORE blocking on the
  input read for a secret answer — the terminal input loop then collects the line through the
  masked `LxSecretInputInt` lane (`char[]` end-to-end, session capture records only a
  `<secret>` marker) and delivers it via `CommandInputStreamModule.writeSecret(char[])`.
  The controller invokes `consumeSecretInputExpected()` automatically after a secret line is
  successfully queued; commands that report the flag MUST override it to clear their
  pending-secret marker (typically a volatile boolean), otherwise every subsequent line would
  be treated as secret. Commands that never prompt for secrets need no override — see
  [interfaces/terminal.md](terminal.md#lxsecretinputint--masked-secret-input-lane-c-05).
- The inherited `execute()`/`execute(invocation)` adapt the contract to `LxExecutableInt` for
  non-terminal callers (`null` invocation degrades to `TerminalCommandInvocation.EMPTY`).

Command names are normalized before lookup: surrounding whitespace and casing are normalized,
ONE leading `$` (and any whitespace after it) is stripped as a cosmetic legacy alias, and the
canonical registry key is the bare lowercase kebab name — `$ help`, `$help`, ` help ` and `HELP`
all resolve to `help`. Registration enforces `[a-z0-9][a-z0-9-]*` and rejects names colliding
with registered meta-flag tokens.

**Removed marker interfaces:** `LxNonInteractiveCommandInt` and
`LxInterruptibleCommandInt` no longer exist. Non-interactive behavior is
`fetchInteractiveInput() == false` — which is now also the interface default, so former
marker implementors need no override; interactive commands MUST opt in with `true`); the
interruptible contract folded into `LxCommandInt.interrupt()` plus standard
`Thread.interrupt()` cooperation.

**Usage** — a real command (`terminal/available_commands/main/GcCommand.java` declares
`fetchInteractiveInput() == false`; commands are plain classes):

```java
public class ValidateIntegrityCommand implements LxCommandInt {

    @Override
    public ProcessingResult<Boolean> processing(TerminalCommandInvocation invocation) {
        try {
            Scanner scanner = ModuleManager.getScanner();
            System.out.println("Input asset:");
            String asset = scanner.nextLine();

            // Continue interactive steps or abort when the user inputs [quit].
            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "Validation finished.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing [ValidateIntegrityCommand].", e);
        }
    }

    @Override
    public boolean fetchInteractiveInput() {
        return true;   // this command reads stdin — occupies the input slot
    }
}
```

Registration happens in a layer command setter (see
`setters/CommandSetterModule.java`):

```java
TerminalModule terminal = ModuleManager.getTerminal();
if (terminal == null)
    return;

terminal.replaceCommand("$ help", new L2HelpCommand());
terminal.placeCommand("$ val-integrity", new ValidateIntegrityCommand());
```

## `LxTerminalMetaFlagInt`

```java
public interface LxTerminalMetaFlagInt {
    public List<String> fetchMetaFlagTokens();
    public String fetchMetaFlagSyntax();
    public String fetchMetaFlagDescription();
    public boolean fetchMetaFlagTakesArguments();
    public ProcessingResult<TerminalMetaFlagOutcome> apply(
        TerminalCommandInvocation invocation,
        List<String> flagArguments,
        TerminalMetaFlagContext context);
}
```

Meta-flag contract for tokens recognized on every command line (`-y`, `--help`,
`--opt`, `--change-args` are the built-ins; upper layers can register their own via
`LxTerminalInt.placeMetaFlag`). `apply` returns a `TerminalMetaFlagOutcome` of kind
`CONTINUE` (optionally carrying a patched invocation copy), `SHOW_HELP` (carries rendered
help text) or `REJECT`. See
[terminal usage](../../operations/terminal.md#meta-flags) for the built-in flag semantics.

## `LxCommandControllerInt`

```java
public interface LxCommandControllerInt {
    public InputStream fetchCommandInputStream();
    public ProcessingResult<Boolean> startCommand(
        TerminalCommandInvocation invocation, LxCommandInt command);
    public boolean awaitCommandCompletion(TerminalCommandInvocation invocation, long timeoutMs);
    public ProcessingResult<Boolean> interruptActiveCommand();
    public ProcessingResult<Boolean> writeCommandInput(String input);
    public boolean hasActiveInputCommand();
    public String fetchActiveInputCommandName();
    public boolean waitForActiveCommand(long timeoutMs);
}
```

Engine-side dispatch contract implemented by `TerminalCommandControllerModule`:
`startCommand` runs one command on its own `terminal-command-<name>` thread keyed by
`invocation.fetchInvocationId()` (interactive commands —
`fetchInteractiveInput()==true` — are rejected while another interactive command is active;
non-interactive commands may run concurrently). `awaitCommandCompletion` waits on the
invocationId-keyed bounded tracking map (`TERMINAL_COMMAND_TRACKER_MAX_ENTRIES`, default 64)
for chain `&&` gating: completed entries are retained until awaited or cap-evicted,
single-awaiter per id, `"programmatic"`/untracked ids return `false` immediately, and a
timeout maps to `&&`-failure. `interruptActiveCommand` interrupts the active interactive
command thread and invokes its `interrupt()` hook unconditionally. Most consumers go through
`LxTerminalInt` instead — this contract is what the terminal module delegates to.

---

**Last verified:** 2.0.0 — 2026-12-23
