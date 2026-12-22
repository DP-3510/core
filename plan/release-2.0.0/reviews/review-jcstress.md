# Review — W3 jcstress scenarios (release-2.0.0)

- Step: W3 jcstress additions for audited surfaces (PLAN.md:32 —
  controller await, input stream, progress display, metrics eviction,
  file sink close)
- Stage: test-only implementation, src/test scope
- Review round: 1 — 2026-12-23
- Verdict: **APPROVED**

## Evidence inspected

Files reviewed (all untracked, `core/src/test/java/io/github/dp3510/core/jcstress/`):

- `TerminalCommandControllerStressTest.java` (473 lines, 3 scenarios)
- `CommandInputStreamStressTest.java` (313 lines, 2 scenarios)
- `ExecutionMetricsRegistryStressTest.java` (234 lines, 2 scenarios)
- `AsyncFileLogSinkStressTest.java` (368 lines, 3 scenarios)
- `TerminalProgressDisplayStressTest.java` (488 lines, 3 scenarios)
- `JcstressQuietSink.java` — tracked since adb591c, **unmodified**
  (git status confirms only the 5 new files are `??`)

Code under test inspected: `TerminalCommandControllerModule`
(await/consume handoff :470-562, fetchSegmentOutcome :583-603,
startCommand slot+permit :277-466), `CommandInputStreamModule`
(writeLine/clear/close/read lock discipline), `ExecutionMetricsRegistryModule`
(seriesFor/evictOverflowScopes :615-644, MAX_TRACKED_SCOPES=4096 :56,
ScopedExecutionMetricsHandle), `AsyncFileLogSinkModule` (enqueue/evict/
CLOSE_MARKER/close protocol :100-322), `TerminalProgressDisplayControllerModule`
(DISPLAY_LOCK/PUSH_LOCK coalescer, snapshotPushAction, teardownPending),
`FileLogSinkModule` ctor/print overloads, `TerminalFooterLineValidator`,
`TerminalConcurrencyGateModule.fetchInFlightCommandCount`.

Commands run by reviewer:

- `mvn -q test-compile` in `core/core` — exit 0; jcstress annotation
  processor regenerated harness classes for all 5 new tests
  (verified `*_jcstress$*.class` under `target/test-classes`).
- Independent smoke: `java org.openjdk.jcstress.Main -t
  io.github.dp3510.core.jcstress.<Class> -iters 1 -time 50 -f 1` per
  class on the test classpath — reproduced implementer claims exactly:
  TerminalCommandController 204/204, CommandInputStream 136/136,
  ExecutionMetricsRegistry 136/136, AsyncFileLogSink 204/204,
  TerminalProgressDisplay 204/204 — all ACCEPTABLE, 0 interesting,
  0 failed (run against the current tree, i.e. post-src/main-fix).
- `git status`/`git diff` — confirmed src/main untouched by this step;
  the `TerminalProgressDisplayControllerModule.java` modification is
  the parallel agent's stale-clear fix (`footerBlockVisible` +
  `DisplayPushAction.none()`, landed 00:13 mid-review).

## Findings

### Blocking

None.

### Verification detail per review question

1. **Race coverage is real, not vacuous.**
   - *TerminalCommandController*: await-handoff races two real
     `awaitCommandCompletion` calls behind a dispatch latch against a
     20 ms command — exercises the AWAIT_IN_FLIGHT single-awaiter /
     AWAIT_CONSUMED handoff; segment-outcome races two
     `fetchSegmentOutcome` removes after store-then-signal await;
     interactive-slot races two `startCommand` dispatches against the
     static `TerminalConcurrencyGateModule` permit gate with a
     pre-race baseline leak check. `denialKind` correctly separates
     slot denial / gate saturation (graded ACCEPTABLE per the declared
     fail-fast policy) / other failure. Dispatch lives in actors, not
     the `@State` ctor — the estimator pitfall is documented and real.
   - *CommandInputStream*: accepted writes/bytes are counted via
     AtomicIntegers only on `ProcessingResult` success; the arbiter
     drains post-close (safe — `closed` under INPUT_LOCK) and asserts
     exact-set equality (count, byte total, well-formed `w<i>` lines,
     strictly increasing, in-range). Clear-vs-write asserts subset
     integrity. The read side is deterministically deferred to the
     arbiter — honestly documented (a blocking read cannot be an
     actor).
   - *ExecutionMetricsRegistry*: counter scenario asserts the exact
     2×400 total through the seriesFor get-or-create race;
     eviction scenario floods MAX_TRACKED_SCOPES+128=4224 scopes vs a
     fixed-scope writer and asserts the post-race snapshot count stays
     ≤4096 — verified against `seriesFor`/`evictOverflowScopes`
     (ConcurrentHashMap + ConcurrentLinkedQueue; settled-state bound
     is a valid post-condition since all actors joined).
   - *AsyncFileLogSink*: counting `FileLogSinkModule` subclass records
     drained lines with zero file I/O; invariants are strictly-
     increasing in-range subsequence (drops legal, reorder/dup not),
     exactly-once delegate close, and overflow evict-vs-take on a
     capacity-8 queue. `close()` joining the writer makes drain
     completion deterministic before the arbiter.
   - *TerminalProgressDisplay*: `RecordingRenderer` double is invoked
     only by the single push drain, so the recorded event stream is
     ground truth; all three invariants (commit-last-and-single,
     finalized-id guard with post-race re-probes, coalesced-render
     completeness) map to real module behavior.

2. **Conventions match the existing suite** — identical header/section
   comment layout, `IIII_Result`, `@Outcome(id = "0, .*", ...)`,
   quiet-sink `static {}` install on the outer class AND every nested
   `@State` (same pattern as RegistryModuleStressTest /
   WorkerPoolPermitStressTest / TokenManagerStressTest), verdict-scheme
   comments, no lambdas in new code.

3. **Interesting-outcome instrumentation is sound.** Pre-fix
   `snapshotPushAction` returned `clear()` for the emptied session map,
   so the coalesced-push race produced `[COMMIT:line-b, CLEAR]` —
   `checkCommitIsLastAndSingle` returns 2, the arbiter maps lastEvent
   CLEAR→r1=4 / other→r1=5, r4 carries `lastEventCode` diagnostics.
   Both remain `ACCEPTABLE_INTERESTING` — nothing is masked or
   downgraded; the split only improves triage. Post-fix
   (`footerBlockVisible` + `none()` no-op action) outcome 4 becomes
   unreachable and emits no new event strings, so the test needs no
   change — confirmed by my 204/204 clean run on the fixed tree.

4. **AsyncFileLogSink blob mitigations do not weaken coverage.**
   Scenario 1 uses capacity 1024 (>300 offers) so its drain-order/close
   invariant runs eviction-free by design — overflow is legitimately
   delegated to scenario 3, which keeps a real saturated queue (cap 8,
   20 offers). The 1 ms arbiter sleep throttles iteration rate only;
   it sits after the race and cannot shrink the race window. The
   eviction-diagnostic flood path (printStreamFailure → fork stderr →
   result blob) is accurately described and the sizing is proportionate.

5. **src/main untouched by this step** — the 5 files are test-only
   additions; `TerminalProgressDisplayControllerModule.java`'s
   `footerBlockVisible` change belongs to the parallel fix agent.

6. **Compile** — `mvn -q test-compile` exit 0; generated jcstress
   harness classes present for all new tests.

## Non-blocking observations

- `ExecutionMetricsRegistryStressTest.java:20` — `import java.util.List;`
  sits after the `// own` marker instead of the `// java` import group;
  cosmetic section-convention nit only.
- `TerminalProgressDisplayStressTest` actors record r.r2/r.r3 success
  flags the arbiter never reads — a rejected `renderSessionFrame` in
  scenario 1 would still grade ACCEPTABLE (events=[COMMIT]). Render
  rejection is a different contract already probed by scenario 2 and
  `ConcurrentRenderCoalescing`; acceptable as scoped.
- `InteractiveSlotClaimRace` captures `permitBaseline` at state
  construction. Currently safe because every command thread is joined
  before stride end (`awaitCommandCompletion` / `waitForActiveCommand`),
  but a future un-joined dispatch path could yield a false outcome-3
  interesting plus a 10 s stall — worth remembering if the scenario
  grows.
- `RoutineOverflowEvictionRace` overflow occurrence is probabilistic
  (fast delegate drain) — acknowledged in the class comment; the
  invariant is still enforced whenever eviction occurs.
- Per-state `AsyncFileLogSinkModule` constructions during jcstress
  resource estimation leave parked daemon writer threads (bounded,
  daemon, fork-scoped) — same trade-off any per-state thread carries;
  smoke runs are clean.

## Follow-ups outside this step

- The stale-clear fix itself is the parallel agent's scope
  (`TerminalProgressDisplayControllerModule.java`, already in the
  working tree); this review covers only the test side, which is
  compatible with both pre- and post-fix behavior.

## Recommendation

Approve. No re-review required for this step. The W3 evidence stands:
5 new scenario classes, 884 planned outcomes reproduced green at smoke
settings by the reviewer independently.
