# 03 — Hardening backlog (potential risks → future work)

Non-blocking inventory of every POTENTIAL RISK / accepted-design / minor item from the six research artifacts. None of these are implementation steps in this initiative unless the user promotes one via a decision in `sections/02-decision-points.md`. Ordered roughly by value/risk. Each entry: what, evidence, suggested future shape.

## Priority A — correctness-adjacent, small effort

1. **B-OUTCOME-RACE / B-LATE-NOTIFY** — covered by decisions D1/D2; if approved they become small follow-up steps in `execution/`.
2. **B-UNREGISTER-TOCTOU** — `ExecutionManagerModule.unregisterWorkload` scan-then-remove not atomic (`:216-223`); a `runWorkload` can pass `registeredWorkloads.get` between scan and remove → run for unregistered workload. Benign for correctness (run finalizes normally) but weakens the contract. Fix: single-lock or `computeIfAbsent`-style check, or document. Evidence: `research/execution-admission-dispatch.md` A.8.
3. **B-DIRECT-POOL-SHUTDOWN** — public `workerPool.shutdown()` outside `requestGlobalShutdown` purges queued runnables via `shutdownNow` (`ExecutionWorkerPoolModule.java:230-260`) → slots never consumed → run hangs in `activeRuns` until `forceFinalizeRun` (only reachable via `requestGlobalShutdown`). Fix direction: document that pool shutdown is manager-owned, or route through manager. Evidence: A.5b.
4. **B-WORKER-ERROR-SLOT** — `runSubmittedTask` outer catch is `Exception`-only (`ExecutionWorkerPoolModule.java:427`); an `Error` from `acquirePermit` skips slot consumption → indefinite wait. Fix: `catch (Throwable)` mirroring fix-08 pattern + slot-consume in finally. Small, internal — strong follow-up candidate. Evidence: A.5b/B.5.
5. **B-PERMIT-FREE-ON-CANCEL** — on cancel/shutdown, `acquirePermit` failure still runs the task with `permitHeld=false` (`ExecutionWorkerPoolModule.java:410-417`) — documented intent for exactly-once notification, but concurrency ceiling unenforced on that path. Document or gate. Evidence: B.6.
6. **B-TERMINAL-VISIBILITY** — `TerminalModule.consoleController`/`terminalThread`/`terminalScanner` non-volatile; `setConsoleController` (`:78-82`) unsynchronized → unsafe publication to terminal thread. Fix: volatile fields or synchronize setter. Small. Evidence: concurrency R3.
7. **B-CMD-THREAD-ERROR** — `TerminalCommandControllerModule.executeCommand` catches `Exception` not `Throwable` (`:229`); an `Error` escapes (state cleaned in finally, but no error log). Pair with fix-08 theme. Evidence: concurrency claim T.
8. **B-TASKFAILED-WRITE** — `TerminalProgressCommandAdapter.taskFailed` written by worker, read after `join()` — relies on join happens-before; make volatile for safety. Trivial. Evidence: concurrency R13.

## Priority B — resource/lifecycle hygiene

9. **B-SCOPE-REGISTRY-LEAK** — `MemoryScopeRegistry.SCOPES` has no removal API (`MemoryScopeRegistry.java:27,38`); dormant today (no production `beginScope` callers) but a designed leak once wired. Add removal/clear API when memory scopes get adopted. Evidence: memory-gc-oom F.
10. **B-SHARED-STATES-LEAK** — `InterruptibleInputStreamModule.SHARED_STATES` static `IdentityHashMap` retains every wrapped stream; verify removal on close (research flagged "needs close() audit"). Evidence: memory-gc-oom I.3, concurrency R10.
11. **B-STOP-NO-AWAIT** — all perf `stop()`s + `PerformanceMonitorModule.stop()` call `shutdown()` without `awaitTermination`/`shutdownNow`; hung tick survives stop (daemon → JVM-exit safe). Minor. Evidence: memory-gc-oom I.4, concurrency claim T.
12. **B-NONDAEMON-THREADS** — `terminal-thread` default non-daemon (pins JVM unless `daemonThread=true`); `terminal-progress-task-<name>` non-daemon worker pins JVM if task ignores interrupts; `app-activity-watchdog` stop has no join; `interruptible-input-reader` pump leaks per stream. Review daemon defaults + join on stop. Evidence: concurrency claim T.
13. **B-TASKRUNSTATES-RESURRECT** — `ExecutionSchedulerModule.taskRunStates` CHM get→check→put (`:148-160`) and `releaseWorkload` remove can race `markTaskRunFinished` put → bookkeeping resurrection (diagnostic-only). Evidence: concurrency R14.
14. **B-EXEC-METRICS-LOCKING** — `ExecutionMetricsRegistryModule.seriesByScope` values (`ExecutionMetricSeries`) mutable counters — locking verification open (R7); `WorkloadMetricSeries` assumed locked (R5). Audit read/write paths, add test if needed.
15. **B-WALL-CLOCK-WINDOWS** — `ExecutionMetricsRegistryModule.maybeWriteMetricsFileLine:478-484` and `GcControllerModule` window bookkeeping use wall clock for throttles (negligible drift; nanoTime used correctly elsewhere). Cosmetic consistency.
16. **B-STATIC-REGISTRY-RESET** — decision D14; additive test hook candidate.

## Priority C — security/policy (mostly decision-gated, see sections/02)

17. **B-VAULT-FALLBACK** — D12: TrustEveryOne fallback for Vault fetch; opt-in flag candidate.
18. **B-VAULT-PATH-LOG** — vault secret *path* embedded in request URI path survives `sanitizeUri` → appears in failure messages/progress names (`VaultServerAdapterModule.java:71-72`, `NetworkRequestSenderModule.java:333,447-449`). Cheap mitigation: classify path as sensitive in progress naming or strip to last segment. Small step candidate.
19. **B-EXCEPTION-ECHO** — `deepestCause.getMessage()` echoed verbatim into logs (`NetworkRequestSenderModule.java:303-310`); a JDK/consumer exception containing secrets propagates. Consider scrubbing or documenting trust boundary.
20. **B-ENV-HEURISTIC** — `isSensitiveName` name-heuristic misses tokens under non-matching env names (`$ env-list` prints full value). Document limitation; optionally add explicit sensitive-name list config.
21. **B-SECRET-STRINGS** — D13: unavoidable String escapes; document.
22. **B-TRUST-BOUNDARIES** — env vars trusted wholesale; Vault `JsonNode` responses trusted as secret material (unchecked size/content); blocking `SecretAction` callbacks hold caller thread. Document trust model.

## Priority D — architectural / design-level (need dedicated initiatives)

23. **B-OOM-DEGRADED** — D4: no OOM handling/degraded state; report-path allocation under OOM.
24. **B-TASK-ISOLATION** — D5: cooperative-only cancellation.
25. **B-STATE-CONSOLIDATION** — D6: three divergent state tracks; consolidation is API-visible.
26. **B-LIFECYCLE-GATING** — D9: no Core-level lifecycle enforcement, shutdown guard, TERMINATED state, bootstrap rollback; concurrent bootstrap unguarded.
27. **B-REGISTRY-MUTATION-DURING-SHUTDOWN** — consumer `replaceModule` can swap modules mid-drain (no state gate). Part of D9 scope.
28. **B-HTTP-STREAMING** — D10 option (b): true streaming body API — separate design.
29. **B-RETRY-TAXONOMY** — D11 option (b): failure-class-aware retry (idempotency, TLS/auth no-retry).
30. **B-OUTPUT-LOCK-IO** — D15: OUTPUT_LOCK over blocking sink I/O — architectural.
31. **B-NO-RSS-METRIC** — JVM heap% can't see container OOM-kill pressure; no process-RSS metric anywhere. Consider OS-level metric (OperatingSystemMXBean) in perf package — additive.
32. **B-SEM-FAIRNESS / PERMIT-DEMAND** — non-fair `Semaphore` (`ExecutionWorkerPoolModule.java:85`) allows acquisition-order starvation; `acquirePermit` demand `Integer.MAX_VALUE` for `maxConcurrency<=0` grants whole remaining ceiling to one owner (`:122`). Tune if starvation observed.
33. **B-PROGRESS-SLOW-LEAK** — `PerfMetricsRegistryModule` fixed by fix-07; `TerminalProgressModule` blink threads exit on final/dead/interrupt (verified OK). `SHARED_STATES` covered in #10.

## Priority E — process/quality

34. **B-TEST-GAPS** — missing coverage: concurrent workload admission (fix-01 adds), worker-pool shutdown mid-execution, exactly-once under concurrent failure, secret replace/get race (fix-04 adds), HTTP size exhaustion (fix-05 adds if cap), partial bootstrap failure, repeated shutdown, OOM paths. No jcstress/stress harness; no `ModuleManager` concurrent-access test. Consider a small concurrency test utility as tests accumulate.
35. **B-API-GATE** — D17: japicmp/revapi CI gate (beta-to-beta baseline).
36. **B-DOCS-CONVENTIONS** — D15/D16 + docs consistency (fix-12 covers shipped changes; broader docs audit can follow).
37. **B-TEST-ISOLATION** — manual save/restore pattern leak-prone across ~95 test files; D14 hook would help; alternatively a shared `ModuleManagerTestSupport` base.

38. **B-VAULT-SECRET-WIPE-GAP** — `VaultServerAdapterModule.fetchSecrets` assigns `secretPath`/`secretToken` locals only AFTER both `secretManager.get()` calls return; any throwable (not just Error) between the two `get()`s leaves the first secret's `char[]` unwiped in the finally-block `Arrays.fill` (mat-09d VaultServerAdapterErrorPathTest pins `assertNotWiped`). Fix: assign each local immediately after its own `get()` returns so the finally wipe sees it. Small, security-relevant — strong follow-up candidate.
39. **B-DNS-STAGE-TAXONOMY** — real async `java.net.http` path surfaces `ConnectException` caused by `UnresolvedAddressException` for unresolvable hosts → classified `[connect]`, not `[dns-resolve]` (mat-09f NetworkLoopbackFailureMatrixTest characterization). `DNS_RESOLVE` stage reachable only via stubbed `UnknownHostException`. Decide whether `inferStage` should map `UnresolvedAddressException` → DNS_RESOLVE or document `[connect]` as correct for the real stack.

## Explicitly verified NON-issues (do not re-audit)

- CAPTURE_LOCK ABBA — verified fixed with regression test (`TerminalSessionCaptureDeadlockTest`).
- Duplicate workload IDs, failed-init-after-registration, counter underflow/double-release, concurrent completion+removal, rejected-dispatch hang, worker survival, queue capacity, permit exactly-once, dynamic concurrency limits, lifecycle transition table, invalid transitions via controller, cancel reason preservation/idempotency, awaitCheckpoint race, cancel during finalization, notification exactly-once machinery (all CAS guards), config atomicity, nanoTime usage, HTTP request-side buffering, TLS default/custom builders, retry boundedness of RETRY_ONCE, temp files, GC monitor bounds, DisableExplicitGC detection honesty, secrets wipe-on-remove/useAndClear, ProcessingResult-outside-lock discipline in audited controllers.

## mat-03 residuals (2026-12-16, deferred LOWs — see research/p1-exit-review.md)

- **R-2** — `forceFinalizeRun` aggregates outcomes before the per-task claim loop (`ExecutionManagerModule` ~:959 vs ~:975): a straggler completing in-window keeps COMPLETED outcome but counts failed in the synthetic FAILED aggregate. Cosmetic divergence in a forced result only.
- **R-3** — `AsyncFileLogSinkModule.close()`: interrupted `join()` reports the tail then `finally -> closeDelegate()` can close the delegate while `drainAfterInterrupt` still live-writes; `delegate.print` may race `delegate.close()`. LOW.
- **R-1** — FIXED by **ki-16** (APPROVED): scoped catch(Throwable) around acquirePermit + permitHeld=false fall-through.
- **R-4 (new, from ki-16 review)** — `acquirePermitUnits`: OOM during `WorkerPermit` construction after `tryAcquire` grant leaks semaphore units permanently (narrow single-allocation window). LOW, tracked.
