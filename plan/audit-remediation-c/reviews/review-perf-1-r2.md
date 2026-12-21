# Review — perf-1 (round 2, focused re-review of B1)

- Step: `perf-1` — Perf coordinator/builder/GC fixes (F32, F34, F35)
- Stage: implementation review — focused re-review of blocker B1 only (production code unchanged since round 1 verdict)
- Review round: 2
- Date: 2026-12-18
- Reviewer: independent reviewer agent (did not implement)

## Verdict: APPROVED

The round-1 blocker B1 is resolved: `testConcurrentStartCallsStartEachEngineExactlyOnce` is a genuinely concurrent test that proves overlap via latch gates, asserts exactly-once engine start for every enabled engine, and would fail under removal or weakening of the `STARTED_ENGINES` reservation. Reviewer-run suite is green. Round-1 non-blocking observations O1–O6 stand unchanged; O1 remains owned by perf-2 as recorded.

## Evidence inspected

- `core/src/test/java/io/github/dp3510/core/modules/perf/PerfCoordinatorModuleTest.java` — full read of the new test (lines 500–572), `FakeEngine` gate seam (lines 91–122), and registration helpers.
- `core/src/main/java/io/github/dp3510/core/modules/perf/PerfCoordinatorModule.java` — full read; reservation logic at lines 111–137 (`STARTED_ENGINES.contains` check at 118, `STARTED_ENGINES.add` at 134), unlocked engine-start loop at 147–168, failure release at 162–164.
- Reviewer-run verification: `mvn -B -ntp -f core/pom.xml test -Dtest='PerfCoordinatorModuleTest' -DfailIfNoTests=false` → **BUILD SUCCESS, Tests run: 13, Failures: 0, Errors: 0** (was 12 in round 1; +1 is the new test).
- Mutation analysis by reasoning (production code NOT modified):

## B1 resolution analysis

### Genuinely concurrent — PASS

- Real threads: `Executors.newFixedThreadPool(2)` submits two independent `Callable`s invoking `coordinator.start()` (lines 522–537). No same-thread sequencing.
- Overlap proven, not assumed: the metrics fake's `start()` is gated — `START_ENTERED` latch fires when the SPI call is entered, `START_GATE` blocks until the test releases it (FakeEngine lines 101–115). The test awaits `startEntered` (30 s bound) before inspecting futures, so the reservation winner is provably inside the unlocked engine-start section with `LIFECYCLE_LOCK` already released.
- Loser-finished-while-winner-blocked is asserted: the poll loop (546–549) plus the XOR assertion `firstFinished != secondStart.isDone()` (552) fails unless exactly one future completed while the other remained blocked inside the gated call. This is the decisive proof that the second `start()` ran concurrently, observed the reservations, skipped the entire engine loop, and returned — rather than the two calls merely running sequentially.
- Both `ProcessingResult`s are asserted successful (554–555, 559–560), so the skip path returns success as designed.

### Exactly-once per engine — PASS

- `countEvents("start:metrics"/"start:memory"/"start:gc") == 1` for each enabled engine (567–569). Adaptive is disabled by default config and intentionally not registered, matching the enabled set.

### Would fail if reservation logic removed — PASS (reasoned mutation check)

- Mutation A — delete `STARTED_ENGINES.add(engine)` at line 134 (and/or the `contains` skip at 118): both `start()` calls collect all three engines. Both then enter `metrics.start()` and both block on `START_GATE`; neither future completes before the gate opens, so the XOR assertion at line 552 fails deterministically. Even under a scheduling variant where the second call slipped past the first engine, `countEvents` would observe `start:metrics`/`start:memory`/`start:gc` counts ≥ 2 → assertions at 567–569 fail. Both failure modes are covered.
- Mutation B — move the reservation outside `LIFECYCLE_LOCK`: the `contains`/`add` pair becomes a check-then-act race; with only two threads and the gate held inside the first engine's `start()`, the loser would typically still see the reservation — this specific mutation might not be caught by THIS test alone (it narrows but does not fully eliminate the race window). However, the plan-mandated invariant is "concurrent start() cannot pick the same engine up twice", which this test proves for the shipped code; lock-placement mutation is a subtler defect class and the test still catches the primary regression (reservation removal). Non-blocking note, not a requested change.
- Style conformance: anonymous `Callable` (no lambda), indexed loops, latches with bounded awaits, `finally` releases the gate and shuts down the executor — consistent with repo conventions; `@AfterEach` restores registry state.

## Non-blocking observations

- **N1 — `EVENTS` is a plain `ArrayList` mutated by worker threads.** Visibility is guaranteed in the passing path by `Future.get()` happens-before and the latch release ordering; under the failure mutation concurrent `add`s could corrupt the list, but that path already fails the test. Acceptable test-support code.
- **N2 — 5 s overlap poll window (line 546).** Generous for a two-thread pool; the loser returns in microseconds once it sees reservations, so flakiness risk is negligible.
- Round-1 observations O1–O6 carry over unchanged; O1 (start-vs-stop race → coordinator STOPPING guard) remains explicitly owned by step `perf-2` per PLAN.md.

## Re-review requirement

No further review pass required for perf-1. Production code needs no changes; the step's acceptance criteria and the §3 concurrency-test mandate are now satisfied.
