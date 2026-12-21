# Critic verdict — failsafe-survivable-modes (CONTRACT & STEP SIZING lens)

Plan reviewed: `plan/failsafe-survivable-modes/PLAN.md` **rev 3** (post-critique, folds R1–R3 + ecosystem NETWORK_MODULE exclusion) vs round-1/round-2 findings in this file.
Target repo verified read-only: `sdks/core`; evidence roots `sdks/infra-plane-integration-sdk`, `apps/infra-plane`.

**Verdict: APPROVED** (round 3 diff-check; one trivial plan-text nit flagged below — not a design blocker)

Rev 2 resolves all six round-1 findings at the design level. The sticky-marker gating genuinely closes both holes I raised, and the mechanics were re-verified against code. Remaining items are contract precisions an implementer could get wrong, not redesigns.

---

## Round-3 diff-check (rev 3)

- **R1 RESOLVED.** §C line 37 now states explicitly: ENGAGED never clears → failsafe suppression persists for the session after a survived bootstrap failure, documented as intentional ("equivalent to survivable for `status != 0`; there is no bootstrap-retry path") and left visible for the user gate.
- **R2 RESOLVED.** §C line 37: "every suppressed call re-invokes the idempotent single-flight ensure … and suppresses only on success" — covers the ENGAGED-but-terminal-died edge; matches helper no-op path (line 45).
- **R3 RESOLVED.** §C line 36: NORMAL hook fires "ONLY on the real-start return (not the 'already running' early return at TerminalModule.java:247-248)"; both sticky statics cleared via `ModuleManager.resetForTests()` (verified exists, `ModuleManager.java:165`; implementer adds the two clears inside it — consistent with `resetForTests` discipline at `ModuleManagerModule.java:763`).
- **NETWORK_MODULE exclusion (ecosystem critic fold-in) verified sound:** empty-env `NetworkModuleBuilder` defaults `SSL_ENABLED=false`/`mTLS_ENABLED=false` (`:74,:79`) → factory-default fallback would silently disable mutual-TLS; a single malformed SSL var would trigger it. Exclusion rationale is correct; consistent with MAIN/VAULT exclusions.

**Remaining nit (trivial, fix in plan text before implementation — not a blocker):** step 1 line 52 still enumerates "MAIN/VAULT excluded" in the test list — must read "MAIN/VAULT/NETWORK excluded" to match §A line 18 and the gate list (line 65), otherwise the NETWORK exclusion test may be missed.

## Round-1 findings — resolution check

- **F1 RESOLVED.** §A line 16 now correctly states "default preset = factory-defaults build, `ARE_SET=true`, NOT the no-arg disabled module"; line 18 adds `VAULT_MODULE_KEY` exclusion (correct — empty-env `VAULT_USE=false` at `VaultModuleBuilder.java:47-69` would silently disable vault secret loading, masking the target failure class) alongside `MAIN_MODULE_KEY`. Security/root-protection fallback to ACTIVE secure defaults is now honestly documented and left to the user gate (line 65).
- **F2 RESOLVED (design).** Sticky markers replace the state-based check: `KEEP_ALIVE_TERMINAL_ENGAGED` (set before keep-alive `start()`) and `NORMAL_TERMINAL_SESSION_ESTABLISHED` (set in `TerminalModule.start()` only when `!ENGAGED`). Verified against the two holes:
  - *Terminal-stopped re-arm:* once a normal `terminal.start()` ran pre-engagement, `NORMAL_TERMINAL_SESSION_ESTABLISHED` is sticky-true → failsafe permanently inert → `TerminalModule.stop()` (`:298-322`) cannot re-arm suppression. Closed.
  - *Keep-alive adoption:* helper marks ENGAGED before `start()`, so the helper's own `start()` cannot set NORMAL; the app's later `terminal.start()` hits the already-running early return (`TerminalModule.java:247-248`) — see R3 below for hook-placement precision — and even a fresh `start()` checks `!ENGAGED`. Failsafe stays armed, matching the documented rule. Closed as designed (see R1 for the residual semantic).
- **F3 RESOLVED.** §B line 25 specifies the full ordering: latch check inside `SHUTDOWN_LOCK` → suppression evaluated outside (env parse + keep-alive may construct results/do IO) → re-acquire + re-verify before claim; line 26 requires single-flight keep-alive. This is implementable: `SHUTDOWN_RESULT`/`SHUTDOWN_IN_PROGRESS` re-check on re-acquire covers the `shutdown(0)`-claimed-in-between race; concurrent suppressed callers serialize on the helper. Verified `stopAndWait` is null-thread safe (`TerminalModule.java:329-331`) for the never-started-terminal replace path.
- **F4 RESOLVED.** §A line 19 documents L0-only scope (SDK `buildCoreConfigModules` direct `build()` calls bypass the fallback); §B line 30 adds the quant-research-engine honesty note.
- **F5 RESOLVED.** §A line 17: flag parsed once per group call from the `environment` param, threaded as boolean into `buildRegisteredModules` — matches actual signatures (`ModuleBuilderControllerModule.java:98-100,118-120,419`).
- **F6 RESOLVED.** §C/line 45 specifies `stopAndWait(timeout)`; §B line 28 states both new flags are env-read-only (no `MainModule` fields — consistent with `FAILSAFE_MODE` being read at use-time in `CoreBootstrapModule.java:77-85`).

## Mechanics re-verified for rev 2

- `ModuleManager` as flag home: acceptable — `private static volatile boolean OUT_OF_MEMORY_DETECTED` precedent exists (`ModuleManager.java:189-205`); `setTerminal` is an unconditional `storeFixedRootModule` upsert (`ModuleManager.java:1069-1075`) so both the null and replace paths work.
- `TerminalModule.start()` is `synchronized` (`:245`) — hook placement is race-free; `TerminalModule` already calls `ModuleManager.setScanner` (`:277`), so the ModuleManager dependency is established.
- `CoreBootstrapFailsafeModeTest` exists (`core/src/test/.../CoreBootstrapFailsafeModeTest.java`) — cited test precedent is real.
- BC re-check unchanged: `default buildDefaultPreset()` remains safe for all inventoried implementers.

## Remaining findings from round 2 — all resolved in rev 3 (see diff-check above)

### R1 — MEDIUM: ENGAGED is sticky-forever; the recovery edge is undocumented

§C line 36-37: once `KEEP_ALIVE_TERMINAL_ENGAGED` is set it can never clear, and `NORMAL_TERMINAL_SESSION_ESTABLISHED` can never be set afterward (the `start()` hook requires `!ENGAGED`). Consequence: if a keep-alive engagement is followed by a fully recovered bootstrap that reaches a normal `terminal.start()` (retry-style app, or L1/L2 failure suppressed then bootstrap completes), failsafe remains armed for the app's lifetime — i.e. failsafe degenerates to survivable after the first bootstrap failure. This may be intended ("a bootstrap failure already occurred — stay alive", line 37) but the plan never states the recovery scenario or asks the user to confirm it. **Correction:** either (a) state explicitly that ENGAGED is terminal-for-process and gets user sign-off at the gate, or (b) specify that a successful normal `terminal.start()` clears ENGAGED / sets NORMAL even when previously engaged. Option (a) is a one-line doc fix; do not leave it implicit.

### R2 — LOW: suppression should always re-ensure keep-alive, not only on the "no normal session" branch

§C line 37 gates keep-alive on the not-engaged branch ("AND keep-alive succeeds now"); the ENGAGED branch suppresses unconditionally. Edge: keep-alive terminal engaged and running, later stopped/crashed while the app keeps running (non-daemon thread death does not kill a server app) → next `shutdown(1)` sees ENGAGED → suppresses without re-ensuring → process alive but operator access silently gone. **Correction:** specify that EVERY suppressed `shutdown(status != 0)` invokes the single-flight `ensureNonDaemonTerminalAlive()` (idempotent no-op when already alive — helper path "session active → success no-op", line 44) and suppresses only on its success; this also subsumes R1-option-b partially and costs one line of spec.

### R3 — LOW: `TerminalModule.start()` has two success returns — hook must target the real-start path only; sticky flags need a test-reset story

- `start()` returns success twice: early "already running" (`TerminalModule.java:247-248`, data=false) and real start (`:290`). The NORMAL marker must be set only on the `:290` path — otherwise a redundant `start()` on an engaged keep-alive terminal could mark NORMAL. Specify "on the real-start success return only".
- The two sticky statics persist across tests in the same JVM (surefire reuse) — `ShutdownControllerModule.resetToDefault()` (`:51-67`) is the existing precedent. Specify a reset path (e.g. `ModuleManager` test-support reset or package-visible clear) and add cross-test pollution to step 2/3 tests; otherwise failsafe-gating tests will leak state into each other.

## Non-blocking notes

- `stopAndWait(timeout)` value still unnamed — suggest a constant (e.g. 5000 ms) in implementation; trivial.
- Keep-alive helper name `TerminalKeepAliveModule` in `core.lifecycle` is fine; it must be single-flight (plan says so) — implement via a private static lock or `synchronized` method, not via `SHUTDOWN_LOCK`.

## Verdict rationale

The contract is now implementable: BC-safe interface addition verified against all implementers, fallback insertion point and exclusion list verified against `ModuleBuilderControllerModule.java:419-456` and all 12 builders, shutdown ordering spec is race-complete, sticky markers close both round-1 holes, and step sizing remains minimal/reviewable. R1–R3 are specification fixes, not redesign — after planner incorporates them, no further critique round should be needed beyond a diff check.
