# Core SDK + L1 SDK command-surface inventory

## 1. Mandate and scope

Full inventory of every terminal command registered in **core (L0)** and **infra-plane-integration-sdk (L1)**, the terminal matching mechanics, built-in vs setter-registered commands, stats/alias groupings, secrets/config commands, and every place a command NAME STRING is duplicated. Evidence roots: `/home/main/Projects/Repositories/own/sdks/core`, `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk` (plus read evidence from sibling `core-test-layer` under `sdks/` which surfaced in grep results).

## 2. Command registration inventory

### 2.1 Core (L0) — `core/core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java`

Registration happens inside `Terminal`'s constructor: `Terminal(...)` → `new CommandSetter().setBuildInCommands(this)` (Terminal.java:60-61). All calls are `placeCommand` (put-if-absent); core itself never calls `replaceCommand`.

**Main group (`setMainCommands`, CommandSetter.java:23-30)**

| Line | Command string | Class | Purpose |
|---|---|---|---|
| 24 | `$ help` | `HelpCommand` | prints grouped help text built in its constructor |
| 25 | `$ clear` | `ClearCommand` | clears terminal (ANSI `\u001B[H\u001B[2J`) |
| 26 | `$ start` | `StartCommand` | sets `IS_APP_ACTIVE` true |
| 27 | `$ stop` | `StopCommand` | sets `IS_APP_ACTIVE` false |
| 28 | `$ interrupt` | `InterruptCommand(terminal)` | interrupts active command processing (takes Terminal dep — only command constructed with args) |
| 29 | `$ terminate` | `TerminateCommand` | stops application |

**Status group (`setStatusCommands`, CommandSetter.java:32-65)**

| Lines | Command string(s) | Class | Purpose |
|---|---|---|---|
| 34 | `$ all-stats` | `AllStatusCommand` | all configurations |
| 37-38 | `$ main-stats`, `$ stats` | `MainStatusCommand` (two separate registrations, same class, two instances) | main configurations |
| 41-42 | `$ runtime-stats`, `$ run-stats` | `RuntimeStatusCommand` | live core runtime status |
| 45-46 | `$ debugging-stats`, `$ dbg-stats` | `DebuggingStatusCommand` | debugging configurations |
| 49-50 | `$ network-stats`, `$ ntw-stats` | `NetworkStatusCommand` | network configurations |
| 53-54 | `$ vault-stats`, `$ vlt-stats` | `VaultStatusCommand` | vault configurations |
| 57-59 | `$ clients-stats`, `$ clnts-stats`, `$ clnt-stats` | `ClientsStatusCommand` (3 aliases) | clients configurations |
| 62-64 | `$ all-secrets-stats`, `$ secrets-stats`, `$ src-stats` | `AllSecretsStatusCommand` (3 names; `src` = "secrets" abbreviation) | secrets status |

**Configurations & secrets management (`setConfigurationsAndSecretsManagmentCommands`, CommandSetter.java:67-75)**

| Line | Command string | Class | Purpose |
|---|---|---|---|
| 68-69 | `$ edit-env`, `$ edit-env-var` | `EditEnvironmentVariableCommand` (interactive, `LxCommandInt`, uses `ModuleManager.getScanner()`, `quit` aborts) | edits existing runtime env var; prints "Use [$ rebuild-conf]..." on success (line 102 — embedded name ref) |
| 70 | `$ rebuild-tools` | `RebuildToolsCommand` | calls `ModuleBuilderController.buildBasicToolsWithResult()` + `buildHttpClientsWithResult()` |
| 71 | `$ rebuild-conf` | `BuildConfigurationsModulesCommand` | rebuilds core config modules; restarts file logging if needed |
| 72 | `$ add-modules-stats` | `AdditionalModulesStatsCommand` | lists keys in additional modules map (a stats command living in the management group) |
| 73 | `$ load-ntw-secrets` | `LoadNetworkSecretsCommand` | `DataLoadController.loadEnvSecretsWithResult()` + `loadRemoteSecretsWithResult()` |
| 74 | `$ remove-secrets` | `RemoveSecretsCommand` | removes every key in `ModuleManager.getSecretManager()` |

Note: there is **no** `load-infr-secrets`/`load-clients-secrets` etc. in core; only `load-ntw-secrets` (network secrets loader actually loads env+remote secrets via `DataLoadController`).

### 2.2 L1 — `infra-plane-integration-sdk/.../setters/L1CommandSetter.java`

Invoked from `L1AppStarter.java:72` (`new L1CommandSetter().processingWithResult()`); skips with a WARNING success if `ModuleManager.getTerminal()` is null (line 24-25).

| Line | Call | Command string | Class | Purpose |
|---|---|---|---|---|
| 44 | `replaceCommand` | `$ help` | `L1HelpCommand` | overrides core help: core's `HelpCommand.fetchCommandText()` + appended "INFRA-PLANE-INTEGRATION-SDK commands" section |
| 48 | `replaceCommand` | `$ all-stats` | `L1AllCommandStatus` | runs core `AllStatusCommand` then `InfrastructureStatusCommand` |
| 49-50 | `placeCommand` | `$ infrastructure-stats`, `$ infr-stats` | `InfrastructureStatusCommand` | infrastructure configurations |
| 54 | `placeCommand` | `$ load-infr-secrets` | `LoadInfrastructureSecretsCommand` | runs `InfrastructureSecretsEnvLoader`, `VaultSecretsEnvLoader`, `InfrastructureSecretsLoader` |

### 2.3 Test/debug command registrations (not production)

- `core/core/src/test/.../TerminalTest.java`: `$ test-command`, `$ Mixed-Case-Command ` (line 107 — **trailing space is intentional**: the test proves `normalizeCommandName` trims + lowercases; asserts fetch via `$ mixed-case-command` and `$ MIXED-CASE-COMMAND`), `$ async-test-command`, `$ interrupt-target-test-command`, `$ input-routing-test-command`, `$ capture-input-test-command`.
- `core-test-layer/.../TerminalTest.java`: `$ test-command`; `CoreStarterTest.java:68`: `$ version-check`; `TerminalProcessingTest.java`: `$ count-cmd`, `$ active-check`, `$ ask-cmd`, `$ case-cmd`, `$ broken-cmd`, `$ fine-cmd`, `$ stop-check`.
- Docs examples (not registered): `$ fetch-report`, `$ ping`, `$ my-command`, `$ validate-integrity`, `$ load-binance-spot-market-data`.

## 3. Terminal mechanics (`core/.../terminal/Terminal.java`)

- **Storage**: `ConcurrentHashMap<String, LxCommandInt> COMMAND_PER_CLASS_MAP` (line 24,51).
- **Normalization** (`normalizeCommandName`, lines 308-319): `commandName.trim().toLowerCase(Locale.ROOT)`; null/empty → null. So matching is **exact-match on the full normalized string** — case-insensitive, leading/trailing whitespace ignored, `$` treated as a literal part of the name (names include the `$ ` prefix + space: `"$ help"`). No prefix/glob matching.
- `placeCommand` → `putIfAbsent` (line 107): silently ignored if name exists. `replaceCommand` → `Map.replace` (line 115): **only replaces if the key already exists** (Map.replace semantics — replaceCommand on a missing name is a silent no-op). `removeCommand` exists (line 118) but is never called in either repo.
- **Input routing** (`processTerminalInput`, lines 264-306): line is trimmed; if it `startsWith("$")` → `invokeCommand(trimmedInput)`; else if an interactive command is active → `COMMAND_CONTROLLER.writeCommandInput(input)`; else prints `Input is empty.` / `Input must start with [$] to invoke a terminal command.` Every line is also mirrored to `FileLoggingController.recordTerminalSessionInput` with kind `command`/`command-answer`/`invalid`. `$` always wins over active interactive input, so `$ interrupt` works mid-command.
- Unknown command → `ProcessingResult.error(LogStatus.WARNING, "The terminal command [x] does not exist.")` (line 137).
- Commands execute async via `TerminalCommandController` (`COMMAND_CONTROLLER.startCommand`); `LxCommandInt` = interactive (input-consuming), `LxNonInteractiveCommandInt` = fire-and-forget marker.
- **Help is not auto-generated**: `HelpCommand` builds `commandText` in its constructor from hardcoded `LinkedHashMap`s of `"[$ name]"` → description (HelpCommand.java:18-59), rendered via `Output.formatSection("CORE commands", groups)`. `L1HelpCommand` concatenates `new HelpCommand().fetchCommandText()` with its own section (L1HelpCommand.java:20-34). New commands never appear in `$ help` unless the layer's help command is updated manually — a rename must touch both setter AND help map.

## 4. Built-in vs registered; the "Mixed-Case-Command " oddity

- Core's 26 command names are auto-registered as "built-ins" by `Terminal` construction (`setBuildInCommands`). L1 commands are registered later by `L1CommandSetter` during `L1AppStarter`. L1 *overrides* (`replaceCommand`) `$ help` and `$ all-stats`; everything else it adds fresh.
- `$ Mixed-Case-Command ` (with trailing space) is **only a unit-test fixture** at `TerminalTest.java:107`, demonstrating normalization; it is not a real registered command and has no production counterpart.
- No dedicated debug commands exist in production; all test names listed in §2.3.

## 5. Secrets/config commands — ownership

| Command | Layer | Effect |
|---|---|---|
| `$ load-ntw-secrets` | L0 core | env + remote secret load via `DataLoadController` |
| `$ load-infr-secrets` | L1 SDK | env + Vault + remote infrastructure secret loaders |
| `$ remove-secrets` | L0 core | clears all keys in shared `SecretManager` (affects both layers' secrets) |
| `$ edit-env` / `$ edit-env-var` | L0 core | interactive env-var editor on `ModuleManager` environment |
| `$ rebuild-conf` | L0 core | rebuilds core config modules; restarts file logging on lifecycle changes |
| `$ rebuild-tools` | L0 core | rebuilds basic tools + HTTP clients |
| `$ add-modules-stats` | L0 core | stats despite living in management group |

## 6. Command-name string duplications (rename blast radius)

Each name string is duplicated in:

1. `CommandSetter.java` / `L1CommandSetter.java` (registration).
2. `HelpCommand.java:19-52` and `L1HelpCommand.java:23-28` (every name repeated inside `"[$ ...]"` help keys — incl. all aliases).
3. `EditEnvironmentVariableCommand.java:102` — literal `"Use [$ rebuild-conf]..."` inside a user prompt.
4. `docs/1.5.0/terminal/README.md:80-122` (core full command table + routing rules); `docs/1.5.0/components/CommandSetter.md:11`; `docs/1.5.0/getting-started.md:123,248`; `docs/1.5.0/components/FileLogging.md`, `arguments/README.md`, `arguments/file-logging/*.md` (many `$ rebuild-conf`/`$ edit-env` refs); `docs/1.5.0/architecture/README.md:130`, `components/ModuleManager.md:32`, `components/Environment.md:30,38`, `usage/configuration.md:58-62`; core `CHANGELOG.md` and `README.md`.
5. SDK docs: `docs/1.5.0/components/L1CommandSetter.md`, `docs/1.5.0/terminal/README.md`, `docs/1.5.0/getting-started.md:144,158`, `docs/1.5.0/components/L1DataLoadController.md:11`, `README.md:64`, `CHANGELOG.md` (`$ edit-env`, `$ load-infr-secrets`).
6. Tests asserting name strings: `core-test-layer/.../Command_SetterTest.java:38-64` (full name array — **missing `$ interrupt`, `$ edit-env`, `$ edit-env-var`, `$ runtime-stats`, `$ run-stats` from that array**; `$ interrupt`/`$ runtime-stats` absent), `L1CommandSetterTest.java:30,45` (`$ load-infr-secrets`), core `TerminalTest.java:48-49` (`$ edit-env`, `$ edit-env-var`), `TerminalCommandControllerTest.java:170` (`$ edit-env`).

## 7. Implementation implications for planners

- A rename plan must update **registration + help map + tests + docs** for every name; nothing is derived. Aliases are separate `placeCommand` calls (each instantiates a new object), so removing/renaming an alias is a one-line change but must be mirrored in the help `LinkedHashMap`.
- `replaceCommand` is a no-op on missing keys — an L2/L1 "override" of a renamed core command would silently fail to register if the core name changed; renames must update all layers' replace targets atomically.
- Normalization means names are effectively case- and edge-whitespace-insensitive; docs/tests relying on exact `[$ name]` strings will still break on rename.
- `InterruptCommand` uniquely receives `terminal` in its constructor — any refactor of the command registry must preserve that wiring.
- `L1AllCommandStatus` composes `AllStatusCommand` + `InfrastructureStatusCommand` by class, not by name — renames don't break composition, only the `$ all-stats` key.

## 8. Contradictions / open questions

- `Command_SetterTest.java:38-64` name array omits `$ interrupt`, `$ runtime-stats`, `$ run-stats`, `$ edit-env`, `$ edit-env-var` — test coverage gap, not a registration gap.
- `$ src-stats` abbreviation stands for "secrets" (per mandate gloss); code gives no expansion — treat as opaque.
- Could not write the artifact file myself (no write/exec tool in session); parent agent must create `plan/unified-command-surface/research/core-sdk-commands.md` and optionally a STATUS note.

## 9. Sources inspected

`CommandSetter.java`, `Terminal.java`, `HelpCommand.java`, all `available_commands/**` classes (secrets/config ones read in full), `L1CommandSetter.java`, `L1HelpCommand.java`, `L1AllCommandStatus.java`, `LoadInfrastructureSecretsCommand.java`, `L1AppStarter.java:72`, `TerminalTest.java`, `core-test-layer` test files, `docs/1.5.0/**` (core + sdk), READMEs, CHANGELOGs.
