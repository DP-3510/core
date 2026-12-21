# apps-commands.md — L2/L1 command surface inventory and verb analysis

## 1. Mandate and scope

Inventory every terminal command registered by apps under `/home/main/Projects/Repositories/own/apps/` (plus the inherited L0 core and L1 SDK command layers under `/home/main/Projects/Repositories/own/sdks/`), analyze verb/naming inconsistencies, stats naming drift, typos, and inheritance patterns. Read-only research; no code was modified.

## 2. Command-registration mechanism (context)

- Core `Terminal` (`/home/main/Projects/Repositories/own/sdks/core/core/.../terminal/Terminal.java:102,110,118`) exposes `placeCommand` (no-op if name exists), `replaceCommand` (override), `removeCommand`. Names are normalized (test at `TerminalTest.java:107-110` shows `"$ Mixed-Case-Command "` fetched as `$ mixed-case-command` — case-insensitive, trimmed).
- Layers: L0 core `CommandSetter.setBuildInCommands` → L1 SDK `L1CommandSetter.processingWithResult` → L2 app `L2CommandSetter`. Each layer `replaceCommand("$ help", ...)` so `$ help` accumulates upstream help text via `fetchCommandText()` chaining.

## 3. Confirmed command inventory

### 3.1 L0 — core (`sdks/core/core/.../setters/CommandSetter.java:23-75`)

| Command | Class | Purpose |
|---|---|---|
| `$ help` | HelpCommand | prints all commands (line 24) |
| `$ clear` | ClearCommand | clears console (25) |
| `$ start` | StartCommand | starts core runtime (26) |
| `$ stop` | StopCommand | stops core runtime (27) |
| `$ interrupt` | InterruptCommand | interrupts active command (28) |
| `$ terminate` | TerminateCommand | terminates app (29) |
| `$ all-stats` | AllStatusCommand | all configurations (34) |
| `$ main-stats` / `$ stats` | MainStatusCommand ×2 | main configurations (37-38) |
| `$ runtime-stats` / `$ run-stats` | RuntimeStatusCommand ×2 | runtime state (41-42) |
| `$ debugging-stats` / `$ dbg-stats` | DebuggingStatusCommand ×2 | debugging configurations (45-46) |
| `$ network-stats` / `$ ntw-stats` | NetworkStatusCommand ×2 | network configurations (49-50) |
| `$ vault-stats` / `$ vlt-stats` | VaultStatusCommand ×2 | vault configurations (53-54) |
| `$ clients-stats` / `$ clnts-stats` / `$ clnt-stats` | ClientsStatusCommand ×3 | clients configurations (57-59) |
| `$ all-secrets-stats` / `$ secrets-stats` / `$ src-stats` | AllSecretsStatusCommand ×3 | loaded secrets (62-64) |
| `$ edit-env` / `$ edit-env-var` | EditEnvironmentVariableCommand ×2 | edit env var (68-69) |
| `$ rebuild-tools` | RebuildToolsCommand | rebuild tool modules (70) |
| `$ rebuild-conf` | BuildConfigurationsModulesCommand | rebuild configuration modules (71) |
| `$ add-modules-stats` | AdditionalModulesStatsCommand | additional modules (72) |
| `$ load-ntw-secrets` | LoadNetworkSecretsCommand | load network secrets (73) |
| `$ remove-secrets` | RemoveSecretsCommand | remove loaded secrets (74) |

Deprecated alias `Command_Setter` (`setters/Command_Setter.java`, `@Deprecated since 1.4.5`).

### 3.2 L1 — infra-plane-integration-sdk (`sdks/infra-plane-integration-sdk/.../setters/L1CommandSetter.java:43-55`)

| Command | Class | Purpose |
|---|---|---|
| `$ help` (replace) | L1HelpCommand | appends SDK section (44) |
| `$ all-stats` (replace) | L1AllCommandStatus | adds infrastructure configs (48) |
| `$ infrastructure-stats` / `$ infr-stats` | InfrastructureStatusCommand ×2 | infrastructure configurations (49-50) |
| `$ load-infr-secrets` | LoadInfrastructureSecretsCommand | load infra secrets (54) |

### 3.3 Apps

**infra-plane** (`apps/infra-plane/.../setters/L1CommandSetter.java:26-48` — registers at L1, it IS the infra service)

| Command | Class | Purpose |
|---|---|---|
| `$ help` (replace) | L1HelpCommand | (26) |
| `$ saved-services` | SavedServicesListCommand | list services in RAM (28) |
| `$ saved-configs` / `$ saved-cofngis` | SavedConfigsListCommand ×2 | list configs; **typo alias** (31-32) |
| `$ saved-reports` | SavedReportsListCommand | (34) |
| `$ saved-tokens` | SavedTokensListCommand | (35) |
| `$ saved-entities` | SavedEntitiesListCommand | (36) |
| `$ reload-services/-configs/-reports/-tokens/-entities` | ReloadSaved*Command | DB→RAM reload (38-42) |
| `$ purge-services/-configs/-reports/-tokens/-entities` | PurgeSaved*Command | clear RAM copies (44-48) |

**market-data-collector** (`apps/market-data-collector/.../setters/L2CommandSetter.java:26-37`)

| Command | Class | Purpose |
|---|---|---|
| `$ help` (replace) | L2HelpCommand | |
| `$ load-binance-spot-market-data` | LoadBinanceMarketDataCommand(MARKET_SPOT) | load historical spot klines/aggTrades |
| `$ load-binance-usdm-market-data` | same, MARKET_USDM | USD-M futures |
| `$ load-binance-coinm-market-data` | same, MARKET_COINM | COIN-M futures |
| `$ validate-integrity` | ValidateIntegrityCommand | validate docs, recover missing |
| `$ reload-remote-config` | ReloadRemoteConfigurationsCommand | |
| `$ remote-config-stats` | RemoteConfigurationsStatsCommand | |
| `$ reload-remote-report` | ReloadRemoteReportCommand | |
| `$ remote-report-stats` | RemoteReportStatsCommand | |

**runtime-market-data-collector** (`.../setters/L2CommandSetter.java:34-47`)

`$ runtime-start/-stop/-status`, `$ collection-start/-stop/-status`, `$ force-catch-up`, `$ reload-remote-config`, `$ remote-config-stats`, `$ apply-remote-config`, `$ reload-remote-report`, `$ remote-report-stats`, `$ flush-remote-report`, `$ help` (replace → L2HelpCommand).

**feature-engine** (`.../setters/L2CommandSetter.java:228-237`; also maintains rollback + registration validation `validateRegistration`, lines 256-297 — the most rigorous setter)

`$ parse-binance-market-data`, `$ delete-parsed-features`, `$ strategies-stats`, `$ startup-stats`, `$ reload-remote-config`, `$ remote-config-stats`, `$ reload-remote-report`, `$ remote-report-stats`, `$ parallelism-stats`, `$ help` (replace).

**quant-research-engine** (`.../setters/L2CommandSetter.java:59-107`)

- Infra: `$ reload-remote-configs`, `$ remote-configs-stats`, `$ reload-remote-reports`, `$ remote-reports-stats`, `$ qre-modules-stats`.
- Workspaces: `$ workspace-create/-use/-current/-list/-inspect/-archive/-reactivate`.
- Simulations: `$ run-random-entries-simulation`, `$ run-random-simulation`, `$ run-mirror-simulation`, `$ run-candidate-simulation`.
- Research: `$ run-ideal-search` (+alias `$ research-candidates`), `$ run-optimization`, `$ run-validation` (+alias `$ validate-candidate`), `$ record-validation-outcome`.
- Analysis: `$ inspect-simulation`, `$ inspect-candidate`, `$ analyze-simulation`, `$ simulation-report`, `$ simulation-balance-chart`, `$ simulation-drawdown-chart`, `$ simulation-results-chart`, `$ simulation-positions` (+alias `$ inspect-positions`), `$ inspect-position`, `$ simulation-actions`, `$ compare-simulations`, `$ analyze-candidate`, `$ analyze-ideal-search-run`, `$ analyze-optimization-run`, `$ analyze-validation-run`, `$ verify-audit-chain`.
- `$ help` (replace → L2HelpCommand).

**binance-data-collector** (legacy pre-refactor core API, `binance_data_collector/.../commands/AdditionalCommands_Setter.java:13-17`) — uses **old `core.terminal.Terminal` static methods and no `$` prefix**: `replaceCommand("help", UpdatedHelpCommand)`, `replaceCommand("all-status", UpdatedAllStatus_Command)` — note `all-status` not `all-stats`, `placeCommand("load-remote-config", ...)`, `placeCommand("remote-config-status", ...)`. Uses deprecated `Command_Int`/`Help_Command` naming.

**console-controller** — does NOT use core `Terminal`. Spring Boot app with its own `com.example.commands.Command` interface (`getCommand()/execute()`), registered via `ProjectConfig.getCommands()` (`configs/ProjectConfig.java:24-26`): `help`, `start`, `exit`. `ShowAppsCommand.java` is an empty stub, never registered.

**hyperliquid-order-execution** — has one command class `AllMidsCommand` (`.../commands/exchange/AllMidsCommand.java`, old `core.interfaces.LxCommandInt`) but **no CommandSetter exists**; `L2ApplicationStarter` registers nothing → command is dead code. Also uses old `core.*` package layout (legacy core version).

**Repos with NO command code** (plan/docs only, no `src/main/java`): network-controller, order-execution-clients-messenger-tlg, runtime-decision-engine, runtime-exchanges-order-messenger, runtime-feature-engine. Their `plan/*/sections/` docs prescribe future commands following the RMDC pattern (e.g. `network-controller/plan/network-controller-init/sections/02-control-and-operational-surface.md:100`, `runtime-feature-engine/.../05-control-operations.md:239`, `order-execution-clients-messenger-tlg/.../05-control-and-operations.md:310`).

**orch** (`apps/orch/`) — orchestrator state repo (audits/, registry.md, sweeps/, a Python watch loop); no terminal commands.

## 4. Verb-cluster inconsistency matrix

| Cluster | Variants seen | True difference? |
|---|---|---|
| Fetch remote config/report | `load-remote-config` (BDC), `reload-remote-config` (FE/MDC/RMDC), `reload-remote-configs` (QRE) | Same op; BDC uses legacy `load` + singular `config`; QRE uses plural `configs`. Naming drift. |
| Apply config | `apply-remote-config` (RMDC only) | Distinct op (apply pending configs) but conceptually overlaps `reload`; only RMDC separates fetch vs apply. |
| Remote report | `reload-remote-report` (FE/MDC/RMDC), `reload-remote-reports` (QRE), `flush-remote-report` (RMDC only) | reload = same op, plural drift; flush = genuinely different (push in-memory report). |
| Entity lifecycle (infra-plane) | `saved-*` (list RAM), `reload-*` (DB→RAM), `purge-*` (clear RAM) | Internally consistent 3-verb scheme; but `saved-*` is a stats/list command not using `-stats` suffix while everything else uses `*-stats`. |
| Data ingestion | `load-binance-*-market-data` (MDC) vs `parse-binance-market-data` (FE) | Different ops (fetch+store vs compute features) — legitimate distinct verbs, but `parse` reads oddly to operators; "compute"/"build-features" would be clearer. |
| Runtime control | core `$ start`/`$ stop` vs RMDC `runtime-start/stop/status`, `collection-start/stop/status` | `$ start`/`$ stop` start core runtime; RMDC's `runtime-*`/`collection-*` are scoped subsystems — deliberate namespacing, but `runtime-status` collides semantically with core `runtime-stats` (different meanings: process status vs stats). |
| Deletion | `purge-*` (infra-plane, RAM) vs `delete-parsed-features` (FE, DB docs) vs `remove-secrets` (core) | Three verbs for destructive ops on different stores: purge=RAM evict, delete=DB delete, remove=secrets unload. Justifiable but uncoordinated. |
| Analysis verbs (QRE) | `inspect-*`, `analyze-*`, `simulation-*` (noun-first), `compare-simulations`, `verify-audit-chain`, `validate-candidate`, `record-validation-outcome`, `research-candidates` | QRE mixes verb-first (`inspect-`, `analyze-`, `compare-`, `verify-`, `run-`, `record-`) and noun-first (`simulation-report`, `simulation-positions`, `simulation-actions`, `workspace-*`, `research-candidates`). `simulation-positions` vs alias `inspect-positions` exposes the duality explicitly. |
| Run/execute | `run-*-simulation`, `run-ideal-search`, `run-optimization`, `run-validation` | Consistent within QRE; `validate-candidate` alias duplicates `run-validation`. |
| Stats suffix | `*-stats` everywhere except: `saved-*` (infra-plane lists), `remote-config-status`/`all-status` (BDC legacy `-status`), `collection-status`/`runtime-status` (RMDC uses `-status` for live state vs `-stats` for config snapshots — actually a deliberate distinction worth standardizing). |
| Other | `force-catch-up` (RMDC), `edit-env[-var]`, `rebuild-tools`/`rebuild-conf`, `add-modules-stats`, `load-ntw-secrets`/`load-infr-secrets`, `workspace-*` CRUD set (`create/use/current/list/inspect/archive/reactivate` — the only noun-first group, self-consistent). |

## 5. Stats-naming findings

- Singular/plural drift: `remote-config-stats`/`remote-configs-stats`, `remote-report-stats`/`remote-reports-stats` — QRE pluralizes, others singular. Same for `reload-remote-config(s)`/`reload-remote-report(s)`.
- Abbreviated aliases in core: `stats`, `run-stats`, `dbg-stats`, `ntw-stats`, `vlt-stats`, `clnts-stats`+`clnt-stats` (both singular and plural abbreviation!), `src-stats` (secrets abbreviated `src` — misleading, looks like "source"), `infr-stats` (SDK). Alias abbreviation scheme is ad hoc: `ntw`, `vlt`, `clnt(s)`, `src`, `infr`.
- `add-modules-stats` abbreviates "additional" as `add-` — reads like a verb ("add modules").
- Per-app duplication: `$ remote-config-stats`/`$ remote-report-stats`/`$ reload-remote-config`/`$ reload-remote-report` are independently implemented per L2 app (FE, MDC, RMDC each have own classes; QRE has plural variants). No shared SDK command → per-app drift.
- `qre-modules-stats` is the only app-prefixed stats name (`fe-`, `mdc-` have no equivalent module stats command; FE uses `strategies-stats`, `parallelism-stats`, `startup-stats` instead).
- BDC: `remote-config-status`, `all-status` — old `-status` convention predating `-stats`.

## 6. Typos / oddities

- `$ saved-cofngis` — misspelled alias for `$ saved-configs` (infra-plane `L1CommandSetter.java:32`). Deliberate-looking "typo tolerance" alias.
- `configurations_secrets_managment` — package name typo (`managment`) in core `available_commands` and BDC `commands` packages.
- BDC command strings lack `$ ` prefix entirely (`help`, `all-status`, `load-remote-config`, `remote-config-status`) — legacy normalization; Terminal normalizes case/whitespace per `TerminalTest`.
- `Misc`: `reload` used for both "fetch remote config" (L2 apps) and "DB→RAM refresh" (infra-plane `reload-*`) — same verb, different source/target.
- core `setStatusCommands` registers `$ stats` as alias of main-stats — a bare `stats` collides conceptually with every `*-stats`.
- feature-engine setter defines command keys three times (placedCommands map, placeCommand calls, L2_COMMAND_KEYS array) — triplicated source of truth.

## 7. Inheritance / replacement behavior

- Every L2 app replaces only `$ help` (L2HelpCommand appends its section onto `L1HelpCommand().fetchCommandText()`). SDK replaces `$ help` and `$ all-stats`. infra-plane replaces `$ help` only.
- No app replaces core operational commands (`$ start`, `$ stop`, `$ interrupt`, `$ terminate`, stats) — all inherited.
- feature-engine is the only app that captures pre-existing commands, validates interface contracts (`LxNonInteractiveCommandInt`/`LxInterruptibleCommandInt`) post-registration, and rolls back on failure (`L2CommandSetter.java:199-253, 299-333`).
- BDC uses the oldest generation (no `$`, `all-status`, `Command_Int`, `Help_Command`, static `Terminal`); hyperliquid partially migrated (LxCommandInt, `core.*` root package, unregistered command).

## 8. Command names referenced in docs/tests/expl (counts of `$ <name>` occurrences)

- quant-research-engine: ~378 — e.g. `notes/docs/05-usage/01-commands.md`, `notes/next-gen-qre/04-delivery/10-operational-instructions.md`, `plan/*/research`.
- feature-engine: ~306 — e.g. `plan/core-sdk-150-transfer/research/core-150-apis.md`, `TerminalRuntimeTest.java`.
- infra-plane: ~158 — e.g. `plan/core-alignment/sections/04-output-tools-and-commands.md`.
- network-controller: ~80 (plan docs only, proposed names).
- order-execution-clients-messenger-tlg: ~78 (plan docs only).
- runtime-market-data-collector: ~51 — `plan/audit-and-completion/research/ecosystem-conformance.md`.
- runtime-feature-engine: ~36 (plan docs only).
- market-data-collector: ~18.
- binance-data-collector, console-controller, hyperliquid, runtime-decision-engine, runtime-exchanges-order-messenger: ~0.

## 9. Proposed canonical verb vocabulary (PROPOSAL — analysis, not decided)

Verb-first, singular nouns, `-stats` only for configuration/state snapshots, `-status` for live process state:

| Canonical verb | Use for | Replaces/aliases |
|---|---|---|
| `help`, `start`, `stop`, `interrupt`, `terminate`, `clear` | lifecycle (keep core as-is) | — |
| `<noun>-stats` | static configuration/state snapshots | `*-status` where it's a snapshot, `saved-*` |
| `<noun>-status` | live runtime state of a subsystem | `collection-status`, `runtime-status` (RMDC already does this — generalize) |
| `load-<src>-<noun>` | fetch external/remote data into the service | `reload-remote-config` → `load-remote-config`? (see note) |
| `reload-<noun>` | refresh already-loaded state from its source | infra-plane `reload-*` (DB→RAM) |
| `apply-<noun>` | activate staged/pending state | `apply-remote-config` |
| `flush-<noun>` | push in-memory state outward | `flush-remote-report` |
| `purge-<noun>` | evict in-memory copies | infra-plane `purge-*` |
| `delete-<noun>` | delete persisted documents | `delete-parsed-features`, `remove-secrets` |
| `run-<job>` | execute a long job | `run-*-simulation`, `run-ideal-search`, … |
| `inspect-<noun>` | show one entity in detail | `inspect-simulation`, `workspace-inspect` |
| `analyze-<noun>` | recompute/derive analysis | `analyze-*` |
| `verify-<noun>` / `validate-<noun>` | integrity/audit checks | `verify-audit-chain`, `validate-integrity`, `validate-candidate` |
| `record-<noun>` | persist an operator-entered fact | `record-validation-outcome` |
| `compare-<nouns>` | comparisons | `compare-simulations` |
| `<group>-<verb>` | bounded context CRUD (noun-first is OK inside a group namespace) | `workspace-create/use/current/list/inspect/archive/reactivate`, `collection-start/stop/status`, `runtime-start/stop/status` |
| `list-<noun>` (or `<noun>-list`) | enumerations | `saved-*`, `workspace-list`, `simulation-positions`, `simulation-actions` |

Specific normalizations proposed:
- Pick singular: `remote-config-stats`, `remote-report-stats`, `reload-remote-config`, `reload-remote-report` (QRE drops the `s`), OR accept plural and update the other three apps — majority is singular.
- Drop or fix typo alias `$ saved-cofngis` (keep as hidden alias if desired, document it).
- Rename `src-stats` → `scrt-stats` or drop; rename `add-modules-stats` → `modules-stats`.
- Fold `remote-config(s)` and `remote-report(s)` commands into the SDK (single implementation, all L2 apps inherit) to end per-app duplication.
- Migrate BDC to the `io.github.dp3510.core` 1.5.x API (`$ `-prefixed names, `LxCommandInt`, `all-stats` not `all-status`); register or delete `AllMidsCommand` in hyperliquid.
- Keep deliberate aliases (`research-candidates`, `validate-candidate`, `inspect-positions`) documented as aliases in help text (QRE already does).

## 10. Contradictions, risks, open questions

- Whether `load-remote-config`→`reload-remote-config` was an intentional rename or drift is unconfirmed; BDC is simply on an old core version.
- `runtime-stats` (core: JVM/app runtime stats) vs `runtime-status` (RMDC: collection runtime state) is a live semantic collision visible in one terminal.
- Plan-only repos prescribe future commands; their proposed names in plan docs were not exhaustively validated against the canonical vocabulary.
- feature-engine's setter is the only one with registration validation/rollback; unclear if that pattern should be promoted to the SDK for all apps.

## 11. Sources inspected

- `sdks/core/core/src/main/java/io/github/dp3510/core/setters/CommandSetter.java`, `Command_Setter.java`, `terminal/Terminal.java`, `terminal/available_commands/main/HelpCommand.java` (path confirmed), tests `terminal/TerminalTest.java`.
- `sdks/infra-plane-integration-sdk/.../setters/L1CommandSetter.java`, `commands/main/L1HelpCommand.java`, test `L1CommandSetterTest.java`.
- Apps: infra-plane `L1CommandSetter.java` + `L1HelpCommand.java`; market-data-collector, runtime-market-data-collector, feature-engine, quant-research-engine `L2CommandSetter.java` + `L2HelpCommand.java`; binance-data-collector `AdditionalCommands_Setter.java` + `UpdatedHelpCommand.java`; console-controller `ConsoleController.java`, `commands/*`, `configs/ProjectConfig.java`; hyperliquid `AllMidsCommand.java`, `L2ApplicationStarter.java`; apps/orch listing.

---

**Key findings for the orchestrator:** ~110 registered command names ecosystem-wide; the biggest inconsistencies are (a) singular/plural drift between QRE and the three other L2 apps for `remote-config(s)`/`remote-report(s)`; (b) duplicated per-app implementations of identical remote config/report commands; (c) the `-stats` vs `-status` vs `saved-*` suffix split; (d) BDC on the legacy non-`$` API and hyperliquid having an unregistered dead command; (e) `saved-cofngis` typo alias. RMDC's `runtime-status`/`collection-status` vs core `runtime-stats` is a real semantic collision.
