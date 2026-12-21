# Bootstrap Log Inventory — DP-3510 ecosystem

## (a) Core (L0) emission points — `sdks/core/core/src/main/java/io/github/dp3510/core/`

| # | Emission | File:line | Notes |
|---|----------|-----------|-------|
| 1 | `Terminal session capture was started in file [...]` (MESSAGE) | `tools/debugging/TerminalSessionCaptureController.java:216` | only when capture enabled |
| 2 | `File logging was started in directory [...]` (MESSAGE) | `tools/debugging/FileLoggingController.java:127` | |
| 3 | `core-bootstrap` step progress bar, 13 steps | `main/CoreBootstrapProgressController.java:16-17` (`TOTAL_STEPS=13`, `FULL_BOOTSTRAP_SKIPPED_STEPS=6`) | driven by `CoreStarter` `advance()` calls |
| 4 | `<=== L0 CORE STARTED ===>` (MESSAGE) | `main/CoreStarter.java:96` | after BASIC_STARTED state |
| 5 | `Core basic bootstrap completed. Full bootstrap is disabled.` (MESSAGE) | `main/CoreStarter.java:105` | early return when `CORE_AUTO_START=false` — **no ENDS-HERE banner in this path** |
| 6 | `INSECURE TRUST_EVERY_ONE_HTTP_CLIENT was built successfully...` (SECURITY) | emitted inside `ModuleBuilderController.buildTrustEveryOneHttpClient()` (CoreStarter.java:136) | conditional |
| 7 | `Core bootstrap progress completed.` + `Final state: completed [13], skipped [0], total [13].` | `main/CoreBootstrapProgressController.java:19-23` via `completeNormally()` (CoreStarter.java:181) | |
| 8 | `<=== L0 CORE LAYER LOGS ENDS HERE ===>` (MESSAGE) | `main/CoreStarter.java:182` | full-bootstrap path only |
| 9 | `Core bootstrap completed successfully.` (MESSAGE) | `main/CoreStarter.java:183` | |
| 10 | `The TERMINAL module was set.` / `... was initialized. Wait until it is enabled.` | `main/ModuleManager.java:483,498` | from `initTerminal` |
| 11 | `The console was switched to raw mode.` / `The console stream controller was installed...` / `Terminal enabled.` (System.out) | `terminal/tools/ConsoleController.java:1079,:212`; `terminal/Terminal.java:260` | terminal start, post-bootstrap |

Failure-path emissions (all `CoreStarter.java`): lines 80, 89, 114, 124, 133, 142, 168, 177, 191 — `"Core bootstrap failed while ..."`, each followed by `completeFailed()` → `"Core bootstrap progress failed before completion."`.

`CoreBootstrap` (`main/CoreBootstrap.java:27-49`) is a thin builder wrapper over `CoreStarter` + optional terminal start; adds no own banners.

**No config dump is printed during bootstrap.** `=== Main configurations ===` is emitted ONLY by `$ main-stats` / `$ stats` / `$ all-stats` → `terminal/available_commands/status/MainStatusCommand.java:47` (`Output.printSection`, sections `Module integration` / `Core` / `Application`, rows built :27-45). `$ all-stats` chains it via `AllStatusCommand.java:12`. `Core runtime status` section: `RuntimeStatusCommand.java:62`. Registered in `setters/CommandSetter.java:36-40`.

## (b) L1 — `sdks/infra-plane-integration-sdk/.../main/L1AppStarter.java`

`progressRunner.processing("l1-bootstrap", 6, ...)` :54 — **no title string** (2-arg overload). Emissions: `<=== L1 INFRA-PLANE-INTEGRATION-SDK STARTED ===>` :60; `L1 bootstrap completed successfully. Full bootstrap is disabled.` :64 (early return, no ENDS-HERE); adapter-already-registered WARNING :78; `<=== L1 INFRA-PLANE-INTEGRATION-SDK LAYER LOGS ENDS HERE ===>` :109; `L1 bootstrap completed successfully.` :111. Runner emits `Terminal progress [l1-bootstrap] completed.` + `Final state: completed [6], skipped [0], total [6].`

## (c) Per-app L2 starters

**market-data-collector** — `apps/market-data-collector/.../additional_modules/main/L2AppStarter.java`: `new L1AppStarter(environment)` :43; `CoreLifecycleState.FAILED` guard :45; `progressRunner.processing("l2-bootstrap", 7, "Starting L2 market-data-collector.", ...)` :56; banner `<=== L2 MARKET-DATA-COLLECTOR STARTED ===>` :62; 7 steps (modules → commands → require RemoteConfigurationsSetter → load → require RemoteReportSetter → load); tail `<=== L2 MARKET-DATA-COLLECTOR LAYER LOGS ENDS HERE ===>` :103 + `L2 application startup completed successfully.` :104. `Main.java:21` sets `APP_VERSION` + env-gated `initTerminal(daemon)` (`MARKET_DATA_COLLECTOR_TERMINAL_DAEMON`).

**runtime-market-data-collector** — `.../L2AppStarter.java`: same skeleton; `processing("l2-bootstrap", 5, ...)` :54 **no title**; banner `STARTED` :60, `LAYER LOGS ENDS HERE` :86 (warning path) + :90; extra step `Processing.prepareStartup()` :81; degraded path logs WARNING `infrastructure retrying state` :85 but still prints ENDS-HERE. `Main.java` same daemon-env pattern (`RUNTIME_MARKET_DATA_COLLECTOR_TERMINAL_DAEMON`) + Spring Boot HTTP start :48.

**feature-engine** — `.../L2AppStarter.java`: `ModuleManager.setAppVersion` inside starter :74 (not Main); `l1AppStarter.processing()` :81; banner `<=== L2 FEATURE-ENGINE STARTED ===>` :85; `l2-bootstrap` 7 steps with title `"Starting L2 feature-engine."` :97-100; **null-progress fallback** runs steps without bar :117-118; app-specific `Output.printSection("Feature-engine startup readiness", ...)` :202 printed mid-bootstrap; **three different tails**: fatal → ERROR `"L2 LAYER LOGS ENDS HERE.\n...fatal composition failures, terminal startup is not allowed."` :207, degraded → WARNING `"...degraded, processing commands refuse work..."` :214, success → MESSAGE `"L2 LAYER LOGS ENDS HERE."` :219 — **no `<=== ===>` wrapper, no app name**. `Main.java:20-23` may skip terminal entirely on fatal.

**quant-research-engine** — `.../L2AppStarter.java`: `new L1AppStarter().processing()` :23; banner `<=== L2 QUANT-RESEARCH-ENGINE STARTED ===>` :25; uses **app-local `TerminalProgressSupport.tryStartStepProgress("l2-bootstrap", 6, "Starting L2 quant-research-engine modules.")`** :27 (not `TerminalProgressRunner`); steps: L2CommandSetter → RemoteConfigurationsSetter.loadOwn → RemoteReportSetter.loadOwn → loadCustom → 4 `addAdditionalModule` → NextGenServicesSetter; tail `"L2 LAYER LOGS ENDS HERE."` :62 (short form); `finishProgress` in `finally` :65. **`processing()` returns void, no ProcessingResult; no FAILED-state guard; no APP_VERSION anywhere** → `APP_VERSION` prints `not-set`. `Main.java` minimal: `initTerminal()` (no daemon flag), no error handling on starter result.

**infra-plane** — `.../additional_modules/L2AppStarterImpl.java`: **no L1 layer at all** — `Main.java:30` uses `CoreBootstrap.builder().appVersion().startTerminal(false)`; `l2-bootstrap` 4 steps `"Starting L2 infra-plane modules."` :45; banner `<=== L2 ADDITIONAL-INFRA-PLANE STARTED ===>` :51 (name prefix `ADDITIONAL-`); tail `<=== L2 ADDITIONAL-INFRA-PLANE LAYER LOGS ENDS HERE ===>` :76; steps env-data → env-secrets → remote-secrets → L1CommandSetter.

**hyperliquid-order-execution** — `src/main/java/additional_modules/main/L2ApplicationStarter.java`: legacy `core.*` packages; `Main.java` calls `new L1AppStarter().processing()` directly; L2 starter has **zero banners/progress/logs** — just `buildLxConfigurationModules()` + `buildLxTools()`.

**binance-data-collector** — legacy pre-`io.github.dp3510` core (`core.CoreStarter`, `AdditionalAppStarter_Int.tryToStart()`); entirely different bootstrap, no layer banners, no progress bar.

**console-controller** — `com.example` Spring scaffold, not DP-3510. **network-controller, runtime-feature-engine** — plan/scaffold dirs, **zero Java files**.

## (d) Stats/config-dump generators

- `MainStatusCommand` (shared, `$ main-stats`/`$ stats`) — same class for all modern apps; output identical except `APP_NAME`, `APP_VERSION` (QRE: `not-set` since `setAppVersion` never called), `IS_APP_ACTIVE`, `CORE_STATE`.
- L1 replaces `$ all-stats` with `L1AllCommandStatus` (`L1CommandSetter.java:48`) and `$ help` with `L1HelpCommand` → infra section added for all L1-consuming apps.
- Per-app module stats: QRE `QreModulesStatsCommand` (`$ modules-stats`, "QRE modules"), MDC `MdcModulesStatsCommand` ("MDC modules"), FE `FeatureEngineModulesStatsCommand` ("Feature-engine modules") + `FeatureEnginePerformanceStatsCommand` + `StartupStatsCommand` — same `buildRows`+`printSection` shape, different titles/keys.
- binance overrides `$ all-status` (old name, `AdditionalCommands_Setter.java:14`).

## (e) Divergence table (ordered bootstrap sequence)

| App | L0 | L1 | L2 STARTED banner | progress runner | L2 ENDS tail | extras |
|-----|----|----|-------------------|-----------------|--------------|--------|
| QRE | std | std | `<=== L2 QUANT-RESEARCH-ENGINE STARTED ===>` | own TerminalProgressSupport, 6 steps, titled | `L2 LAYER LOGS ENDS HERE.` (short) | no APP_VERSION, void processing, no FAILED guard |
| MDC | std | std | full banner | TerminalProgressRunner, 7, titled | `<=== L2 MDC LAYER LOGS ENDS HERE ===>` | env daemon flag, FAILED guard |
| RMDC | std | std | full banner | runner, 5, **untitled** | full banner ×2 paths | prepareStartup + retry-state WARNING |
| FE | std | std | full banner | runner, 7, titled + null-progress fallback | `L2 LAYER LOGS ENDS HERE.` ± fatal/degraded suffixes | readiness printSection mid-boot; terminal may not start |
| infra-plane | std via CoreBootstrap | **none** | `<=== L2 ADDITIONAL-INFRA-PLANE STARTED ===>` | runner, 4, titled | full banner | Spring Boot between L2 and terminal; secrets cleared |
| hyperliquid | legacy | legacy | none | none | none | old `core.*` API |
| binance | legacy core | none | none | none | none | `tryToStart()` contract |

Confirmed: **"same apps, same deps produce different bootstrap logs" is TRUE** — even QRE vs MDC (identical deps) differ in tail string, runner mechanism, progress title, step count, APP_VERSION population, and Main-level terminal setup.

## (f) Canonical template skeleton (recommendation)

1. `Main`: `setAppVersion` → `initTerminal(env-flag)` → `new L2AppStarter(env).processingWithResult()` → guard result → `terminal.start()`; no app-specific Spring ordering between layers.
2. `L2AppStarter`: call L1 → FAILED guard → `TerminalProgressRunner.processing("l2-bootstrap", N, "Starting L2 <name>.", ...)` → `<=== L2 <NAME> STARTED ===>` → steps → exactly one `<=== L2 <NAME> LAYER LOGS ENDS HERE ===>` + `"L2 bootstrap completed successfully."`.
3. Fix CORE_AUTO_START=false paths (CoreStarter:105, L1AppStarter:64) to still emit ENDS-HERE banners.
4. Replace QRE/MDC `TerminalProgressSupport` with `TerminalProgressRunner`; move FE's readiness printSection out of the banner block (after the tail); single "L2 startup completed" summary line.
