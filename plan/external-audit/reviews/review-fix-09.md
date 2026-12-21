# Review — fix-09 (round 1)

- Step: fix-09 — Move `ProcessingResult` construction out of `COMMAND_LOCK`
- Stage: implementation review
- Review round: r1
- Date: 2026-12-15
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## Evidence inspected

- `plan/external-audit/sections/01-defect-fixes.md` — fix-09 schema + acceptance (lines 147-160).
- `plan/external-audit/research/concurrency-contracts-time.md` — claim S2 (`TerminalCommandControllerModule.startCommand` constructed `ProcessingResult.error` inside `synchronized (COMMAND_LOCK)`; COMMAND_LOCK→OUTPUT_LOCK ordering latent).
- `plan/external-audit/STATUS.md` — step table, deviation log (fix-08 + fix-09 entries), verification evidence log.
- `git diff core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandControllerModule.java` — the uncommitted combined fix-08+fix-09 diff; reviewer hunks `startCommand` (~:99-148) and `interruptActiveCommand` (~:155-193).
- `git show HEAD:...TerminalCommandControllerModule.java` — pre-edit baseline for byte-identical message/ordering comparison.
- Full current file read (282 lines) — every `synchronized (COMMAND_LOCK)` region audited: `:49-51` (boolean return), `:56-58` (field return), `:106-143` (startCommand), `:166-174` (interruptActiveCommand), `:219-221` (waitForActiveCommand assignment), `:257-265` (executeCommand finally cleanup).
- `grep -n "ProcessingResult\|synchronized"` on the file — cross-checked against manual region inspection.
- `CommandInputStreamModule.clear()` (`:149-160`) and `ModuleManager.setScanner` (`ModuleManager.java:425-429`) — callee-side construction check (see non-blocking observation N1).
- Reviewer-run command: `mvn -B -ntp -f core/pom.xml test -Dtest='TerminalCommandControllerModuleTest,TerminalModuleTest'` from repo root → **Tests run: 21, Failures: 0, Errors: 0** (TerminalCommandControllerModuleTest 7/0/0 incl. fix-08's new Error-survival test; TerminalModuleTest 14/0/0), BUILD SUCCESS. Evidence produced by this reviewer, not reused.

## Acceptance criteria check

1. **Deferred outcome inside lock, `ProcessingResult` after release** — PASS. `startCommand` computes `commandStartDenied` + `conflictingCommandName` inside `synchronized (COMMAND_LOCK)` (`:106-143`); the identical deny `ProcessingResult.error` is constructed at `:145-146` after monitor release, before the `:148` success result. Thread creation, `COMMAND_INPUT_STREAM.clear()`, `ModuleManager.setScanner`, active-command mutations, and `commandThread.start()` all remain inside the lock per spec; the `RuntimeException` rollback (`:133-141`) is unchanged inside the lock with rethrow to the outer `catch (Exception)`.
2. **Grep verification** — PASS. Manual inspection of every `synchronized (COMMAND_LOCK)` region plus the grep listing shows zero `ProcessingResult` construction expressions inside any monitor region in this file.
3. **Byte-identical results / unchanged semantics** — PASS. Deny message interpolates `commandName` + `conflictingCommandName`, where `conflictingCommandName = activeInputCommandName` captured inside the lock — identical string to the old in-lock `activeInputCommandName` read (still inside the monitor at capture time). Ordering preserved: deny check → thread build → scanner/active mutation → `start()` → rollback-on-RuntimeException → success result. `interruptActiveCommand` produces the identical WARNING message (`:176-177`) and identical post-lock interrupt/hook/success flow.
4. **interruptActiveCommand extension justified** — PASS. Pre-edit HEAD shows `return ProcessingResult.error(...)` at old `:152` inside `synchronized (COMMAND_LOCK)` — the same T-0002 defect class in the same file. The step goal ("No `ProcessingResult` is constructed while holding `COMMAND_LOCK`") and its grep verification require fixing it; deviation is logged in STATUS.md and is minimal (flag + post-release result, same pattern).
5. **No new race** — PASS. All state read inside the lock (`activeInputCommandName`, `activeInputCommandThread`, `activeInputCommand`) is captured into locals before release; nothing reads shared fields after the monitor exits. `conflictingCommandName`/`noActiveCommand` are plain locals. `hasActiveInputCommand()` re-acquires `COMMAND_LOCK` reentrantly inside the block — pre-existing, unchanged, safe (Java monitors are reentrant).
6. **fix-08 coexistence** — PASS. fix-08's hunks (`TerminalModule` loop catch, `executeCommand` `Exception`→`Throwable` at `:249-253`) are disjoint from fix-09's; the `executeCommand` `finally` lock region (`:257-265`) contains no `ProcessingResult` construction. Combined tree compiles and the targeted suite is green.
7. **DP-3510 style** — PASS. Deferred-flag pattern matches the fix-06/GcControllerModule precedent cited by the implementer; lowercase `//` comments, `else` on new line, brace-less single-statement `if` with body on next line (`:145`, `:176`), result variables/messages unchanged.

## Non-blocking observations

- **N1 (residual, out of scope):** `ModuleManager.setScanner` unconditionally constructs `ProcessingResult.success` (`ModuleManager.java:429`) and `COMMAND_INPUT_STREAM.clear()` can construct `ProcessingResult.error` on its exception path (`CommandInputStreamModule.java:158`) — both invoked *inside* `COMMAND_LOCK` at `:122-123` and `:264`. So a `ProcessingResult` can still be constructed while the monitor is held, one frame deeper. This is pre-existing, mandated by the acceptance text ("scanner/active-command mutations stay inside the lock"), and is a systemic `ModuleManager` setter pattern — not a fix-09 defect. Worth a future hardening note if the audit revisits lock discipline; do not hold this step.
- **N2:** No new regression test was added; the step acceptance specifies inspection + existing-test green only, so this is conformant. The deferred paths are covered indirectly by `TerminalCommandControllerModuleTest` (7 tests incl. start/interrupt flows).

## Re-review requirement

None — verdict APPROVED at round 1.
