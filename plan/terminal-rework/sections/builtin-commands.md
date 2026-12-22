# Section — built-in commands rewrite (all 28 + 1 new stats command)

Author: planner-B. Status: DRAFT for critic loop.
Evidence: `research/core-terminal-inventory.md` §2.4 (full 28-command table),
§2.7 (per-command tests); `research/ecosystem-consumers.md` §4.4 (overlay
constraints), §3.4-3.5 (`replaceCommand("$ help")`/`("$ all-stats")`/
`("$ rb-modules")`/`("$ mod-stats")` overlays in 4 consumer repos);
`research/prior-art-and-external.md` §2.8,10 (registry-driven help, strict
output conventions); direct reads of `setters/CommandSetterModule.java` (28
`placeCommand` calls, `:82-140`), `available_commands/main/HelpCommand.java`,
`available_commands/status/AllStatusCommand.java`,
`available_commands/modules_secrets_management/EnvVarInspectCommand.java`,
`interfaces/terminal/LxTerminalInt.java`, `registry/RegistryModule.java:1035`.
Contract basis: `sections/command-contract.md` §1.2-1.5
(`processing(TerminalCommandInvocation)` → `ProcessingResult<Boolean>`,
`fetchCommandDocs()`, `fetchInteractiveInput()`, `interrupt()` default,
meta flags, `$`-alias normalization).

## 0. Coordination status — RESOLVED by orchestrator ruling (FINAL)

`sections/terminal-loop.md` (planner-A) overlapped this section on built-in
rewrites, `$ help`, and the configurations module. Orchestrator rulings:

- **Interactive rule ADOPTED from this section (§3)**: hybrid
  `fetchInteractiveInput()`+`getScanner()` survives; declared args and prompts
  coexist (args pre-fill, prompts collect the rest). Approval gates on
  SUPPLIED NON-META ARGS ONLY (critic round-3 correction — supplied, not
  declared); interactive prompting itself is consent — no approval
  for arg-less interactive commands.
- **Group-aware `$ help` ADOPTED from this section (§4)**: `TerminalCommandDocs`
  carries an optional `group` label; built-ins keep Main/Status/Modules &
  secrets management groups; upper-layer commands default to `"Application"`.
- **`TerminalConfigurationsModule` + builder + `$ term-stats` + reload owned by
  planner-A `config-01`** — this section consumes, never recreates (cmd-02
  does NOT create `TerminalStatsCommand`; config-01 owns the class AND its
  `placeCommand` registration; cmd-05 verifies the resulting 29 registrations).
- **`LxTerminalInt.fetchCommandNames()` owned by planner-A `loop-01`** —
  consumed here for registry-driven help and by editor-02 for completion.
- **`CommandDocsFormatterModule` has ONE owner: planner-A `engine-02`** —
  cmd-01 consumes it (shared by `--help` meta flag and `help <cmd>`).
- planner-A's loop-03/loop-04 built-in rewrite steps are superseded by this
  section's cmd-01..05 (orchestrator assigns built-ins to planner-B).

## 1. Inventory (confirmed: 28 built-ins, mandate's "27" was off by one)

Registered in `CommandSetterModule.setBuildInCommands` (`:82-140`) — all names
keep the `"$ name"` call-site form (normalization strips `$` per
command-contract §1.1, so call sites need no change; bare names also accepted).

| # | Registry name | Class | Package | Current interface | Interactive input today |
|---|---|---|---|---|---|
| 1 | `$ help` | `HelpCommand` | main | LxNonInteractiveCommandInt | no |
| 2 | `$ clear` | `ClearCommand` | main | LxNonInteractiveCommandInt | no |
| 3 | `$ gc` | `GcCommand` | main | LxNonInteractiveCommandInt | no |
| 4 | `$ start` | `StartCommand` | main | LxNonInteractiveCommandInt | no |
| 5 | `$ stop` | `StopCommand` | main | LxNonInteractiveCommandInt | no |
| 6 | `$ interrupt` | `InterruptCommand` | main | LxNonInteractiveCommandInt | no |
| 7 | `$ terminate` | `TerminateCommand` | main | LxNonInteractiveCommandInt | no |
| 8 | `$ all-stats` | `AllStatusCommand` | status | LxNonInteractiveCommandInt | no |
| 9 | `$ main-stats` | `MainStatusCommand` | status | LxNonInteractiveCommandInt | no |
| 10 | `$ rtm-stats` | `RuntimeStatusCommand` | status | LxNonInteractiveCommandInt | no |
| 11 | `$ dbg-stats` | `DebuggingStatusCommand` | status | LxNonInteractiveCommandInt | no |
| 12 | `$ ntw-stats` | `NetworkStatusCommand` | status | LxNonInteractiveCommandInt | no |
| 13 | `$ vlt-stats` | `VaultStatusCommand` | status | LxNonInteractiveCommandInt | no |
| 14 | `$ cli-stats` | `ClientsStatusCommand` | status | LxNonInteractiveCommandInt | no |
| 15 | `$ sec-stats` | `AllSecretsStatusCommand` | status | LxNonInteractiveCommandInt | no |
| 16 | `$ prf-stats` | `PerfStatsCommand` | status | LxNonInteractiveCommandInt | no (toggles live row OR prints section) |
| 17 | `$ mod-stats` | `AdditionalModulesStatsCommand` | status | LxNonInteractiveCommandInt | no |
| 18 | `$ log-sessions` | `LogSessionsCommand` | status | LxNonInteractiveCommandInt | no |
| 19 | `$ log-audit` | `LogsAuditCommand` | status | LxCommandInt (interactive) | YES — `ModuleManager.getScanner()` pickers |
| 20 | `$ exe-stats` | `ExecutionStatsCommand` | status | LxNonInteractiveCommandInt | no |
| 21 | `$ exe-status` | `ExecutionStatusCommand` | status | LxNonInteractiveCommandInt | no |
| 22 | `$ env` | `EnvListCommand` | modules_secrets_management | LxNonInteractiveCommandInt | no |
| 23 | `$ env-var` | `EnvVarInspectCommand` | modules_secrets_management | LxCommandInt (interactive) | YES — prompt loop `:56-77` |
| 24 | `$ env-edit` | `EditEnvironmentVariableCommand` | modules_secrets_management | LxCommandInt (interactive) | YES — name+value prompts `:58-98` |
| 25 | `$ rb-tools` | `RebuildToolsCommand` | modules_secrets_management | LxNonInteractiveCommandInt | no |
| 26 | `$ rb-modules` | `BuildModulesCommand` | modules_secrets_management | LxNonInteractiveCommandInt | no |
| 27 | `$ ld-ntw-sec` | `LoadNetworkSecretsCommand` | modules_secrets_management | LxCommandInt (interactive slot, NO input) | no — latent misclassification |
| 28 | `$ rm-sec` | `RemoveSecretsCommand` | modules_secrets_management | LxNonInteractiveCommandInt | no |

Plus ONE new built-in added by this initiative: `$ term-stats`
(`TerminalStatsCommand`, status package) — the protocol-§7 stats surface for
all new `TERMINAL_*` env knobs. **Owned by planner-A `config-01`** (class +
registration); this section's cmd-05 verifies the 29th registration.

## 2. Rewrite rules applied to every command

Each command class is rewritten in place (same FQN, same package) to:

```java
public class XCommand implements LxCommandInt {
    @Override
    public ProcessingResult<Boolean> processing(TerminalCommandInvocation invocation) {
        // existing body adapted: void -> wrapped result; invocation args consumed where declared
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        // shortDescription (feeds $ help + tab-completion right column)
        // longDescription/examples/notes where useful
        // args: TerminalCommandArgSpec list (empty for arg-less commands)
    }
}
```

Rules:

- **`processing` returns `ProcessingResult<Boolean>`** — `data=true` is the
  `&&` chain gate (command-line-engine.md §5). Existing bodies already produce
  `ProcessingResult` internally; the outer method returns the honest outcome
  (success on completed work, error on failure, WARNING on user-decline).
- **`interrupt()`**: default no-op inherited — none of the 28 needs an
  override (none implements `LxInterruptibleCommandInt` today; only
  `TerminalProgressCommandAdapter` does, outside this set).
- **`fetchInteractiveInput()` — MANDATORY explicit override (critic
  round-3, C4r2-N1)**: the `LxCommandInt` default is `true` (BC — old
  `LxCommandInt` impls were interactive by default). EVERY rewritten
  built-in MUST explicitly declare the method: `return false` for all
  non-interactive commands (the 24 + `ld-ntw-sec`), `return true` only for
  `log-audit`, `env-var`, `env-edit`. A missing override silently makes a
  stats command occupy the interactive stdin slot — `cmd-05`'s setter test
  asserts the flag per command.
- **Docs metadata**: `shortDescription` reuses the exact strings from today's
  `HelpCommand` tables (`HelpCommand.java:24-57`) so `$ help` output stays
  recognizable; `longDescription`/`examples` added where the command has
  non-obvious behavior (env-edit, log-audit, rb-modules, ld-ntw-sec).
- **Output conventions**: all printed output keeps `Output.formatTable` /
  `AnsiText` / `LogOutputModule.printCommandOutput` strict-table style
  (prior-art §2.10). No new print paths.
- **Secrets**: `env-edit`/`env-var`/`sec-stats`/`rm-sec`/`ld-ntw-sec` keep
  existing redaction (`EnvironmentInspectorTool`, `EnvListCommand` SENSITIVE
  detection); arg VALUES for sensitive names must never be logged — approval
  rendering redaction is engine-side (engine-03), commands just consume the
  map. `env-edit`'s `value` arg is sensitive-by-name — its docs `example`
  must show a placeholder, never a real value.
- **No `LxNonInteractiveCommandInt`/`LxInterruptibleCommandInt` references
  remain** after the rewrite (interfaces deleted by contract-01).

## 3. Interactive-input survival rule (decision + open question)

**Proposed rule (recommended):** interactive input survives via
`fetchInteractiveInput() == true` + `ModuleManager.getScanner()`, INDEPENDENT
of the arg map. Declared args and interactive prompts MAY coexist: declared
args pre-fill, prompts collect whatever is still missing. Concretely:

| Command | `fetchInteractiveInput()` | Args declared | Behavior |
|---|---|---|---|
| `log-audit` | `true` | none | unchanged interactive pickers (`promptSelection`, max 3 attempts, `cancel`/`quit`) |
| `env-var` | `true` | optional positional `name` | `env-var FOO` inspects directly; bare `env-var` keeps today's prompt loop |
| `env-edit` | `true` | optional positionals `name`, `value` | args pre-fill; missing pieces prompted as today; `value` absent → prompt (never logged) |
| `ld-ntw-sec` | **`false`** (CHANGED) | none | reads no input — the interactive slot was a latent misclassification (inventory §4); freeing it lets `env-var` etc. run concurrently. **Behavior change**: previously blocked other interactive commands while loading secrets; now doesn't. Documented in migration notes. |
| all other 24 built-ins (+ `term-stats`, owned by config-01) | `false` — **EXPLICIT override REQUIRED** (critic round-3: the interface default is now `true` for BC; every rewritten non-interactive command MUST declare `@Override public boolean fetchInteractiveInput() { return false; }` — see §2 rule) | per-command (mostly none) | pure arg-map commands |

**Approval interaction**: a command WITH ≥1 supplied arg requires
`-y`/approval (engine §4); arg-less invocations run without approval. So
`env-var FOO` prompts for approval (has an arg), bare `env-var` does not —
then prompts interactively. This is consistent: interactive prompting is
itself user consent. **RESOLVED by orchestrator ruling (wording corrected
critic round-3)**: approval gates on SUPPLIED NON-META args only — an
invocation with zero supplied args never triggers approval even if the
command declares arg specs; interactive prompting = consent (this section's
proposal adopted).

`ModuleManager.getScanner()` seam is UNCHANGED (command-contract §1.9 —
~45 consumer call sites depend on it); interactive commands keep reading
`scanner.nextLine()` inside `processing(invocation)` exactly as today. The
per-command fresh `Scanner` install at
`TerminalCommandControllerModule.java:122-123` now keys off
`fetchInteractiveInput()` instead of `instanceof`.

## 4. `$ help` — registry-driven rewrite

`HelpCommand.processing(invocation)` becomes dynamic:

- Optional positional arg `command` (declared in docs): `help` alone →
  registry listing; `help env-var` → that command's full docs (same renderer
  as `<cmd> --help`). **Formatter ownership (orchestrator ruling):**
  `terminal/tools/CommandDocsFormatterModule` is created by planner-A step
  **engine-02** (it also renders `<cmd> --help`); HelpCommand CONSUMES it —
  cmd-01 does not create it.
- Listing: enumerate via **`LxTerminalInt.fetchCommandNames()`** (owned by
  planner-A step loop-01 — RESOLVED; immutable sorted snapshot of bare
  normalized names). For each name: `fetchCommand(name).fetchCommandDocs()` →
  `shortDescription`. Commands whose docs are absent/default still list
  (fallback short description = class simple name per contract-01 default).
- **Grouping**: `TerminalCommandDocs` gains optional `group` label —
  contract-level addition (ADOPTED by orchestrator ruling; lands via
  contract-04 or contract-01 — see §8 Q-cmd-2). Built-ins set `Main` / `Status` /
  `Modules & secrets management` matching today's three tables
  (`HelpCommand.java:60-63`); upper-layer commands default to group
  `"Application"` (derived from docs.group == null). Output keeps
  `Output.formatTable` strict tables via `LogOutputModule.printCommandOutput`.
- **Replaceability preserved**: upper layers `replaceCommand("help"/"$ help")`
  exactly as today (ecosystem §4.4 — 4 repos overlay it); registry-driven
  content means L1/L2 commands appear automatically with no core change.
- Deterministic order: sort by (group order-of-first-appearance? NO —
  alphabetical within group, groups ordered Main → Status → Modules & secrets
  management → Application → others alphabetical). Spec: groups sorted by
  first-registered order is fragile; use fixed core-group order then
  alphabetical, remaining groups alphabetical. Document.

## 5. Per-command arg/docs specification

Arg-less commands declare `fetchCommandDocs()` with `shortDescription` +
`longDescription` only. Commands with args:

| Command | Args (`TerminalCommandArgSpec`) |
|---|---|
| `help` | positional `command` (optional) — name of command to show full docs for |
| `env-var` | positional `name` (optional) — env var to inspect; interactive fallback |
| `env-edit` | positional `name` (optional), positional `value` (optional, SENSITIVE) — interactive fallback for missing |
| `log-audit` | none (interactive pickers remain the interface) |
| `prf-stats` | optional flag-style arg? — DECISION: none; interactive-console detection already chooses toggle-vs-print (`PerfStatsCommand.java:40-71`) |

All other commands: no args. Positional args use `positional=true`; commands
interpret raw string values themselves (contract §1.4 — no type map).
`env-edit value` sensitivity: docs mark it sensitive; approval rendering
redacts by name convention (engine-03 reuses `EnvironmentInspectorTool`
SENSITIVE detection — the arg NAME `value` alone isn't secret-looking, so
`env-edit` docs should name the arg something self-describing like
`new-value`? DECISION: keep `value`, and env-edit's docs `notes` document
that the approval prompt redacts it via command-declared sensitivity —
REQUIRES contract support: `TerminalCommandArgSpec` gains optional
`boolean sensitive` — ANOTHER small contract addition, flag alongside
`group`/`fetchCommandNames` as the "contract-04 amendments" bundle for
planner-A). If the bundle is rejected, fallback: approval redaction keys off
a hardcoded sensitive-name list that includes `value` when command is
`env-edit` — uglier; prefer the spec flag.

## 6. CommandSetterModule registration updates

- All 28 `placeCommand("$ name", new XCommand())` calls stay textually
  identical (normalization handles `$`); implementations now satisfy the new
  `LxCommandInt`.
- `$ term-stats` registration is owned by **config-01** (planner-A) — it
  creates `TerminalStatsCommand` AND its `placeCommand`; this section only
  VERIFIES the resulting 29 registrations in cmd-05. The command prints every
  effective `TERMINAL_*` value (protocol-§7 stats surface; the knob set is
  declared by config-01 — see line-editor.md §3).
- `InterruptCommand(terminal)` ctor unchanged (`LxTerminalInt` ref still
  valid; `interruptActiveCommand()` signature unchanged per contract-02).
- CommandSetterModuleTest rewritten (registration assertions now also check
  `fetchCommandDocs()` non-null and interactive flags, and that `term-stats`
  is present).

## 7. Steps

### Step cmd-01 — Rewrite main package commands (7)
- id: cmd-01
- stage: implementation
- title: `available_commands/main/*` → new LxCommandInt contract
- goal: HelpCommand (registry-driven per §4 — depends on loop-01's fetchCommandNames + contract docs.group), ClearCommand, GcCommand, StartCommand, StopCommand, InterruptCommand, TerminateCommand all implement `processing(TerminalCommandInvocation)` + `fetchCommandDocs()`; HelpCommand CONSUMES `CommandDocsFormatterModule` (created by engine-02 — do not recreate).
- depends_on: [contract-01, contract-02, contract-04 (docs.group + argSpec.sensitive only — fetchCommandNames is loop-01's), engine-02, loop-01]
- touches: [terminal/available_commands/main/*.java (7 files), setters/CommandSetterModule.java (no change needed for these), src/test/.../available_commands/main/*Test.java (7 rewrites)]
- inputs: [sections/builtin-commands.md §2-5, HelpCommand.java, command-contract.md §1.4]
- outputs: [7 rewritten commands + updated tests]
- acceptance:
  - INSPECTION-based until test-05 (ruling C3-B2 — mvn cannot pass mid-rework): each command's `processing(TerminalCommandInvocation)` returns honest `ProcessingResult<Boolean>`; `fetchCommandDocs()` non-null with shortDescription matching the old HelpCommand table strings.
  - `help` lists ALL registered commands incl. a test-registered fake command; `help env-var` renders full docs via the shared formatter; tables use `Output.formatTable`. (Behavior verified by tests authored here, executed at test-05.)
  - Every rewritten command EXPLICITLY overrides `fetchInteractiveInput()` (`false` for all 7 — interface default is `true`, critic round-3 C4r2-N1).
- size: one package group (7 small classes + 1 shared formatter)

### Step cmd-02 — Rewrite status stats commands (12; term-stats consumed from config-01)
- id: cmd-02
- stage: implementation
- title: `available_commands/status/*` stats commands → new contract
- goal: AllStatusCommand (delegation list updated: `processing(invocation)` signatures on section commands; `term-stats` inclusion in the all-stats dump decided by config-01's command — verify wiring, do not create the class), MainStatusCommand, RuntimeStatusCommand, DebuggingStatusCommand, NetworkStatusCommand, VaultStatusCommand, ClientsStatusCommand, AllSecretsStatusCommand, AdditionalModulesStatsCommand, PerfStatsCommand, ExecutionStatsCommand, ExecutionStatusCommand rewritten. `TerminalStatsCommand` itself is NOT created here — config-01 owns it.
- depends_on: [contract-01, contract-02, config-01]
- touches: [terminal/available_commands/status/*.java (12 files — TerminalStatsCommand.java EXCLUDED, owned by config-01), src/test/.../available_commands/status/*Test.java]
- inputs: [sections/builtin-commands.md §2-3, modules/TerminalConfigurationsModule.java (config-01 output), modules/ProgressModule.java]
- outputs: [12 rewritten status commands]
- acceptance:
  - `all-stats` output includes whatever terminal-config section config-01 wires; `term-stats` (config-01's command) prints every knob with effective (env-resolved) values — verified, not authored here.
  - Every rewritten command EXPLICITLY overrides `fetchInteractiveInput(){return false;}` (12/12 non-interactive; critic round-3 C4r2-N1).
  - INSPECTION-based until test-05 (ruling C3-B2): signatures/docs consistent across the package; tests authored, run at test-05.
- size: one package group (mechanical signature+docs rewrite)

### Step cmd-03 — Rewrite status log commands (2)
- id: cmd-03
- stage: implementation
- title: LogSessionsCommand + LogsAuditCommand → new contract (interactive preserved)
- goal: LogSessionsCommand arg-less rewrite; LogsAuditCommand keeps interactive pickers (`fetchInteractiveInput()=true`, `getScanner()` reads) inside `processing(invocation)`; both declare docs.
- depends_on: [contract-01, contract-02]
- touches: [terminal/available_commands/status/LogSessionsCommand.java, terminal/available_commands/status/LogsAuditCommand.java, corresponding tests]
- inputs: [sections/builtin-commands.md §3, LogsAuditCommand.java]
- outputs: [2 rewritten commands]
- acceptance:
  - Interactive picker flow unchanged (simulated scanner input in tests); interrupt checks (`Thread.isInterrupted()` per file) preserved.
  - `LogsAuditCommand` explicitly returns `fetchInteractiveInput()=true`; `LogSessionsCommand` explicitly returns `false` (no reliance on defaults — critic round-3 C4r2-N1).
  - INSPECTION-based until test-05 (ruling C3-B2).
- size: one class group (2 commands, one interactive)

### Step cmd-04 — Rewrite mgmt commands (7)
- id: cmd-04
- stage: implementation
- title: `modules_secrets_management/*` → new contract with arg-or-prompt hybrid
- goal: EnvListCommand, EnvVarInspectCommand, EditEnvironmentVariableCommand, RebuildToolsCommand, BuildModulesCommand, LoadNetworkSecretsCommand (`fetchInteractiveInput()`→false fix), RemoveSecretsCommand rewritten per §3 table; env-var/env-edit implement arg-or-interactive-prompt; env-edit `value` arg marked sensitive (contract-04).
- depends_on: [contract-01, contract-02, contract-04]
- touches: [terminal/available_commands/modules_secrets_management/*.java (7 files), corresponding tests]
- inputs: [sections/builtin-commands.md §3,§5, EnvVarInspectCommand.java, EditEnvironmentVariableCommand.java]
- outputs: [7 rewritten commands]
- acceptance:
  - `env-var FOO` works arg-driven AND requests approval; bare `env-var` prompts as today; `env-edit NAME VAL` pre-fills both prompts.
  - `ld-ntw-sec` no longer occupies the interactive slot (test: start ld-ntw-sec then env-var concurrently).
  - **Sensitive-arg masking (ruling C2-F2, cmd-04-owned part)**: `env-edit`'s `value` arg spec sets `sensitive=true` (contract-04 `TerminalCommandArgSpec.sensitive`); a test asserts the approval/help rendering MASKS the value (masking engine itself is engine-03/engine-05's acceptance — this step supplies the flag + the command-side assertion).
  - Secret values never appear in logs/approval text.
  - Explicit `fetchInteractiveInput()`: `true` ONLY for `env-var`/`env-edit`; `false` for the other 5 incl. `ld-ntw-sec` (its interactive-slot fix becomes an explicit override, not a default accident — critic round-3 C4r2-N1).
  - INSPECTION-based until test-05 (ruling C3-B2).
- size: one package group (7 commands, 3 interactive-hybrid)

### Step cmd-05 — CommandSetterModule registration verification + test rewrite
- id: cmd-05
- stage: implementation
- title: Verify 29 registrations (28 built-ins + config-01's term-stats) + CommandSetterModuleTest rewrite
- goal: §6 — NO new placeCommand calls from this section (term-stats registration is config-01's); verify all 29 registrations resolve; setter test asserts docs/interactive flags incl. term-stats presence.
- depends_on: [cmd-01, cmd-02, cmd-03, cmd-04, config-01]
- touches: [setters/CommandSetterModule.java, src/test/.../setters/CommandSetterModuleTest.java]
- inputs: [sections/builtin-commands.md §6]
- outputs: [updated setter + test]
- acceptance: 29 commands registered incl. `term-stats` (config-01's); setter test rewritten asserting per-command `fetchInteractiveInput()` flags — `true` exactly for {log-audit, env-var, env-edit}, `false` for all others INCLUDING `term-stats` (covers config-01's command on planner-B's side; planner-A must apply the same override in config-01 — relayed) — INSPECTION-based until test-05 (ruling C3-B2); `CommandSetterModuleTest` green at test-05.
- size: one concern

## 8. Open questions / assumptions (commands)

- **Q-cmd-1 RESOLVED**: approval gates on SUPPLIED NON-META args only (zero supplied args ⇒ no approval, regardless of declared specs); interactive prompting = consent (orchestrator ruling, §3; wording corrected critic round-3).
- **Q-cmd-2**: remaining contract-04 amendment bundle is now just
  `TerminalCommandDocs.group` + `TerminalCommandArgSpec.sensitive`
  (`fetchCommandNames()` RESOLVED — owned by loop-01). Group-aware help and
  env-edit redaction were ADOPTED by orchestrator ruling, so these two
  additions are required for the adopted design; if contract-04 lands without
  them, fallbacks documented per-item (§4 grouping degrades to single table,
  §5 sensitivity falls back to hardcoded name list).
- **Assumption A-cmd-1**: `$ term-stats` as 29th built-in is protocol-mandated (§7 stats surface), not scope creep.
- **Assumption A-cmd-2**: `help <cmd>` reuse of `--help` renderer is desirable UX; if critics find it scope creep it degrades to listing-only (arg stays declared but ignored → NO, keep — it's ~10 lines via shared formatter).
- **Risk R-cmd-1**: `AllStatusCommand` delegation now calls `processing(invocation)` on section commands — must pass a shared/empty invocation or per-section invocation; spec: `TerminalCommandInvocation.EMPTY`.
- **Risk R-cmd-2**: upper-layer `replaceCommand("$ help")` overlays replace the registry-driven help with their own — preserved by design; core's L2HelpCommand equivalents unaffected.
