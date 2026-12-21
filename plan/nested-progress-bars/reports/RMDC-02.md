# RMDC-02 — Catch-up backlog progress bar

- repo: /home/main/Projects/Repositories/own/apps/runtime-market-data-collector
- status: IMPLEMENTED, `mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify` → BUILD SUCCESS (Tests run: 50, Failures: 0, Errors: 0)
- date: 2026-12-14

## What was implemented

One session-scoped catch-up progress bar owned by the scheduler layer, per the
RMDC-01 Option-A decision. The bar is created lazily on the first catch-up
minute dispatch inside `FrameScheduler.processAsset` — not by
`ForceCatchUpCommand` — because `forceCatchUp` only enqueues minutes and the
work runs asynchronously on `catchUpExecutor`/`frameExecutor` workers.

### New file

`runtime-market-data-collector/src/main/java/io/github/dp3510/runtime_market_data_collector/processing/CatchUpProgressSession.java`

- Thread-safe (`synchronized` methods) session object holding the
  `LxTerminalProgressInt` handle, resolved lazily from
  `ModuleManager.getTerminalProgressController()` on first catch-up minute.
- `noteCatchUpMinuteStarted()` — ensures the bar session exists (implicit
  nesting under any live session via the CORE-06 controller), increments the
  in-flight counter. Guarded against double-start: the bar is only created
  while `progress == null`; a second concurrent worker joins the same session.
- `noteCatchUpMinuteFinished(boolean succeeded)` — decrements in-flight,
  counts only *successful* minutes, recomputes percent, and completes the bar
  when every asset's `pendingMinuteQueue` drains AND no catch-up minute is
  in flight. Failed minutes requeue into the pending set, so the bar stays
  alive until they succeed or the scheduler stops.
- `shutdown()` — called from `FrameScheduler.stop()`; finalizes a live bar
  via `completeInterrupted()` and re-arms the session so a later scheduler
  restart can open a fresh bar.
- Degrade path: if the controller is unavailable or `startProgress` fails,
  `sessionDisabled` latches and catch-up proceeds unbarred (one WARNING/ERROR
  log, no per-minute spam beyond a single INFO line).

### Changed files

`processing/FrameScheduler.java`

- New field `catchUpProgress` (`CatchUpProgressSession`), constructed with
  `runtimeState` in the constructor.
- Catch-up dispatch site (`processAsset`, pending-minute branch ~:322-328):
  wraps `processMinute(..., catchup=true, ...)` with
  `noteCatchUpMinuteStarted()` / `noteCatchUpMinuteFinished(minuteSucceeded)`.
- `processMinute` signature changed `void` → `boolean`; returns `true` only
  when the minute finished without requeue (success path and the
  unrecoverable-gap path), `false` on every retry/requeue/exception path.
- `stop()` calls `catchUpProgress.shutdown()` and logs on failure.

`processing/Processing.java`, `commands/collection/ForceCatchUpCommand.java`,
`processing/handlers/{MarketDataProcessing,PersistenceHandler}.java` —
**unchanged** (see deviations).

## Deviations from the RMDC-01 assessment record

1. **PERCENT-mode bar instead of STEPS/`totalSteps`.** The installed core
   `1.5.1-beta-01-SNAPSHOT` has no API to mutate `totalSteps` after
   `startStepProgress` (`TerminalProgress.TOTAL_STEPS` is `final`; verified in
   core source and via `javap` on the installed jar — `LxTerminalProgressInt`
   exposes only `updatePercent`/`updateSteps`/`advanceStep(s)`/
   `advanceSkippedSteps`, all bounded by the immutable total). The "workers
   bump totalSteps as the queue refills" mechanic is therefore not
   implementable. Instead the bar uses `startProgress` (PERCENT mode) and
   recomputes `percent = completedMinutes / (completedMinutes + pendingQueued + inFlight)`
   on every finished minute — which handles queue refill past any cap
   naturally and never shows a false 100% (capped at 99 while live;
   `complete()` renders the final 100%).
2. **Per-minute granularity, not per-frame/trade-batch.** RMDC-01's refined
   decision is one bar advanced once per finished catch-up minute; the
   consumer-rewiring draft's "advance per frame/trade batch" was superseded.
   `MarketDataProcessing`/`PersistenceHandler` needed no changes.
3. **Bar covers all catch-up, not only `$ force-catch-up`.** Because the
   session starts lazily on the first `catchup=true` minute dispatch, it also
   bars organic backlog recovery (asset falling behind → `catchUpExecutor`),
   which is the same user-visible "catch-up" work. The realtime live-minute
   path (`catchup=false`, `frameExecutor`) never touches the session and stays
   unbarred, per the recorded decision.

## Verification

- `mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify` →
  BUILD SUCCESS; Tests run: 50, Failures: 0, Errors: 0 (incl. existing
  `FrameSchedulerSubmissionGatingTest`, `RestartCatchUpAndDegradedModeTest`,
  `FramePipelineOrderingTest`).
- Manual `$ force-catch-up` run not performed (requires live remote
  configuration/report); recommend a smoke run during ecosystem verification.

## Notes for reviewer

- `CatchUpProgressSession` uses an inline `// TOOLS` section for private
  helpers; public entry points are `noteCatchUpMinuteStarted`,
  `noteCatchUpMinuteFinished`, `shutdown`.
- `noteCatchUpMinuteFinished` completion check scans
  `runtimeState.snapshotAssets()` pending counts — O(assets) per finished
  minute, negligible vs. per-minute REST work.
- A minute that fails and requeues keeps `pendingMinutes > 0`, so premature
  completion cannot trigger while retries are pending; `nextRetryAt` backoff
  simply leaves the bar live.

## Round 2 fixes (review RMDC-02.md, CHANGES-REQUIRED → addressed)

- **B1 — stranded bar on `clearPendingWork()`**: new session entry point
  `CatchUpProgressSession.notePendingWorkCleared()`
  (`CatchUpProgressSession.java`, WRITE section) recomputes the pending total
  and runs the shared drain check, completing the bar when queues are empty.
  Wired at both clear sites: the paused/disabled early-return in
  `FrameScheduler.processAsset` (`FrameScheduler.java:~279`) and
  `Processing.stopCollection` (`Processing.java:~433`) via the new
  `FrameScheduler.noteCatchUpWorkCleared()` delegate (`FrameScheduler.java:~92`).
  In-flight minutes still defer completion; their `noteCatchUpMinuteFinished`
  re-checks the drain condition afterwards.
- **B2 — post-`shutdown()` session leak**: added `stopped` latch to
  `CatchUpProgressSession` (set in `shutdown()`, checked in
  `noteCatchUpMinuteReserved()`/`ensureSessionStarted()`/`notePendingWorkCleared()`),
  so late catch-up workers after `shutdownNow()` cannot open a new bar.
  `FrameScheduler.start()` calls `catchUpProgress.resume()` to clear the latch
  for a legitimate scheduler restart.
- **B3 — poll→noteStart limbo**: renamed `noteCatchUpMinuteStarted()` to
  `noteCatchUpMinuteReserved()` and moved the call to immediately after a
  successful `pollPendingMinute()` (before `tryStartMinute`), so a polled
  minute is counted as in-flight for the whole processing window. The
  `tryStartMinute`-failure path now calls `noteCatchUpMinuteFinished(false)`
  after requeueing, keeping counters balanced. Completion logic was extracted
  into `completeSessionIfDrained(pendingMinutes)` shared by the finished and
  cleared paths. Residual: a nanosecond-scale window remains between
  `pollPendingMinute()` returning and the reserve call (no blocking call
  between them); fully closing it would require an atomic poll+reserve inside
  `AssetRuntimeState`, judged disproportionate.

Re-verified: `mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify`
→ BUILD SUCCESS, Tests run: 50, Failures: 0, Errors: 0.
