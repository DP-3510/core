# Example — multi-task workload with per-task configuration

A workload with several heterogeneous tasks: different data strategies, cycle
bounds, and scheduling wishes per task. Task-level configuration has the highest
precedence — it overrides the workload-level defaults key by key.

## Shape

```text
portfolio-sync (workload)
  ├── prices-task      LxCycleProcessorInt — RELOAD_PER_TASK, maxCycles=-1 (unbounded),
  │                    termination condition on market close
  ├── klines-task      LxTaskProcessorInt — one-shot backfill, COPY_PER_TASK
  └── stats-task       LxCycleProcessorInt — SHARED_READ_ONLY, PARTITIONING requested
```

## Workload

```java
public class PortfolioSyncWorkload implements LxWorkloadInt {

    @Override
    public String getWorkloadId() { return "portfolio-sync"; }

    @Override
    public String getWorkloadName() { return "Portfolio sync"; }

    @Override
    public ProcessingResult<List<LxTaskInt>> fetchTasks() {
        try {
            // fresh list per run — the task set may differ between runs
            List<LxTaskInt> tasks = new ArrayList<>();
            tasks.add(new PricesTask());
            tasks.add(new KlinesTask());
            tasks.add(new StatsTask());
            return ProcessingResult.success(LogStatus.INFO, "Tasks fetched.", tasks);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching tasks.", e);
        }
    }

    @Override
    public LxWorkloadConfigurationInt getConfiguration() {
        // workload-level baseline: parallel-friendly, shared read-only data
        return new PortfolioSyncConfiguration();
    }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Workload validated.", true);
    }
}
```

## Workload-level baseline configuration

```java
public class PortfolioSyncConfiguration implements LxWorkloadConfigurationInt {

    @Override
    public LxBatchConfigurationInt getBatch() { return null; }        // core defaults

    @Override
    public LxConcurrencyConfigurationInt getConcurrency() {
        return new PortfolioSyncConcurrency();   // maxParallelTasks = 3
    }

    @Override
    public LxDataConfigurationInt getData() {
        return new PortfolioSyncData();          // SHARED_READ_ONLY baseline
    }

    @Override
    public LxCycleConfigurationInt getCycle() { return null; }
    @Override
    public LxResourceConfigurationInt getResource() { return null; }
    @Override
    public LxCancellationConfigurationInt getCancellation() { return null; }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Configuration validated.", true);
    }
}
```

```java
public class PortfolioSyncConcurrency implements LxConcurrencyConfigurationInt {

    @Override
    public int getMaxParallelTasks() { return 3; }        // <= EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD (default 4)

    @Override
    public int getMaxParallelSubtasks() { return 1; }

    @Override
    public int getPreferredWorkerCount() { return 0; }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Concurrency validated.", true);
    }
}
```

```java
public class PortfolioSyncData implements LxDataConfigurationInt {

    private final LxDataSourceInt source = new MarketDataSource();

    @Override
    public DataStrategyType getDataStrategy() { return DataStrategyType.SHARED_READ_ONLY; }

    @Override
    public String getSourceId() { return "market-data"; }

    @Override
    public LxDataSourceInt getSource() { return this.source; }

    @Override
    public boolean isReloadPerTask() { return false; }
    @Override
    public boolean isReloadPerCycle() { return false; }
    @Override
    public boolean isDataReusedAcrossTasks() { return true; }

    @Override
    public ProcessingResult<Boolean> validate() {
        return this.source.validateSource(null);
    }
}
```

## Task-level override — highest precedence

`LxTaskConfigurationInt` extends the same composite and adds
`getRequestedExecutionStrategy()`. Any aspect left `null` falls through to the
workload config, then core defaults, then global clamps.

```java
// prices-task overrides ONLY the data + cycle aspects;
// concurrency/batch/resource/cancellation inherit the workload baseline
public class PricesTaskConfiguration implements LxTaskConfigurationInt {

    @Override
    public LxBatchConfigurationInt getBatch() { return null; }
    @Override
    public LxConcurrencyConfigurationInt getConcurrency() { return null; }
    @Override
    public LxResourceConfigurationInt getResource() { return null; }
    @Override
    public LxCancellationConfigurationInt getCancellation() { return null; }

    @Override
    public ExecutionStrategyType getRequestedExecutionStrategy() {
        return null; // unspecified — auto-selection applies
    }

    @Override
    public LxDataConfigurationInt getData() {
        return new PricesData();   // RELOAD_PER_TASK — prices change every cycle
    }

    @Override
    public LxCycleConfigurationInt getCycle() {
        return new PricesCycle();  // unbounded + termination condition
    }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Task configuration validated.", true);
    }
}
```

```java
public class PricesData implements LxDataConfigurationInt {

    private final LxDataSourceInt source = new PriceDataSource();

    @Override
    public DataStrategyType getDataStrategy() { return DataStrategyType.RELOAD_PER_TASK; }

    @Override
    public String getSourceId() { return "price-feed"; }

    @Override
    public LxDataSourceInt getSource() { return this.source; }

    @Override
    public boolean isReloadPerTask() { return true; }
    @Override
    public boolean isReloadPerCycle() { return true; }   // fresh prices every cycle
    @Override
    public boolean isDataReusedAcrossTasks() { return false; }

    @Override
    public ProcessingResult<Boolean> validate() {
        return this.source.validateSource(null);
    }
}
```

```java
public class PricesCycle implements LxCycleConfigurationInt {

    @Override
    public long getMaxCycles() { return -1; }              // unbounded — global EXECUTION_MODULE_MAX_CYCLES still caps it

    @Override
    public long getCycleIntervalMillis() { return 1000; }  // 1 s between cycles

    @Override
    public long getMaxDurationMillis() { return 0; }       // no duration budget

    @Override
    public LxCycleTerminationConditionInt getTerminationCondition() {
        return new MarketCloseCondition();                 // consumer condition role
    }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Cycle configuration validated.", true);
    }
}
```

```java
// termination condition — evaluated once per cycle; data=true ends the loop (TERMINATED)
public class MarketCloseCondition implements LxCycleTerminationConditionInt {

    @Override
    public ProcessingResult<Boolean> shouldTerminate(LxExecutionCycleInt cycle, LxExecutionContextInt context) {
        try {
            boolean closed = isMarketClosed();
            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "Termination condition evaluated.", closed);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while evaluating termination condition.", e);
        }
    }
}
```

## Task requesting PARTITIONING explicitly

`PARTITIONING` is selectable **only** via the task-level strategy request AND a
partition-capable data strategy (`SHARED_READ_ONLY` or `COPY_PER_TASK`) — the
inherited `SHARED_READ_ONLY` baseline qualifies:

```java
public class StatsTaskConfiguration implements LxTaskConfigurationInt {

    // ... aspect getters: all return null — the task inherits the
    // workload baseline for every aspect

    @Override
    public ExecutionStrategyType getRequestedExecutionStrategy() {
        return ExecutionStrategyType.PARTITIONING;   // explicit request
    }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Task configuration validated.", true);
    }
}
```

An unsupported explicit request (e.g. `PARTITIONING` + `RELOAD_PER_TASK`) is
downgraded with a WARNING — never silent. With `maxParallelTasks=3` and no
strategy request, resolution picks `BATCH_DISTRIBUTION`; `maxParallelTasks=1`
picks `SEQUENTIAL_SINGLE`. See the selection rule in
[batch-and-data-strategies.md](../batch-and-data-strategies.md#execution-strategies--executionstrategytype).

## Tasks

```java
// cycle task — prices stream until the market closes or shutdown
public class PricesTask implements LxTaskInt, LxCycleProcessorInt {

    @Override
    public String getTaskId() { return "prices-task"; }

    @Override
    public LxTaskConfigurationInt getConfiguration() { return new PricesTaskConfiguration(); }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Task validated.", true);
    }

    @Override
    public ProcessingResult<Boolean> processCycle(LxExecutionCycleInt cycle, LxExecutionContextInt context) {
        try {
            // RELOAD_PER_TASK + reloadPerCycle -> cycle.getData() is a fresh
            // handle every iteration; isReloadRequired() reports the strategy flag
            LxDataHandleInt data = cycle.getData();
            for (int i = 0; i < data.getPartitionCount(); i++) {
                ProcessingResult<Object> partition = data.fetchPartition(i);
                if (!partition.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot read partition.");
                ingestPrices(partition.getData(), context);
                context.getMetrics().recordDurationNanos("prices.ingest.nanos", 1_000_000L);
            }
            return ProcessingResult.success(LogStatus.INFO, "Cycle finished.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing cycle.", e);
        }
    }
}
```

```java
// one-shot task — no cycle role, runs processTask once per run
public class KlinesTask implements LxTaskInt, LxTaskProcessorInt {

    @Override
    public String getTaskId() { return "klines-task"; }

    @Override
    public LxTaskConfigurationInt getConfiguration() { return null; } // full workload baseline

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Task validated.", true);
    }

    @Override
    public ProcessingResult<Boolean> processTask(LxExecutionContextInt context) {
        try {
            // resolved profile is readable here too — e.g. adaptive batch sizing
            int batchSize = context.getProfile().getBatchSize(); // 0 = unbounded/adaptive
            backfillKlines(batchSize, context);
            return ProcessingResult.success(LogStatus.INFO, "Task finished.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing task.", e);
        }
    }
}
```

## What to expect at runtime

- Tasks dispatch per the resolved `ExecutionStrategyType` /
  `TaskSchedulingMode`; with `maxParallelTasks=3` expect
  `BATCH_DISTRIBUTION` except `stats-task` which explicitly requested
  `PARTITIONING`.
- `prices-task` loops unbounded until `MarketCloseCondition` returns true,
  `maxDurationMillis` trips, or cancellation arrives — watch it via
  `$ exe-status`.
- Failures follow `EXECUTION_MODULE_FAILURE_POLICY` (default `FAIL_FAST`):
  one failed task cancels siblings and the workload ends `FAILED`. Set
  `CONTINUE_INDEPENDENT` or `RETRY_ONCE` globally to change that — see
  [multi-task-and-cancellation.md](../multi-task-and-cancellation.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
