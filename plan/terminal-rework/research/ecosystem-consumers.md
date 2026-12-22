# Ecosystem consumers of core terminal surfaces — research artifact

## 1. Mandate and scope

Inventory every consumer of the breaking terminal surfaces (`LxCommandInt` contract, `LxNonInteractiveCommandInt`/`LxInterruptibleCommandInt`, `placeCommand`/`replaceCommand`/`removeCommand`/`fetchCommand`/`invokeCommand`/`fetchCommandController`, `TerminalModule`/`LxTerminalInt`, `ModuleManager.getScanner`/`setScanner`, `writeCommandInput`/`startCommand`/`interruptActiveCommand`) across all repos under `/home/main/Projects/Repositories/own/`. Evidence = pom dependencies + Java source grep. Researcher: subagent_explore (artifact persisted by orchestrator).

## 2. Repo inventory and core dependency

| Repo | Core dep? | Version |
|---|---|---|
| `sdks/core` | (is core) | `2.0.0-beta-01-SNAPSHOT` |
| `sdks/infra-plane-integration-sdk` | yes | `io.github.dp-3510:core:2.0.0-beta-01-SNAPSHOT` (pom.xml:77-78) |
| `sdks/core-test-layer` | yes | `io.github.dp-3510:core:1.5.1-beta-01-SNAPSHOT` (pom.xml:43-44) |
| `sdks/custom-strategy-parser-01-sdk` | yes | `2.0.0-beta-01-SNAPSHOT` — **zero terminal usage** |
| `sdks/custom-strategy-parser-02-sdk` | yes | `2.0.0-beta-01-SNAPSHOT` — **zero terminal usage** |
| `sdks/silver-bullet-strategy-parser-sdk` | yes | `1.5.1-beta-01-SNAPSHOT` — **zero terminal usage** |
| `sdks/market-data-sdk` | no | — |
| `sdks/quant-sdk` | no | — |
| `sdks/hyperliquid-java-sdk` | no (`org.web3j:core` only) | — |
| `apps/infra-plane` | yes | `2.0.0-beta-01-SNAPSHOT` |
| `apps/quant-research-engine` | yes | `2.0.0-beta-01-SNAPSHOT` |
| `apps/feature-engine` | yes | `2.0.0-beta-01-SNAPSHOT` |
| `apps/market-data-collector` | yes | `2.0.0-beta-01-SNAPSHOT` |
| `apps/runtime-market-data-collector` | yes | `1.5.1-beta-01-SNAPSHOT` (legacy flat package `core.interfaces.LxCommandInt`) |
| `apps/binance-data-collector` | yes | `own-frameworks:core:1.0-SNAPSHOT` (legacy static `Terminal` facade + `Command_Int`) |
| `apps/hyperliquid-order-execution` | transitive via `infra-plane-integration-sdk:1.4.0-SNAPSHOT` → core `1.3.0-SNAPSHOT` | legacy line |
| `apps/console-controller` | no core dep (Spring only) | — |
| `other/infr-test-repo` (mtls-server, mtls-client) | yes | `1.5.1-beta-01-SNAPSHOT` |

## 3. Per-repo consumer details

### 3.1 `apps/quant-research-engine` — LARGEST consumer (~50 command impls, ~39 interactive-input files)

- **Command impls (49 classes)** under `src/main/java/.../additional_modules/commands/`, all `implements LxCommandInt` or `LxNonInteractiveCommandInt` (import `io.github.dp3510.core.interfaces.commands.*`). Groups: checklist (8), workspaces (7), simulations (3), research (9), analysis (~15), lifecycle (2: `GracefulStopCommand`, `ResumeProcessingCommand`), infrastructure/reload+stats (6), `L2HelpCommand`. **No `LxInterruptibleCommandInt` impls** — QRE uses manual `Thread.currentThread().isInterrupted()` checks.
- **Registration** — all via `additional_modules/setters/L2CommandSetter.java:70-145`: `ModuleManager.getTerminal()`, 1 `replaceCommand("$ help")`, 45 `placeCommand("$ …")` calls. CommandSetterModule-style built-in registration only; no runtime `placeCommand` outside the setter.
- **Interactive input — biggest surface**: `commands/common/NextGenCommandSupport.java:377-379` wraps `ModuleManager.getScanner()`; `readInput()` at :382-407 calls `scanner.nextLine()` and handles `NoSuchElementException`/interrupt. **39 command files** call `getScanner`/`readInput`/`scanner.nextLine` for multi-prompt argument collection (e.g. `ChecklistPutCommand:59,73`, `RunRandomSimulationCommand` 11 sites, `RunMirrorSimulationCommand` 11, `RunCandidateSimulationCommand` 11, `RunValidationCommand` 6, all workspace/analysis commands). These prompt interactively mid-`processing()` — direct conflict with the new arg-map contract.
- **Tests**: `L2BootstrapShortCircuitTest` uses `ModuleManager.getTerminal()` + `terminal.fetchCommand` (:74,189,195); `ReloadModelArtifactStoreCommandTest:117`, `ReloadSimulationPerformanceCommandTest:121` inject scanner input.

### 3.2 `apps/feature-engine` — heavy interactive + interruptible surface

- **Impls (11)**: `L2HelpCommand`, 6 stats commands (`LxNonInteractiveCommandInt`); `ParseBinanceMarketDataCommand:27`, `ReloadRemoteConfigurationsCommand:19`, `ReloadRemoteReportCommand:18`, `DeleteParsedFeaturesCommand:26` — **`LxInterruptibleCommandInt`** (the only 2.x consumer of it).
- **Custom input/interruption stack** (replaces core's): `commands/tools/TerminalInputReaderInt.java`, `TerminalInputReader.java:20,23,69`, `tools/interruption/CommandInterruptionController.java` — commands read `ModuleManager.getScanner()` via the reader abstraction; `ParseBinanceMarketDataCommand` takes an injectable input reader (test uses `QueueInputReader`).
- **Registration**: `L2CommandSetter.java` — `processing(terminal)` signature takes a `TerminalModule` param (not `ModuleManager.getTerminal()`); `replaceCommand("$ help")`, `placeCommand` × 9, `replaceCommand("$ mod-stats")` overlay of core built-in (:246-247); **rollback logic** `removeCommand`/`replaceCommand` restore on partial failure (:340-342).
- **Other**: `Main.java:18,25,31` — `ModuleManager.initTerminal()`, `terminal.start()`; `ModuleManagerStartupProbe.java:140,144` — `terminal.fetchCommand(name)` existence probe; `L2AppStarter:13,97` — `TerminalProgressRunnerModule`.
- **Tests**: `TerminalRuntimeTest` — `new TerminalModule(false)` (:82,108), `ModuleManager.getScanner`/`setScanner` (:197,198,209), anonymous `LxNonInteractiveCommandInt` (:346), `fetchCommand` assertions (:93-120).

### 3.3 `apps/market-data-collector`

- **Impls (9)**: `L2HelpCommand` + 4 stats (`LxNonInteractiveCommandInt`); `LoadBinanceMarketDataCommand`, `LoadBinanceMarketSeriesCommand`, `ValidateIntegrityCommand` (`LxCommandInt`) — **all three interactive**, reading `ModuleManager.getScanner()` + `scanner.nextLine()` multi-prompts (ValidateIntegrityCommand:45,50,65,103,151,173,192; LoadBinanceMarketSeriesCommand:42,53,94,139,162,181,200; LoadBinanceMarketDataCommand:37,42,57,71).
- **Registration**: `L2CommandSetter.java:26-55` — `ModuleManager.getTerminal()`, `replaceCommand("$ help")`, 10 `placeCommand`.
- `Main.java:31,37,43` — `ModuleManager.initTerminal(daemon)`, `terminal.start()`.

### 3.4 `apps/infra-plane`

- **Impls (19)**: 5 `LxCommandInt` (`entities/reload/ReloadSaved*Command` ×4 + `ReloadSavedEntitiesCommand`), 14 `LxNonInteractiveCommandInt` (`L1HelpCommand`, `entities/list/SavedEntitiesListCommand` + abstract base `SavedEntitiesListCommandBase`, `entities/purge/PurgeSaved*Command` ×5, `lifecycle/Spring{Stop,Start,Restart}Command` ×3, `status/MongoStatusCommand`, `status/InfraPlanePerformanceStatsCommand`, `modules/InfraPlaneBuildModulesCommand`). No interactive commands, no scanner use.
- **Registration**: `setters/L1CommandSetter.java` — ~30 calls: `replaceCommand("$ help")` (:84), `placeCommand` for `ls-*`, `rl-*`, `pg-*`, `spring-*`, `mongo-status`, `iperf-stats`, and `replaceCommand("$ rb-modules")` overlay of core built-in (:265). Every call checks `ProcessingResult<Boolean>` success.
- `Main.java:61,68` — `getTerminal()`, `terminal.start()`.
- **Tests**: `EntitiesCommandsRegistrationTest` (18 refs: `new TerminalModule()`, `fetchCommand`), `L1CommandRegistrationTest` (:54-77), `SpringRestartCommandTest` calls `command.processing()` directly (:86-169).

### 3.5 `sdks/infra-plane-integration-sdk`

- **Impls (4)**: `L1HelpCommand`, `L1AllCommandStatus`, `InfrastructureStatusCommand` (`LxNonInteractiveCommandInt`), `LoadInfrastructureSecretsCommand` (`LxCommandInt`).
- **Registration**: `setters/L1CommandSetter.java:53-93` — `replaceCommand("$ help")`, `replaceCommand("$ all-stats")`, `placeCommand("$ infra-stats")`, `placeCommand("$ ld-infr-sec")`.
- `L1AppStarter.java:60` — `TerminalProgressRunnerModule`. Test `L1AppStarterTest` uses `TerminalModule` + `ModuleManager.getTerminal` (:314,481,510) + progress-controller fakes.

### 3.6 `apps/runtime-market-data-collector` (1.5.1 legacy line)

- **Impls (14)**: `BaseCollectionControlCommand implements LxCommandInt` (abstract, `io.github.dp3510.core.interfaces.LxCommandInt` — legacy flat package) + 13 subclasses (`LxNonInteractiveCommandInt` or `LxCommandInt`).
- **Interactive**: `BaseCollectionControlCommand.java:26-48` — `ModuleManager.getScanner()`, `System.out.print` prompts + `scanner.nextLine()` for exchange/market/asset; inherited by `StartCollectionCommand`, `CollectionStatusCommand`, `StopCollectionCommand`, `ForceCatchUpCommand` (`LxCommandInt`, i.e. input-consuming today).
- **Registration**: `L2CommandSetter.java:34-47` — 13 `placeCommand` + `replaceCommand("$ help")`, all `"$ name"` prefixed.
- `Main.java:42,46` — `Terminal terminal = ModuleManager.getTerminal(); terminal.start()` (legacy `Terminal` type, not `TerminalModule`).

### 3.7 `apps/binance-data-collector` (own-frameworks core 1.0 — fully divergent)

- **Impls (4)**: `UpdatedHelpCommand`, `UpdatedAllStatus_Command`, `ReloadRemoteConfigurations`, `RemoteConfigurationsStatus_Command` — all `implements Command_Int` (legacy 1.0 contract, not `LxCommandInt`).
- **Registration**: `AdditionalCommands_Setter.java:13-20` — **static** `Terminal.replaceCommand/placeCommand/removeCommand` on `core.terminal.Terminal` (static facade, no instance).
- `AdditionalCoreStarter_Impl.java:32` — `Terminal.fetchCommand("ld-rem-cfg").processing()` — **programmatic command invocation**, unique pattern.
- Migration requires first porting off the 1.0 line entirely.

### 3.8 `apps/hyperliquid-order-execution` (legacy 1.3.0/1.4.0)

- `commands/exchange/AllMidsCommand.java:14` — `implements LxCommandInt`, **not wired** into any setter (per AGENTS.md). One-file impact.

### 3.9 `sdks/core-test-layer` (1.5.1) — pure test consumer, heaviest API coupling

- `TerminalTest.java` — anonymous `new LxCommandInt()` (:17,22,56), full `place/replace/remove/fetchCommand` matrix incl. null/empty-arg edge cases (:62-75).
- `TerminalProcessingTest.java` — anonymous `LxNonInteractiveCommandInt`/`LxCommandInt` impls (:33,39,82,145,177,183,217), `ModuleManager.getScanner().nextLine()` in command (:86,89), simulated typed input.
- `Command_SetterTest`/`L1CommandSetterTest` — `fetchCommand` assertions incl. `instanceof` checks (:28-39, :69,96).
- `ModuleManagerTest:74-86` — `setScanner`/`getScanner`; `CoreStarterTest:23,68`, `L1AppStarterTest:22`.
- `tools/CommandOutputCaptor.java`, `TestKeyboardInputStream` — test plumbing coupled to terminal input stream.

### 3.10 `other/infr-test-repo`

- Only `.startTerminal(false)` on `CoreBootstrapModule` builder (`mtls-client/.../AbstractMtlsClientScenario.java:20`, `mtls-server/.../MtlsServerProcessing.java:26`). Benign unless the bootstrap builder changes.

### 3.11 `sdks/core/expl/` (consumer examples + docs)

- `consumer-maven/.../Main.java:20`, `CoreBootstrapConsumerTest.java:21` — `.startTerminal(false)`; `TerminalProgressExample.java:10,21` — `TerminalProgressRunnerModule`; `downstream/integration-expectations.md` — documents `startTerminal`, `TerminalProgressCommandAdapter`, scanner/console expectations.

### 3.12 Zero-match repos (depend on core but no terminal surface)

`custom-strategy-parser-01-sdk`, `custom-strategy-parser-02-sdk`, `silver-bullet-strategy-parser-sdk` (all grep-clean); `market-data-sdk`, `quant-sdk`, `hyperliquid-java-sdk`, `console-controller` (no core dep). No migration needed.

## 4. Implementation implications for planners

1. **Interactive prompt loops are the dominant migration cost.** QRE (39 files), MDC (3), RTMDC (4 via base class), feature-engine (4 + custom reader stack) all collect args via `ModuleManager.getScanner()` + `nextLine()` prompts inside `processing()`. The new `LinkedHashMap<String,String>` args + meta-flag contract makes every one of these a rewrite, not a signature fix.
2. **All registration is setter-style** (`L1CommandSetter`/`L2CommandSetter`/`AdditionalCommands_Setter`); the only non-setter programmatic invocation is binance-data-collector's `Terminal.fetchCommand(...).processing()`.
3. **`instanceof`-classification tests** (feature-engine `TerminalRuntimeTest:67-103`, core-test `L1CommandSetterTest`) assert the removed marker interfaces — must be re-authored.
4. **`replaceCommand` overlay of core built-ins** (`$ help` in 4 repos, `$ all-stats`, `$ rb-modules`, `$ mod-stats` in feature-engine) — new built-in command names/registration semantics must preserve an overlay hook or these become collisions.
5. **Two legacy lines are already divergent**: binance-data-collector (core 1.0 static `Terminal`), runtime-market-data-collector + core-test-layer + silver-bullet (1.5.1 `core.interfaces` flat package, `Terminal` return type). They can't compile against 2.x today; the rework lands on their backlog whenever they resync.
6. `terminal.start()`, `ModuleManager.initTerminal`, `new TerminalModule(false)` (feature-engine tests), and `ModuleManager.getScanner/setScanner` are used in `Main`/`setters`/tests — decide replacement vs removal early.

## 5. Contradictions, risks, open questions

- **Top migration risk: QRE** (~50 impls, 39 interactive files, 45 placeCommand registrations, tests). Second: **feature-engine** (only `LxInterruptibleCommandInt` consumer + bespoke interruption/input plumbing). Third: **core-test-layer** (deepest API coupling, entire purpose is terminal testing).
- RTMDC marks prompt-reading commands `LxNonInteractiveCommandInt` in places where a subclass is `LxCommandInt` — mixed classification under the merged contract needs a decision.
- QRE comment at `ResumeProcessingCommand:43` and `qre-pattern-catalog.md` state QRE "deliberately chose its own support + manual interrupt checks" over `TerminalProgressCommandAdapter`/`LxInterruptibleCommandInt` — merged-contract migration must preserve that choice (manual interrupt checks, no scanner latch).
- infra-plane docs (`module-orientation.md:27`) describe `$`-prefixed command names everywhere; the move to bare bash-like names renames every registered key — docs, runbooks, and any operator muscle memory across all repos change.
- Unknown: whether `ModuleManager.getScanner()` survives the rework at all; ~45 call sites assume it.

## 6. Sources inspected

All `pom.xml` under `own/`; `src/main|test` greps across every repo for the full surface list; representative reads: QRE `L2CommandSetter`, `NextGenCommandSupport`, `L2BootstrapShortCircuitTest`; feature-engine `TerminalRuntimeTest`, `L2CommandSetter`, `Main`; MDC `L2CommandSetter`, `ValidateIntegrityCommand`, `Main`; infra-plane `L1CommandSetter`, `Main`; SDK `L1CommandSetter`, `L1AppStarter(Test)`; RTMDC `BaseCollectionControlCommand`, `L2CommandSetter`, `Main`; BDC `AdditionalCommands_Setter`, `AdditionalCoreStarter_Impl`; core-test-layer `TerminalTest`, `TerminalProcessingTest`; core `TerminalModule.java`, `ModuleManager.java`.
