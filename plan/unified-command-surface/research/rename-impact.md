# rename-impact.md — Cross-ecosystem terminal-command rename impact analysis

## 1. Mandate and scope

Impact analysis for renaming terminal commands (`$ <kebab-name>`) across the DP-3510 ecosystem: core tests that assert on names, all non-`placeCommand` occurrences of name strings, shared vs per-app remote-config/report mechanism, alias/backward-compat support in `Terminal`, external programmatic consumers, and versioning/coordinated-release implications.

## 2. Confirmed facts

### 2.1 Core terminal internals (sdks/core)

`core/core/src/main/java/io/github/dp3510/core/terminal/Terminal.java`:
- Commands live in `COMMAND_PER_CLASS_MAP` (`ConcurrentHashMap`), keyed by normalized (trim/lowercase) full line including `$` (lines 24, 308-319).
- `placeCommand` = `putIfAbsent` (line 107) — duplicate names silently ignored.
- `replaceCommand` = `replace` (line 115) — **silently does nothing if the name is not already registered**.
- `removeCommand` (118), `fetchCommand` (94), `invokeCommand(name)` → `COMMAND_CONTROLLER.startCommand(name, command)` (126-144). **The whole input line is the command name — no inline args.**
- **No native alias concept.** Aliases = additional `placeCommand` calls pointing at the same or a new instance. Precedent already exists: `CommandSetter` registers `$ stats`/`$ main-stats`, `$ run-stats`/`$ runtime-stats`, `$ dbg-stats`, `$ ntw-stats`, `$ vlt-stats`, `$ clnts-stats`/`$ clnt-stats`, `$ secrets-stats`/`$ src-stats`, `$ edit-env`/`$ edit-env-var` (`core/setters/CommandSetter.java:32-74`); QRE does the same (`$ research-candidates` → `RunIdealSearchCommand`, `$ validate-candidate` → `RunValidationCommand`, `L2CommandSetter.java:84,87`).
- Old names can therefore be kept cheaply as **hidden aliases**: one extra `placeCommand("$ old-name", sameInstance)` per rename, omitted from help text. Caveat: `placeCommand` is `putIfAbsent`, so an alias only sticks if nothing else registered that name first; and there is no "hidden" flag — help text is hand-maintained per layer, so hiding is free.
- Core built-ins registered in `core/setters/CommandSetter.java:23-75`: `$ help`, `$ clear`, `$ start`, `$ stop`, `$ interrupt`, `$ terminate`, `$ all-stats`, `$ main-stats`, `$ stats`, `$ runtime-stats`, `$ run-stats`, `$ debugging-stats`, `$ dbg-stats`, `$ network-stats`, `$ ntw-stats`, `$ vault-stats`, `$ vlt-stats`, `$ clients-stats`, `$ clnts-stats`, `$ clnt-stats`, `$ all-secrets-stats`, `$ secrets-stats`, `$ src-stats`, `$ edit-env`, `$ edit-env-var`, `$ rebuild-tools`, `$ rebuild-conf`, `$ add-modules-stats`, `$ load-ntw-secrets`, `$ remove-secrets` (30 names — 30 `placeCommand` calls verified in `CommandSetter.java:24-74`).
- Core `HelpCommand` hardcodes every name in a `LinkedHashMap` rendered via `Output.formatSection` (`terminal/available_commands/main/HelpCommand.java:18-59`). Every layer overrides `$ help` via `replaceCommand` — L1 SDK (`L1CommandSetter.java:44`), infra-plane (`L1CommandSetter.java:26`), each app — so help text must be edited per layer/repo.

### 2.2 Tests that assert on command names (mandate 1)

**sdks/core (`core/src/test/`):**
- `terminal/TerminalTest.java`: lines 44-50 assert built-in names exist (`$ help`, `$ all-stats`, `$ runtime-stats`, `$ run-stats`, `$ edit-env`, `$ edit-env-var`, `$ interrupt`); line 151 `invokeCommand("$ interrupt")`. **Breaks on any core rename.**
- `terminal/TerminalCommandControllerTest.java:170`: `startCommand("$ edit-env", new EditEnvironmentVariableCommand())` — name is just a label here; only breaks if the literal is relied on elsewhere (it isn't).
- `tools/debugging/TerminalSessionCaptureControllerTest.java` (4), `FileLoggingIntegrationTest.java` (3): `"$ help"` used as sample input string — cosmetic, not registration-dependent.
- `tools/OutputTest.java:164,172`: `[$ secrets-stats]` in expected section output — breaks if secrets-stats renamed and output expectations updated.
- `terminal/tools/TerminalProgressCommandAdapterTest.java` (7): `$ test-*` dummy names — unaffected.

**sdks/core-test-layer (the heavy hitter):**
- `core_test/Command_SetterTest.java:38-67`: enumerates **all 26 built-in names** in a `String[]` and asserts each `fetchCommand != null`. Lines 74-91 assert `HelpCommand` output contains `[$ help]`, `[$ terminate]`, `[$ remove-secrets]`, group order. **Every core rename breaks this file.**
- `core_test/TerminalTest.java` (14 `$ ` refs), `TerminalProcessingTest.java` (15), `TerminalInputStreamTest.java` (20), `L1CommandSetterTest.java` (9, asserts L1 names like `$ infrastructure-stats`/`$ infr-stats`), `CoreStarterTest.java` (2).

**apps/feature-engine (`feature-engine/src/test/`):**
- `TerminalRuntimeTest.java:91-117`: asserts `instanceof` for all 9 L2 names (`$ help`, `$ strategies-stats`, `$ remote-config-stats`, `$ remote-report-stats`, `$ startup-stats`, `$ parallelism-stats`, `$ parse-binance-market-data`, `$ reload-remote-config`, `$ reload-remote-report`); :225-226 asserts help output contains `[$ parse-binance-market-data]`, `[$ startup-stats]`.
- `L2StartupValidatorTest.java:211-218`: expected-command set of 8 names — mirrors `L2StartupValidator.java:41-48`, which validates registration at startup (name strings duplicated three times: setter, validator, test).

**Estimate:** ~15 test files ecosystem-wide hardcode names; ~5 (core TerminalTest, Command_SetterTest, L1CommandSetterTest, feature-engine's two) break mechanically on any rename of the names they pin.

### 2.3 Command-name strings outside `placeCommand` (mandate 2)

Per-repo `$ <name>` occurrences (content grep, all files; production `placeCommand` lines included where noted):

| Repo | Files with `$ cmd` | Notable counts |
|---|---|---|
| sdks/core | ~40 | `docs/1.5.0/terminal/README.md` 30, `HelpCommand.java` ~35 strings, `CommandSetter.java` 28, `getting-started.md` 12, `CHANGELOG.md` 9, docs/arguments + components ~25 more, tests ~46 |
| sdks/core-test-layer | 6 test files | `Command_SetterTest.java` 31, `TerminalInputStreamTest.java` 20, `TerminalProcessingTest.java` 15, `TerminalTest.java` 14 |
| sdks/infra-plane-integration-sdk | ~8 | `L1CommandSetter.java` 5 (`$ infrastructure-stats`, `$ infr-stats`, `$ load-infr-secrets`, `$ help`, `$ all-stats`), `L1HelpCommand.java` 4, docs ~9 |
| apps/quant-research-engine | ~35 | `L2CommandSetter.java` 40 (36 unique names incl. aliases), `L2HelpCommand.java` 39, `notes/next-gen-qre/04-delivery/10-operational-instructions.md` 42, `notes/docs/05-usage/01-commands.md` 28, `notes/next-gen-qre/03-upper-layers/05-terminal-commands.md` 22, `presets/README.md` 17, `notes/docs/05-usage/02-workflows.md` 17, `notes/docs/07-troubleshooting.md` 5, plus ~100 in `plan/` (historical — do not rewrite) |
| apps/feature-engine | ~20 | `L2CommandSetter.java` 38 (names duplicated in expected-lists at :37-61), `L2HelpCommand.java` 9, `L2StartupValidator.java` 8, tests 25, `Processing.java` 1, command classes embed names in messages — all unchanged names (`[$ startup-stats]`/`[$ strategies-stats]` at `Processing.java:94`, `ParseBinanceMarketDataCommand.java:105,216`, `DeleteParsedFeaturesCommand.java:85,195`); CORRECTION: `RunRandomEntriesSimulationCommand.java:89,101` is in quant-research-engine, not here |
| apps/runtime-market-data-collector | ~6 | `L2CommandSetter.java` 14, `L2HelpCommand.java` 13, `plan/05-control/01-terminal-http-api.md` 13, plan/research ~6 |
| apps/market-data-collector | 2 | `L2CommandSetter.java` 9, `L2HelpCommand.java` 8 |
| apps/infra-plane | ~10 | `L1CommandSetter.java` 17 (includes typo alias `$ saved-cofngis` for `$ saved-configs`, line 32!), `L1HelpCommand.java` 15, plan/core-alignment ~56 |
| apps/binance-data-collector | 1 | `AdditionalCommands_Setter.java` — **legacy pre-`$` naming**: `replaceCommand("help")`, `placeCommand("load-remote-config")`, `placeCommand("remote-config-status")` (lines 13-17). Nonconforming already. |
| apps/network-controller, runtime-feature-engine, order-execution-clients-messenger-tlg | plan/ docs only | 19 / 29 / 51 — prescribed command tables; update plan docs if names prescribed there are renamed |
| apps/console-controller, apps/orch, other/*, other sdks | none (except boilerplate `STYLE_GUIDE.md` `$ cmd` mention in every repo) | — |

**5 worst files (non-placeCommand density):**
1. `apps/quant-research-engine/quant-research-engine/.../commands/main/L2HelpCommand.java` — 39 name literals.
2. `apps/quant-research-engine/notes/next-gen-qre/04-delivery/10-operational-instructions.md` — 42.
3. `apps/feature-engine/.../setters/L2CommandSetter.java` — 38 (name strings repeated in guard lists, placedCommands map, and placeCommand calls).
4. `apps/quant-research-engine/notes/docs/05-usage/01-commands.md` — 28.
5. `sdks/core/docs/1.5.0/terminal/README.md` — 30 (canonical public doc of the whole core command surface).

Also: names embedded in **error/log messages** that tell the user which command to run — e.g. `quant-research-engine/.../NextGenCommandSupport.java:388`, `RunRandomEntriesSimulationCommand.java:89,101`. These must be renamed in lockstep or the messages point at dead names.

### 2.4 Remote-config/report mechanism (mandate 3)

**Implemented per app — no shared sdk/core command or loader contract.**
- Each app has its **own** `additional_modules/setters/RemoteConfigurationsSetter.java` + `RemoteReportSetter.java` + own `configs/RemoteConfigurations.java`/`RemoteReport.java` static-field holders + own `ReloadRemote*Command`/`Remote*StatsCommand` classes:
  - market-data-collector (`setters/RemoteConfigurationsSetter.java:22`, `RemoteReportSetter.java:20`; commands under `commands/infrastructure/`)
  - runtime-market-data-collector (same layout; adds `ApplyRemoteConfigurationsCommand`, `FlushRemoteReportCommand`, `CollectionControl` facade)
  - feature-engine (setters + `L2ModuleSetter` typed-module registration, `L2ModuleSetter.java:334-335`)
  - quant-research-engine (setters + `ReloadRemote*Command.java`)
  - binance-data-collector (legacy `ReloadRemoteConfigurations`, `RemoteConfigurationsStatus_Command`)
- sdk/core contains **no** RemoteConfig/RemoteReport loader or command — grep confirms only doc mentions (`docs/1.5.0/integration/interfaces.md:28-29` shows apps calling `new RemoteConfigurationsSetter().load()` themselves). infra-plane-integration-sdk only provides the env flag parsing (`InfrastructureConfigurationsBuilder.java:42-85`, `HAS_REMOTE_CONFIG`/`HAS_REMOTE_SERVICE_REPORT`) and the adapter; loading is app code.
- **Naming is already inconsistent across apps** — this is likely the rename's motivation:
  - singular: market-data-collector, feature-engine, runtime-market-data-collector → `$ reload-remote-config`, `$ remote-config-stats`, `$ reload-remote-report`, `$ remote-report-stats`
  - plural: quant-research-engine → `$ reload-remote-configs`, `$ remote-configs-stats`, `$ reload-remote-reports`, `$ remote-reports-stats`
  - legacy/different: binance-data-collector → `load-remote-config`, `remote-config-status` (no `$`, old API style)
- **Implication:** renaming is per-app string edits (setter + help + validator + tests + messages + docs in each repo), not a single shared-contract change — unless the initiative *creates* a shared abstraction (e.g., in the SDK or a common L2 module), which would be new design work, not a mechanical edit.

### 2.5 External consumers (mandate 5)

- **REST mirror surface:** runtime-market-data-collector exposes the identical names as HTTP endpoints — `InfrastructureController.java:43-99` (`POST /runtime-market-data-collector/infrastructure/reload-remote-config`, `GET .../remote-config-stats`, `/apply-remote-config`, `/reload-remote-report`, `/remote-report-stats`, `/flush-remote-report`), plus runtime/collection endpoints per `plan/05-control/01-terminal-http-api.md:25-39`. The permission checks embed the full path string. Renaming terminal names creates pressure to rename endpoints too (or document divergence).
- **No programmatic `$` invocations found** in `apps/orch` (grep for `$ <name>`: 0 matches), no `.sh`/`.yml` files anywhere contain `$ <command>` or `invokeCommand` (scripts are PKI/docker only; `other/infr-test-repo/scripts/*.sh` invoke no app commands).
- Docker env examples only carry `REMOTE_CONFIG_NAME`/`REMOTE_SERVICE_REPORT_NAME` env vars (`sdks/core/docker/java-21/add-env/infr.env.example:10`), not command names.
- `Terminal.invokeCommand` is the documented programmatic invocation boundary "intended foundation for future REST/control-plane command invocation" (`core/docs/1.5.0/usage/terminal.md:38`) — currently called only from `Terminal` itself and core tests.
- console-controller app (`apps/console-controller`) is a separate `com.example` shell app, not wired to these terminals.

### 2.6 Versioning (mandate 6)

- All repos version **independently** in pom but currently ride an aligned snapshot train: `1.5.1-beta-01-SNAPSHOT` for core, infra-plane-integration-sdk, market-data-sdk, quant-sdk, custom-strategy-parser-01-sdk, core-test-layer, market-data-collector, feature-engine, quant-research-engine, mtls-*. Outlier: `hyperliquid-order-execution` `1.0-SNAPSHOT` pinned to SDK `1.4.0-SNAPSHOT`.
- Core version duplicated in `MainConfigurations.CORE_VERSION` via `CoreVersion.get()` (maven-filtered) and pinned by test `core/src/test/.../CoreVersionTest.java:11` (`EXPECTED_CORE_VERSION` literal) — bump pom + test together.
- Command names are **runtime strings**, not compile-time API — a rename does not break compilation of downstream repos; it breaks their **tests and startup validators** (feature-engine's `L2StartupValidator` hardcodes expected names; a core rename of `$ help` alone forces every layer's `replaceCommand("$ help", ...)` to update or the override silently no-ops — `Map.replace` on a missing key does nothing, so the *core* help would resurface).
- Coordinated release is needed only if core's built-in names change (every layer must ship matching `replaceCommand("$ help")`/validator strings). App-local renames (e.g., QRE plural→singular) need only that repo's release. Downstream build order stays: `mvn install` core → sdk → apps.

## 3. Implementation implications for planners

- Cheapest safe rename strategy: **new canonical name via `placeCommand` + old name as hidden alias** (extra `placeCommand` line to the same instance), update `L2HelpCommand`/`L1HelpCommand`/`HelpCommand` to list only the new name. Zero Terminal changes; zero consumer breakage; no coordination window.
- If old names must be *removed*, coordination is mandatory across: the registering setter, that layer's help command, feature-engine-style startup validators (`L2StartupValidator.java:41-48`), all `fetchCommand`-asserting tests (§2.2), name-in-message strings (§2.3 tail), docs/notes, and RMDC's REST endpoint naming decision.
- Do **not** touch `plan/` historical artifacts (they're dated records).
- Watch `placeCommand` putIfAbsent semantics: first registration wins — aliases must be registered in the same setter, and a rename must replace the primary `placeCommand` string, not just add a new one (old name would still win if registered first).
- `replaceCommand` silent no-op on absent key is a footgun during transition (e.g., `$ help` renamed in core before apps update → each layer's help override silently fails and core help shows).
- Fix pre-existing inconsistency deliberately: decide canonical singular vs plural remote-config naming (`$ reload-remote-config*` vs `$ reload-remote-configs*`) and whether binance-data-collector's legacy non-`$` names are migrated.
- Per DP-3510 style: keep kebab-case `"$ ..."` literals in setters, `[$ name]` in help maps, aliases as extra `placeCommand` lines.

## 4. Contradictions, risks, open questions

- **Risk:** `L2StartupValidator` (feature-engine) hardcodes expected names — a missed rename = startup failure, good safety net but must be updated atomically with the setter.
- **Risk:** name strings duplicated within single files (FE `L2CommandSetter` has the same name at lines 41-61 lists AND 218-237 registration) — partial sed edits leave inconsistent guard lists.
- **Open:** whether orchestrator/runtime tooling outside `apps/orch` (e.g., ops muscle memory, infra-plane deployment docs not in these roots) types `$` commands — no evidence found inside authorized roots.
- **Open:** whether the initiative wants a *shared* remote-config/report command abstraction (does not exist today; each app reimplements it) — that would be a design step, not a rename.
- **Note:** `apps/orch` was searched only for command-string content per the explicit mandate; mailbox/protocol files were not read per the orch-protocol and researcher constraints.

## 5. Sources inspected

`sdks/core`: `core/.../terminal/Terminal.java`, `setters/CommandSetter.java`, `setters/Command_Setter.java`, `terminal/available_commands/main/HelpCommand.java`, `core/src/test/**` (TerminalTest, TerminalCommandControllerTest, TerminalSessionCaptureControllerTest, FileLoggingIntegrationTest, TerminalProgressCommandAdapterTest, OutputTest, CoreVersionTest), `docs/1.5.0/**`, `core/pom.xml`, `CHANGELOG.md`, `expl/`.
`sdks/infra-plane-integration-sdk`: `setters/L1CommandSetter.java`, `commands/main/L1HelpCommand.java`, `builders/env/configurations/InfrastructureConfigurationsBuilder.java`, `docs/1.5.0/**`.
`sdks/core-test-layer`: `core_test/{Command_SetterTest,TerminalTest,TerminalProcessingTest,TerminalInputStreamTest,L1CommandSetterTest,CoreStarterTest}.java`.
`apps`: feature-engine (L2CommandSetter, L2HelpCommand, L2StartupValidator, L2ModuleSetter, L2AppStarter, tests, plans), quant-research-engine (L2CommandSetter, L2HelpCommand, reload commands, NextGenCommandSupport, notes/docs, presets), market-data-collector + runtime-market-data-collector (L2CommandSetter, L2HelpCommand, setters, InfrastructureController, plan/05-control), infra-plane (L1CommandSetter, L1HelpCommand), binance-data-collector (AdditionalCommands_Setter), orch (`$ cmd` grep — none), hyperliquid-order-execution pom.
`other`: infr-test-repo scripts/poms, docker-images env files.
Pom versions across all repos.
