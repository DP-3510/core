# Section — command contract (breaking `LxCommandInt` rework)

Author: planner-A (command contract / engine / terminal loop). Status: DRAFT for critic loop.
Evidence base: `research/core-terminal-inventory.md`, `research/ecosystem-consumers.md`,
`research/prior-art-and-external.md`, and direct reads of
`interfaces/commands/*`, `interfaces/terminal/LxTerminalInt.java`,
`terminal/TerminalModule.java`, `terminal/TerminalCommandControllerModule.java`,
`setters/CommandSetterModule.java`, `core/ModuleManager.java:668-704,1115-1151`,
`builders/ModuleBuilderControllerModule.java:255-258`,
`src/test/java/io/github/dp3510/core/BackwardCompatibilityTest.java`.

## 1. Design decisions and rationale

### 1.1 Registry naming and `$` normalization (decision)

**Decision: canonical registry keys are BARE lowercase command names; a leading
`$`/`$ ` is an accepted input alias that is stripped during normalization.**

- `TerminalModule.normalizeCommandName` (`TerminalModule.java:481-492`) today only
  trims + lowercases, so keys literally contain `"$ help"`. Rework: after trim +
  lowercase, strip ONE leading `'$'` and any whitespace that follows it. Result:
  `"$ help"`, `"$help"`, `" help "`, `"HELP"` all normalize to `"help"`.
- `fetchCommand`, `placeCommand`, `replaceCommand`, `removeCommand`,
  `invokeCommand` therefore accept BOTH `"$ help"` and `"help"` — every existing
  consumer call site (`replaceCommand("$ help")` in QRE `L2CommandSetter.java`,
  infra-plane `L1CommandSetter.java:84`, SDK `L1CommandSetter.java`, feature-engine
  `L2CommandSetter.java:246-247` `replaceCommand("$ mod-stats")`, RTMDC) keeps
  compiling AND lands on the same canonical key. Overlay compatibility is
  preserved mechanically, not just by convention.
- Typed input: the engine (see `command-line-engine.md`) accepts an optional
  leading `$` on the first token and strips it before lookup, so `$ help` and
  `help` are the same invocation. `$` becomes a cosmetic/legacy sigil, not a
  namespace.
- "Reserved for core built-in commands" (PLAN.md confirmed scope) is enforced as
  a *documented convention*, not a mechanical namespace: core built-ins keep
  their historical `$`-family names (`help`, `all-stats`, …) and upper layers are
  expected to use bare kebab names. No hard rejection of `$`-prefixed app
  registrations — 45+ consumer `placeCommand("$ …")` calls would break instantly
  (ecosystem-consumers.md §4.3).
- Reserved names claimed by core meta flags: `--help`, `-y`, `--change-args`.
  These all start with `-`. Enforcement: **command names must match
  `[a-z0-9][a-z0-9-]*` after normalization** (kebab-case per unified-command-surface
  prior art); `placeCommand`/`replaceCommand` reject any normalized name that is
  empty, starts with `-`, contains whitespace/`$`/other punctuation, or equals a
  registered meta-flag long name. This is checked in `TerminalModule` at
  registration time (placeCommand-time enforcement), independent of the parser.

Rationale: research §3.4 (ecosystem-consumers.md) shows every layer overlays
`"$ help"`/`"$ all-stats"`/`"$ rb-modules"`/`"$ mod-stats"`; stripping `$` at the
normalization boundary is the only scheme that keeps all of them working while
presenting bash-like bare names to the user.

### 1.2 New `LxCommandInt` contract

File: `core/src/main/java/io/github/dp3510/core/interfaces/commands/LxCommandInt.java` (reworked in place — same FQN, breaking signature change).

```java
public interface LxCommandInt extends LxExecutableInt {

    /**
     * Declared argument/docs contract for this command. Feeds --help,
     * tab completion, approval rendering and engine-side validation.
     * Default: a docs object with no args and the class simple name as
     * short description.
     */
    default TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.empty(getClass().getSimpleName());
    }

    /**
     * Executes the command with the approved, immutable invocation.
     * Implementations wrap the body in try/catch per DP-3510 convention and
     * report the outcome via the returned ProcessingResult.
     *
     * @param invocation immutable snapshot of parsed name+args (never null;
     *        {@link TerminalCommandInvocation#EMPTY} for programmatic callers)
     * @return success/failure ProcessingResult; data=true means the command
     *         completed successfully — this is the && chain gate signal
     */
    ProcessingResult<Boolean> processing(TerminalCommandInvocation invocation);

    /**
     * Cooperative interrupt hook — folded in from the removed
     * LxInterruptibleCommandInt. Default no-op success; the controller
     * invokes it for the ACTIVE command after thread interruption.
     */
    default ProcessingResult<Boolean> interrupt() {
        return ProcessingResult.success(LogStatus.INFO,
            "The command does not handle cooperative interruption.", true);
    }

    /**
     * Whether this command may occupy the single interactive-input slot and
     * read stdin via LxCommandControllerInt.writeCommandInput-fed scanner
     * (replaces the removed LxNonInteractiveCommandInt marker — INVERTED
     * semantics, ruling R5).
     *
     * <p>DEFAULT IS {@code true} — preserves today's exact semantics: a plain
     * {@code LxCommandInt} occupies the interactive slot (only one interactive
     * command may run at a time), exactly like pre-rework behavior. Commands
     * that never read input SHOULD override to {@code false} for concurrency;
     * commands migrating from {@code LxNonInteractiveCommandInt} MUST override
     * to {@code false} to keep their bypass. Migration note for consumers:
     * the old marker's absence meant "interactive"; the new default keeps
     * that, so only former {@code LxNonInteractiveCommandInt} implementers
     * need the override.
     */
    default boolean fetchInteractiveInput() {
        return true;
    }

    /** Legacy no-arg bridge for LxExecutableInt callers. */
    @Override
    default ProcessingResult<Boolean> execute() {
        return execute(TerminalCommandInvocation.EMPTY);
    }

    default ProcessingResult<Boolean> execute(TerminalCommandInvocation invocation) {
        // delegates to processing(invocation); maps throwable -> EXCEPTION result
    }
}
```

Key decisions:

- **`processing` returns `ProcessingResult<Boolean>`** (changed from `void`).
  Justification: the `&&` chain operator must gate on a *truthful* per-command
  outcome (command-line-engine.md §chain semantics). The old `void processing()`
  + `execute()` adapter (`LxCommandInt.java:41-50`) could only signal
  "threw vs returned"; commands report failures through `ProcessingResult`-producing
  log calls, so a returned result is the only honest gate. This is a breaking
  change already approved in scope; all 28 built-ins are being rewritten anyway.
  `execute()`/`execute(invocation)` remain for `LxExecutableInt` compatibility
  (binance-data-collector's `fetchCommand(...).processing()` pattern is on the
  divergent 1.0 line and unaffected).
- **Immutable invocation snapshot** (protocol §3): `TerminalCommandInvocation`
  is an immutable final class — command name, `LinkedHashMap<String,String>`
  args copied into an unmodifiable ordered map at construction, approval flag,
  and the raw source segment. Commands must treat it as read-only; post-dispatch
  mutation of parser state can never alter granted args.
- **`interrupt()` as default method**: every command "supports interruption"
  trivially; the controller calls it unconditionally for the active command.
  `LxInterruptibleCommandInt` is DELETED. Migration: feature-engine's 4
  `LxInterruptibleCommandInt` impls override `interrupt()` directly.
- **`fetchInteractiveInput()` replaces `LxNonInteractiveCommandInt`** (decision,
  justified below in §1.3).

### 1.3 `LxNonInteractiveCommandInt` — fold into arg-map emptiness? (decision)

**Decision: do NOT key slot eligibility off arg-map emptiness. Explicit
`default boolean fetchInteractiveInput()` on `LxCommandInt`; DELETE
`LxNonInteractiveCommandInt`. DEFAULT IS `true`** (revised per critic
C4-F4 / ruling R5): today's plain `LxCommandInt` occupies the interactive
slot, so default-true preserves exact BC behavior; only explicit opt-out
bypasses. Former `LxNonInteractiveCommandInt` implementers must override to
`false` (all 28 built-ins do — builtin-commands.md §3).

Justification from research:

- The marker's real semantics (inventory §2.3,
  `TerminalCommandControllerModule.java:97,107`) is "may run while another
  interactive command is active", NOT "has no args".
  Counter-example already in core: `LoadNetworkSecretsCommand`
  (`modules_secrets_management/LoadNetworkSecretsCommand.java`) occupies the
  interactive slot but reads no input — arg-emptiness would misclassify it, and
  the reverse case (an arg-driven command that still prompts, e.g. log-audit
  pickers) is exactly what QRE's 39 interactive files do today.
- Arg-map emptiness conflates *invocation shape* with *runtime behavior*; a
  command with all-optional args may still block on input. Explicit declaration
  is polymorphic-modular (protocol §6) and self-documenting in `--help`.
- Default `true` = zero-surprise migration (ruling R5): consumer commands
  that never read input can opt out later for concurrency (migration note,
  loop-06); commands migrating from the deleted marker MUST set `false` or
  they silently lose their concurrency bypass — flagged as the #1 consumer
  migration trap alongside the signature change.

### 1.4 Invocation/docs DTOs (new immutable types)

New package `io.github.dp3510.core.terminal.invocation` (implementation-side
data carriers; contracts stay in `interfaces/`). All immutable, `final`,
copy-on-construct, DP-3510 style (no lambdas/streams/var).

- **`TerminalCommandArgSpec`** — one declared argument:
  `String name` (canonical, kebab), `List<String> aliases` (e.g. `-n`, `--name`),
  `boolean required`, `boolean positional` (bare tokens fill positional args in
  declaration order), `boolean sensitive` (contract-04 amendment — marks args
  whose VALUES must be masked in approval rendering, `--change-args` echoes,
  `--help` examples, and the session-capture `maskedSegment` (ruling R2);
  needed for `env-edit`'s value arg per builtin-commands.md §5),
  `String description`, `String example`.
- **`TerminalCommandDocs`** — `String group` (contract-04 amendment — optional
  grouping label for registry-driven `$ help`; `null` → `"Application"`;
  built-ins use `Main` / `Status` / `Modules & secrets management` per
  builtin-commands.md §4), `String shortDescription` (one line, feeds
  `help`-listing table AND tab-completion right column), `String longDescription`,
  `List<TerminalCommandArgSpec> args` (declaration order preserved),
  `List<String> examples`, `List<String> notes`.
  Static factories `empty(String)` / `of(...)`. Feeds `<cmd> --help`.
- **`TerminalCommandInvocation`** — `String invocationId` (UNIQUE per
  dispatch — monotonic sequence or UUID assigned by the parser/executor;
  ruling R3: this is the `awaitCommandCompletion` key, NOT the command name,
  so duplicate-name invocations in one chain or concurrent chains never
  collide), `String commandName` (normalized bare name),
  `LinkedHashMap<String,String> arguments` (ordered name→raw value snapshot,
  unmodifiable), `boolean approved` (set by engine after `-y`/prompt — carried
  for audit/future use; the gate itself is engine-side), `String rawSegment`
  (source text for echo/audit), `String maskedSegment` (ruling R2 — raw
  segment with `sensitive=true` arg VALUES replaced by a mask token; used for
  session capture and any echo). `EMPTY` constant for no-arg programmatic
  calls (`invocationId="programmatic"`).
- **`TerminalCommandChain`** / **`TerminalCommandSegment`** — parsed logical
  line: ordered segments, each = `TerminalCommandInvocation` +
  `ChainGate` enum (`FIRST`, `ON_SUCCESS` for `&&`, `ALWAYS` for `&&*`).
  `TerminalCommandChain` additionally exposes **`String maskedLine()`**
  (critic C2r2-2): the FULL logical line re-rendered with every segment's
  `maskedSegment` joined by its gate tokens — per-segment `maskedSegment`
  alone is insufficient for session capture because a secret in a LATER
  segment would leak if only the first segment were masked. Defined here
  (contract-level) so both parser and executor share them; parser
  mechanics live in the engine section.

Arg value semantics: values are RAW strings — the terminal never interprets
them (PLAN confirmed scope: "terminal is a pure filter/encoder; commands
interpret string values themselves"). No type map. `--arg=value` and
`--arg value` both accepted by the parser; `-y`/`--help`/`--change-args` are
stripped as meta flags BEFORE arg validation so they never appear in the map.
Flag-style args (no value) are not in the contract — a declared arg always maps
to a string; boolean-ish args use `"true"`/`"false"`/`""` conventions documented
per command in its docs.

### 1.5 Meta-flag contract (extensible)

New interface `io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt`:

```java
public interface LxTerminalMetaFlagInt {
    /** canonical token(s), e.g. "-y", "--help", "--change-args" */
    List<String> fetchMetaFlagTokens();
    /** "-" single-dash short vs "--" long — informational for help/docs */
    String fetchMetaFlagSyntax();
    String fetchMetaFlagDescription();
    /** true when the flag consumes following tokens (e.g. --change-args --arg v) */
    boolean fetchMetaFlagTakesArguments();
    /**
     * Applies the flag to the pending invocation/approval flow.
     * Returns a ProcessingResult<TerminalMetaFlagOutcome> describing
     * CONTINUE (flag consumed, proceed), SHOW_HELP (print docs, stop),
     * REJECT (bad usage, print error, stop) — never throws.
     */
    ProcessingResult<TerminalMetaFlagOutcome> apply(
        TerminalCommandInvocation invocation,
        List<String> flagArguments,
        TerminalMetaFlagContext context);
}
```

`TerminalMetaFlagOutcome` — RESOLVED (critic C4-F8 / ruling R9): an immutable
final DTO class in `terminal.invocation`, NOT an enum — `apply` must carry
payloads an enum cannot: `Kind kind` (enum `CONTINUE | SHOW_HELP | REJECT`),
optional `TerminalCommandInvocation patchedInvocation` (for flags that
rewrite args), optional `String helpText` (for SHOW_HELP renderers that
compose docs), optional `String message` (REJECT reason). Immutable,
`ProcessingResult`-wrapped per DP-3510 boundary rules.
`TerminalMetaFlagContext` carries the services a flag may need (docs lookup
via terminal, output writer, invocation registry for id allocation) — keeps
flags dumb and testable.

Core ships three built-in meta flags (classes in engine-02; the three
`placeMetaFlag` registration calls are wired by loop-01 inside
`TerminalModule` construction — NOT `CommandSetterModule`, which cmd-05 owns).

| Flag | Tokens | Behavior |
|---|---|---|
| `LxApprovalYesMetaFlag` (`YesApprovalMetaFlagModule` impl) | `-y` | marks invocation approved; skips interactive approval. May appear anywhere in the segment. |
| `LxHelpMetaFlag` (`HelpMetaFlagModule`) | `--help`, `-h`? — DECIDE: only `--help` per PLAN ("No --MAN"; `-h` not requested) | prints `fetchCommandDocs()` formatted via `Output.formatTable`/AnsiText conventions; outcome SHOW_HELP, segment not executed. |
| `LxChangeArgsMetaFlag` (`ChangeArgsMetaFlagModule`) | `--change-args` | valid ONLY at the approval prompt (engine section); on the command line it is accepted and forces editable-approval mode (still requires confirmation). |

Upper layers register their own via `LxTerminalInt.placeMetaFlag(...)` /
`fetchMetaFlags()` — polymorphic, no core change needed.

### 1.6 `LxTerminalInt` changes

File: `interfaces/terminal/LxTerminalInt.java`.

- `invokeCommand(String commandName)` → **`invokeCommand(TerminalCommandInvocation invocation)`**
  (breaking). The raw-name convenience is dropped: programmatic callers
  (core-test-layer style `fetchCommand(name).processing()`) use
  `fetchCommand` + `execute(TerminalCommandInvocation.EMPTY)` directly.
  Also add `invokeCommand(String commandLine)` overload? DECISION: no — keep
  one entry point; the engine parses. (`invokeCommand` javadoc updated.)
- Add `ProcessingResult<Boolean> placeMetaFlag(LxTerminalMetaFlagInt metaFlag)`
  and `List<LxTerminalMetaFlagInt> fetchMetaFlags()` — same exists/replace
  semantics family as commands (place = keep-existing, replace = upsert-ish per
  current verified semantics).
- Add **`List<String> fetchCommandNames()`** (contract-04 amendment — adopted
  from planner-B's line-editor §2.1 / builtin-commands §4 requirement):
  immutable snapshot of all registered normalized command names, sorted.
  ONE seam serves registry-driven `$ help` grouping AND tab completion
  (`LxTerminalCompletionProviderInt`). Implemented via
  `COMMAND_REGISTRY.getRegisteredKeys()` (`RegistryModule.java:1035`) +
  normalization; returns an immutable copy so callers never iterate a live
  registry view (protocol §3 snapshot rule).
- `interruptActiveCommand`, `hasActiveInputCommand`, `fetchTerminalEnabled`
  unchanged in signature; javadoc updated: "interactive command" now means
  `fetchInteractiveInput()==true`.
- `fetchCommand`/`placeCommand`/`replaceCommand`/`removeCommand` signatures
  UNCHANGED (name normalization handles `$` internally) — this is what keeps
  all 4 overlay repos + QRE's 45 registrations source-compatible at the call
  site (only the `LxCommandInt` impl signature breaks).

### 1.7 `LxCommandControllerInt` changes

File: `interfaces/commands/LxCommandControllerInt.java`.

- `startCommand(String commandName, LxCommandInt command)` →
  **`startCommand(TerminalCommandInvocation invocation, LxCommandInt command)`**;
  command name comes from `invocation.fetchCommandName()`. Breaking; only
  caller is `TerminalModule.invokeCommand` + tests.
- `interruptActiveCommand()` — unchanged signature; contract change: invokes
  `command.interrupt()` unconditionally (default no-op), no more
  `instanceof LxInterruptibleCommandInt`.
- `writeCommandInput`, `hasActiveInputCommand`, `fetchActiveInputCommandName`,
  `waitForActiveCommand`, `fetchCommandInputStream` — UNCHANGED. The
  interactive-input slot mechanism survives (see terminal-loop.md §routing).
- `hasActiveInputCommand` semantics: active command with
  `fetchInteractiveInput()==true`.
- **NEW `awaitCommandCompletion`** (ruling R3 / C2-F3+C4-F3 — contract-02
  owns this method):

```java
/**
 * Waits up to timeoutMs for the dispatch of {@code invocation} to finish.
 * Keyed by invocation.fetchInvocationId() — UNIQUE per dispatch — so
 * duplicate command names and concurrent chains never collide (NOT keyed
 * by command name). Tracks ALL dispatched command threads (interactive and
 * non-interactive) in a BOUNDED map invocationId→Thread (cap =
 * TERMINAL_COMMAND_TRACKER_MAX_ENTRIES, default 64).
 * RETENTION LIFECYCLE (pinned, critic C4r2-N2): a completed entry is
 * RETAINED until it is awaited — completion does NOT evict it; a
 * completion racing ahead of its awaiter can never lose the outcome.
 * Eviction happens ONLY when the cap is exceeded (oldest-inserted-first)
 * or the entry is removed after a successful await; an entry evicted
 * before being awaited reports timeout→&&-failure.
 * SINGLE-AWAITER: at most one await per invocationId consumes the
 * retained entry; a second await on the same id returns immediately
 * (already-consumed → treated as completed, or timeout if still running).
 * PROGRAMMATIC PATH: dispatches without a terminal line (e.g.
 * invokeCommand callers, EMPTY invocation with invocationId
 * "programmatic") never block — awaitCommandCompletion on a
 * "programmatic"/untracked id returns false immediately rather than
 * waiting, and programmatic dispatches are not required to register
 * in the tracking map.
 * The dispatch-OUTCOME map (invocationId→ProcessingResult stored for
 * && gating) follows the SAME cap + retention/eviction rule
 * (critic C2r2-3): bounded by TERMINAL_COMMAND_TRACKER_MAX_ENTRIES,
 * retained until consumed by the chain executor or cap-evicted.
 * @return true when the dispatch completed within the timeout; false on
 *         timeout (caller maps to &&-failure outcome), when called from
 *         the command thread itself, or on interrupt (flag restored)
 */
public boolean awaitCommandCompletion(
    TerminalCommandInvocation invocation,
    long timeoutMs
);
```

  Rationale: `waitForActiveCommand` only tracks the single interactive
  slot; chains need per-dispatch completion for BOTH interactive and
  non-interactive segments. Timeout→`&&`-failure mapping is the chain
  executor's job (engine section); interactive-slot exclusivity stays
  governed by the existing single-active-command rule — a second
  interactive command in a concurrent chain is REJECTED by `startCommand`
  exactly as today (documented, not a deadlock — engine §5).

### 1.8 `LxTerminalProgress*` surface

**No changes.** `LxTerminalProgressRendererInt`,
`LxTerminalProgressBlockRendererInt`, `LxTerminalProgressRendererResolverInt`,
`LxMetricsLineBuilderInt`, `LxMetricsRowProviderInt`, `LxTerminalLeaseOwnerInt`
are footer-geometry-agnostic (research §3.5, inventory §2.1) — the reworked
prompt/completion rows compose through the same `TerminalFooterBlock` path.
Progress-bar blink/length fix is a separate non-breaking concern (planner-C).

### 1.9 `ModuleManager.getScanner()/setScanner()` seam — decision

**Keep unchanged.** ~45 consumer call sites (QRE `NextGenCommandSupport:377-407`
+ 39 files, feature-engine `TerminalInputReader`, MDC ×3, RTMDC base class)
assume `Scanner` over `CommandInputStreamModule` (`ModuleManager.java:668-704`;
fresh `Scanner` installed per interactive command at
`TerminalCommandControllerModule.java:122-123`). Under the new contract,
interactive commands still exist (`fetchInteractiveInput()==true`) and still
read via this seam during their migration window. New-contract arg-driven
commands need no scanner. `ModuleBuilderControllerModule.java:255-258`'s
`new Scanner(System.in)` fallback stays as-is (only fires when terminal never
started; documented limitation, not a new conflict — the raw-mode pump owns
stdin only after `TerminalModule.start()`).

### 1.10 `BackwardCompatibilityTest` implications

`core/src/test/java/io/github/dp3510/core/BackwardCompatibilityTest.java`
(53 lines) pins ONLY: `LxRemoteSecretsSourceInt` assignability,
`VaultServerAdapterModule.fetchSecrets` signature, `ProcessingResult`-returning
signatures on `CoreStarterModule`/`ModuleBuilderControllerModule`/
`DataLoadControllerModule`/secret loaders, and `boolean` returns on
`ModuleManager.add/replace/removeAdditionalModule`. **It pins nothing in
`interfaces/commands` or `interfaces/terminal`** — the breaking rework does not
trip it. Per protocol, the BC break still requires the explicit user approval
already granted (STATUS.md user directives, 2026-12-22) and japicmp is advisory
only (`pom.xml:307-342`, `breakBuildOn*=false`). No test changes needed for BC;
all terminal tests under `terminal/**` and `setters/CommandSetterModuleTest`
MUST be rewritten (they compile against removed interfaces).

## 2. DP-3510 style conformance notes

- All new types `final`/immutable where they carry security- or
  dispatch-relevant state (invocation args = approved inputs → immutable
  snapshot per protocol §3).
- `ProcessingResult` at every boundary; no exceptions escape module internals;
  meta-flag `apply` and parser return `ProcessingResult`, never throw.
- No lambdas/streams/`var` in production code (prior-art §2.11).
- Secrets: `env-edit`-style args may carry sensitive values → raw arg strings
  must NEVER be logged; approval rendering redacts args whose names match the
  secret-name conventions used by `EnvListCommand`/`EnvironmentInspectorTool`
  (SENSITIVE detection already exists there — reuse, don't reinvent).
- New env knobs required by protocol §7 (details in terminal-loop.md):
  `TERMINAL_HISTORY_MAX_SIZE`, `TERMINAL_MAX_CHAIN_SEGMENTS` — each needs a
  configurations module + `*-stats` surface + reload path.

## 3. Steps

### Step contract-01 — Rework LxCommandInt and add invocation/docs DTOs
- id: contract-01
- stage: implementation
- title: New LxCommandInt contract + immutable invocation/docs types
- goal: `LxCommandInt` exposes `processing(TerminalCommandInvocation)` returning `ProcessingResult<Boolean>`, default `interrupt()`, `fetchInteractiveInput()` (DEFAULT TRUE per ruling R5), `fetchCommandDocs()`; new DTOs `TerminalCommandInvocation` (incl. `invocationId` + `maskedSegment` per R2/R3), `TerminalCommandArgSpec`, `TerminalCommandDocs`, `TerminalCommandChain` (incl. `maskedLine()` per C2r2-2), `TerminalCommandSegment`, `ChainGate` in `io.github.dp3510.core.terminal.invocation`; `LxInterruptibleCommandInt` and `LxNonInteractiveCommandInt` deleted.
- depends_on: []
- touches: [interfaces/commands/LxCommandInt.java, interfaces/commands/LxInterruptibleCommandInt.java, interfaces/commands/LxNonInteractiveCommandInt.java, terminal/invocation/* (new package), interfaces/lifecycle/LxExecutableInt.java (javadoc only)]
- inputs: [sections/command-contract.md §1.1-1.4, research/core-terminal-inventory.md §2.1, PLAN.md confirmed scope]
- outputs: [reworked LxCommandInt.java, deleted marker interfaces, 6 new immutable DTO files]
- acceptance: (INSPECTION-BASED per ruling R7 — the module cannot compile until consumer steps land; consolidated mvn gates are engine-05/loop-01/test-05)
  - File/signature review: `LxCommandInt` declares `processing(TerminalCommandInvocation)→ProcessingResult<Boolean>`, `default interrupt()`, `default fetchInteractiveInput()==true`, `fetchCommandDocs()`, `execute()`/`execute(invocation)` bridges.
  - `TerminalCommandInvocation` is immutable (unmodifiable args map; `invocationId` unique-per-dispatch; `maskedSegment` present).
  - No `instanceof LxNonInteractiveCommandInt|LxInterruptibleCommandInt` remains under interfaces/.
  - Isolated javac check of the new DTO package permitted (`javac` on the package alone where deps allow).
- size: one module boundary (interfaces/commands + one new DTO package)

### Step contract-02 — Meta-flag contract and LxTerminalInt surface update
- id: contract-02
- stage: implementation
- title: LxTerminalMetaFlagInt + TerminalMetaFlagOutcome/Context + LxTerminalInt/LxCommandControllerInt signature updates
- goal: extensible meta-flag interface; `LxTerminalInt` gains `placeMetaFlag`/`fetchMetaFlags` and `invokeCommand(TerminalCommandInvocation)`; `LxCommandControllerInt.startCommand` takes `(TerminalCommandInvocation, LxCommandInt)` and gains `awaitCommandCompletion(invocation, timeoutMs)` (§1.7, ruling R3 — keyed by `invocationId`, bounded map + eviction, timeout→&&-failure); normalization strips `$` and enforces kebab/reserved-name rules (documented in javadoc; enforcement implemented in loop-01).
- depends_on: [contract-01]
- touches: [interfaces/commands/LxTerminalMetaFlagInt.java (new), interfaces/commands/LxCommandControllerInt.java, interfaces/terminal/LxTerminalInt.java, terminal/invocation/TerminalMetaFlagOutcome.java (DTO per C4-F8) + TerminalMetaFlagContext.java (new)]
- inputs: [sections/command-contract.md §1.5-1.7, research/ecosystem-consumers.md §4.4 (overlay constraints)]
- outputs: [new meta-flag interface + outcome/context types, updated LxTerminalInt/LxCommandControllerInt]
- acceptance: (INSPECTION-BASED per ruling R7)
  - File/signature review: `LxTerminalMetaFlagInt.apply` returns `ProcessingResult<TerminalMetaFlagOutcome>`; `TerminalMetaFlagOutcome` is an immutable DTO with `Kind{CONTINUE,SHOW_HELP,REJECT}` + optional patchedInvocation/helpText/message.
  - `invokeCommand`/`startCommand`/`awaitCommandCompletion` signatures reference `TerminalCommandInvocation`; `awaitCommandCompletion` javadoc documents invocationId keying, bounded map, RETENTION lifecycle (completed entries retained until awaited or cap-evicted — C4r2-N2), single-awaiter, programmatic-id non-blocking path, outcome-map bound (C2r2-3), timeout semantics.
  - Javadoc documents `$`-alias normalization and reserved-name rule.
- size: one class group (command/terminal interfaces)

### Step contract-03 — MERGED into test-01 (planner-B)

DELETED per ruling R8: normalization/reserved-name/`fetchCommandNames`
snapshot tests are ONE deliverable owned by planner-B's `test-01`
(verification-publication-docs.md §3). `TerminalModuleTest` rewrite has ONE
owner: loop-01. No contract-03 step remains; nothing depended on it
(contract-04 depends only on contract-01/02 — no cycle).

### Step contract-04 — Contract amendment bundle: fetchCommandNames + docs.group + argSpec.sensitive
- id: contract-04
- stage: implementation
- title: Listing seam + grouping + sensitivity flags on the command contract
- goal: `LxTerminalInt.fetchCommandNames()` DECLARATION ONLY (§1.6 — the `TerminalModule` implementation is loop-01's, per ruling R8 touch-split), `TerminalCommandDocs.group`, `TerminalCommandArgSpec.sensitive` (§1.4) — the three small additions required by planner-B's completion provider, group-aware `$ help`, and `env-edit` approval/masking (builtin-commands.md §4-5, line-editor.md §2.1). ADOPTED per orchestrator ruling — all three agreed; no disagreements.
- depends_on: [contract-01, contract-02]
- touches: [interfaces/terminal/LxTerminalInt.java (fetchCommandNames signature + javadoc only), terminal/invocation/TerminalCommandDocs.java, terminal/invocation/TerminalCommandArgSpec.java]
- inputs: [sections/builtin-commands.md §4-5, sections/line-editor.md §2.1, sections/command-contract.md §1.4/§1.6]
- outputs: [amended interfaces + DTO field additions; `fetchCommandNames` IMPLEMENTATION is loop-01's output]
- acceptance:
  - `fetchCommandNames()` returns immutable sorted snapshot; `$`-alias and bare registrations both listed once under canonical name.
  - `TerminalCommandDocs.group == null` documented as `"Application"` default.
  - `TerminalCommandArgSpec.sensitive` javadoc states redaction obligation for approval rendering + `--help` examples.
- size: one class group (3 small contract additions)
