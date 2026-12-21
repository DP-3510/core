# 01 — Defect fixes: detailed step decomposition

Scope: the 13 CONFIRMED DEFECTS from the planning assignment, verified in `research/*.md`. Paths are relative to `core/src/main/java/io/github/dp3510/core/` for production and `core/src/test/java/io/github/dp3510/core/` for tests. Every step states its backward-compat impact explicitly. All gating decisions are now RESOLVED (2026-12-15 user gate: D7/D10/D18/D19/D20 + pub-01) — no step remains gated; backward-compat notes record which changes were user-approved.

Revision 2026-12-15 (post-critic): fix-03 gated on new decision D19; fix-01 ceiling enforcement recorded as decision D20; fix-08 expanded to cover the command-thread `Error` path in `TerminalCommandControllerModule.executeCommand` (now serialized before fix-09 — same file); fix-04 test determinism clarified; fix-07 observation seam specified; fix-11 reroute coupling made explicit; fix-09 grep verification added; fix-12 `depends_on` normalized to step ids; new step pub-01 for the ci.yml dev-trigger publication gap.

Revision 2026-12-15 (user gate decisions folded in): D7/D10/D18/D19/D20 RESOLVED and pub-01 APPROVED — fix-03, fix-05, fix-07, fix-11 ungated; fix-01 spec now pins `EXECUTION_MODULE_MAX_WORKLOADS <= 0` = unlimited, `> 0` = hard ceiling (verified: env builder already rejects `<1` at `builders/env/modules/ExecutionModuleBuilder.java:43`, but the `ExecutionModule` full constructor `:73` assigns unchecked so `0` is reachable and today would reject every workload). Remaining decisions D1–D6, D8–D17 stay OPEN (non-blocking).

Conventions applying to every step (do not repeat per step): DP-3510 style per `/home/main/.codex/skills/dp3510-java-style/SKILL.md`; `ProcessingResult<T>` returns; `catch (Exception e) → ProcessingResult.error(LogStatus.EXCEPTION, "...", e)`; no `ProcessingResult` construction inside any lock/monitor (T-0002); no API signature changes; tests may use normal JUnit idioms and existing helpers (`TestSupport`, `RecordingTerminalProgress*`).

---

### Step fix-01 — Atomic workload admission + active-run slot rollback
- id: fix-01
- stage: implementation
- title: Make `inFlightRuns` reservation atomic and roll back on any post-registration escape
- goal: `EXECUTION_MODULE_MAX_WORKLOADS` semantics are `<= 0 → unlimited (no hard limit)`, `> 0 → hard enforced ceiling` (user decision D20, RESOLVED), and no path between `activeRuns.put`/`inFlightRuns.incrementAndGet` (`ExecutionManagerModule.java:411-412`) and dispatch can permanently leak a capacity slot or hang `awaitTermination`/`runWorkloadSync`.
- depends_on: []
- touches: [execution/ExecutionManagerModule.java, core/src/test/java/io/github/dp3510/core/execution/ExecutionManagerModuleTest.java, core/src/test/java/io/github/dp3510/core/execution/ExecutionManagerModuleModuleTest.java (constructor-seam pattern only if reused)]
- inputs: [research/execution-admission-dispatch.md claims A.1, A.2, A.5-A.7; execution/ExecutionManagerModule.java:185-260, 405-455, 529-579, 853-895, 1590-1628]
- outputs: [modified ExecutionManagerModule.java, new/extended regression test under core/src/test/java/io/github/dp3510/core/execution/]
- acceptance:
  - Ceiling semantics (D20 RESOLVED): when `EXECUTION_MODULE_MAX_WORKLOADS <= 0` the admission gate is bypassed entirely — unlimited concurrent workloads (today `inFlightRuns.get() >= 0` would reject every run; the env builder already rejects `< 1` at `builders/env/modules/ExecutionModuleBuilder.java:43` but the `ExecutionModule` constructor accepts any int, so the manager must implement the bypass itself). When `> 0`, capacity reservation is atomic: either a CAS loop on `inFlightRuns` at the point of increment (keeping the `:257` check as an advisory fast-path only, itself gated on `MAX > 0`), or a single gated/synchronized check-and-increment. `inFlightRuns` accounting stays symmetric (increment/decrement) regardless of the unlimited mode so existing decrement paths (`:881`, `:1616`) remain correct. No interleaving may push `inFlightRuns` above a positive `EXECUTION_MODULE_MAX_WORKLOADS`.
  - The `catch` at `:448` (extended to also cover `Throwable`/`Error` escapes, mirroring the worker-pool `catch (Throwable)` precedent at `ExecutionWorkerPoolModule.java:419`) performs compensating rollback for a run that was registered but never reached a designed terminal path: keyed `activeRuns.remove(runId, activeRun)`, `inFlightRuns` decrement exactly once, and latch `countDown` — without double-finalizing runs that already went through `RunAggregationListener`/`forceFinalizeRun` (respect the existing `finalized` CAS and `finishedNotificationSent` guards; do NOT fire consumer notifications from the rollback path — mirror `forceFinalizeRun`'s claim-without-notify semantics at `:853-895`). A leaked slot today is bounded, not infinite: it persists until `requestGlobalShutdown`/`forceFinalizeRun` or the configured drain timeout — the fix removes the need to wait for that repair.
  - Regression test: N concurrent `runWorkload` calls against a small `EXECUTION_MODULE_MAX_WORKLOADS` never exceed the ceiling; `EXECUTION_MODULE_MAX_WORKLOADS <= 0` admits runs without a ceiling rejection; a forced escape between registration and dispatch (e.g., a test `ExecutionSchedulerInt` whose `scheduleWorkload` throws — deterministic via the existing `ExecutionManagerModuleModuleTest.newManager` constructor-seam pattern) leaves `inFlightRuns`/`activeRuns` clean (`getActiveRunCount()` stays correct; with `MAX_WORKLOADS=1` a subsequent legitimate `runWorkload` still succeeds) and `runWorkloadSync` returns within its bounded timeout rather than hanging.
  - `mvn -B -ntp -f core/pom.xml test -Dtest=<new/existing ExecutionManager test>` green; full `clean verify` green at wave end.
- size: one module boundary (ExecutionManagerModule admission path) + one test class
- backward-compat impact: **internal mechanics + one user-approved observable change.** No signature or contract change. Approved semantics (D20 RESOLVED): positive `EXECUTION_MODULE_MAX_WORKLOADS` is now a hard atomic ceiling — overshooting `runWorkload` calls get the existing ceiling error; `<= 0` means unlimited (previously `0` rejected everything — a latent bug for programmatic construction). Rollback path suppresses consumer notifications exactly like the existing shutdown force-finalize, so no new observable events.

### Step fix-02 — Atomic checkpoint version
- id: fix-02
- stage: implementation
- title: Make `ExecutionCancellationToken.checkpointVersion` increments atomic
- goal: `awaitCheckpoint` waiters can never miss a checkpoint due to a lost `volatile long` increment.
- depends_on: []
- touches: [execution/ExecutionCancellationToken.java, execution/ExecutionCancellationTokenModuleTest.java]
- inputs: [research/execution-notify-cancel.md claim E; research/concurrency-contracts-time.md R1; execution/ExecutionCancellationToken.java:34-35,116-147,204-252]
- outputs: [modified ExecutionCancellationToken.java, extended ExecutionCancellationTokenModuleTest]
- acceptance:
  - `checkpointVersion` becomes an `AtomicLong` (or equivalent atomic increment under the existing `awaitLock`/`stateLock` discipline); `awaitCheckpoint`'s captured-version comparison (`:223,230`) reads it atomically. Preserve the hot-path constraint documented at `:120-121` — no allocation or logging added to `checkpoint()`.
  - Regression test: concurrent `checkpoint()` calls from multiple threads each produce a distinct version observable by `awaitCheckpoint` (e.g., version strictly increases by call count; a waiter parked before a burst observes a change).
  - `mvn -B -ntp -f core/pom.xml test -Dtest=ExecutionCancellationTokenModuleTest` green.
- size: one class + its test
- backward-compat impact: **none.** `checkpointVersion` is private; `LxCancellationTokenInt` contract unchanged.

### Step fix-03 — Wire cancellation thread tracking so interrupt escalation works (D19 RESOLVED: enable)
- id: fix-03
- stage: implementation
- title: Call `trackCurrentThread`/`untrackCurrentThread` on the worker execution path
- goal: `requestCancellation(reason)` (single-arg, `interruptThreads=true`) and the shutdown escalation phase (`ExecutionManagerModule.java:558`) actually interrupt threads executing engine work, as documented at `ExecutionCancellationToken.java:153-154,277-279`. User decision D19 (2026-12-15): ENABLE.
- depends_on: []
- touches: [execution/TaskRunExecutionSupport.java (primary candidate — token fetched at :189), possibly execution/ExecutionWorkerPoolModule.java or the ExecutionTask wrapper; core/src/test/java/io/github/dp3510/core/execution/ExecutionEngineIntegrationTest.java or a focused new test]
- inputs: [research/execution-notify-cancel.md claim E (dead-code verdict); execution/ExecutionCancellationToken.java:280-314; execution/TaskRunExecutionSupport.java:57-90,191-260]
- outputs: [modified execution source file(s), regression test]
- acceptance:
  - Every thread that executes a `TaskRun` registers itself via `trackCurrentThread()` on the task/workload cancellation token before running user code and calls `untrackCurrentThread()` in a `finally`. Implementer chooses the narrowest correct site (the token must be the concrete `ExecutionCancellationToken`, not just `LxCancellationTokenInt` — the interface deliberately does not expose tracking); document the choice in the step notes.
  - Regression test: a task blocked in `awaitCheckpoint`/sleep is interrupted when `requestCancellation(reason)` (single-arg) or shutdown escalation runs; `getTrackedThreadCount()` returns to 0 after task completion (no leak of tracked threads).
  - `mvn -B -ntp -f core/pom.xml test -Dtest=<execution tests>` green.
- size: one call-site concern + test
- backward-compat impact: **observable behavioral change — user-approved via D19 (RESOLVED: enable).** Interrupt escalation was documented but inert; enabling it makes `requestCancellation(reason)` interrupt worker threads — the user explicitly approved this on 2026-12-15. Tasks that ignore interrupts are unaffected (cooperative model preserved). No signature change.

### Step fix-04 — SecretManager rotation and clear/copy race fixes
- id: fix-04
- stage: implementation
- title: Zero replaced secrets on `put` and eliminate the partially-cleared-secret race
- goal: `SecretManagerModule` never leaves a replaced `char[]` live in heap, and `get`/`use`/`useAndClear` can never return a partially zeroed array.
- depends_on: []
- touches: [secrets/SecretManagerModule.java, core/src/test/java/io/github/dp3510/core/secrets/SecretManagerModuleTest.java]
- inputs: [research/network-secrets-security.md claim M; secrets/SecretManagerModule.java:30-45,70-80,90-100,115-130,140-180]
- outputs: [modified SecretManagerModule.java, extended SecretManagerModuleTest]
- acceptance:
  - `put` zeroes the previously stored array (fetched via `SECRETS.put` return or `replace`) before/with replacement — old secret material does not remain live.
  - The copy-vs-clear race is closed: either all access paths synchronize on one lock, or stored arrays are never mutated after publication (e.g., remove/clear swap in a fresh zeroed/absent entry and zero the removed array only after no copier can hold it — implementer picks the simplest correct scheme consistent with `ConcurrentHashMap` usage and the existing wipe-on-remove semantics). `get`/`use`/`useAndClear` must always return a fully populated copy or a not-found error.
  - Regression tests: (a) **deterministic primary assertion** — reflection probe on the private `SECRETS` map (existing test style permits reflection): grab the stored `char[]`, call `put` with a replacement, assert the previously stored array is all `'\0'`; (b) **bounded stress** — a concurrent remove-during-`get` loop asserting no partially zeroed copy is ever returned; labeled bounded stress because the pre-fix window is nanoseconds (post-fix the assertion is deterministically stable — the stress is a regression guard, not the proof).
  - `mvn -B -ntp -f core/pom.xml test -Dtest=SecretManagerModuleTest` green.
- size: one class + test
- backward-compat impact: **none on API.** Slight serialization cost on secret access (acceptable — secrets are not hot-path). `get()` copy lifecycle contract unchanged.

### Step fix-05 — HTTP response body size cap (D10 RESOLVED: configurable cap)
- id: fix-05
- stage: implementation
- title: Bound `HttpResponseBodyReaderModule` buffering with a configurable size cap
- goal: A malicious or buggy peer cannot exhaust heap via an unbounded or slow-drip response body; the `toByteArray()` double copy is addressed if the chosen design permits. User decision D10 (2026-12-15): option (a) — configurable byte cap with safe default.
- depends_on: []
- touches: [tools/network/HttpResponseBodyReaderModule.java, tools/network/NetworkRequestSenderModule.java, config module selected by D10 (e.g., modules/PerformanceTuningModule.java or a network config), core/src/test/java/io/github/dp3510/core/tools/network/NetworkRequestSenderModuleTest.java (extend — no dedicated body-reader test exists)]
- inputs: [research/network-secrets-security.md claim J; tools/network/HttpResponseBodyReaderModule.java:39-51; tools/network/NetworkRequestSenderModule.java:599-675]
- outputs: [modified network sources + additive config field, regression test]
- acceptance:
  - Implement D10 option (a): a configurable maximum response-body byte cap via an additive env-config field (config module per repo pattern — `*Configurations` + `builders/env/*` + `Parse.toX`), with a safe generous default (recommendation: named constant ~1 GB or equivalent high bound) preserving behavior for all realistic responses.
  - Exceeding the cap fails the request with a clear `ProcessingResult.error` (WARNING/ERROR per convention), the reader thread is closed/interrupted on the same cleanup path as the stall timeout (`NetworkRequestSenderModule.java:650-656`), and partial buffered data is discarded — no truncated body is ever returned as success.
  - Regression test: oversized/chunked-forever body is rejected at the cap; slow-drip within cap still governed by existing stall timeout; `NetworkRequestSenderModuleTest` extended (no dedicated body-reader test exists).
  - `mvn -B -ntp -f core/pom.xml test -Dtest=NetworkRequestSenderModuleTest` green.
- size: one concern across two network classes + config + test
- backward-compat impact: **approved behavior change (D10 RESOLVED).** Additive config field is safe; responses above the cap now fail — consumers proxying very large payloads must raise the configured limit.

### Step fix-06 — GC rate-limit check-and-record atomicity
- id: fix-06
- stage: implementation
- title: Merge `GcControllerModule` window check, cooldown, and recording under one `POLICY_LOCK` critical section
- goal: Concurrent `evaluateGcRequest` callers cannot exceed `PERF_GC_REQUEST_MAX_PER_WINDOW` or bypass `PERF_GC_REQUEST_COOLDOWN_MS`.
- depends_on: []
- touches: [modules/perf/GcControllerModule.java, core/src/test/java/io/github/dp3510/core/modules/perf/GcControllerModuleTest.java]
- inputs: [research/memory-gc-oom.md claim G (TOCTOU at :230-246); modules/perf/GcControllerModule.java:193-257,302-311; existing GcControllerModuleTest builder pattern via PerformanceTuningModuleBuilder(EnvironmentModule.of(overrides))]
- outputs: [modified GcControllerModule.java, extended GcControllerModuleTest]
- acceptance:
  - The window-size check, cooldown check/update, and `ALLOWED_REQUEST_TIMES_MILLIS.addLast` recording happen inside a single `synchronized (POLICY_LOCK)` section (or an equivalent atomic structure); `ProcessingResult` construction stays outside the lock per T-0002 — compute allow/deny inside, build the result after release, exactly as the current code already does for the size read (`:228-235` comment).
  - Regression test: N concurrent `evaluateGcRequest` calls with `PERF_GC_REQUEST_MAX_PER_WINDOW=k` produce exactly k allows (deterministic post-fix); cooldown denies immediate second requests.
  - `mvn -B -ntp -f core/pom.xml test -Dtest=GcControllerModuleTest` green.
- size: one method region + test
- backward-compat impact: **none.** Verdict semantics unchanged; only the race is closed. Slightly longer lock hold (deque ops only, still no I/O/logging inside).

### Step fix-07 — Bound perf metric series retention (D18 RESOLVED: evict on close)
- id: fix-07
- stage: implementation
- title: Evict closed series from `PerfMetricsRegistryModule.SERIES` on `closeScope`
- goal: Per-taskRun scope keys (`ExecutionTaskLogSupport.taskScopeKey`) cannot accumulate closed series forever. User decision D18 (2026-12-15): option (a) — evict on scope close; aggregate remaining per-scope data to workload level first if the design requires.
- depends_on: []
- touches: [modules/perf/PerfMetricsRegistryModule.java, possibly modules/perf/WorkloadMetricSeries.java, core/src/test/java/io/github/dp3510/core/modules/perf/PerfMetricsRegistryModuleTest.java]
- inputs: [research/memory-gc-oom.md claims F/I.2; modules/perf/PerfMetricsRegistryModule.java:81,126,254-262,412-434; execution/ExecutionTaskLogSupport.java:270-285; existing PerfMetricsRegistryModuleTest recordElements/closeScope/fetchSeriesSnapshot driver]
- outputs: [modified perf sources (+ optional package-private/test-visible series-count accessor — additive, safe), extended PerfMetricsRegistryModuleTest]
- acceptance:
  - Implement D18 option (a): on `closeScope`, after `series.close()` succeeds and `PERSISTENCE.recordScopeClosed` has fired, remove the series from `SERIES` (evict). If per-scope aggregates are still needed at workload level, fold them into the workload series / persisted summary BEFORE eviction — implementer verifies whether any read path requires the closed series post-close and documents the choice.
  - `SERIES` is private (`:81`) behind `SERIES_LOCK` with no size accessor — the boundedness assertion needs an observation seam: add an additive package-private `seriesCount()`/size accessor (preferred, matches repo's quiet-internal-helper style) or use reflection in the test.
  - Regression test: open/close cycle over many unique scope keys leaves the observed series count bounded; `recordScopeClosed` persistence still fires before any eviction.
  - `mvn -B -ntp -f core/pom.xml test -Dtest=PerfMetricsRegistryModuleTest` green.
- size: one registry class + test
- backward-compat impact: **approved behavior change (D18 RESOLVED).** Closed scopes are evicted — `getSeries`/metric queries for closed scopes return not-found where they previously returned data (the ":432 stays queryable until unregistered" comment must be updated). Workload-level aggregates remain available per the fold-in requirement.

### Step fix-08 — Terminal survives `Error` on both the loop path and the command-thread path
- id: fix-08
- stage: implementation
- title: Catch `Throwable` in `TerminalModule`'s command loop AND in `TerminalCommandControllerModule.executeCommand`
- goal: An `Error` thrown by a command's `processing()` (e.g., OOM inside `$ gc`) no longer kills the `terminal-command-<name>` thread unlogged, and an `Error` inside `processTerminalInput`/scanner/file-logging paths no longer kills the terminal thread; commands remain accepted afterwards.
- depends_on: []
- touches: [terminal/TerminalModule.java, terminal/TerminalCommandControllerModule.java (`executeCommand` catch at ~:228), core/src/test/java/io/github/dp3510/core/terminal/TerminalModuleTest.java, core/src/test/java/io/github/dp3510/core/terminal/TerminalCommandControllerModuleTest.java]
- inputs: [research/memory-gc-oom.md claim H; research/concurrency-contracts-time.md claim T (command-thread row: `executeCommand` catches `Exception` not `Throwable`); terminal/TerminalModule.java:326-345; terminal/TerminalCommandControllerModule.java:104-111,220-240; verification critic F1 — commands run on a dedicated thread via `startCommand`, NOT inside the TerminalModule loop]
- outputs: [modified TerminalModule.java + TerminalCommandControllerModule.java, regression tests in both test classes]
- acceptance:
  - `TerminalModule.java:326-345` loop catches `Throwable` (or `Exception` + `Error`), logs via `ProcessingResult.error(LogStatus.EXCEPTION, "...", t)` — matching the worker-pool precedent at `ExecutionWorkerPoolModule.java:419` — and continues the loop. Do NOT add OOM-specific degraded-state machinery here (that is decision D4).
  - `TerminalCommandControllerModule.executeCommand` (~:228) likewise catches `Throwable` around `command.processing()`, logs the same way, and still runs its existing `finally` cleanup (`activeInputCommand*` state, thread self-clear). The Error must NOT escape the command thread unlogged.
  - Regression tests exercise BOTH patched paths: (a) a loop-path Error injected via an existing seam (e.g., `FileLoggingControllerModule.recordTerminalSessionInput` throwing, per `TerminalModule.java:365-368`) → loop survives and accepts next input; (b) a registered test `LxCommandInt` whose `processing()` throws an `Error` subclass → error is logged via `ProcessingResult.error`, the command thread's finally cleans active-command state, and a subsequent command still executes.
  - `mvn -B -ntp -f core/pom.xml test -Dtest='TerminalModuleTest,TerminalCommandControllerModuleTest'` green.
- size: two one-line-class catch changes + tests (same defect class — Error escaping operational loops)
- backward-compat impact: **none.** Both paths previously died/leaked unlogged on `Error`; now they log and survive — strictly more available. No signature change.
- note: shares `TerminalCommandControllerModule.java` with fix-09 — fix-09 MUST run after this step (declared via depends_on) to avoid same-file conflicts.

### Step fix-09 — Move `ProcessingResult` construction out of `COMMAND_LOCK`
- id: fix-09
- stage: implementation
- title: Fix T-0002 violation in `TerminalCommandControllerModule.startCommand`
- goal: No `ProcessingResult` is constructed while holding `COMMAND_LOCK` (`TerminalCommandControllerModule.java:99-101`).
- depends_on: [fix-08]
- touches: [terminal/TerminalCommandControllerModule.java, core/src/test/java/io/github/dp3510/core/terminal/TerminalCommandControllerModuleTest.java]
- inputs: [research/concurrency-contracts-time.md claim S2; terminal/TerminalCommandControllerModule.java:90-135,220-240]
- outputs: [modified TerminalCommandControllerModule.java, regression/inspection verification]
- acceptance:
  - The "command already active" check computes a boolean/deferred outcome inside `synchronized (COMMAND_LOCK)`; the `ProcessingResult.error(...)` is constructed after monitor release (same deferred-failure pattern used in `TerminalSessionCaptureControllerModule` and `TaskLogSessionControllerModule`). `commandThread.start()` and the scanner/active-command mutations stay inside the lock.
  - Verification: explicit grep inspection — `grep -n "ProcessingResult" core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandControllerModule.java` must show no `ProcessingResult.success|error|...` construction between the `synchronized (COMMAND_LOCK) {` opener and its matching close (manual inspection of the listed line numbers is the check; there is no automated lock-discipline lint). `mvn -B -ntp -f core/pom.xml test -Dtest=TerminalCommandControllerModuleTest` green.
- size: one method restructure
- backward-compat impact: **none.** Identical return values and log output, only lock-hold scope shrinks.

### Step fix-10 — Isolate shutdown sequence steps
- id: fix-10
- stage: implementation
- title: Give each `ShutdownControllerModule.shutdown` step its own failure isolation
- goal: A `RuntimeException` from `performanceMonitor.stop()` can no longer skip perf-module stop, file-logging stop, or `SHUTDOWN_HANDLER.shutdown(status)` (System.exit).
- depends_on: []
- touches: [lifecycle/ShutdownControllerModule.java, lifecycle tests]
- inputs: [research/registry-lifecycle-shutdown.md claim Q (defect at :53-84); lifecycle/ShutdownControllerModule.java:45-110]
- outputs: [modified ShutdownControllerModule.java, extended ShutdownControllerModuleTest]
- acceptance:
  - `drainExecutionWorkloads()` stays isolated (already is); `performanceMonitor.stop()`, `perfModule.stop()`, `fileLoggingController.stop()` each get their own try/catch logging `ProcessingResult.error(LogStatus.EXCEPTION/ERROR, "...")` and continuing; `SHUTDOWN_HANDLER.shutdown(status)` is invoked unconditionally — in a `finally` or as the last isolated step — so JVM exit is never blocked by an earlier step's failure.
  - The final `ProcessingResult` reflects aggregate failure (error if any step failed) while still returning after the handler ran.
  - Regression test: injected failing `stop()` on the monitor still results in handler invocation (existing `ShutdownControllerModuleTest` snapshot/restore pattern at `:32-47` reused).
  - `mvn -B -ntp -f core/pom.xml test -Dtest=ShutdownControllerModuleTest` green.
- size: one method restructure + test
- backward-compat impact: **none on API.** Shutdown now completes steps that previously were skipped — strictly more cleanup; the success/failure `ProcessingResult` semantics stay within existing conventions (decide success-vs-error wording consistent with repo style; do not change `success(WARNING)` semantics — see D16).

### Step fix-11 — Registry fixed-root integrity (D7 RESOLVED: option a)
- id: fix-11
- stage: implementation
- title: Harden `storeFixedRootModule` and close the `LxProgressControllerInt` typed/keyed desync
- goal: The confirmed bypass (`storeFixedRootModule(Class,String,T)` public with zero validation, reachable by any consumer via `getModule(ModuleManagerModule.class)`) and the typed/keyed desync (`LxProgressControllerInt` not a fixed-root type while `"terminal-progress-controller"` is) are resolved per user decision D7 option (a), 2026-12-15.
- depends_on: []
- touches: [core/ModuleManagerModule.java, core/ModuleManager.java (REQUIRED — see acceptance), core/ModuleManagerModuleTest.java, core/ModuleManagerRuntimeTest.java]
- inputs: [research/registry-lifecycle-shutdown.md claim O + typed/keyed divergence; core/ModuleManagerModule.java:25-95,150-330,370-420; core/ModuleManager.java:455-485]
- outputs: [modified ModuleManagerModule.java (+ModuleManager.java if needed), extended ModuleManagerModuleTest]
- acceptance:
  - Implement D7 option (a) exactly: `storeFixedRootModule(Class,String,T)` validates `isFixedRootType(type)`/`isFixedRootKey(key)` and rejects (WARNING + no mutation) anything outside the fixed-root sets; **null-module clearing of fixed roots is removed** (a null module for a fixed-root type/key is rejected, not a clear — non-fixed-root behavior of the method, if any legitimate use exists, is preserved per implementer verification); `LxProgressControllerInt.class` added to `isFixedRootType` so typed and keyed entries cannot desynchronize.
  - **Required coupling (verification critic F4):** `ModuleManager.setTerminalProgressController`/`initTerminalProgressController` (`ModuleManager.java:464-470`) currently dual-store via `storeModule(LxProgressControllerInt.class, …)` + keyed `storeFixedRootModule`. `storeModule` rejects fixed-root *types* (`ModuleManagerModule.java:~424`), so once `LxProgressControllerInt` joins `isFixedRootType`, the typed `storeModule` call becomes a silent no-op and the typed registration is dropped. Acceptance REQUIRES rerouting those paths through the 3-arg `storeFixedRootModule(Class, String, T)` (or an explicit documented exception in `storeModule`) so BOTH typed and keyed entries are written atomically; a regression test must assert `ModuleManager.getTerminalProgressController()` returns the installed instance after `setTerminalProgressController`.
  - Regression tests: bypass attempts via `getModule(ModuleManagerModule.class).storeFixedRootModule(...)` with non-fixed-root args are rejected; null-clearing a fixed root is rejected; `replaceModule`/`removeModule(LxProgressControllerInt.class,…)` rejected while keyed slot intact; bootstrap self-registration test still passes.
  - `mvn -B -ntp -f core/pom.xml test -Dtest=ModuleManagerModuleTest` (+ `ModuleManagerRuntimeTest`) green.
- size: one registry class + tests
- backward-compat impact: **approved behavior change (D7 RESOLVED, option a).** Hardening rejects mutations some consumers could previously perform (documented "(composition root only)" but unenforced) — including null-clearing of fixed roots. This is the only step in the plan that can reject previously-accepted consumer calls; user approved explicitly.

### Step fix-12 — Docs consistency pass
- id: fix-12
- stage: docs
- title: Update `docs/2.0.0/` and CHANGELOG for audit-driven behavior changes
- goal: Documentation matches post-fix observable behavior; resolved decisions are recorded, and still-OPEN decisions (D1–D6, D8–D17 — user did not decide, they gate no steps) are documented as known limitations/conventions rather than silently changed.
- depends_on: [fix-01, fix-02, fix-03, fix-04, fix-05, fix-06, fix-07, fix-08, fix-09, fix-10, fix-11]
- touches: [docs/2.0.0/**, CHANGELOG.md (entry REQUIRED — interrupt-escalation enablement, secret zeroing, ceiling enforcement, and registry-guard rejections are observable behavior changes in a public repo)]
- inputs: [all research files, sections/02-decision-points.md resolutions, sections/03-hardening-backlog.md]
- outputs: [doc updates; CHANGELOG.md entry covering shipped behavior changes]
- acceptance:
  - Docs updated for every behavior change shipped: cancellation interrupt escalation now functional (`docs/2.0.0/` execution/cancellation pages — D19 enabled), secret rotation zeroing, shutdown step isolation, GC rate-limit strictness, HTTP body cap (D10 resolved — document the new config knob + default), series evict-on-close retention (D18 resolved — document closed scopes non-queryable), registry guard rejections incl. no null-clearing of fixed roots (D7 resolved), terminal/command-thread Error survival, `EXECUTION_MODULE_MAX_WORKLOADS <= 0` = unlimited semantics (D20 resolved).
  - Still-OPEN decisions (D1–D6, D8–D17) are written into docs as documented known limitations/conventions (e.g., D6 state-track divergence authority, D15 OUTPUT_LOCK, D16 WARNING convention, D13 secret→String escapes, D12 Vault fallback status) — documentation only, no code change for these.
  - `git diff --check` clean.
- size: docs only
- backward-compat impact: none.

### Step fix-13 — Full verification sweep
- id: fix-13
- stage: tests
- title: Run the complete CI-equivalent gate and collect evidence
- goal: Prove the whole change set passes the exact CI command before publication.
- depends_on: [fix-01..fix-12]
- touches: []
- inputs: [all prior steps]
- outputs: [verification evidence appended to STATUS.md]
- acceptance:
  - `git diff --check` clean (incl. `git diff --check origin/dev...HEAD` equivalent once committed).
  - `mvn -B -ntp -f core/pom.xml clean verify` from repo root exits 0 (compile `-Xlint:all -Werror` + surefire + jacoco).
  - STATUS.md verification log records command, date, result.
- size: verification only
- backward-compat impact: none.

### Step pub-01 — Publication prep: land the ci.yml `dev`-trigger change on `dev` first
- id: pub-01
- stage: implementation
- title: Commit the CI dev-trigger change on `dev` before fix commits
- goal: The repo's "green CI on dev" publication gate is real — committed `.github/workflows/ci.yml` on `dev` must trigger on pushes/PRs to `dev` (it currently triggers only on `main`).
- depends_on: [user confirmation of ownership of the uncommitted edit — see note]
- touches: [.github/workflows/ci.yml]
- inputs: [PLAN.md §12; `.github/workflows/ci.yml` working-tree modification on the `main` checkout adding `dev` to `on.push.branches`/`on.pull_request.branches` (`[main]` → `[main, dev]`); verification critic F2]
- outputs: [first commit on `dev` containing the ci.yml trigger change]
- acceptance:
  - The ci.yml dev-trigger edit (already present uncommitted in the working tree on `main`) is carried onto `dev` and committed as the FIRST publication commit, message per style e.g. `Trigger CI on dev branch pushes.` Ownership of this pre-existing uncommitted user edit MUST be confirmed with the user at the approval gate before it is swept into an initiative commit — do NOT commit it silently; if the user declines, the dev-CI gate cannot be satisfied and publication must escalate.
  - Implementers must switch from the current `main` checkout to `dev` preserving the dirty tree; untracked `AGENTS.md`/`orch/` are left untouched.
- size: one-file publication-prep commit
- backward-compat impact: none (CI config only).
- note: executes at publication time, before the fix commit series; listed last for schema completeness.

### Step ci-01 — Post-publication CI verification + flaky-test investigation
- id: ci-01
- stage: tests
- title: Verify GitHub CI is green on `dev` after publication; investigate the two reported test failures only if they reproduce
- goal: The "green CI on dev" gate is evidenced, and the two main-branch CI failures reported at 2026-12-15T22:07Z (`ExecutionWorkerPoolAndSchedulerTest.livePerfCeilingTightensNewAcquisitions`, `LifecycleControllerModuleTest.testConcurrentTransitionsHaveExactlyOneWinner`) are either confirmed-fixed or root-caused — both pass locally on HEAD `035aeac` and commits `2e37adc`/`035aeac` already hardened those tests; `LifecycleControllerModule.transition` was inspected and is atomic, so a stale/flaky run is the likely explanation.
- depends_on: [pub-01, fix-01, fix-02, fix-03, fix-04, fix-05, fix-06, fix-07, fix-08, fix-09, fix-10, fix-11, fix-12]
- touches: [.github/workflows/ci.yml (read-only unless a real CI defect is found — any change escalates), core/src/test/java/io/github/dp3510/core/execution/ExecutionWorkerPoolAndSchedulerTest.java, core/src/test/java/io/github/dp3510/core/execution/LifecycleControllerModuleTest.java (only if failures reproduce)]
- inputs: [PLAN.md §12 publication record, GitHub CI run for the dev push, research/execution-admission-dispatch.md + research/registry-lifecycle-shutdown.md lifecycle findings]
- outputs: [CI run URL + verdict appended to STATUS.md verification log; root-cause note if failures reproduce]
- acceptance:
  - After push to `origin dev`, the GitHub `verify` job completes green (fetch run status via `gh run list`/`gh run view` or the Actions UI; record run id + conclusion in STATUS.md).
  - The two named tests are confirmed passing in that run OR, if they fail, a root-cause analysis is produced BEFORE any code change — no speculative test "fixes". `LifecycleControllerModule.transition` atomicity was already verified; treat recurrence as a real flake signal (add bounded orchestration, never sleeps-as-sync, per mat-07 test rules).
  - If failures reproduce and are environmental (e.g., timing-sensitive on shared runners), the fix is a test-hardening commit on `dev` with the same style rules; if they indicate a production race, escalate to orchestrator — do NOT patch production code inside this step without a new approved step.
- size: one verification pass + conditional small test-hardening
- backward-compat impact: none (verification; conditional test-only changes).

---

## Step-to-defect map

| Defect # | Research ref | Step |
|---|---|---|
| 1 admission TOCTOU | execution-admission-dispatch A.1 / concurrency R2 | fix-01 |
| 2 active-run slot leak | execution-admission-dispatch A.2 | fix-01 |
| 3 checkpointVersion non-atomic | execution-notify-cancel E / concurrency R1 | fix-02 |
| 4 dead interrupt escalation | execution-notify-cancel E | fix-03 (D19 resolved: enable) |
| 5 secret put/clear races | network-secrets-security M | fix-04 |
| 6 unbounded HTTP buffering | network-secrets-security J | fix-05 (D10 resolved: configurable cap) |
| 7 GC rate-limit TOCTOU | memory-gc-oom G | fix-06 |
| 8 SERIES unbounded growth | memory-gc-oom F/I.2 | fix-07 (D18 resolved: evict on close) |
| 9 terminal/command-thread dies on Error | memory-gc-oom H + concurrency claim T | fix-08 (TerminalModule loop + TerminalCommandControllerModule.executeCommand) |
| 10 ProcessingResult inside COMMAND_LOCK | concurrency-contracts-time S2 | fix-09 |
| 11 shutdown single try/catch | registry-lifecycle-shutdown Q | fix-10 |
| 12 storeFixedRootModule bypass | registry-lifecycle-shutdown O | fix-11 (D7 resolved: option a) |
| 13 LxProgressControllerInt desync | registry-lifecycle-shutdown O | fix-11 (D7 resolved: option a) |
