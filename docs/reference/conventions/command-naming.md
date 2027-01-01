# Command naming conventions

Canonical rules and registry for every `$` terminal command shipped by core
(`io.github.dp3510.core`). This page is the **single owner** of command naming: any step that
adds, renames, or removes a `$` command must update this registry. Layers above core (SDK, L1,
L2) register their own commands through their layer `CommandSetterModule`s and must follow the same
rules, but their rows live in their own repositories' docs.

Commands are placed by `io.github.dp3510.core.setters.CommandSetterModule`
(`setMainCommands` / `setStatusCommands` / `setModulesAndSecretsManagementCommands`) on a fresh
`TerminalModule`; names are normalized to lowercase by `TerminalModule.normalizeCommandName`
before lookup, so `$ Help` and `$ help` resolve to the same command.

## Rules

- **R1. Format**: `$ <kebab-case>`, lowercase ASCII, digits allowed, `-` separators only. No
  spaces beyond the `$ ` prefix, no underscores, no camelCase, no abbreviations without a
  documented prefix table.
- **R2. Verb-noun / noun-verb families**: commands are `<scope>-<action>` or `<action>` for
  global scope. Scope prefixes are the SHORT module codes (below), never full words when a
  code exists.
- **R3. Suffix vocabulary**:
  - `-stats` → configuration/state SNAPSHOT (point-in-time table; non-interactive).
  - `-status` → LIVE process state (`$ exe-status` is the first user; kept for consumers).
  - `list-<noun>` / `<noun>-list`? → listing commands use `list-<noun>` ONLY outside group
    namespaces; inside a module family the bare noun or `<scope>-<noun>` form wins
    (e.g. `$ var` already lists variables — do not create `$ list-var`).
  - `load` = initial load; `reload`/`rb-*` = rebuild/refresh boundary preserved.
  - `force-` = job-modifier prefix for forced/destructive variants.
- **R4. Module scope codes** (short prefixes): `rtm` runtime · `dbg` debugging · `ntw` network ·
  `vlt` vault · `cli` clients · `sec` secrets · `prf` performance · `mod` modules ·
  `var` variables · `log` logs/audit · `exe` execution (reserved, this initiative).
  New modules MUST register their code here BEFORE shipping commands.
- **R5. Global commands** (no scope): lifecycle `start/stop/interrupt/terminate/clear/help/gc` —
  single verbs, no prefix. New global commands must justify why they are not module-scoped.
- **R6. Audit/inspection family**: `log-sessions` (list) + `log-audit` (audit) — `log-` scope,
  noun-first for listing (`<scope>-<noun>`), verb-last for actions (`<scope>-<verb>`).
  Generalizes: listing = `<scope>-<plural-noun>`; action = `<scope>-<verb>`.
- **R7. Hidden aliases**: allowed ONLY during a rename transition window (strict-output used
  them, then removed them — "zero aliases" end state). New commands ship WITHOUT aliases;
  renames may carry a hidden alias for one release then remove it.
- **R8. Interactive vs non-interactive**: picker/selection commands declare
  `LxCommandInt.fetchInteractiveInput() == true` and read stdin via
  `ModuleManager.getScanner()`; pure snapshot/table commands override it to `false` and stay
  available while an interactive command holds the single input slot. (The former
  `LxNonInteractiveCommandInt` marker was removed — `fetchInteractiveInput()==false` is its
  replacement, and every built-in declares the flag explicitly.) Naming does not encode this —
  behavior does — but the registry states it per command.
- **R9. Removal**: renamed/removed commands are deleted outright (no deprecation shims in
  command names — confirmed "no backward compatibility").
- **R10. New-command checklist**: pick scope code → noun/verb per R6 → kebab-case → register in
  the layer `CommandSetterModule` → add a row to the registry table below → add the command to `$ help`
  text → no alias unless transition.

## Scope codes

| Code | Module | Example commands |
|------|--------|------------------|
| `rtm` | runtime | `$ rtm-stats` |
| `dbg` | debugging | `$ dbg-stats` |
| `ntw` | network | `$ ntw-stats`, `$ ld-ntw-sec` |
| `vlt` | vault | `$ vlt-stats` |
| `cli` | clients | `$ cli-stats` |
| `sec` | secrets | `$ sec-stats`, `$ rm-sec` |
| `prf` | performance | `$ prf-stats` |
| `mod` | additional modules | `$ mod-stats`, `$ rb-modules` |
| `var` | variables | `$ var`, `$ var-get`, `$ var-set` |
| `log` | logs/audit | `$ log-sessions`, `$ log-audit`, `$ log-retention` |
| `exe` | execution | `$ exe-stats`, `$ exe-status` |
| *(none)* | global | `$ help`, `$ start`, `$ stop`, `$ gc`, … |

## Command registry

Every command currently placed by `CommandSetterModule` (39 `placeCommand` registrations as of
the `2.1.0` dev line). Kind uses the R3 vocabulary: `stats` = snapshot, `list` = listing,
`action` = command/operation, `lifecycle` = start/stop family.

### Main (global scope)

| Command | Scope | Kind | Interactive | Class | Description |
|---------|-------|------|-------------|-------|-------------|
| `$ help` | global | action | no | `HelpCommand` | outputs all available commands |
| `$ clear` | global | action | no | `ClearCommand` | clears the terminal screen |
| `$ gc` | global | action | no | `GcCommand` | invokes the garbage collector and reports freed heap |
| `$ start` | global | lifecycle | no | `StartCommand` | sets business activity of the application to true |
| `$ stop` | global | lifecycle | no | `StopCommand` | sets business activity of the application to false |
| `$ interrupt` | global | action | no | `InterruptCommand` | interrupts the active terminal command processing |
| `$ terminate` | global | lifecycle | no | `TerminateCommand` | stops the application via `ShutdownControllerModule` |

### Status / stats (snapshot commands)

| Command | Scope | Kind | Interactive | Class | Description |
|---------|-------|------|-------------|-------|-------------|
| `$ all-stats` | global | stats | no | `AllStatusCommand` | outputs stats for all modules |
| `$ main-stats` | global | stats | no | `MainStatusCommand` | outputs main module stats |
| `$ rtm-stats` | `rtm` | stats | no | `RuntimeStatusCommand` | live core runtime status, modules, clients, tools, secret metadata |
| `$ dbg-stats` | `dbg` | stats | no | `DebuggingStatusCommand` | outputs debugging module stats |
| `$ ntw-stats` | `ntw` | stats | no | `NetworkStatusCommand` | outputs network module stats |
| `$ vlt-stats` | `vlt` | stats | no | `VaultStatusCommand` | outputs vault module stats |
| `$ cli-stats` | `cli` | stats | no | `ClientsStatusCommand` | outputs clients module stats |
| `$ sec-stats` | `sec` | stats | no | `AllSecretsStatusCommand` | outputs secrets status (keys only, never values) |
| `$ prf-stats` | `prf` | stats | no | `PerfStatsCommand` | toggles the live performance metrics row on an interactive console; prints the performance stats section otherwise |
| `$ mod-stats` | `mod` | stats | no | `AdditionalModulesStatsCommand` | shows all keys in the additional modules map |
| `$ mod-list` | `mod` | list | no | `ModuleListCommand` | lists every loaded core module (typed built-ins + keyed additional modules) with kind, owner, type and colored status, plus the registered builder keys |
| `$ log-sessions` | `log` | list | no | `LogSessionsCommand` | lists auditable root log-session directories |
| `$ log-audit` | `log` | action | yes | `LogsAuditCommand` | interactively picks a log session and audits its log files |
| `$ log-retention` | `log` | action | no | `LogRetentionCommand` | runs a bounded log-retention pass over the file-logging session tree (`dry-run` computes the plan without deleting) |
| `$ exe-stats` | `exe` | stats | no | `ExecutionStatsCommand` | outputs execution metrics stats (registry, worker pool, per-scope series) |
| `$ exe-status` | `exe` | status | no | `ExecutionStatusCommand` | outputs live execution workload run states |
| `$ term-stats` | global | stats | no | `TerminalStatsCommand` | prints every effective `TERMINAL_*` configuration value |
| `$ var-stats` | `var` | stats | no | `VariablesStatsCommand` | prints every effective `VARIABLES_*` configuration value plus the var-source/config-file observability report |

### Modules & secrets management

| Command | Scope | Kind | Interactive | Class | Description |
|---------|-------|------|-------------|-------|-------------|
| `$ var` | `var` | list | no | `VarListCommand` | lists variables visible to core |
| `$ var-get` | `var` | action | yes | `VarGetCommand` | inspects one variable in detail |
| `$ var-set` | `var` | action | yes | `SetVariableCommand` | sets a variable value, creating it when missing |
| `$ rb-tools` | global (`rb-` rebuild) | action | no | `RebuildToolsCommand` | rebuilds tools used by core and the application |
| `$ rb-modules` | `mod` | action | no | `BuildModulesCommand` | rebuilds core modules and every registered module reloader from the runtime variables |
| `$ ld-ntw-sec` | `ntw`+`sec` | action | yes | `LoadNetworkSecretsCommand` | loads network secrets from variables or Vault |
| `$ rm-sec` | `sec` | action | no | `RemoveSecretsCommand` | removes secrets from the secret manager in the module manager |

## Proposed / reserved (not yet registered)

Rows below are claimed by name but have **no `placeCommand` registration yet**. Status flips to
ACTIVE only when the owning step lands the registration and NMT-02 verifies it.

| Command | Scope | Kind | Interactive | Class | Status | Owner |
|---------|-------|------|-------------|-------|--------|-------|
| `$ exe-list` | `exe` | — | — | — | REJECTED | — (prefer `$ exe` bare-noun list per R6 or fold into `exe-stats`) |
| `$ perf-policy` | `prf` | action | — | TBD | OPEN | PERF planner must propose per R3/R10 |

## Rename log

Old name → new name → step id. Filled by the rename planner; this doc defines the columns.

| Old name | New name | Step |
|----------|----------|------|
| `$ rb-config` | `$ rb-modules` | REN-04 |

**Last verified:** 2.1.0-SNAPSHOT — 2026-12-31
