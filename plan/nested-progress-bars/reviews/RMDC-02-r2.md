# RMDC-02 review r2 — Catch-up backlog progress bar (post-fix re-review)

- reviewer: independent subagent (round 2)
- date: 2026-12-14
- prior verdict: CHANGES-REQUIRED (`reviews/RMDC-02.md`, findings B1/B2/B3)
- verdict: **APPROVED**
- build re-run by reviewer: `mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify` → BUILD SUCCESS, Tests run: 50, Failures: 0, Errors: 0

## Fix verification

### B1 — stranded bar on `clearPendingWork()` → FIXED

- New `CatchUpProgressSession.notePendingWorkCleared()` (`CatchUpProgressSession.java:77-94`) recomputes the pending total and runs the shared `completeSessionIfDrained` (`:147-166`), which requires `progress != null && pendingMinutes == 0 && inFlightMinutes == 0` before `complete()`. In-flight catch-up minutes correctly defer completion; their later `noteCatchUpMinuteFinished` re-runs the same drain check (`:109-111`).
- Wired at both clear sites: paused/disabled early-return in `FrameScheduler.processAsset` (`FrameScheduler.java:281`, right after `clearPendingWork()`/`setRuntimeState`) and `Processing.stopCollection` (`Processing.java:433`, after the per-target clear loop, via the `frameScheduler.noteCatchUpWorkCleared()` delegate at `FrameScheduler.java:93-95`). `frameScheduler` is a `final` field constructed in the `Processing` constructor (`Processing.java:52,81`) — non-null at `:433`.
- Dispatch coverage confirmed: a paused asset with pending work still passes `hasActionableWork` (`FrameScheduler.java:236-238`) → dispatched → early-return path fires the notification. `stopCollection` notifies once after clearing all targets — sufficient since the drain check is global.
- `stopped` guard (`:79-80`) correctly skips the check after scheduler shutdown.

### B2 — post-`shutdown()` session leak → FIXED

- `stopped` latch added (`:27,39`), set in `shutdown()` (`:128`), checked in `noteCatchUpMinuteReserved()` (`:60-61`), `ensureSessionStarted()` (`:170`), and `notePendingWorkCleared()` (`:79-80`). A catch-up worker reaching the pending branch after `shutdownNow()` can no longer open a session; `noteCatchUpMinuteFinished` early-returns on `progress == null` (`:106-107`) with the `inFlightMinutes > 0` decrement guard preventing underflow.
- `FrameScheduler.start()` calls `catchUpProgress.resume()` (`FrameScheduler.java:128`) after the `active` early-return — correct placement: `stopped` is only true after `stop()` (which sets `active=false`), so resume always accompanies a real restart. `resume()` intentionally does not clear `sessionDisabled` — a latched degrade stays degraded for the session object's life; acceptable.
- Serialization verified: all session entry points are `synchronized`; reserve-vs-shutdown ordering is decided under the session monitor — reserve-before-shutdown increments `inFlight` then gets interrupted-completed by `shutdown()`; reserve-after-shutdown is skipped. No interleaving leaks a session.

### B3 — poll→noteStart limbo → FIXED (acceptable residual)

- Reservation moved to immediately after successful `pollPendingMinute()` and before `tryStartMinute` (`FrameScheduler.java:327-335`): `noteCatchUpMinuteReserved()` → `tryStartMinute` → `processMinute` → `noteCatchUpMinuteFinished(succeeded)`; the `tryStartMinute`-failure path requeues then calls `noteCatchUpMinuteFinished(false)` (`:331-334`), keeping reserve/finish balanced (requeued minute stays pending → drain check unaffected).
- Renamed `noteCatchUpMinuteStarted`→`noteCatchUpMinuteReserved` is accurate: it now marks the whole poll→process window as in-flight, closing the window where a minute was neither pending nor counted.
- `processMinute` itself catches all exceptions and returns boolean — no escape path between reserve and finish except a throw from `tryStartMinute`/`requeuePendingMinuteFirst` (trivial synchronized setters, cannot realistically throw). No try/finally used, but the pairing is safe in practice.
- Residual acknowledged by implementer: a nanosecond-scale gap remains between `pollPendingMinute()` returning and the reserve call (adjacent statements, no blocking call between). Fully atomic poll+reserve would require changes inside `AssetRuntimeState`; judged disproportionate. Accepted — probability is effectively nil and the worst case is a cosmetic duplicate-bar flicker identical to round-1 severity, now astronomically rarer.

## Regression check

- Realtime path (`catchup=false`, `:341`) untouched — still unbarred, `processMinute` return ignored.
- `processMinute`→`boolean` semantics unchanged from round 1 (`false` on all requeue/exception paths `:403,436,454`; `true` on success/unrecoverable-gap `:405,443`).
- `completeSessionIfDrained` failure path (`:159-162`) nulls `progress` before `complete()`; on `complete()` failure the core session could linger — same near-impossible already-final edge noted in r1, unchanged.
- `notePendingWorkCleared` on assets that never had catch-up work is a harmless global drain re-check + possible percent refresh.
- Style: still DP-3510 compliant (`ProcessingResult` returns, try/catch, section comments, synchronized session).
- `git status`: `FrameScheduler.java` + `Processing.java` modified, `CatchUpProgressSession.java` untracked — matches report. Report's round-2 section accurately describes the diff.

## Non-blocking observations (carry-over, advisory)

- Still no unit tests for `CatchUpProgressSession` lifecycle (reserve/finish/clear/shutdown matrix would pin these races). No RMDC test step exists in the plan.
- Manual `$ force-catch-up` smoke run outstanding — carry to ecosystem verification.
- `refreshPercent` ignores `updatePercent` result; failure still logs. Fine.

## Summary

All three round-1 findings are genuinely closed by minimal, well-placed changes; reserve/finish accounting is balanced on every path including `tryStartMinute` failure; the `stopped`/`resume` latch pair correctly handles shutdown and restart; the acknowledged poll→reserve residual is negligible. Build green (50/50). **APPROVED.**
