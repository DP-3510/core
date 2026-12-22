# review-impl-b.md — IMPL-B core-runtime hardening review

- Step: IMPL-B (core-runtime bounds/locks/concurrency — audit H1–H4, M3, M4, M6, L4)
- Stage: implementation review, round 1
- Date: 2026-12-22
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

Direct diff + full-file inspection of:

- `tools/progress/TerminalProgressDisplayControllerModule.java` (full file, 659 lines)
- `execution/BatchDistributionStrategyModule.java` (diff + header/imports)
- `execution/models/ExecutionMetricSeries.java` (diff)
- `registry/RegistryModule.java` (diff + apply*/rollback/clearForTests context, all `ENTRIES` mutation sites enumerated via grep)
- `execution/ExecutionCancellationToken.java` (full file)
- `tools/debugging/AsyncFileLogSinkModule.java` (full file)
- `tools/debugging/LogOutputModule.java` (diff + drain/reporter paths)
- `tools/debugging/LogEventCategory.java`, category routing in `LogOutputModule.dispatchLocked`/`print`
- Callers: `TerminalProgressControllerModule`, `NestedTerminalProgressSessionRendererModule` (grep for `unregisterSession`/`commitSessionFinal`/`fetchBackendRenderer`)

Commands run (evidence produced by me):

- `cd core && mvn -q test -Dtest='TerminalProgressDisplayControllerModuleTest,BatchDistributionStrategyModuleTest,ExecutionMetricSeriesTest,RegistryModuleTest,ExecutionCancellationTokenModuleTest,AsyncFileLogSinkModuleTest,LogOutputModuleTest'` — all reported classes green; surefire reports: DisplayController 15/0, BatchDistributor 2/0, MetricSeries 2/0, Registry 12/0, CancellationToken 13/0, LogOutput 1/0.
- `mvn test -Dtest='AsyncFileLogSinkModuleTest' -Dtest.excluded.groups=` — **11/11 green**. NOTE: the class is `@Tag("concurrency")` and is silently skipped by the default excluded-groups config (`test.excluded.groups=slow,concurrency,integration` in pom.xml:53); the implementer's "scoped run" claim did not actually execute it under the plain `-Dtest` invocation. It passes when the group filter is lifted.

## Per-finding verification

- **H1** — `FINALIZED_SESSION_IDS` now `LinkedHashSet` capped at `MAX_FINALIZED_SESSION_IDS=1024`, eldest-evict in `markSessionFinalized` under `DISPLAY_LOCK`. Bounded. OK.
- **H2** — consumer callbacks/resolution/`ProcessingResult` construction moved out of `DISPLAY_LOCK` into the serialized push coalescer (`PUSH_LOCK`/`pushActive`/`pushPending`, teardown drain). Lock ordering verified: `PUSH_LOCK` and `DISPLAY_LOCK` are never held simultaneously (flag check/set under `PUSH_LOCK` only; snapshot/execute take `DISPLAY_LOCK` separately); no deadlock path. `Throwable` catch around snapshot+execute prevents `pushActive` wedge; defensive outer catch resets both flags. No frame loss: the pending check and `pushActive` reset are atomic under `PUSH_LOCK`, so a mutation landing between final snapshot and drain exit either sets `pushPending` (drain loops, fresh snapshot) or becomes the next drainer. Teardown commit is armed under `DISPLAY_LOCK`, consumed exactly once by `snapshotPushAction`, and backend drop happens only after `commitFinal` returns — a new generation resolves a fresh renderer. OK, with non-blocking observations below.
- **H3** — `LinkedBlockingQueue` now bounded (`Math.max(1, capacity)`); env knobs `EXECUTION_MODULE_BATCH_QUEUE_CAPACITY`/`_OFFER_TIMEOUT_MS` parsed via `LxEnvironmentInt.parseInt/parseLong` with safe defaults and `>0` guard; `offer(t,millis)` → fail-fast WARNING on timeout; `<=0` → `put` (still memory-bounded, blocks producer); `InterruptedException` restores flag. Overflow policy declared in class comment. OK. Env-via-`ModuleManager.getEnvironment()` is an acceptable interim (formal ExecutionModule field is agent-C scope) — see observations.
- **H4** — per-kind cap `MAX_METRIC_NAMES_PER_KIND=512` + `_overflow` bucket; check-and-create serialized per map under `synchronized(map)`; hard bound MAX+1 as documented; existing names always resolve to themselves. OK.
- **M4** — tombstones payload-less (`entry` arg `null`); all read paths gate on `getState()==ACTIVE` before `getEntry()` (verified lines 583-586, 695, 839-842, 880, 986, 1027-1029); count maintained under `MUTATION_LOCK` at every `ENTRIES` mutation site (all 14 sites enumerated — register/replace/remove/evict/clear/rollback accounted); rollback `recountRemovedTombstones()` correct; `clearForTests` resets. Indexes are already cleaned at tombstone creation so eviction leaves no dangling index refs. OK.
- **M3** — per-category policy declared; CORE → block-forever `put` (audit never dropped); ROUTINE/uncategorized → `offer` + evict-oldest-non-CORE; all-CORE backlog → blocking fallback. Category plumbing verified: `LogEventRouterModule` supplies CORE; flattened `print` path is always ROUTINE. **BUT see blocking finding B1 — the eviction scan can remove `CLOSE_MARKER`.**
- **M6** — `MAX_CHECKPOINT_HOOKS=64`, check-and-add under `synchronized(checkpoints)`; `CopyOnWriteArrayList` keeps `checkpoint()` hot-path iteration safe; `unregisterCheckpoint` is a COW atomic remove that only shrinks, so the cap stays a hard bound; rejection logged outside the monitor. OK.
- **L4** — `STREAM_FAILURE_QUEUE` now bounded `ArrayBlockingQueue(1024)`, drop-oldest via offer/poll/offer; reporter drain unchanged and correct. OK.

## Findings

### BLOCKING

**B1 — `CLOSE_MARKER` is evictable by the routine-overflow scan → `close()` can hang forever.**
`AsyncFileLogSinkModule.java:33` (`CLOSE_MARKER` built with `category=null`) + eviction scan at `:127-135`. The scan selects the first queued entry with `getCategory() != LogEventCategory.CORE`; `null != CORE` is true, so the marker is a valid `dropCandidate`. The marker sits at the queue tail, so it is only reached when every preceding entry is CORE — i.e. queue full of ~8191 CORE audit entries, disk stalled, `close()` enqueues the marker, then a routine producer's `offer` fails and the scan walks past all CORE entries to the marker, `queue.remove(dropCandidate)` succeeds, and the routine entry is accepted. The writer then drains the backlog and blocks forever in `queue.take()` — it never sees `CLOSE_MARKER` — so `close()` hangs in `thread.join()` under `CLOSE_LOCK` (`:284-288`). Rare precondition but a permanent shutdown hang; violates the "close() path sane" acceptance item and §8 fail-fast discipline.
Fix: exclude the marker from eviction, e.g. `queuedEntry != CLOSE_MARKER && queuedEntry.getCategory() != LogEventCategory.CORE` (identity comparison; `PendingLogEntry` has no `equals` override so `remove` is already identity-based). Add a regression test: fill queue with CORE entries + close marker + routine overflow, assert close completes.

### Non-blocking observations

1. **Display controller — coalesced callers get success before their mutation is pushed/committed.** `pushDisplayUpdate` returns a queued-success to any caller arriving while `pushActive` (`:306-320`). For `commitSessionFinal` this weakens the old synchronous guarantee that a returned success meant `commitFinal` had run; the commit still executes on the drain thread, but a caller that exits the process immediately after a coalesced success could in principle lose the final commit. Documented in-code as intentional; acceptable for a display path — flagging so consumers/tests don't assume commit-completion semantics.
2. **`teardownPending`/`teardownFinalLine` can be re-armed and overwrite a pending commit line.** `unregisterSession`/`commitSessionFinal` arm unconditionally whenever `SESSIONS.isEmpty()` (`:213-220`, `:276-283`). A second finalize call for an id not in `SESSIONS` while teardown is pending overwrites `teardownFinalLine` (e.g. pending `commitFinal(lineA)` becomes `commitFinal(null)`). Not reachable via current production callers (`NestedTerminalProgressSessionRendererModule` guards once-per-session; `unregisterSession` is test-only), but a `if (!this.teardownPending)` guard or arm-only-on-transition would make it robust. Low severity.
3. **`fetchBackendRenderer()` can return the just-committed renderer in a small window.** Between `commitFinal` returning and the `AUTO_RESOLVE_BACKEND` null-out under `DISPLAY_LOCK` (`:401-410`), a concurrent `fetchBackendRenderer()` observes the committed instance. Internal pushes are unaffected (serialized drain resolves before invoking); only external getter consumers could see it. Previously impossible because commit+drop were atomic under `DISPLAY_LOCK`. Minor.
4. **H3 env resolution layering.** `BatchDistributionStrategyModule` reaches `ModuleManager.getEnvironment()` statically per `createBatchDistributor()` — same pattern as `resolveMaxVisibleRows` in the display controller, and the formal `ExecutionModule` field + stats wiring is explicitly agent-C scope. Acceptable interim; ensure agent C's step migrates these knobs into the config module + stats command per §7 ("a new knob without module + stats command + working reload is incomplete"). Also nit: import order — `io.github.dp3510.core.core.ModuleManager` (line 20) sits after `interfaces.*` imports; repo groups core imports before own/interfaces.
5. **`catch (Throwable)` in the push drain** (`:331`) converts `Error`s (incl. `ThreadDeath`, `OutOfMemoryError`) into `ProcessingResult.error` and continues looping — deliberate to prevent `pushActive` wedge; acceptable for a display path, noted for the record.
6. **RegistryModule rollback recount doesn't re-evict.** `rollbackMutationBatch` calls `recountRemovedTombstones()` but not `evictOverflowTombstones()` — safe because every snapshot source was itself bounded (≤1024 tombstones), so recount can never exceed the cap. Nit only.
7. **`registerCheckpoint` rejection is log-only** (void return per interface) — consumers get a WARNING log, not a signal. Interface is frozen; acceptable, documented.

## Diff scope

IMPL-B touched only the assigned files plus their tests; the wide `git status` noise (terminal/**, builders/, docs, pom, ModuleManager, etc.) belongs to the parallel agents' in-flight work — not attributable to IMPL-B and not counted against it.

## Recommendation

CHANGES_REQUESTED — fix B1 (one-line guard + regression test), then re-review. All other findings are non-blocking; a focused re-review of the sink fix suffices.

---

# Round 2 — 2026-12-22 — verdict: APPROVED

## Fix verification

- `AsyncFileLogSinkModule.java:129` — eviction scan now reads
  `queuedEntry != CLOSE_MARKER && queuedEntry.getCategory() != LogEventCategory.CORE`
  with an explanatory comment naming the hang scenario. Identity comparison is
  correct (`PendingLogEntry` has no `equals` override; `CLOSE_MARKER` is the
  only sentinel in the queue).
- Completeness check: no other sentinel/entry type can be evicted wrongly —
  null-category *real* entries (2-arg/3-arg `print` overloads) are legitimately
  evictable per the declared "ROUTINE and uncategorized" policy; CORE entries
  and the marker are both excluded.
- New regression test `testRoutineOverflowNeverEvictsCloseMarker`
  (`AsyncFileLogSinkModuleTest.java:599`) genuinely exercises the bug:
  capacity-4 sink, writer parked in a blocking delegate, 3 CORE entries +
  marker injected via reflection into the last free slot, routine producer
  asserted blocked (pre-fix it would have evicted the marker and finished),
  then drain → marker consumed → writer exits → `close()` completes.
  Reflection use is justified — `close()` flips `closed` before enqueueing
  the marker, which would bypass the overflow path under test.
- Ran myself: `cd core && mvn -q test -Pconcurrency-tests
  -Dtest='AsyncFileLogSinkModuleTest'` → **Tests run: 12, Failures: 0,
  Errors: 0** (surefire report confirms; `-Pconcurrency-tests` correctly
  re-includes the `@Tag("concurrency")` class).
- No other IMPL-B file changed since round 1; scope still clean.

All round-1 non-blocking observations stand as documented (coalesced-success
semantics, teardown re-arm edge, stale-renderer getter window, H3 env
interim pending agent-C wiring, Throwable catch, recount nit, log-only hook
rejection) — none block approval.

**Final verdict: APPROVED.**
