# Review — step 2 (keep-alive helper + sticky markers + CoreBootstrapModule refactor)

- Step: 2 — Keep-alive helper + markers
- Stage: implementation review, round 1
- Date: 2026-12-19
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` (diff + lines 165–172, 210–252): `KEEP_ALIVE_TERMINAL_ENGAGED` and `NORMAL_TERMINAL_SESSION_ESTABLISHED` are `private static volatile` one-way latches (setters ignore `false`, matching the `OUT_OF_MEMORY_DETECTED` precedent); both cleared in `resetForTests()`; getters `isKeepAliveTerminalEngaged()` / `isNormalTerminalSessionEstablished()`.
- `core/src/main/java/io/github/dp3510/core/terminal/TerminalModule.java` (diff + lines 41, 249–307, 336–380): `daemonThread` now `private volatile`; new `synchronized ensureNonDaemon()` rejects a live thread, is idempotent, flips the flag in place (no module replace — `COMMAND_REGISTRY`/`COMMAND_CONTROLLER` untouched); NORMAL marker hook placed after `terminalThread.start()` in the real-start path only, gated on `!ModuleManager.isKeepAliveTerminalEngaged()`; the "already running" early return (line 251–252) exits before the hook.
- `core/src/main/java/io/github/dp3510/core/lifecycle/TerminalKeepAliveModule.java` (new, 87 lines): `ensureNonDaemonTerminalAlive()` runs the entire check→stopAndWait→ensureNonDaemon→ENGAGED→start sequence inside `synchronized (KEEP_ALIVE_LOCK)`; null terminal → `ModuleManager.initTerminal(false)`; active session (`fetchTerminalEnabled()`) → success no-op without marking ENGAGED; inactive → `stopAndWait(5000)` → `ensureNonDaemon()` → `setKeepAliveTerminalEngaged(true)` BEFORE `start()`; start treated as engaged only on `success && data==true`; every failure path returns an error `ProcessingResult`; whole body try/catch → never throws.
- `core/src/main/java/io/github/dp3510/core/core/CoreBootstrapModule.java` (diff + lines 78–109): `tryFailsafeTerminalKeepAlive` keeps the null-guarded `environment.parseBoolean("MAIN_MODULE_FAILSAFE_MODE", false)` check, delegates to the helper, preserves the original failure `ProcessingResult` unchanged, keeps WARNING-level reporting (success text byte-identical, failure text adapted to "the terminal keep-alive failed" — justified, the helper now owns init-vs-upgrade distinction).
- `core/src/test/java/io/github/dp3510/core/lifecycle/TerminalKeepAliveModuleTest.java` (new, 324 lines, 6 tests): null-terminal init path (asserts non-daemon thread via `findThreadByName`, ENGAGED set, NORMAL unset), inactive-daemon in-place upgrade (asserts `assertSame` module instance + preserved `$`-command in registry), inactive-non-daemon path, active-session no-op (asserts no ENGAGED mark, NORMAL preserved), 8-thread single-flight test, `ensureNonDaemon` contract test (reject-while-alive / succeed-after-stop / idempotent). `@BeforeEach`/`@AfterEach` call `ModuleManager.resetForTests()` and `stopAndWait(5000)`; `PipedStreams` restores `System.in`.
- Commands run by reviewer: `mvn test -Dtest=TerminalKeepAliveModuleTest` in `core/core` → **Tests run: 6, Failures: 0, Errors: 0 — BUILD SUCCESS** (implementer's broader 27-test and full-suite evidence reused, not re-run).

## Findings by severity

No blocking findings.

## Checklist verification

1. **Marker semantics** — ENGAGED is set before `start()` on the single engaging path shared by null-init and inactive-upgrade; NORMAL is set only inside `start()`'s real-start path and only when `!ENGAGED`; the early return at `TerminalModule.java:251` precedes the hook; `resetForTests()` clears both (`ModuleManager.java:170–171`). Matches plan section C exactly.
2. **`ensureNonDaemon()`** — rejects live thread (`TerminalModule.java:367`), idempotent (`:370–371`), synchronized on the module monitor, in-place flip of a `volatile` field read by `start()` at `:291`. Command registry preserved (same instance — proven by test).
3. **Helper** — null→`initTerminal(false)`; active→no-op success without ENGAGED; inactive→`stopAndWait`→`ensureNonDaemon`→ENGAGED→`start()`. Whole sequence under `KEEP_ALIVE_LOCK` → single-flight correct. Holding the lock across `start()` is safe: `start()` is synchronized on the terminal monitor, only spawns the thread and returns; nothing on the spawned thread's synchronous path needs `KEEP_ALIVE_LOCK`, so no deadlock. Never throws (catch-all → `ProcessingResult.error(EXCEPTION)`).
4. **`stopAndWait(5000)`** — bounded, reasonable; all failure branches return error results which callers (bootstrap failsafe, later shutdown suppression) treat as "keep-alive failed → normal shutdown".
5. **CoreBootstrapModule delegation** — env-flag check and WARNING semantics preserved; original failure result returned unchanged; helper failure logged, never masks the bootstrap failure.
6. **Tests** — real assertions (thread daemon flag, `assertSame` instance, registry command survival, marker states, 8-way concurrency), thread cleanup in `@AfterEach`, `resetForTests()` both sides → no cross-test pollution.
7. **Style** — `ProcessingResult` discipline, section comments, parameter-per-line, kebab/PascalCase naming, `core.lifecycle` package consistent with `ShutdownControllerModule`.

## Non-blocking observations

- ENGAGED latches even if the subsequent `start()` fails (sticky by design per plan; step-3 gating additionally requires ensure success, so a failed engagement alone cannot suppress shutdown).
- `fetchTerminalEnabled()==true` with a just-died thread yields a no-op success without ENGAGED; self-corrects on the next suppressed-shutdown call since step 3 re-invokes the helper each time.
- An already-active session legitimately carries no ENGAGED mark: a real `start()` on a live session implies NORMAL was already latched (the only `terminalEnabled=true` path is `start()`), so failsafe gating stays correct. A session started while ENGAGED was already latched is by definition a keep-alive session.
- Implementer deviation (start `data=false` treated as failure) verified honest: after `stopAndWait` joined the thread, `data=false` is unreachable in practice; treating it as failure is the safe direction.
- Test class left untagged — runs in the default surefire suite, same precedent as `TerminalModuleTest`.

## Re-review required?

No. Step 2 is approved as landed.
