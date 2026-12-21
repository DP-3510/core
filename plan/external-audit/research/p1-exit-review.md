# P1 exit review — mat-03 correctness residual sweep

- step: `mat-03` (sections/04-maturity-program.md) — verify P1 correctness exit criteria against the post-fix tree
- date: 2026-12-16
- tree: `dev` @ `db112b9` (ki-* wave complete: fix-01..fix-13 + ki-01..ki-15 all APPROVED; 1033 tests)
- method: per-spec review pass — every Priority-A backlog item (sections/03-hardening-backlog.md §Priority A, items 1–8) verdicted FIXED-BY / DEFERRED(reason) / DECISION(id); confirmed defects cross-checked against sections/01 step-to-defect map; residual sweep of the ki-* wave hot paths (execution engine, OOM degraded mode, async file sink, secret redaction); `mvn -B -ntp -f core/pom.xml clean verify` re-run.

## Exit criteria verdict

| Criterion | Verdict |
|---|---|
| All confirmed defects fixed with regression tests | PASS — 13/13 defects mapped to fix-01..fix-11 (+pub-01/ci-01 infra), all IMPLEMENTED+APPROVED with regression tests per STATUS.md evidence logs |
| Every Priority-A backlog item resolved / deferred-with-rationale / converted-to-decision | PASS — 8/8 verdicted below; 3 carry escalation notes for the orchestrator |
| `mvn clean verify` green on dev | PASS — BUILD SUCCESS, Tests run: 1033, Failures: 0, Errors: 0 (see "Verification" below) |

## Priority-A backlog verdicts

| # | Item | Verdict | Evidence |
|---|---|---|---|
| 1 | B-OUTCOME-RACE / B-LATE-NOTIFY | DECISION(D1/D2) → FIXED-BY ki-02 | Atomic first-wins `TaskRun.trySetTerminalOutcome` (TaskRun.java:122-135, synchronized check-and-set), straggler suppression via `tryClaimTerminalNotification`, `onWorkloadFinished` on force-finalize + admission rejection via shared `tryClaimFinishedNotification` CAS (ExecutionManagerModule.java:1271). APPROVED review-ki-02 r2. |
| 2 | B-UNREGISTER-TOCTOU | DEFERRED (benign, documented here) | Still present: scan-then-remove at ExecutionManagerModule.java:226-233 vs `registeredWorkloads.get` at :267. A `runWorkload` can pass the get between scan and remove → run for unregistered workload; run still finalizes normally through the standard terminal paths. Narrow window, no correctness violation of exactly-once/ceiling invariants. Escalation candidate: single-lock or documented contract note — orchestrator decides. |
| 3 | B-DIRECT-POOL-SHUTDOWN | DEFERRED (SPI contract; doc gap noted) | `ExecutionWorkerPoolModule.shutdown(timeoutMillis)` remains public SPI (:230-261); `shutdownNow` purge of queued runnables can still strand `remainingTaskRuns` slots until `forceFinalizeRun` (shutdown path) or the opt-in abandon watchdog (ki-11, default OFF). Repair path exists but is not the default. Escalation candidate: doc warning on the SPI contract page or manager-owned routing — orchestrator decides. |
| 4 | B-WORKER-ERROR-SLOT | PARTIAL → residual R-1 (escalate) | Narrowed but not closed — see Findings R-1. Errors inside `task.run()` are now fully covered (`TaskRunExecutionSupport.runTaskRunAndNotify` catches `Throwable` :86 and `finally` always runs `completeTaskRunSlot` :93); the remaining hole is an `Error`/`OutOfMemoryError` escaping `acquirePermit` or permit bookkeeping BEFORE `task.run()` (ExecutionWorkerPoolModule.java:411-431). |
| 5 | B-PERMIT-FREE-ON-CANCEL | DEFERRED (documented intent) | Unchanged by design: permit-acquisition failure still runs the task with `permitHeld=false` (ExecutionWorkerPoolModule.java:411-417, comment documents the exactly-once rationale). Concurrency ceiling remains unenforced on that path — accepted trade-off, now also covered by the abandon watchdog when enabled. Minor doc gap: known-issues.md does not name this convention explicitly. |
| 6 | B-TERMINAL-VISIBILITY | DEFERRED (practically benign; escalate optional) | `consoleController`/`terminalThread`/`terminalScanner` still non-volatile (TerminalModule.java:34-37); `setConsoleController` (:80-82) unsynchronized. Mitigating fact verified: the setter is package-private and has NO production callers — only tests (TestSupport.java:116, TerminalModuleTest, TerminalProgressRendererResolverLifecycleTest) — so unsafe publication requires same-package misuse. Cheap fix exists (volatile ×3) if the orchestrator wants it; not applied per mat-03 "escalate, don't drive-by". |
| 7 | B-CMD-THREAD-ERROR | FIXED-BY fix-08 | `TerminalCommandControllerModule.executeCommand` catches `Throwable` (TerminalCommandControllerModule.java:249) with state cleanup in `finally`; regression test via uncaught-handler probe (review-fix-08 APPROVED). |
| 8 | B-TASKFAILED-WRITE | FIXED (verified already-safe) | `TerminalProgressCommandAdapter.taskFailed` is `volatile` (TerminalProgressCommandAdapter.java:24) — present since introduction commit 3723cb5; the audit finding was stale/already satisfied. `join()` happens-before plus volatile = double-safe. |

## Residual findings from the ki-* wave sweep

Severity: **MEDIUM** = real defect/hang vector, narrow trigger; **LOW** = cosmetic/divergence under rare interleaving; **INFO** = convention/fragility note.

- **R-1 (MEDIUM) — slot leak on `Error` escaping `acquirePermit`.** `ExecutionWorkerPoolModule.runSubmittedTask` (:407-440): the outer catch is `catch (Exception e)` (:437) plus an `OutOfMemoryError` report (:434) that does NOT run the task. An `Error` thrown by `acquirePermit` (:411) or permit bookkeeping propagates out of the `Runnable` → worker thread dies (executor replaces it) but the slot's `remainingTaskRuns` counter is never decremented → the workload hangs in `activeRuns` until `requestGlobalShutdown`'s `forceFinalizeRun` or the opt-in abandon watchdog (default OFF). Non-OOM `Error`s (e.g. `StackOverflowError`, `LinkageError`) are the residual; `Exception`s inside `acquirePermit` are already converted to error results internally (:397). Spec fix direction from backlog item 4 stands: `catch (Throwable)` on the outer catch mirroring fix-08. **Escalated — not fixed (mat-03 authorizes review, not production changes).**
- **R-2 (LOW) — force-finalize aggregate/claim window.** `ExecutionManagerModule.forceFinalizeRun` computes `aggregateWorkloadResult` at :959 BEFORE the per-slot `trySetTerminalOutcome(FAILED)` loop at :975-1001. A straggler completing between the aggregate read and its (losing) claim attempt keeps its real `COMPLETED` outcome yet is counted `failedTasks` in the delivered forced-FAILED `WorkloadRunResult`. Exactly-once holds; window is milliseconds; the result is explicitly synthetic (`errorMessage` = force reason). Cosmetic accounting divergence only.
- **R-3 (LOW) — interrupted async-sink close races delegate close.** `AsyncFileLogSinkModule.close()` (:190-238): an interrupted `thread.join()` reports the possibly-undrained tail, then `finally → closeDelegate()` closes `FileLogSinkModule` while the daemon writer may still be draining → `delegate.print` can race `delegate.close`. Data-loss caveat is documented; concurrent delegate access safety is unverified (FileLogSinkModule close/print thread-safety not audited here).
- **R-4 (INFO) — `markAbandonInterruptSent` non-atomic.** `ActiveWorkloadRun.java:95-98` is check-then-set on a volatile long. Safe today because `checkAbandonDeadline` runs only on the single watchdog thread; fragile if the watchdog is ever parallelized. `markCancellationRequested` (:81-91) already uses a proper CAS loop — asymmetric but correct.
- **R-5 (INFO) — OOM shed-guard coverage is per-call-site.** `RuntimeDegradedModeModule` guards are wired individually into `PerfMetricsFacade.record*` (14 sites), `ExecutionTaskLogSupport.emit*` (4), progress-session creation, worker/adapter/pool/terminal catches. Any FUTURE `record*`/`emit*` method must remember the guard — convention, not a defect; candidates for a package-private funnel later.
- **R-6 (INFO) — shared-worktree build fragility (process note, not a code defect).** First `mvn clean verify` attempt failed with 116 `ClassNotFoundException`/`NoClassDefFoundError` across execution/perf tests: `core/target/classes` was wiped and recompiled mid-test-phase by a CONCURRENT maven build in this shared worktree (class-file mtimes 15:34:55 fall inside the test window; a second agent's untracked `interfaces/registry/` sources appeared between runs — 313→319 compiled files). Re-run green. Not a product defect; flagged so reviewers don't misread the first run's log.

## Spec conformance notes

- No production code changed; no test files added (no residual gap met the "small safe fix" bar — all open items are deferred/escalated per spec).
- Backward compatibility: untouched.
- Escalations for the orchestrator (candidate new backlog entries or decisions, NOT silently expanded into this step): R-1 (worker-pool outer `catch (Throwable)` + slot-consume guarantee), B-UNREGISTER-TOCTOU hardening-or-doc, B-DIRECT-POOL-SHUTDOWN doc/manager-ownership note, B-TERMINAL-VISIBILITY volatile fields (optional cheap fix), B-PERMIT-FREE-ON-CANCEL known-issues doc line.

## Verification

- `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS**, `Tests run: 1033, Failures: 0, Errors: 0, Skipped: 0`, JaCoCo report + japicmp advisory report generated (2026-12-16T15:38:38+01:00, 60 s). First attempt failed on concurrent-worktree interference (R-6), not on code.
