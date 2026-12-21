# Review — ur-14: DEV-001 regression evidence

**Verdict: APPROVED**

Reviewer: independent subagent. Date: 2026-12-16. Branch: `dev` (working tree
includes in-flight ki-*/ur-* changes — reviewed against current sources).

## Scope reviewed

`core/src/test/java/io/github/dp3510/core/execution/ExecutionManagerDispatchFailureRegressionTest.java`
(610 lines, 3 tests + fakes/helpers).

## 1. Do the tests pin the claimed branches? — YES

**Test 1 `testScheduleFailureWithZeroDispatchFailsAllSlots`** — `FailingScheduler`
(:483-536) delegates everything to a real `ExecutionSchedulerModule` except
`scheduleWorkload`, which returns `ProcessingResult.error` *without* dispatching
or notifying any slot. This is exactly the `terminalTaskCount==0` precondition.
Verified against `ExecutionManagerModule.java:531-539`: on schedule failure with
`activeRun.getTerminalTaskCount().get() == 0` the manager calls
`failAllTaskRuns(run, builtTaskRuns, "schedule-failed: " + msg)` (:537), which
routes each slot through `TaskRunExecutionSupport.failTaskRunDispatch(taskRun,
remaining, reason)` (:920-935) — the 3-arg overload records the supplied reason
as the slot errorMessage (:136-151). Assertions are branch-specific: every slot
FAILED with `errorMessage.contains("schedule-failed")` (:177), exactly 3
`onTaskRunFinished` + 1 `onWorkloadFinished(FAILED)` with totals 3/3/0
(:172-186), `processCalls==0` proving no worker ran, `runWorkload` returns
error. Non-vacuous: removing `failAllTaskRuns` would leave 0 task-finished
events and fail the count assertions.

**Test 2 `testPartialDispatchAggregatesThroughListeners`** —
`SelectiveRejectingWorkerPool` (:542-609) counts `submit()` calls on the calling
thread and rejects ordinal 1. Verified dispatch mechanics:
`ExecutionSchedulerModule.scheduleWorkload` → `scheduleByStrategy` (:394) →
`BatchDistributionStrategyModule.executeWorkload` submits **one `ExecutionTask`
per `TaskRun` synchronously in declared order** (:94-117); `run.getTaskRuns()`
is built in `fetchTasks` order (`ExecutionManagerModule:446-455`), so ordinal 1
is deterministically taskB. On submit failure the strategy calls
`failTaskRunDispatch(taskRun, remaining)` synchronously (:123) — terminal
notification fires *inside* `scheduleWorkload`, so `terminalTaskCount>0` at
return → manager takes the WARNING branch (:541-544: `"schedule returned an
error after partial dispatch; the run will finalize through listener events."`)
and still returns `ProcessingResult.success` (:546). The default rejection
reason `"Worker pool rejected the task run dispatch."`
(`TaskRunExecutionSupport:129`) contains "rejected" as asserted (:250). The two
accepted slots run on real pool workers → COMPLETED. Assertions pin exact
aggregation: 3 task-finished, 1 workload-finished, FAILED workload with
2 completed / 1 failed (:232-256), `taskB.processCalls==0`, A/C ==1. The
`maxParallelTasks=4` workload config resolves to `BATCH_DISTRIBUTION`
(`ExecutionStrategySelector:53-54`, ceiling `MAX_PARALLEL_TASKS_PER_WORKLOAD=4`
not exceeded) — confirmed by the live run log showing batch-distribution
rejection of `task-1`.

**Test 3 `testSequentialDispatchRejectionFailsEverySlotExactlyOnce`** — null
workload/task configs → `DEFAULT_MAX_PARALLEL_TASKS=1` → `SEQUENTIAL_SINGLE` →
`SequentialTaskSchedulerModule.scheduleTasks` submits **one** `ExecutionTask`
for all slots (:110-122); on rejection it calls `failTaskRunDispatch` for every
slot (:128-129) then returns error → `terminalTaskCount=2>0` → WARNING path →
`runWorkload` success. Asserts both slots FAILED exactly once with "rejected"
reason, 1 workload-finished FAILED 2/0/2, zero process calls. Matches the
exactly-once contract via `trySetTerminalOutcome`/`tryClaimTerminalNotification`
first-wins claims (`TaskRunExecutionSupport:160-185`).

## 2. Pinned line references — VERIFIED (with drift)

Report cites `ExecutionManagerModule ~:533-539` / `~:541-546`. Actual current
source: zero-dispatch `failAllTaskRuns` branch at **:532-538** (call at :537),
partial-dispatch WARNING at **:541-544**, success return at :546.
`failAllTaskRuns` itself at :920-935. Spec's older `:458-468` reference has
drifted further (ki-*/ur-* waves) — branches exist exactly as described; only
line numbers moved. Cosmetic only.

## 3. DEV-001 defect description — MATCHES

`plan/universal-registry/research/dev-defects-verification.md:7-53` verdict
ALREADY-FIXED (fix = 2.0.0 rewrite `4d3e154`), residual risk = "partial
dispatch WARNING path relies on listener aggregation … needs explicit
regression evidence (ur-14)". The three tests cover precisely the three paths
named there: zero-dispatch → `failAllTaskRuns`; partial dispatch → WARNING +
listener aggregation exactly-once; per-slot dispatch rejection → terminal
FAILED exactly once. Fix commit `4d3e154` predates a runnable engine, so
"tests fail on the pre-fix code" is satisfied structurally: assertions pin
branch-specific reason strings and exact-once counts that only the committed
implementation can produce.

## 4. Determinism — PASS

- No `Thread.sleep` in the test; the only wait is `manager.awaitTermination`
  (:192/:230/:298) which is the engine's own bounded poll loop
  (`ExecutionManagerModule:714-750`, deadline-checked, `AWAIT_POLL_SLICE`
  sleeps internally, returns `false` on timeout — asserted `getData()` true).
- Submit ordinals are deterministic: all `submit()` calls happen synchronously
  on the `runWorkload` caller thread in task-run declaration order; pool
  wrapper is fresh per test.
- `CONTINUE_INDEPENDENT` failure policy avoids FAIL_FAST races on the mixed
  outcome test. Worker execution is async but awaited via the workload latch —
  the standard pattern from `ExecutionEngineIntegrationTest` per spec.
- `@AfterEach` (:135-143) resets `ModuleManager` execution module and shuts
  down every created pool with a bounded 1000 ms timeout; tracked-pool list
  prevents leaked `execution-worker-*` threads tripping the global thread-name
  scan in `ExecutionModuleWiringTest`.

## 5. Test execution — VERIFIED INDEPENDENTLY

`mvn test`/`testCompile` is indeed blocked by unrelated in-flight work
(`ClientsModuleBuilder` now references
`ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` — ur-15 scope).
The implementer's workaround is sound: the new test's `.class` files are present
in `core/target/test-classes` (compiled 18:46 against freshly built
`target/classes` 18:44), and I re-ran the tests directly:

```
mvn -o -q surefire:test -Dtest=ExecutionManagerDispatchFailureRegressionTest
→ Tests run: 3, Failures: 0, Errors: 0, Skipped: 0 (0.207 s)
```

Surefire report: `core/target/surefire-reports/io.github.dp3510.core.execution.ExecutionManagerDispatchFailureRegressionTest.txt`.
The captured log shows each pinned branch firing: "could not be dispatched:
schedule exploded…", "schedule returned an error after partial dispatch…"
(WARNING), and "worker pool rejected the dispatch" for the sequential case.

## 6. Style — PASS (one nit)

Matches DP-3510 test conventions: import section comments, `// HELPERS`,
private static fakes implementing the SPIs, `ProcessingResult` returns inside
fakes, UPPER_SNAKE-ish structure, `@AfterEach` cleanup mirroring
`ExecutionManagerModuleTest`. Minor nits (non-blocking):
- `FakeListener.workloadLatch` (:400/:423) is created and counted down but
  never awaited — `awaitTermination` is used instead. Harmless dead field.
- Report's `~:533-539`/`~:541-546` line cites drifted ~2-5 lines; actual
  branches verified at :532-544.

## Recommendation

Accept as-is. The nits above are cosmetic and do not warrant a re-spin.
