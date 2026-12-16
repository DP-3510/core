# Example — batched cycle workload with data strategy and parallel tasks

A workload whose tasks run a bounded cycle loop, pull batches through
`LxBatchGeneratorInt`, run on a `COPY_PER_TASK` data strategy, and execute with
`maxParallelTasks > 1` (→ `BATCH_DISTRIBUTION`). Configuration is attached
programmatically — env vars cannot express per-workload wishes.

> Note: `LxDataHandleInt` reaches consumer code **only through
> `LxExecutionCycleInt.getData()`**, so data strategies engage for cycle tasks
> (`LxCycleProcessorInt`). A plain `LxTaskProcessorInt` task does its own data
> loading inside `processTask`.

## Wiring (same shape as the minimal example)

```java
LxExecutionManagerInt manager = ModuleManager.getExecutionManager();

ProcessingResult<String> registerResult = manager.registerWorkload(new BatchedWorkload());
if (!registerResult.getSuccess())
    return;

manager.addRunListener(registerResult.getData(), new BatchedRunListener());
manager.runWorkload(registerResult.getData());   // async; or runWorkloadSync to block
```

## Workload with configuration

```java
public class BatchedWorkload implements LxWorkloadInt {

    @Override
    public String getWorkloadId() { return "batched-workload"; }

    @Override
    public String getWorkloadName() { return "Batched workload"; }

    @Override
    public ProcessingResult<List<LxTaskInt>> fetchTasks() {
        try {
            return ProcessingResult.success(LogStatus.INFO, "Tasks fetched.",
                List.of(new FetchTask("asset-a"), new FetchTask("asset-b")));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching tasks.", e);
        }
    }

    @Override
    public LxWorkloadConfigurationInt getConfiguration() {
        // workload-level defaults for ALL aspects; tasks may override per key
        return new BatchedWorkloadConfiguration();
    }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Workload validated.", true);
    }
}
```

## Configuration — composite of aspect contracts

`LxWorkloadConfigurationInt` exposes one getter per aspect; each may return
`null` to fall through. Validators log their own failure and return `false`.

```java
public class BatchedWorkloadConfiguration implements LxWorkloadConfigurationInt {

    @Override
    public LxBatchConfigurationInt getBatch() {
        return new BatchedBatchConfiguration();
    }

    @Override
    public LxConcurrencyConfigurationInt getConcurrency() {
        return new BatchedConcurrencyConfiguration();
    }

    @Override
    public LxDataConfigurationInt getData() {
        return new BatchedDataConfiguration();
    }

    @Override
    public LxCycleConfigurationInt getCycle() {
        return new BatchedCycleConfiguration();
    }

    @Override
    public LxResourceConfigurationInt getResource() { return null; }  // advisory only
    @Override
    public LxCancellationConfigurationInt getCancellation() { return null; }

    @Override
    public ProcessingResult<Boolean> validate() {
        try {
            return ProcessingResult.success(LogStatus.INFO, "Workload configuration validated.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while validating workload configuration.", e);
        }
    }
}
```

```java
// batch aspect — 0 = unbounded/adaptive, 0 = no per-cycle cap
public class BatchedBatchConfiguration implements LxBatchConfigurationInt {

    @Override
    public int getBatchSize() { return 500; }

    @Override
    public int getMaxBatchesPerCycle() { return 0; }

    @Override
    public BatchDistributionMode getBatchDistributionMode() { return BatchDistributionMode.DYNAMIC; }

    @Override
    public boolean isDynamicRebalanceEnabled() { return true; }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Batch configuration validated.", true);
    }
}
```

```java
// concurrency aspect — wishes are clamped by the composed ceiling
// (task > workload > EXECUTION_MODULE_* > perf constraints > cores);
// preferredWorkerCount is a hint only, never authoritative
public class BatchedConcurrencyConfiguration implements LxConcurrencyConfigurationInt {

    @Override
    public int getMaxParallelTasks() { return 4; }   // clamped by EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD (default 4)

    @Override
    public int getMaxParallelSubtasks() { return 2; }

    @Override
    public int getPreferredWorkerCount() { return 0; } // no preference

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Concurrency configuration validated.", true);
    }
}
```

```java
// data aspect — COPY_PER_TASK gives every task its own copy of the dataset
public class BatchedDataConfiguration implements LxDataConfigurationInt {

    private final LxDataSourceInt source = new AssetDataSource();

    @Override
    public DataStrategyType getDataStrategy() { return DataStrategyType.COPY_PER_TASK; }

    @Override
    public String getSourceId() { return "asset-dataset"; }

    @Override
    public LxDataSourceInt getSource() { return this.source; }

    @Override
    public boolean isReloadPerTask() { return false; }

    @Override
    public boolean isReloadPerCycle() { return false; }

    @Override
    public boolean isDataReusedAcrossTasks() { return true; } // load base once, copy per task

    @Override
    public ProcessingResult<Boolean> validate() {
        return this.source.validateSource(null);
    }
}
```

```java
// cycle aspect — bounded loop; -1 would mean unbounded (capped by
// EXECUTION_MODULE_MAX_CYCLES when that global is >= 0)
public class BatchedCycleConfiguration implements LxCycleConfigurationInt {

    @Override
    public long getMaxCycles() { return 3; }

    @Override
    public long getCycleIntervalMillis() { return 0; }    // no delay between cycles

    @Override
    public long getMaxDurationMillis() { return 0; }       // 0 = unlimited

    @Override
    public LxCycleTerminationConditionInt getTerminationCondition() { return null; }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Cycle configuration validated.", true);
    }
}
```

## Data source — opaque dataset

```java
public class AssetDataSource implements LxDataSourceInt {

    @Override
    public String getSourceId() { return "asset-dataset"; }

    @Override
    public ProcessingResult<Object> load() {
        try {
            // the engine treats the dataset as an opaque Object —
            // consumers cast it back inside their own processors
            return ProcessingResult.success(LogStatus.INFO, "Dataset loaded.", fetchAssets());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading dataset.", e);
        }
    }

    @Override
    public ProcessingResult<Object> copyData(Object source) {
        try {
            // COPY_PER_TASK calls this once per task — return an isolated copy
            return ProcessingResult.success(LogStatus.INFO, "Dataset copied.",
                new ArrayList<>((List<String>) source));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while copying dataset.", e);
        }
    }

    @Override
    public ProcessingResult<Object> reload() {
        // RELOAD_PER_TASK calls this before each task/cycle; may delegate to load()
        return load();
    }

    @Override
    public ProcessingResult<Boolean> validateSource(Object data) {
        try {
            return ProcessingResult.success(LogStatus.INFO, "Dataset validated.", data != null);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating dataset.", e);
        }
    }
}
```

## Task — cycle processor + batch generator

```java
public class FetchTask implements LxTaskInt, LxCycleProcessorInt, LxBatchGeneratorInt {

    private final String assetId;

    public FetchTask(String assetId) {
        this.assetId = assetId;
    }

    @Override
    public String getTaskId() { return "fetch-" + this.assetId; }

    @Override
    public LxTaskConfigurationInt getConfiguration() { return null; }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Task validated.", true);
    }

    // one call per cycle iteration; the engine owns the loop bounds,
    // interval sleeps, termination-condition checks, and per-cycle data reload
    @Override
    public ProcessingResult<Boolean> processCycle(LxExecutionCycleInt cycle, LxExecutionContextInt context) {
        try {
            LxDataHandleInt data = cycle.getData();   // COPY_PER_TASK handle for this task

            while (hasNextBatch(data, context).getSuccess()) {
                ProcessingResult<Object> batchResult = fetchNextBatch(data, context);
                if (!batchResult.getSuccess())
                    break;

                Object batch = batchResult.getData();          // opaque — cast to your type
                processBatch(batch, context);

                // quiet-path consumer metrics — aggregated per task/workload scope
                context.getMetrics().incrementCounter("fetch.batches", 1);
            }

            // cooperative early exit — ends the loop after THIS cycle (TERMINATED)
            // cycle.requestEarlyTermination("done-for-now");

            return ProcessingResult.success(LogStatus.INFO,
                "Cycle [" + cycle.getCycleIndex() + "] finished.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing cycle.", e);
        }
    }

    // LxBatchGeneratorInt — the task itself is the batch generator role.
    // Reserved consumer-facing contract: the engine never calls these
    // methods; the task invokes them itself inside processCycle above.
    @Override
    public ProcessingResult<Boolean> hasNextBatch(LxDataHandleInt data, LxExecutionContextInt context) {
        try {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "Batch availability checked.", data != null);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking batches.", e);
        }
    }

    @Override
    public ProcessingResult<Object> fetchNextBatch(LxDataHandleInt data, LxExecutionContextInt context) {
        try {
            // pull the next partition/batch out of the strategy-produced handle
            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "Next batch fetched.", data.fetchPartition(0).getData());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching batch.", e);
        }
    }
}
```

With `maxParallelTasks=4` the resolver selects `BATCH_DISTRIBUTION` (work-conserving
dispatch across workers); `maxCycles=3` bounds the loop. Resolved values are
visible read-only via `context.getProfile()` inside `processCycle` — see
[contracts.md](../contracts.md#lxexecutionprofileint--resolved-per-task-profile).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
