# Plan — failsafe-survivable-modes (rev 4, APPROVED scope)

Work type: `fix` — purpose branch `dev`. Target repo: `/home/main/Projects/Repositories/own/sdks/core` (only write root). Read-only evidence roots: `sdks/infra-plane-integration-sdk`, `apps/infra-plane`, `apps/quant-research-engine`.

## Problem

`MAIN_MODULE_FAILSAFE_MODE=true` keeps a non-daemon terminal alive on L0 bootstrap failure, but app `Main` then calls `ShutdownControllerModule.shutdown(1)` → teardown + `System.exit(1)` → process dies anyway (observed: `VAULT_HOST` missing; also post-bootstrap Spring keystore failure → catch-all `shutdown(1)`). Failsafe covers only `CoreBootstrapModule` (L0). When a module builder fails, bootstrap fails — no automatic fall-back to defaults exists.

## Design — three env-controlled features, core-only (user-approved)

### A. Default-preset fallback — `CORE_DEFAULT_PRESET_FALLBACK`

- `default ProcessingResult<T> buildDefaultPreset()` on `LxBuildableInt<T>` → error result (BC-safe; all implementers verified).
- All 12 env builders override: `new XBuilder(EnvironmentModule.of(Map.of())).build()` → factory-defaults module (`ARE_SET=true`). Verified: empty-env build succeeds for ALL 12.
- **NO exclusions** — user decision: "all core modules must have defaults". Every module falls back when the flag is on.
- Logging contract (user-specified): original build failure keeps its **ERROR** logs; fallback emits **WARNING** "module [key] failed to build; fell back to the default preset." Never silent.
- `ModuleBuilderControllerModule`: flag parsed once per group call from the `environment` param of `buildBasicModules`/`buildAdditionalModules`, threaded as boolean into `buildRegisteredModules`.
- Scope: L0 core groups only (L1 SDK `buildCoreConfigModules` bypasses — documented).

### B. `MAIN_MODULE_NEVER_TERMINATE_MODE` — suppress failure shutdowns for app lifetime

- `ShutdownControllerModule.shutdown(int status)`, `status != 0` + flag on → SUPPRESS: no latch claim, no lifecycle marks, no teardown, no `SHUTDOWN_HANDLER`.
- Ordering: inside `SHUTDOWN_LOCK` check stored/in-progress first; when about to claim a `status != 0` call → release lock → evaluate suppression OUTSIDE lock (env parse + keep-alive) → suppressed: return WARNING result; else re-acquire lock, re-verify latch, claim or return in-progress.
- Keep-alive ensure is single-flight/idempotent; every suppressed call re-invokes it and suppresses only on success.
- `status == 0` (`$ terminate`, `stop()`, GracefulStop) → unchanged.
- Env-read-only at call time via `ModuleManager.getEnvironment()` (null-guarded). No MainModule field.
- Coverage honesty: helps only callers routing failures through `shutdown(status != 0)` — infra-plane Main does (lines 38/49/59/67); QRE Main never calls shutdown — documented.

### C. `MAIN_MODULE_FAILSAFE_MODE` — expand to all bootstrap stages (L0→L1→L2)

Same suppression path, gated by **sticky session markers** in `ModuleManager` (volatile statics, cleared by `resetForTests()`):

- `KEEP_ALIVE_TERMINAL_ENGAGED` — sticky-true, set by keep-alive helper BEFORE starting terminal; never clears (documented: after a survived bootstrap failure, failsafe suppression persists for the session — no bootstrap-retry path exists).
- `NORMAL_TERMINAL_SESSION_ESTABLISHED` — sticky-true, set inside `TerminalModule.start()` real-start success path ONLY when `!KEEP_ALIVE_TERMINAL_ENGAGED` (NOT on the "already running" early return).
- Failsafe suppresses `shutdown(status != 0)` iff keep-alive ensure succeeds AND (`KEEP_ALIVE_TERMINAL_ENGAGED` OR no normal session established yet). Normal session → failsafe permanently inert.

### Shared keep-alive helper — IN-PLACE daemon upgrade (rev 4 fix)

New component in `core.lifecycle` (e.g. `TerminalKeepAliveModule`): `ensureNonDaemonTerminalAlive()` → `ProcessingResult`, single-flight.

- terminal null → `ModuleManager.initTerminal(false)` → mark ENGAGED → `start()`.
- terminal exists, session active (`fetchTerminalEnabled`) → success no-op (never replace a live session).
- terminal exists, session INACTIVE → **upgrade daemon flag in place** via new `TerminalModule` pre-start API (e.g. `ensureNonDaemon()`/`upgradeToNonDaemon()` returning `ProcessingResult`, rejected if thread alive) — preserves the command registry (L2-registered commands survive; module replacement would lose them). `daemonThread` becomes non-final private volatile.
- mark ENGAGED before `start()`; any failure → error result → caller falls through to normal shutdown.
- `CoreBootstrapModule.tryFailsafeTerminalKeepAlive` refactored to delegate (warning texts preserved/adapted).

## Steps

1. **Default-preset fallback**: `buildDefaultPreset()` + 12 builder overrides + controller logic (flag threaded, NO exclusions) + tests (fallback WARNING logged, original ERROR preserved, fallback failure keeps bootstrap failure, flag off unchanged, all 12 defaults build, unsupported builders unchanged).
2. **Keep-alive helper + markers**: helper, `TerminalModule` in-place non-daemon upgrade API, ModuleManager sticky flags + resetForTests clears, `TerminalModule.start()` NORMAL hook, CoreBootstrapModule refactor + tests (null/inactive-daemon/inactive-non-daemon/active paths, single-flight, marker semantics, command-registry preservation).
3. **Shutdown suppression**: never-terminate + failsafe gating in `shutdown()` per ordering spec + tests (suppressed shutdown(1): handler not called via `setShutdownHandler` seam, `SHUTDOWN_RESULT==null`, no lifecycle marks, latch free → later shutdown(0) works; concurrent suppressed calls; keep-alive failure → normal shutdown; in-progress ordering; non-daemon thread cleanup per `CoreBootstrapFailsafeModeTest` precedent).
4. **Docs + verify**: var pages ×2 trees (`CORE_DEFAULT_PRESET_FALLBACK` — doc group TBD, `MAIN_MODULE_NEVER_TERMINATE_MODE` under `main/`), update `MAIN_MODULE_FAILSAFE_MODE` pages, `components/ShutdownControllerModule.md`, `ModuleBuilderControllerModule.md`, `CoreBootstrapModule.md`, `Modules.md`, READMEs, var count 150→152, migration.md, CHANGELOG; full suite + `check-docs.sh`.

## Verification

- `mvn test` full suite in `core/core`; concurrency tests for suppression/claim ordering and keep-alive single-flight.

## Approved decisions

- Flag names: `CORE_DEFAULT_PRESET_FALLBACK`, `MAIN_MODULE_NEVER_TERMINATE_MODE`.
- Fallback: all modules, factory defaults (`ARE_SET=true`), ERROR on fail + WARNING on fallback.
- Keep-alive: in-place daemon upgrade, no module replacement.
