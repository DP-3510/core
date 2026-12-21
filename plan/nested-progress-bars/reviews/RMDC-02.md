# RMDC-02 review — Catch-up backlog progress bar

- reviewer: independent subagent
- date: 2026-12-14
- verdict: **CHANGES-REQUIRED**
- build re-run by reviewer: `mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify` → BUILD SUCCESS, Tests run: 50, Failures: 0, Errors: 0 (matches implementer claim)

## What was verified

- `git status`/`git diff`: only `FrameScheduler.java` modified (+16/-5) and new untracked `CatchUpProgressSession.java` (182 lines). Report's claim that `Processing.java`, `ForceCatchUpCommand.java`, `MarketDataProcessing.java`, `PersistenceHandler.java` are unchanged is accurate.
- `processMinute` signature change `void`→`boolean`: only two call sites exist (`FrameScheduler.java:324` catch-up, `:334` realtime); both handled correctly — realtime return ignored, catch-up feeds `noteCatchUpMinuteFinished`. Return semantics preserved: `false` on every requeue/exception path (`:381`, `:414`, `:431`), `true` on success and the unrecoverable-gap path (`:383`, `:421`). No other callers exist.
- Percent-mode deviation vs RMDC-01 "totalSteps = pending minutes": **justified and arguably superior.** Verified in core source that `TerminalProgress.TOTAL_STEPS` is final and `LxTerminalProgressInt` exposes no total-mutation API; `updatePercent` (`TerminalProgress.java:151`) accepts any 0–100 with no monotonic enforcement, so queue refills regressing percent are safe. `CatchUpProgressSession.refreshPercent` math (`completed / (completed + pending + inFlight)`, cap 99, guard `total <= 0`) is correct — no division-by-zero, no >100, no negatives. Trade-off: loses "N minutes remaining" text; percent is honest backlog progress. Acceptable.
- Thread-safety of session state: all entry points `synchronized`; lazy start is race-safe (second worker joins the live session); `sessionDisabled` latch + `shutdown()` re-arm on `FrameScheduler.stop()` (`FrameScheduler.java:166`) verified; `RuntimeState.snapshotAssets()`/`AssetRuntimeState.getPendingMinuteCount()` are synchronized.
- Nesting: `startProgress` attaches implicitly to the innermost live session per CORE-06; `hasActiveProgress` is not used in this repo and is not needed. Realtime path (`catchup=false`, `frameExecutor`) never touches the session — matches the recorded unbarred-realtime decision.
- DP-3510 style: `ProcessingResult<T>` returns, try/catch everywhere, `// VARIABLES`/`// WRITE`/`// TOOLS` sections, one-param-per-line signatures, English log messages. Compliant.

## Blocking findings

### B1 — Live bar can be stranded forever by `clearPendingWork()` paths (no completion trigger)

`CatchUpProgressSession` completes only inside `noteCatchUpMinuteFinished`. Two code paths wipe pending work without notifying the session:

- `FrameScheduler.java:273-277` — paused/disabled asset early-return calls `assetState.clearPendingWork()`.
- `Processing.java:429-431` — `stopCollection` sets `PAUSED` + calls `clearPendingWork()` directly.

`AssetRuntimeState.clearPendingWork()` (`AssetRuntimeState.java:648-651`) clears `pendingMinuteQueue` and `processingMinuteOpenTimeMicroseconds` with no hook. If the operator pauses/stops the last asset(s) holding catch-up backlog while a session bar is live and no minute is in flight, `pendingMinutes == 0 && inFlightMinutes == 0` becomes true but `noteCatchUpMinuteFinished` is never invoked again → the bar sits at e.g. 60% **indefinitely** (self-heals only on the next catch-up minute or scheduler `stop()`). This is a user-visible incorrect terminal state in a long-running daemon. Fix: expose a `noteCatchUpWorkCleared()`/recheck entry point on the session and call it from both clear paths (or have `clearPendingWork` callers notify via the scheduler).

### B2 — Post-`shutdown()` session creation leaks a live bar

`FrameScheduler.stop()` (`:154-170`) calls `catchUpExecutor.shutdownNow()` then `catchUpProgress.shutdown()`. `shutdownNow()` interrupts but does **not** kill already-submitted tasks; `processAsset` never checks `active`/interruption and can still reach the pending-minute branch (`:319-326`) *after* `catchUpProgress.shutdown()` has run. `CatchUpProgressSession` has no stopped-latch: `shutdown()` resets `sessionDisabled=false` and nulls `progress`, so a late `noteCatchUpMinuteStarted()` calls `ensureSessionStarted()` → creates a **new** `TerminalProgress` session that nothing will ever complete (scheduler is stopped, no more dispatches, `inFlight` may drain to a state where `noteCatchUpMinuteFinished` completes it only if pending hits 0 — but new enqueues at `:310-317` can keep it alive). Result: leaked live progress row in the terminal until app exit. Fix: add a `shutdown`/`stopped` flag in the session set by `shutdown()` and checked in `ensureSessionStarted()` (cleared on scheduler `start()` if re-arm is intended), or guard `noteCatchUpMinuteStarted` on `FrameScheduler.active`.

### B3 — Premature-completion race: polled minute is in limbo between `pollPendingMinute` and `noteCatchUpMinuteStarted`

Sequence per worker (`FrameScheduler.java:320-325`): `pollPendingMinute()` removes the minute from `pendingMinuteQueue` → `tryStartMinute` → `noteCatchUpMinuteStarted()` increments `inFlightMinutes`. Between the poll and the increment, the minute is counted nowhere: not pending, not in-flight, and `getPendingMinuteCount()` does not see `processingMinuteOpenTimeMicroseconds`. With the default `catch_up_worker_threads=2` (`TimingConfigurations.java:39`), worker A's `noteCatchUpMinuteFinished` can observe `pending==0 && inFlight==0` while worker B holds a just-polled minute → A calls `complete()` (renders a false final 100%), then B's `noteCatchUpMinuteStarted` sees `progress==null` and opens a **second** session. Cosmetic but real: bar flicker/duplicate session and a percent restart. Same class of gap exists between `finishMinute`+`requeuePendingMinuteFirst` in the orphan path (`:284-288`) — tiny, but the poll→noteStart window is wider. Fix options: count `processingMinuteOpenTimeMicroseconds >= 0` catch-up minutes in the drain check, or move the in-flight mark to cover the poll (e.g. increment before `pollPendingMinute` and decrement on the requeue/skip paths).

## Non-blocking observations

- No unit tests were added for `CatchUpProgressSession` (grep over `src/test` finds none). The lifecycle races above are exactly what a small fake-controller test would pin down. No RMDC test step exists in the plan, so this is advisory.
- `refreshPercent` ignores the `updatePercent` result (`CatchUpProgressSession.java:161`); failure still logs via `ProcessingResult` construction, acceptable.
- `noteCatchUpMinuteFinished` drops the `progress` handle before calling `complete()` (`:77-84`); if `complete()` fails the core session could linger non-final. `complete()` only fails when already final, so near-impossible — noted for completeness.
- `sessionDisabled` latches for the scheduler lifetime after one transient `startProgress` failure; re-arms only on `stop()`. Reasonable degrade, documented in report.
- Manual `$ force-catch-up` smoke run still outstanding (requires live remote config) — carry to ecosystem verification.

## Summary

Core mechanics are correct and the percent-mode deviation is well-reasoned, but three daemon-lifecycle defects (stranded bar on pending-work clears, post-shutdown session leak, poll→noteStart completion race) can leave the terminal with an incorrect or leaked progress bar. All are small, localized fixes in `CatchUpProgressSession`/`FrameScheduler`/`Processing`. Re-review after fixes; no re-architecture needed.
