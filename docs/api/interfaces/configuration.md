# Execution configuration contracts

**Source:** `io.github.dp3510.core.interfaces.configuration`
**Audience:** execution-engine consumers (workload/task authors)
**Built-in implementations:** consumer-side — these are *implemented by you*;
the engine resolves them through `ConfigurationResolverInt` into the immutable
`LxExecutionProfileInt`

Configuration is hierarchical: **task > workload > core defaults > global
constraints**. Each aspect getter may return `null`, in which case resolution
falls through to the next level. Implementations are immutable snapshots —
typed getters only, no setters. Every aspect contract ends with
`ProcessingResult<Boolean> validate()`; validators log their own concrete
failure, then return `false`.

## `LxExecutionConfigurationInt` — composite

```java
public interface LxExecutionConfigurationInt {
    public LxBatchConfigurationInt getBatch();
    public LxConcurrencyConfigurationInt getConcurrency();
    public LxDataConfigurationInt getData();
    public LxCycleConfigurationInt getCycle();
    public LxResourceConfigurationInt getResource();
    public LxCancellationConfigurationInt getCancellation();
    public ProcessingResult<Boolean> validate();
}
```

Composite convenience contract returning all six aspects at once.
`LxWorkloadConfigurationInt` and `LxTaskConfigurationInt` extend it.

## `LxWorkloadConfigurationInt` / `LxTaskConfigurationInt`

```java
public interface LxWorkloadConfigurationInt extends LxExecutionConfigurationInt {
}

public interface LxTaskConfigurationInt extends LxExecutionConfigurationInt {
    public ExecutionStrategyType getRequestedExecutionStrategy();
}
```

Workload-level configuration attaches via `LxWorkloadInt.getConfiguration()`
and may be absent (`null`). Task-level configuration attaches via
`LxTaskInt.getConfiguration()` — highest precedence — and adds the explicit
strategy request consumed by the §4.6 selection rule: `PARTITIONING` is
selectable only when the task config requests it here *and* the resolved data
strategy supports partitioning; `null` = auto-selection. Deliberately not on
the shared composite, so workload configs cannot request a strategy the rule
does not sanction.

## `LxBatchConfigurationInt` — batch aspect

```java
public interface LxBatchConfigurationInt {
    public int getBatchSize();                 // 0 = unbounded/adaptive
    public int getMaxBatchesPerCycle();        // 0 = no per-cycle cap
    public BatchDistributionMode getBatchDistributionMode();
    public boolean isDynamicRebalanceEnabled();
    public ProcessingResult<Boolean> validate();
}
```

## `LxConcurrencyConfigurationInt` — parallelism wishes

```java
public interface LxConcurrencyConfigurationInt {
    public int getMaxParallelTasks();          // 0 = unspecified
    public int getMaxParallelSubtasks();       // 0 = unspecified
    public int getPreferredWorkerCount();      // 0 = no preference; hint only, never authoritative
    public ProcessingResult<Boolean> validate();
}
```

Requests are clamped by the composed ceiling formula; `preferredWorkerCount`
is a hint only.

## `LxDataConfigurationInt` — dataset aspect

```java
public interface LxDataConfigurationInt {
    public DataStrategyType getDataStrategy();
    public String getSourceId();
    public LxDataSourceInt getSource();        // may return null when only the source id is set
    public boolean isReloadPerTask();
    public boolean isReloadPerCycle();
    public boolean isDataReusedAcrossTasks();
    public ProcessingResult<Boolean> validate();
}
```

Identifies the consumer-implemented `LxDataSourceInt` and selects the data
strategy (see [execution.md](execution.md) for the strategy/scope rules).

## `LxCycleConfigurationInt` — cycle control

```java
public interface LxCycleConfigurationInt {
    public long getMaxCycles();                // -1 = unbounded (capped by global EXECUTION_MODULE_MAX_CYCLES)
    public long getCycleIntervalMillis();
    public long getMaxDurationMillis();        // 0 = unlimited
    public LxCycleTerminationConditionInt getTerminationCondition();  // may return null
    public ProcessingResult<Boolean> validate();
}
```

Whether a task loops cycles at all is decided by this aspect; the consumer/
global termination condition is evaluated once per cycle by the cycle
controller.

## `LxResourceConfigurationInt` — resource budgets

```java
public interface LxResourceConfigurationInt {
    public int getMaxHeapPercent();
    public long getMaxDirectMemoryMb();        // 0 = no explicit direct-memory budget
    public double getCpuShare();               // 0 = no preference; 0..1 advisory hint
    public boolean isGcPressureAdaptive();
    public ProcessingResult<Boolean> validate();
}
```

Advisory to the perf module — core enforces only the hard safety ceilings from
the global execution module (see [performance.md](performance.md)).

## `LxCancellationConfigurationInt` — cancellation policy

```java
public interface LxCancellationConfigurationInt {
    public long getCheckpointIntervalMillis(); // minimum 0; 0 = engine-mandated checkpoint locations only
    public boolean isCancellationEnabled();
    public long getShutdownTimeoutMillis();    // per-workload drain budget
    public ProcessingResult<Boolean> validate();
}
```

## `LxConfigurableInt`

```java
public interface LxConfigurableInt {
}
```

Empty marker interface for configuration-bearing module POJOs (exercised via
`ModulesDefaultsTest`/`ModuleBuilderControllerModuleTest`); carries no methods
of its own.

**Usage** — real consumer-side implementations from
`ExecutionEngineIntegrationTest.java` (test fixtures mirror what an
application writes):

```java
private static class ParallelWorkloadConfig implements LxWorkloadConfigurationInt {
    // aspect getters return null -> resolution falls through to defaults;
    // override only the aspects you need, e.g.:
    //   getConcurrency() -> a LxConcurrencyConfigurationInt with
    //   getMaxParallelTasks() = 4
    //   getData() -> a LxDataConfigurationInt with
    //   getDataStrategy() = DataStrategyType.RELOAD_PER_TASK
}
```

The engine-side resolution is covered in [execution.md](execution.md)
(`LxExecutionProfileInt` is the resolved, post-clamp result).

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
