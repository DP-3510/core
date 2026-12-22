# audit-concurrency.md — CONCURRENCY & CORRECTNESS lens, DP-3510/core

Scope: `core/src/main/java/io/github/dp3510/core/` — ModuleManager registry, terminal engine, execution engine, progress rendering, RAM discipline (protocol §3, §8), jcstress coverage.

Overall: this codebase is already heavily audit-remediated (F16/F18/F31/F38/F39/F42-F45, AUD-001, T-0002 lock rules are visible in comments). The main remaining defects are unbounded resident registries and a few lock-discipline violations on the terminal/progress paths.

## HIGH

**H1 — `FINALIZED_SESSION_IDS` is an unbounded process-lifetime set — O(all progress sessions ever).**
`tools/progress/TerminalProgressDisplayControllerModule.java:46` (`HashSet`), appended at `:158` and `:226`. Every finalized session id (`terminal-progress-N`, monotonically increasing) is retained forever — the set is only read for rejection checks and never purged; the display controller lives as long as `TerminalProgressControllerModule` (a fixed-root module). Violates §8 "every resident registry/cache is itself bounded … never O(history)". Long-running apps that start progress bars per batch/item accumulate one entry per bar. Consumer impact: slow heap growth in any app doing per-work/per-item progress bars (exactly the mandated pattern).
Fix direction: evict on finalize-completion (entries are only needed for same-generation id reuse, which the monotonically-increasing session id makes impossible anyway — a cap or removal entirely is viable), or bound the set.

**H2 — Consumer-provided backend-renderer callbacks execute inside `DISPLAY_LOCK`.**
`TerminalProgressDisplayControllerModule.java`: `backendRenderer.commitFinal(...)` inside `synchronized (DISPLAY_LOCK)` at `:168` and `:236`; `backendRenderer.clearFooterBlock()`/`renderFooterBlock(block)` inside the lock at `:275`/`:281`; lazy backend resolution (`fetchBackendRendererUnsafe` → `resolveBackendRenderer()` → `TerminalProgressRendererResolverModule.processing()`) also runs under the lock (`:382-415`, called at `:160`,`:228`,`:261`). The backend renderer is resolver-provided (consumer-implementable `LxTerminalProgressBlockRendererInt`), so arbitrary consumer code — including console-lease acquisition (`CONSOLE_CONTROLLER` monitor) — runs under the central display monitor. Violates §3 "no user-defined callbacks inside central locks unless proven safe" and the repo's own T-0002 rule. A blocking renderer stalls every concurrent `renderSessionFrame`/`commitSessionFinal`. Additionally `ProcessingResult.error/success` objects are constructed inside `DISPLAY_LOCK` (`:131-137`, `:156-172`, `:224-240`) — log emission inside a lock.
Fix direction: snapshot renderer + lines under lock, invoke renderer outside the monitor (same snapshot pattern the blink clock already uses at `TerminalProgressBlinkClockModule.java:200-241`).

**H3 — `WorkloadBatchDistributor.batches` is an unbounded `LinkedBlockingQueue`.**
`execution/BatchDistributionStrategyModule.java:184` (created via `createBatchDistributor()`, `:53-61`). `offerBatch` (`:192-212`) uses `queue.offer` which never fails and no capacity/overflow policy is declared. A fast `LxBatchGeneratorInt` producer outrunning workers grows the queue O(dataset) — the exact "load everything first" anti-pattern §8 forbids. Violates "bounded queues declare their overflow policy" and "RAM is O(batch + live state)". Consumer impact: heap blowup on streaming workloads with imbalanced produce/consume rates — the pattern QRE was specifically remediated against.
Fix direction: bounded queue + declared policy (block-with-timeout or fail-fast), batch-capacity env knob.

**H4 — `ExecutionMetricSeries` per-scope metric-name maps are unbounded.**
`execution/models/ExecutionMetricSeries.java:20-22` (`counters`, `timers`, `gauges` CHMs), grown via `counterFor/timerFor/gaugeFor` (`:137-177`) on arbitrary consumer `metricName` strings through `LxExecutionMetricsInt` handles (`ExecutionMetricsRegistryModule.java:412-475`). Scopes are capped (`MAX_TRACKED_SCOPES=4096`, `:56`, FIFO eviction `:635-644`) but names inside a scope are not — O(distinct consumer metric names), another §8 "resident registry bounded" violation. A consumer generating per-item metric names leaks indefinitely.
Fix direction: per-series name cap with aggregate fallback (e.g. `_overflow` bucket), or document + reject past a bound.

## MEDIUM

**M1 — `ModuleManager.setScanner(...)` and `COMMAND_INPUT_STREAM.clear()` invoked inside `COMMAND_LOCK`.**
`terminal/TerminalCommandControllerModule.java:312-313`. `setScanner` → `storeModule` → `RegistryModule.replace` (takes the store `MUTATION_LOCK` and emits a `CoreOperationEventEmitter` event — log I/O) while holding the interactive-slot monitor; `clear()` nests `INPUT_LOCK` under `COMMAND_LOCK`. Lock order is consistently `COMMAND_LOCK → TRACKER_LOCK/INPUT_LOCK`, but the registry mutation + event emission inside the monitor is a T-0002 violation and widens the stall surface to the global log path.
Fix direction: install the Scanner/clear outside the monitor before claiming the slot (the slot check-and-set only needs the three `activeInputCommand*` fields).

**M2 — `ProcessingResult` construction inside `INPUT_LOCK`.**
`terminal/tools/CommandInputStreamModule.java:130-139` — `writeLine` builds error/success results (log emission → `OUTPUT_LOCK` → sinks) while holding the input monitor that readers block in `wait()` on. Same in `clear()` (`:149-160` is fine — no result inside; the violation is writeLine's in-lock returns). A stalled log pipeline (see M3) wedges all command-input readers/writers.
Fix direction: compute the flag inside the lock, build the result after release.

**M3 — Blocking file-log `queue.put` runs under the global `OUTPUT_LOCK`.**
`tools/debugging/AsyncFileLogSinkModule.java:92` (`queue.put(entry)`, bounded 8192) reached from `LogOutputModule.dispatchLocked` (`tools/debugging/LogOutputModule.java:264`, called under `synchronized (OUTPUT_LOCK)` at `:280-284`). Backpressure-by-blocking is the documented design, but the blocking happens while holding the single console output monitor: a stalled disk freezes ALL console output (progress renders, terminal echo reporting, `System.out` lines through the sink) and transitively every producer holding app locks (M1/M2 paths, `DISPLAY_LOCK`, `TRACKER_LOCK`). Not a deadlock (the writer needs no app lock) but a systemic stall multiplier. Also `close()` does `queue.put(CLOSE_MARKER)` inside `CLOSE_LOCK` (`:228`) — can block behind a full queue.
Fix direction: bounded `offer`+drop-oldest or timed put for non-audit categories; keep block-forever only for audit-class events if that's the intent — declare the policy per §8.

**M4 — `RegistryModule` REMOVED tombstones are never evicted; retains entry payloads.**
`registry/RegistryModule.java:1662-1679` (typed) and `:1797-1809` (keyed) — comment acknowledges "tombstones … accumulate for the registry lifetime with no eviction yet". Every `remove()` on every consumer store (terminal command registry `core-terminal-command-registry`, token store, workload registry, MODULE_STORE) retains the removed object graph forever. `clearForTests` is the only purge. For churned keyed stores this is O(registrations ever), and the tombstone keeps the payload reference — the same leak the code itself flags for `activeRuns` (`ExecutionManagerModule.java:100-109`).
Fix direction: bounded tombstone window (count or time), or payload-nulling tombstones if only metadata is needed.

**M5 — Unbounded thread creation on the terminal command path.**
`terminal/engine/TerminalChainExecutorModule.java:209-221` — every `execute()` spawns a `terminal-command-chain-N` thread; `TerminalCommandControllerModule.startCommand` spawns `terminal-command-<name>` threads (`:302-328`) with only the single-interactive-slot gate; non-interactive commands and chains have no concurrency cap. Scripted input can create unbounded threads (daemon, but still scheduler/stack pressure). This is also a private thread-per-unit mechanism next to the core execution engine §7 mandates for parallel work.
Fix direction: cap concurrent chains/commands (a bound knob) or route command execution through the worker pool.

**M6 — `ExecutionCancellationToken.checkpoints` is an unbounded COW list with no unregister.**
`execution/ExecutionCancellationToken.java:59`, `:193-203`. `registerCheckpoint` appends only; hooks run on every `checkpoint()` call (`:132-140`) — the documented hot path. A consumer registering hooks in a loop degrades every checkpoint to O(hooks) and retains hooks forever.
Fix direction: unregister API + documented bound, or cap with rejection.

**M7 — `InterruptibleInputStreamModule.SHARED_STATES` static map retains live pump states.**
`terminal/tools/InterruptibleInputStreamModule.java:29` — static synchronized `IdentityHashMap`; entries evicted only on pump EOF/failure (`:265-267`). Each distinct wrapped stream with a live pump = one daemon thread + 8 KiB buffer for the JVM lifetime. Bounded by number of distinct streams (usually 1, `System.in`), so impact is small — but it is a static, never-cleared registry on a public constructor. LOW-MED.

## LOW

**L1 — `TerminalModule.terminalInputStream` is non-volatile cross-thread state.**
`terminal/TerminalModule.java:110` (plain field) vs `daemonThread`/other session fields declared volatile at `:101-109`. Read by the `HistorySuppressionInt` seam (`:191-195`) which may run off the start() thread. Benign today (approval controller runs on the terminal thread) but inconsistent safe publication.
**L2 — `stop()`→`start()` restart race.** `TerminalModule.java:588-633`: `stop()` closes the stream + interrupts but doesn't join; a `start()` issued while the old thread drains returns success-with-data=false ("already running") and the app is left without a live terminal until the old thread exits — transient failed restart with no signal why. `stopAndWait` exists but isn't enforced.
**L3 — `LAST_SEGMENT_OUTCOMES` torn under concurrent parses.** `terminal/engine/TerminalCommandLineParserModule.java:136` — volatile list reflecting the last parse; documented single-terminal-thread use but `parse()` is public on a shared module. A concurrent parse between `parse()` and `approveChain(..., fetchLastSegmentOutcomes())` (`TerminalModule.java:789-837`) misaligns meta outcomes to the wrong chain. Low likelihood, real consequence if reached.
**L4 — `STREAM_FAILURE_QUEUE` unbounded CLQ.** `tools/debugging/LogOutputModule.java:28`, enqueued at `:114`. Reporter drains, but persistent producer flooding (e.g. wrapped stream that always fails) grows it unboundedly. Mitigated by the recursion guard, not by a cap.
**L5 — Series eviction TOCTOU.** `ExecutionMetricsRegistryModule.java:615-633`: a scope fetched at `:618` can be evicted by a racing `evictOverflowScopes` while the caller writes — writes land on a detached series (lost metrics, no corruption). Acceptable but undocumented.
**L6 — `pendingContinuationLine` unbounded.** `terminal/TerminalModule.java:118`, `:873-879` — `\`-continuation fragments concatenate with no fragment-count/length cap; a pasted `\<LF>` flood grows one String. Minor (interactive input rate), still an undeclared bound.
**L7 — Dead `catch (InterruptedException)` in permit grant.** `execution/ExecutionWorkerPoolModule.java:438-440`: `tryAcquire(grant, 0L, ...)` with a zero timeout cannot throw `InterruptedException` per JDK contract (it can throw it — actually `tryAcquire(long,long,TimeUnit)` declares it and can throw for any wait; with 0 timeout it effectively can't interrupt). Harmless dead-ish code; the `interrupted` flag path is near-unreachable.
**L8 — Bounded-tracker eviction silently fails `&&` chains.** `TerminalCommandControllerModule.java:208-225`, `:479-481` + `TerminalChainExecutorModule` gating: >64 in-flight tracked dispatches evict outcomes; a completed await then finds `fetchSegmentOutcome()==null` → mapped to FAILURE for `&&` gating. Documented semantics, but consumer-visible as unexplained chain failures under dispatch churn.
**L9 — `initTerminal` inside `synchronized(ModuleManager.class)`** constructs `TerminalModule` (`ModuleManager.java:1144-1150`) whose constructor emits `ProcessingResult` logs — logging inside the class-level monitor. Same T-0002 smell as M1, low impact (bootstrap-time only).

## RAM discipline summary
Bounded correctly: command tracker maps (64 cap), `CommandInputStreamModule` pending lines (1000), input pump byte buffer (8 KiB), file log queue (8192), worker pool queue (`EXECUTION_MODULE_QUEUE_CAPACITY`), metrics scopes (4096), blink subscribers (reaped), `activeRuns`/owner tokens (O(live)). Unbounded: H1, H3, H4, M4, M6, L4, L6. No `List`-materializing history reads found on hot paths.

## jcstress coverage
Exists (`core/src/test/java/io/github/dp3510/core/jcstress/`): `ModuleManagerStoreStressTest` (keyed add/remove race), `RegistryModuleStressTest`, `LifecycleStressTest`, `TokenManagerStressTest`, `SecretManagerStressTest`, `WorkerPoolPermitStressTest`, `LogEventPipelineStressTest`, `SmokeTest`.
Missing for audited surfaces: `TerminalCommandControllerModule` await/consume-handoff + interactive-slot races; `CommandInputStreamModule` write/read/clear/close; `InterruptibleInputStreamModule` close/reopen vs pump; `TerminalProgressBlinkClockModule` subscribe/unsubscribe/epoch; `TerminalProgressControllerModule`/`DisplayController` session register/finalize vs render; `ExecutionMetricsRegistryModule` seriesFor/eviction race (L5); `ExecutionCancellationToken` requestCancellation vs awaitCheckpoint; `AsyncFileLogSinkModule` close-vs-enqueue; `TerminalModule` start/stop. Per §3, "lock-heavy components get jcstress scenarios" — the terminal engine and progress stack have none.

## Top-5 by severity
1. H1 — unbounded `FINALIZED_SESSION_IDS` (progress display controller) — O(history) leak on a fixed-root singleton.
2. H2 — consumer renderer callbacks + log emission inside `DISPLAY_LOCK`.
3. H3 — unbounded batch distributor queue — O(dataset) on streaming workloads.
4. H4 — unbounded per-scope metric-name maps in execution metrics.
5. M3 — blocking `queue.put` under global `OUTPUT_LOCK` — disk stall freezes all console output and any lock-holding producer.

## Counts
- HIGH: 4 (H1–H4)
- MEDIUM: 7 (M1–M7)
- LOW: 9 (L1–L9)
- Coverage gaps: 9 missing jcstress areas (listed above).

## Actions I could not perform
- Writing this file (no write/exec tool in this subagent) — parent persisted it.
- Verifying runtime behavior (no build/test execution available); all findings are static-analysis based — the L5 eviction TOCTOU and M3 stall interaction especially warrant a targeted concurrency test before remediation.
