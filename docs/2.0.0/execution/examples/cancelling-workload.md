# Example — cancelling workload

How a consumer makes work cancellable: poll the task token inside the hot loop,
handle the `awaitCheckpoint` blocking variant for long I/O, and observe run
state through `fetchWorkloadStates()` / listeners. Cancellation can arrive from
`requestWorkloadCancellation`, `requestGlobalShutdown`, `IS_APP_ACTIVE`
deactivation, or the workload's own `requestWorkloadTermination`.

## The workload — a long-running cycle task

```java
public class CancellableWorkload implements LxWorkloadInt { /* same shape as minimal */ }
```

```java
public class DownloadTask implements LxTaskInt, LxCycleProcessorInt {

    @Override
    public String getTaskId() { return "download-task"; }

    @Override
    public LxTaskConfigurationInt getConfiguration() { return null; }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Task validated.", true);
    }

    @Override
    public ProcessingResult<Boolean> processCycle(LxExecutionCycleInt cycle, LxExecutionContextInt context) {
        try {
            LxCancellationTokenInt token = context.getTaskCancellationToken();

            // 1) hot-path cooperative check — no allocation, safe per item
            if (!token.checkpoint("download-cycle-" + cycle.getCycleIndex()))
                return ProcessingResult.error(LogStatus.WARNING,
                    "Task cancelled at checkpoint, reason [" + token.getCancellationReason() + "].");

            LxDataHandleInt data = cycle.getData();
            for (int i = 0; i < data.getPartitionCount(); i++) {
                // 2) per-item checkpoint inside the loop — cheapest correct pattern
                if (!token.checkpoint("download-partition-" + i))
                    return ProcessingResult.error(LogStatus.WARNING, "Task cancelled mid-cycle.");

                downloadPartition(data.fetchPartition(i).getData(), token, context);
                context.getMetrics().incrementCounter("download.partitions", 1);
            }

            return ProcessingResult.success(LogStatus.INFO, "Cycle finished.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing cycle.", e);
        }
    }

    private void downloadPartition(Object partition, LxCancellationTokenInt token,
                                   LxExecutionContextInt context) {
        try {
            // 3) blocking long op — park on awaitCheckpoint instead of Thread.sleep;
            //    wakes on the next checkpoint, cancellation, or timeout
            ProcessingResult<Boolean> waitResult = token.awaitCheckpoint(5_000L);
            if (!waitResult.getSuccess()) {
                ProcessingResult.error(LogStatus.WARNING,
                    "Partition download interrupted: " + waitResult.getMessage());
                return;
            }

            // ... actual download work; on InterruptedException restore the flag
            // and return — the next checkpoint() observes cancellation
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while downloading partition.", e);
        }
    }
}
```

Key points:

- `checkpoint(location)` returns `false` once cancellation was requested on the
  token **or any ancestor** — the reason is available via
  `getCancellationReason()`.
- Returning an error result marks the task run failed; to end cleanly as
  *cancelled*, keep returning the checkpoint failure — the engine maps token
  cancellation to `TaskRunOutcome.CANCELLED` / workload `CANCELLED` regardless
  of which result you return after the token fired.
- `awaitCheckpoint` result contract: `success`+`data=true` → checkpoint fired;
  `success`+`data=false` → timeout elapsed (keep working); `success=false` →
  cancelled or interrupted.

## Cancelling from the outside

```java
LxExecutionManagerInt manager = ModuleManager.getExecutionManager();

ProcessingResult<String> registerResult = manager.registerWorkload(new CancellableWorkload());
ProcessingResult<String> runResult = manager.runWorkload(registerResult.getData());
String workloadRunId = runResult.getData();

// later — cooperative cancel of this run (run id OR workload id both accepted):
manager.requestWorkloadCancellation(workloadRunId, "operator-requested");

// or stop remaining work from inside workload-scoped code:
// context.requestWorkloadTermination("market-closed");

// or drain EVERYTHING (idempotent; used by $ stop / ShutdownControllerModule):
manager.requestGlobalShutdown(5_000L);
```

`EXECUTION_MODULE_CANCELLATION_ENABLED=false` rejects local cancellation
requests but never blocks global shutdown or `IS_APP_ACTIVE` deactivation.

## Observing cancellation progress

```java
// live lifecycle snapshots — states include STOP_REQUESTED / STOPPING mid-drain
ProcessingResult<List<WorkloadStateSnapshot>> states = manager.fetchWorkloadStates();
for (WorkloadStateSnapshot snapshot : states.getData()) {
    ProcessingResult.success(LogStatus.INFO,
        "Run [" + snapshot.getRunId() + "] state [" + snapshot.getState() +
        "] reason [" + snapshot.getReason() + "] cancelRequestedNanos [" +
        snapshot.getCancelRequestedAtNanos() + "] cancelAckNanos [" +
        snapshot.getCancelAcknowledgedAtNanos() + "] checkpoint [" +
        snapshot.getLastCheckpointLocation() + "].");
}

// block until every active run is terminal (or timeout)
manager.awaitTermination(30_000L);

// terminal outcome arrives via the listener — outcome CANCELLED,
// cancelledTasks counted, errorMessage carries the cancellation reason
```

Requested vs acknowledged: `cancelRequestedAtNanos > 0` means a cooperative
cancel was requested (`STOP_REQUESTED`); `cancelAcknowledgedAtNanos > 0` means
the engine observed the token at a checkpoint — the first observation hops the
lifecycle `STOP_REQUESTED → STOPPING` (`cancel-acknowledged`). A request stamp
with `0` acknowledgement means "still cancelling, or a foreign
`LxCancellationTokenInt` the engine cannot observe" — interrupt escalation
cannot reach untracked workers (one WARNING per run +
`execution.cancellation.escalation.degraded`).

If the run is force-finalized instead — abandon watchdog timeout or shutdown
drain exceeded — its outcome is `ABANDONED` ("declared terminal while the
worker may still run"), never `FAILED`; the zombie worker's late real outcome
lands in the bounded `fetchAbandonedRuns()` audit record. Permanently-blocked
workers are observe-only forever — core never kills threads.

Expected lifecycle trace for a cancelled run:
`RUNNING → STOP_REQUESTED → STOPPING → STOPPED` (or `FAILED` if a task failed
before the cancel landed; `ABANDONED` only via the force-finalize paths above).
See
[multi-task-and-cancellation.md](../multi-task-and-cancellation.md) for the full
state machine, token hierarchy, and drain semantics.

**Last verified:** 2.0.0 — 2026-12-23
