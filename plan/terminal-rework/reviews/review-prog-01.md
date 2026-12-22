# Review — prog-01 (implementation, round 1)

- Step: prog-01 — Shared blink clock + session rewiring
- Stage: implementation
- Date: 2026-12-22
- Reviewer: reviewer subagent (independent; implementer report NOT treated as proof)
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressBlinkClockModule.java` (NEW, 256 lines) — read in full.
- `core/src/main/java/io/github/dp3510/core/tools/progress/TerminalProgressModule.java` — read in full (1044 lines) + `git diff` vs HEAD (all 10 hunks inspected).
- `git show HEAD:.../TerminalProgressModule.java` — old blink driver (`startBlinkDriver`/`driveBlinkLoop`/`resolveBlinkPeriodMillis`, `frontierCellFilled`, `blinkDriverStarted`, `BLINK_PERIOD_MILLIS`) used as the semantic baseline.
- `git diff` on `ProgressModule.java`, `ProgressModuleBuilder.java`, `TerminalProgressLineBuilderModule.java` — confirmed these are prog-02's width-default changes (80→240, 120→360), NOT prog-01 scope; prog-01 touched only its two declared files.
- `grep -rn "terminal-progress-blink" core/src/main/java/` — only the new `"terminal-progress-blink-clock"` ticker name remains; no `terminal-progress-blink-<id>` producers.
- `grep` for `renderInitial`/`deactivateLiveFrameSafely` callers — `TerminalProgressControllerModule.java:379` is the sole `renderInitial()` caller; sessions are only created at `TerminalProgressControllerModule.java:364`.
- `grep` of `core/src/test/` — `TerminalProgressNestingTest.java:734+` still asserts per-session blink threads; explicitly owned by prog-03 (test rewrite step), not a prog-01 defect.
- Verification produced by reviewer: `javac -nowarn -d /tmp/prog01-classes -cp <all ~/.m2 jars> -sourcepath src/main/java` on both files → **clean, exit 0**.
- `mvn -q compile` on the module → fails ONLY on unrelated contract-01 mid-rework breakage (built-in commands not yet migrated to `processing(TerminalCommandInvocation)`); expected per ruling C3-B2 — consolidated gate is test-05. No errors reference the progress package.

## Acceptance criteria check (progress-bar-fix.md §4 prog-01)

1. **No `terminal-progress-blink-<id>` threads remain** — PASS (inspection). Only `"terminal-progress-blink-clock"` daemon exists (`BlinkClockModule.java:117`). Per-session `startBlinkDriver`/`driveBlinkLoop`/thread-name code deleted from `TerminalProgressModule`.
2. **Two concurrent sessions flip frontier cells in the SAME tick** — PASS by construction (inspection). Single volatile `phase` (`BlinkClockModule.java:48`) flipped once per tick (`:194`) before snapshot dispatch; every session's `buildFooterLine` samples `shared().fetchPhase()` (`TerminalProgressModule.java:535`). Deterministic shared-phase test is prog-03's deliverable.
3. **Blink period still honors `TERMINAL_PROGRESS_BLINK_PERIOD_MS`** — PASS. `resolveBlinkPeriodMillis()` moved verbatim into the clock (`BlinkClockModule.java:150-162`): lazy `ModuleManager.getModule(ProgressModule.class)` lookup, `> 0` guard, `BLINK_PERIOD_MILLIS = 500` fallback. Now resolved per tick (spec §2.1 requires per-tick resolution so env/module changes are honored without restart — an improvement over the old resolve-once-per-session).
4. **Final frames pin `#`; dead sessions unsubscribed (no leak)** — PASS. `finalFrame || fetchPhase()` short-circuits before the phase read (`TerminalProgressModule.java:535`). Unsubscribe on every completion path: `completeWithMode` (`:480`) covers complete/completeInterrupted/completeFailed; `deactivateLiveFrameSafely` finally-block (`:952`) covers the no-line fallback; per-tick `isBlinkSubscriberAlive()` reaping (`BlinkClockModule.java:215-221`, `TerminalProgressModule.java:580-593`) is the backstop for exception/abandoned paths.

## Race-freedom verification (protocol §3)

- **Single volatile writer**: `phase` written only by the ticker thread (`:194`); read by arbitrary frame-build threads via `fetchPhase()`. Race-free by construction.
- **No callbacks under monitor**: subscriber dispatch uses an `ArrayList` snapshot taken under `SUBSCRIBER_LOCK` (`:200-206`), then iterates lock-free (`:211-230`). Subscriber callbacks (`onBlinkTick` → `renderAcceptedState` → `RENDER_LOCK`) can never deadlock on the clock monitor.
- **Subscribe/unsubscribe races**: both under `SUBSCRIBER_LOCK`; lazy ticker start guarded by `tickerStarted` + `tickerEpoch` (`:103-121`). Ticker exits on empty map (`:178-181`) or stale epoch (`:172-173`, `:202-203`); `finally` resets `tickerStarted` only when `tickerEpoch == epochSnapshot` (`:250-253`) — a concurrent restart cannot be clobbered. Verified all interleavings (subscribe-before/during/after ticker exit check) are safe.
- **Unsubscribe/resubscribe within one tick**: value-conditional `SUBSCRIBERS.remove(key, value)` (`:238-239`) drops only the exact dead instance — a re-subscribed session id keeps its new subscriber.
- **Broken subscriber isolation**: per-subscriber `catch (Throwable)` removes the offender without killing the shared ticker (`:223-229`); outer `catch (Throwable)` + `finally` guarantee `tickerStarted` is never stuck true on unexpected exit.

## Blink semantics preserved (vs HEAD baseline)

- Skip-when-busy: `renderOperationActive || pendingFooterLine != null` under `RENDER_LOCK` (`TerminalProgressModule.java:563-566`) — identical to old `driveBlinkLoop`.
- Skip-when-no-frontier: `hasFrontierCell` (`:569`, helper unchanged at `:604-620`).
- Skip-when-final/dead-renderer: `currentState.isFinal()` / `!RENDERER.isLive()` (`:555-559`) — checked before the lock, same as old order.
- Documented semantic delta (implementer-noted, spec-intended): the shared phase flips every tick even when a session's render is skipped; previously the flip was skipped with the render. Uniform global phase is the feature; next frame picks up current phase. No visual regression.
- `onBlinkTick`'s `frontierCellFilled` parameter is intentionally unused — phase is read lazily inside `buildFooterLine` via `fetchPhase()`; documented in the method comment (`:545-547`).

## Public API / NON-BREAKING check

- `TerminalProgressModule` remains `public`, same package, same public/protected surface; constructor and all `LxProgressSessionInt`/`LxProgressContextualCompletionInt` methods unchanged. Added interface `TerminalProgressBlinkClockModule.BlinkSubscriber` is package-private (nested in a package-private class) — adding an interface is binary-compatible; no public signature changed.
- New class is `final` package-private — zero new public API surface, matching spec §2.1.

## DP-3510 style conformance

UPPER_SNAKE private fields, section comments (`// VARIABLES`, `// IMPL`, `// TOOLS`), `ProcessingResult`/`LogStatus` at every boundary, exceptions converted at method edges (never escaping), daemon thread, idempotent unsubscribe — all conform.

## Findings

Blocking: none.

Non-blocking observations:

1. `subscribe()` sets `tickerStarted = true` before `Thread.start()`; if `start()` threw (practically only `OutOfMemoryError`, an `Error` not caught by `catch (Exception)`), the clock would never start. Identical fragility existed in old `startBlinkDriver`; negligible.
2. `onBlinkTick(boolean frontierCellFilled)` ignores its parameter — mandated by the spec'd subscriber contract; harmless.
3. `deadSessionIds`/`deadSubscribers` parallel lists could be a small holder type; readable as-is, no change required.
4. Stale tests asserting per-session blink threads (`TerminalProgressNestingTest.java:39,134-143,734+`) will fail until prog-03 rewrites them — tracked, not a defect of this step.

## Verification evidence produced by this reviewer

- `javac` clean compile of both prog-01 files (exit 0) — independent of implementer's claim.
- `mvn compile` failure triaged to unrelated contract-01 breakage (expected mid-rework state).
- Full-file + diff inspection of both touched files; caller/callee grep across `core/src/main` and `core/src/test`.

## Re-review requirement

None — no changes requested. prog-03 (tests) may still surface issues; that is a separate step's gate.
