# Critic verdict — failsafe-survivable-modes

Lens: **Ecosystem correctness, security, verification realism**
Plan reviewed: `plan/failsafe-survivable-modes/PLAN.md` — **rev 4 (final, approved scope)**, diff-checked against round-2 verdict in this file.
Target repo verified read-only: `/home/main/Projects/Repositories/own/sdks/core` (`dev`); evidence roots: `apps/infra-plane`, `sdks/infra-plane-integration-sdk`, `apps/quant-research-engine`.

## Verdict (final): APPROVED

All prior findings are resolved or explicitly accepted by user decision. The rev-4 changes are implementable as specified; remaining items are documented risks and minor implementation notes, none blocking.

---

## Round-3 verification of rev-4 changes

### 1. In-place daemon→non-daemon upgrade — IMPLEMENTABLE, verified

- `TerminalModule.daemonThread` is `private final` (TerminalModule.java:37) read at exactly one place: `terminalThread.setDaemon(daemonThread)` inside `synchronized start()` (line 287). Making it `private volatile` non-final + a `synchronized` upgrade API that rejects when `terminalThread != null && terminalThread.isAlive()` is race-correct: `start()` and the upgrade serialize on the same monitor, and the volatile read at line 287 sees the upgraded value for any thread created after the upgrade.
- Command-registry preservation claim verified: `COMMAND_REGISTRY` is a `final` instance field (line 35) populated via `placeCommand`/`CommandSetterModule` — in-place flag flip keeps L1/L2-registered commands, fixing the rev-2 replacement drawback (infra-plane `L1CommandSetter` at `L2AppStarterImpl.java:74`).
- **Minor note (non-blocking):** `TerminalCommandControllerModule.daemonThreads` is a *separate* `private final` flag (TerminalCommandControllerModule.java:20,36) applied to per-command worker threads at line 119. The in-place upgrade of `TerminalModule.daemonThread` does NOT flip it — command threads stay daemon. This is acceptable for keep-alive (the non-daemon *input* thread is what pins the JVM; daemon command workers are arguably correct since `$ terminate`/shutdown should not be pinned by stray command threads), but the plan/docs should state it explicitly so nobody expects `ensureNonDaemon()` to upgrade command threads too.
- **Minor note:** helper's "session INACTIVE" branch (PLAN.md:43) should `stopAndWait(timeout)` before attempting upgrade — `stop()` (TerminalModule.java:298-322) does not join, so `terminalEnabled=false` can coexist with a still-dying thread, in which case the upgrade API correctly rejects (thread alive) → error → normal shutdown. Conservative and safe; just specify the stopAndWait-first order to avoid a spurious rejection window.

### 2. No-exclusion fallback (`CORE_DEFAULT_PRESET_FALLBACK`) — user-accepted risk, documented

User decision "all core modules must have defaults" is honored (PLAN.md:15-16, 61). Verified per-module factory-default outcomes and their risk class:

- **Security-posture downgrades (accepted risk, must be documented):**
  - `VAULT_MODULE` → `VAULT_USE=false` (`VaultModuleBuilder.java:47`) → vault secret loading skipped (`VaultSecretsEnvLoaderModule.java:50`).
  - `NETWORK_MODULE` → `SSL_ENABLED=false`, `mTLS_ENABLED=false` (`NetworkModuleBuilder.java:74,79`) → `CustomHttpClientBuilder.java:37-38` refuses custom client; with `BUILD_CUSTOM_HTTP_CLIENT=false` the app boots without mutual-TLS client auth.
  - Mitigations in plan: original failure keeps ERROR logs (line 16), fallback always WARNING naming the key — never silent; opt-in flag off by default.
- **Bootstrap-invariant edge (accepted risk):** `MAIN_MODULE` now falls back → empty-env `MainModule(CORE_AUTO_START=false, IS_APP_ACTIVE=false, APP_NAME="not-set", FAILSAFE=false)` (`MainModuleBuilder.java:41-45`) → `CoreStarterModule` takes the `!coreAutoStart` early-return success path (`CoreStarterModule.java:~160-167`) → "bootstrap succeeds" but full bootstrap is skipped → app proceeds with basic modules only. Under the explicit opt-in flag this is survivable-but-degraded; WARNING log is the only signal. **Must be called out in the var doc page and migration.md** — this is the least obvious fallback consequence.
- **Safe defaults verified:** `SECURITY_MODULE`→(32,16) active (`SecurityModuleBuilder.java:60-61`); `ROOT_PROTECTION_MODULE`→`STRICT_PROTECTION` (`RootProtectionModuleBuilder.java:70-71`); `CLIENTS_MODULE`→trust-all stays double-opt-in OFF (`ClientsModuleBuilder.java:150,157`), TLSv1.3 default; remaining modules (debugging, file-logging, performance, performance-tuning, execution, progress) have no security-relevant defaults.
- Empty-env build success for all 12 builders re-verified: only no-default parses are `KEY_STORE_*`/`TRUST_STORE_*`/`KEY_STORE_ALIAS` (behind `SSL_ENABLED`, default false) and `VAULT_HOST` (behind `VAULT_USE`, default false).

### 3. `MAIN_MODULE_NEVER_TERMINATE_MODE` + failsafe gating — unchanged from approved rev-2/3 spec

- Ordering spec (PLAN.md:23) remains race-correct: latch check inside `SHUTDOWN_LOCK` → suppression evaluated outside → re-acquire + re-verify before claim.
- Sticky markers (lines 33-35): `KEEP_ALIVE_TERMINAL_ENGAGED` never clears — documented rationale ("no bootstrap-retry path exists") is accurate: after a survived L0/L1/L2 failure there is no code path that re-runs bootstrap and starts a normal session, so failsafe suppression persisting for the session is correct, not a leak.
- `NORMAL_TERMINAL_SESSION_ESTABLISHED` set only on real-start success (not the "already running" early return at TerminalModule.java:247-248) — correctly specified.
- `resetForTests()` clearing both markers (line 31) resolves the round-2 R3 note.
- Suppression re-invokes keep-alive ensure per call (line 24) — idempotent/single-flight, correct.
- Coverage honesty retained (line 27): infra-plane `Main.java:38,49,59,67` routes through `shutdown(1)`; QRE `Main` never calls shutdown — documented limitation stands.

### 4. Exit-path audit (re-confirmed)

Only `System.exit` in all main sources remains the default `SHUTDOWN_HANDLER` (`ShutdownControllerModule.java:38,58`); no `Runtime.halt` anywhere. Suppression at `shutdown()` covers every exit path for callers that use it.

---

## Final disposition of all rounds

| Finding | Final status |
|---|---|
| R1 NETWORK_MODULE silent mTLS loss | Accepted-risk-by-user-decision (no exclusions); MUST appear in var doc page + migration.md as documented risk |
| R2 security-module defaults | Verified safe (active secure defaults) |
| R3 resetForTests markers | Resolved (PLAN.md:31) |
| In-place upgrade feasibility | Verified implementable; two minor notes above (command-thread daemon flag, stopAndWait-before-upgrade ordering) |
| MAIN_MODULE fallback → CORE_AUTO_START=false | Accepted-risk-by-user-decision; MUST be documented in var page (least obvious consequence) |

## Non-blocking implementation notes for step owners

1. `ensureNonDaemon()` API on `TerminalModule`: `synchronized`, reject when `terminalThread` alive; document that `TerminalCommandControllerModule`'s per-command thread daemon flag is construction-time and NOT upgraded.
2. Keep-alive helper inactive-terminal branch: `stopAndWait(timeout)` → upgrade → mark ENGAGED → `start()`.
3. Step-4 docs must explicitly document: (a) VAULT/NETWORK security-posture fallback risk, (b) MAIN_MODULE fallback yielding `CORE_AUTO_START=false` degraded bootstrap, (c) command threads keep daemon flag, (d) failsafe ENGAGED persistence semantics.

## Re-critique

Not required — plan approved for implementation. Contract/other lenses should confirm their own findings were folded (ENGAGED persistence, ensure re-invocation, NORMAL real-start hook, test reset — all present in rev 4).
