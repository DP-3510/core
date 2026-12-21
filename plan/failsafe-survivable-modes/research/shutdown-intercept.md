# Research — shutdown intercept & module-build fallback (failsafe-survivable-modes)

Source: subagent_explore findings, verified against code.

## Q1 — shutdown() latch semantics
`core/lifecycle/ShutdownControllerModule.java`
- Statics: `SHUTDOWN_LOCK` (29), `SHUTDOWN_IN_PROGRESS` (30), `SHUTDOWN_RESULT` (31), `SHUTDOWN_HANDLER` (33, default `System.exit`).
- `stop()` → `shutdown(0)` (69-71).
- Claim happens inside `synchronized (SHUTDOWN_LOCK)` at 83-91; `SHUTTING_DOWN` marked at 96 only after claim; `TERMINATED` at 118; result stored at 111-114.
- **Suppression must be decided before/at claim time and must NOT set IN_PROGRESS, store RESULT, or mark lifecycle.** `ProcessingResult` construction is forbidden inside `SHUTDOWN_LOCK` (T-0002) — recommended shape: inside lock check stored/in-progress first (unchanged), then when about to claim check `status != 0 && modeEnabled`; if suppressed, skip claim and build the WARNING result outside the lock.
- Caveat: a `shutdown(1)` arriving while `shutdown(0)` in progress should still get the in-progress result — check latch state first, suppression second.

## Q2 — env access at shutdown time
- `LxEnvironmentInt.parseBoolean(key, default)` → `EnvironmentModule` → `Parse.toBoolean`; every parse LOGS (default-used INFO line; invalid → ERROR result). Safe to call outside the lock.
- `ModuleManager.getEnvironment()` self-seeds via registry (`EnvironmentModule.system()` in `seedDefaults`); effectively never null; defensive null-check still warranted.

## Q3 — daemon→non-daemon terminal
- `TerminalModule.daemonThread` is `private final` (TerminalModule.java:37); daemon flag fixed at construction, applied at `start()` line 287.
- `ModuleManager.initTerminal()` = daemon; `initTerminal(false)` = non-daemon but NO-OPS if module exists (ModuleManager.java:1080-1098).
- **Registry replace exists**: `ModuleManager.setTerminal(TerminalModule)` → `storeFixedRootModule` overwrites atomically (precedent: `setTerminalProgressController`). Caveat: replace swaps `COMMAND_REGISTRY` — app-registered commands lost unless re-registered (built-ins re-seed via `CommandSetterModule` in ctor).
- Recommended: null → `initTerminal(false)`; existing daemon → `stop()`/`stopAndWait` + `setTerminal(new TerminalModule(false))` + `start()`. Encapsulate in a helper.

## Q4 — session-active signal
- `fetchTerminalEnabled()` (TerminalModule.java:86) set true in start() ~279, false in stop(); no public `terminalThread` getter. `ModuleManager.getTerminal()` static.
- For "bootstrap complete" gating we need to distinguish a terminal started by the KEEP-ALIVE path from a normal app `terminal.start()` — track with an explicit static marker set only by the keep-alive helper.

## Q5 — shutdown callers (all failure paths use status != 0)
- core: `TerminateCommand.java:11` → `shutdown(0)`; `stop()` → `shutdown(0)`. No other core callers.
- SDK: zero shutdown callers.
- apps/infra-plane `Main.java`: shutdown(1) at lines 38 (core bootstrap fail), 49 (L2 fail), 59 (terminal null), 67 (catch-all). `initTerminal()` daemon at 42, `terminal.start()` at 63 (last bootstrap step).
- quant-research-engine `GracefulStopCommand.java:246` → `shutdown(0)` (intentional).
- **Conclusion: `status != 0` is exclusively failure; `0` is intentional terminate. Safe gate.**

## Q6 — FAILSAFE_MODE declaration
- `MainModule.FAILSAFE_MODE` field (MainModule.java:16), no-arg false (25), 4-arg ctor (42,48); `MainModuleBuilder` parse at line 41.
- Docs: `docs/2.0.0/arguments/main/MAIN_MODULE_FAILSAFE_MODE.md` + `docs/reference/configuration/variables/main/MAIN_MODULE_FAILSAFE_MODE.md`.
- `CoreBootstrapModule.tryFailsafeTerminalKeepAlive` re-reads env at failure time (works when MainModule build failed).

## Q7 — module build pipeline (for default-preset fallback)
- `ModuleBuilderControllerModule.buildRegisteredModules(keys, group)` (419-456): iterates keys, `builder.build()`; any failure → `allModulesWereBuilt=false` → whole group fails → bootstrap FAILED.
- BASIC_MODULE_KEYS (55-65): debugging, file-logging, main, performance, performance-tuning, execution, root-protection, security, progress.
- ADDITIONAL_MODULE_KEYS (67-71): vault, network, clients.
- `LxBuildableInt<T>` has ONLY `build()` — no default-preset contract.
- All 12 env builders support `*_IS_CUSTOM=false` → rebuild with `EnvironmentModule.of(Map.of())` (empty env → defaults). E.g. `VaultModuleBuilder` lines ~44-46. Modules have no-arg "not-set" constructors (`ARE_SET=false`, features disabled) — that IS the default preset.
- **No automatic fallback-on-failure exists today** — IS_CUSTOM is manual per-module opt-in.

## Q8 — docs inventory
- FAILSAFE_MODE pages in both trees + `docs/2.0.0/components/CoreBootstrapModule.md`, `docs/2.0.0/arguments/README.md`, migration.md, reference/configuration READMEs.
- CHANGELOG head style: check before writing entries.
