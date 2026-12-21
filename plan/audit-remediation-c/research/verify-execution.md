# Research artifact — verify-execution — findings F28, F31, F38, F42, F43 (+F18/F19/F20 context)

## 1. Mandate and scope

Verify audit findings F28, F31, F38, F42, F43 (plus F18/F19/F20 context) against actual code in `/home/main/Projects/Repositories/own/sdks/core`. All findings verified on `dev` working tree. Files read fully: `NetworkRequestSenderModule.java` (1360 lines), `ExecutionWorkerPoolModule.java` (711 lines), `ExecutionManagerModule.java` (~2218 lines), `ModuleManager.java` (execution section), `WorkerPoolInt.java`, `LxExecutionManagerInt.java`, `ExecutionModule.java`, `ClientsModule.java`, `HttpResponseBodyReaderModule.java`, builders.

## 2. Per-finding verdicts

### F28 (P1) — unbounded body-reader queue — CONFIRMED

- `NetworkRequestSenderModule.java:1342`: `new LinkedBlockingQueue<Runnable>()` — unbounded queue backing shared body-reader `ThreadPoolExecutor` (`createBodyReaderExecutor` lines 1331–1358).
- Thread cap configurable: `HTTP_BODY_READER_POOL_SIZE` on `ClientsModule` (`modules/ClientsModule.java:67`, default `DEFAULT_HTTP_BODY_READER_POOL_SIZE = 4`, line 24), parsed in `builders/env/modules/ClientsModuleBuilder.java:173`, validated positive at line 226; clamped to `MAX_BODY_READER_POOL_SIZE = 64` by `resolveBodyReaderPoolSize()` (lines 1283–1299).
- None of the required knobs exist: no queue-size/wait-enabled/wait-millis anywhere.
- `readStreamBody` calls `executor.submit(bodyReader)` at line 1217 with no `RejectedExecutionException` catch — lands in outer `catch (RuntimeException)` at 1274, reported as EXCEPTION not bounded WARNING.
- Cancelled-task removal: `readerFuture.cancel(true)` at line 1230; no `purge()`/`remove()` — cancelled queued tasks occupy slots.
- Interrupt handling present (1269); stall watchdog bounded; stream release in `HttpResponseBodyReaderModule.run()` finally (113–117).
- Backpressure: none — submit enqueues instantly; heap growth = O(queued streaming sends) × retained reader+stream.
- Existing mitigations: per-response cap `HTTP_RESPONSE_MAX_BODY_BYTES`, aggregate budget `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` — bound bytes, not queued task objects.

BC impact: additive. New `public final` fields on `ClientsModule` + new full-ctor overload (old delegates) + new env vars in `ClientsModuleBuilder` — all additive. Internal behavior change in sender.

Fix sketch: add `HTTP_BODY_READER_QUEUE_CAPACITY` (default ~256), `HTTP_BODY_READER_WAIT_ENABLED` (false), `HTTP_BODY_READER_WAIT_MILLIS` (0); bounded `LinkedBlockingQueue(capacity)`; catch `RejectedExecutionException` → WARNING "body-reader-queue-full"; `executor.remove/purge` after cancel; optional bounded-wait offer. Tests: saturate pool, assert rejection result, purge, interrupt — extend `NetworkRequestSenderAuditRemediationTest`.

### F31 (P1) — external SPI under `permitGate` — CONFIRMED

- `ExecutionWorkerPoolModule.java`: `synchronized (this.permitGate)` at line 365 wraps `resolveLiveCeiling()` (366).
- `resolveLiveCeiling()` (519–528) → `fetchPerformanceConstraints()` → `ModuleManager.getModule(LxPerformanceConstraintsInt.class)` (596) then consumer-implementable `constraints.getMaxWorkerThreads()` (522), `getMaxRealCores()` (523). Arbitrary consumer code under central permit monitor; blocking impl stalls every permit acquisition.
- Same consumer call also at boot `resolvePoolCeiling` (533–555) and thread factory `newWorkerThreadFactory` (623) — outside permitGate, not the finding.
- In-lock comment (346–348) claims section has "ONLY the quiet live-ceiling read, the grant math and tryAcquire" — the live-ceiling read IS the external call.

BC impact: none — internal resequencing.

Fix sketch: hoist `resolveLiveCeiling()` outside `synchronized(permitGate)` each loop iteration; inside gate keep only heldUnits/grant math + tryAcquire. Ceiling may be ms-stale — contract already re-reads per attempt. Keep no-ProcessingResult-inside-monitor discipline.

### F38 (P0) — shutdown/admission TOCTOU — CONFIRMED (mitigated)

- `runWorkload` checks `shutdownInitiated.get()` at line 357, early, outside any lock.
- `activeRuns` publication at 575–580 inside `synchronized(admissionGate)` revalidates registry identity only — no shutdown recheck.
- `requestGlobalShutdown` (752–804): `shutdownInitiated.set(true)` at 759, snapshot `new ArrayList<>(activeRuns.values())` at 762 — WITHOUT holding admissionGate. A run admitted between flag-set and snapshot (or after) is missed by the snapshot.
- Mitigations: escalation scan (777) and force-finalize scan (794) re-read `activeRuns.values()` live → late run force-finalized FAILED; pool submit post-shutdown rejected. Residual: workload admitted+dispatched after shutdown requested; `runWorkload` returns "dispatched" success for a run that can't execute; `scheduler.scheduleWorkload` invoked post-shutdown.
- `admissionGate` exists (field 117, init 139) — just doesn't cover the flag.

BC impact: none.

Fix sketch: inside `synchronized(admissionGate)` block at 575 add `|| shutdownInitiated.get()` to rejection (reuse `discardUnadmittedRun(activeRun,"global-shutdown")`); in `requestGlobalShutdown` set `shutdownInitiated` INSIDE `synchronized(admissionGate)`. Lock order: admissionGate outermost. Test: race runWorkload vs requestGlobalShutdown, assert rejection + never reaches activeRuns/scheduleWorkload.

### F42 (P1) — silent owner-token substitution — CONFIRMED

- `ExecutionWorkerPoolModule.registerOwnerToken` (298–320): line 313 `ownerTokens.put(ownerId, token)` silently overwrites — no putIfAbsent/identity check.
- ownerId = runId `"wrun-"+workloadId+"-"+seq` — collisions impossible via manager; exposure is direct concrete-class access (`ModuleManager.getModule(ExecutionWorkerPoolModule.class)` at ModuleManager.java:811) or accidental double-register overwriting a live run's token → permit wait loop (407) checkpoints different token.
- Callers: ExecutionManagerModule.java:591 (register), :2008 unregisterPoolOwnerQuietly, test ExecutionWorkerPoolAndSchedulerTest.java:439,460.

BC impact: behavioral tightening on public method; low risk (unique runIds in-repo) but visible contract change — record disposition.

Fix sketch: `putIfAbsent`; if existing != null && != token → `ProcessingResult.error(LogStatus.SECURITY/WARNING, "Cannot register owner token...")`; idempotent same-instance re-register OK. Tests: double-registration rejection + re-register after unregister.

### F43 (P0) — public worker-pool exposure — CONFIRMED

- `ModuleManager.getExecutionWorkerPool()` public static at 766–772, lazy `initWorkerPool()` (799–818) registers pool under BOTH `WorkerPoolInt.class` (810) and `ExecutionWorkerPoolModule.class` (811) — both via public `getModule(Class)`.
- Via `WorkerPoolInt`: acquirePermit/releasePermit (bypass workload validation), submit arbitrary tasks, `shutdown(long)` stops whole pool. Via concrete slot: registerOwnerToken/unregisterOwnerToken (F42 surface).
- Pool shutdown contract note (pool 233–241) says "use the manager shutdown" — docs only.
- Documented public API: docs/core/modules/ModuleManager.md:27, docs/api/spi/execution-spi.md:121, docs/guides/migration.md:198, docs/2.0.0/components/*.md.
- In-repo consumers: initExecutionScheduler (824→834–839), initExecutionManager (915), ExecutionManagerModule field. No production caller uses getExecutionWorkerPool() outside wiring.

BC impact: **public API removal = BC break** — needs explicit user approval + japicmp. Staged options: (1) keep getter, deprecate + dangerous-use docs, harden semantics (non-breaking); (2) narrow return type (break); (3) full removal (break, needs approval).

### Context F18/F19/F20

- Permit wait `acquirePermitUnits` (351–437) is unbounded `while(true)`; no max-wait knob in ExecutionModule (13 fields, ExecutionModule.java:21–35). Bounded-wait config does not exist → F18 remediation = additive fields/env vars.
- Task-state API: `LxExecutionManagerInt.fetchWorkloadStates()` returns `ProcessingResult<List<WorkloadStateSnapshot>>` (118; impl 806–823) — List not Map; per-task state internal only. F19 = new additive API.

## 3. Implementation implications

- F28+F31: internal + additive config, no BC risk; docs pages under docs/reference/configuration/variables/clients/ and docs/2.0.0/arguments/clients/; extend NetworkRequestSenderAuditRemediationTest.
- F38+F31 touch shared state/locks → concurrency tests mandatory (jcstress where repo has them).
- F42: disposition (reject vs warn-and-replace) record in STATUS.
- F43: only BC-sensitive finding — deprecate + docs as non-breaking stage; removal needs user approval.
- ExecutionModule/ClientsModule ctor additions: old ctors delegate to new full ctor (source/binary compatible).

## 4. Contradictions / open questions

- F38 residual: late run IS force-finalized via live rescan — worst outcome is misleading success + rejected tasks, not orphan. State true blast radius in plan.
- F42: no production overwrite path — severity depends on external concrete-class access scope (ties to F43).
- Open: whether WorkerPoolInt is consumed by sibling repos — not verified (no cross-repo auth this session); confirm before F43 removal.
