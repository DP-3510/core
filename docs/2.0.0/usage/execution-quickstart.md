# Execution quickstart

Submit a workload to core's execution engine in three steps: implement
`LxWorkloadInt`, register it, run it. Everything else — scheduling, data
preparation, cycles, cancellation, progress, logs, metrics — is engine work
driven by the contracts you attach.

## 1. Bootstrap

Core bootstrap is unchanged — the engine lazy-initializes on first use:

```java
LxExecutionManagerInt manager = ModuleManager.getExecutionManager();
```

`EXECUTION_MODULE_*` variables tune global ceilings and toggles; see
[execution/configuration.md](../execution/configuration.md) and
[arguments/execution/](../arguments/execution/). Defaults are safe: sequential
tasks, one cycle, `SHARED_READ_ONLY` data, cancellation enabled.

## 2. Implement the workload

```java
public class MyWorkload implements LxWorkloadInt {

    @Override public String getWorkloadId() { return "my-workload"; }
    @Override public String getWorkloadName() { return "My workload"; }

    @Override
    public ProcessingResult<List<LxTaskInt>> fetchTasks() {
        // fresh list per run
        return ProcessingResult.success(LogStatus.INFO, "Tasks fetched.",
            List.of(new MyTask()));
    }

    @Override public LxWorkloadConfigurationInt getConfiguration() { return null; }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(LogStatus.INFO, "Workload validated.", true);
    }
}
```

Each task implements `LxTaskInt` **plus** a processor role:
`LxTaskProcessorInt.processTask(context)` for one-shot work, or
`LxCycleProcessorInt.processCycle(cycle, context)` for Core-owned cycle loops.
Inside, use `context.getTaskCancellationToken().checkpoint("location")` in hot
loops and `context.getMetrics()` for quiet-path counters.

## 3. Register and run

```java
ProcessingResult<String> reg = manager.registerWorkload(new MyWorkload());
if (!reg.getSuccess())
    return;

String workloadId = reg.getData();

manager.addRunListener(workloadId, listener);        // optional observability
ProcessingResult<String> run = manager.runWorkload(workloadId);        // async -> run id
// or: manager.runWorkloadSync(workloadId);          // blocks to terminal outcome
```

Completion arrives via `LxExecutionListenerInt.onTaskRunFinished` /
`onWorkloadFinished` — exactly once per run, never throwing into the engine.
Live state: `manager.fetchWorkloadStates()`; blocking wait:
`manager.awaitTermination(timeoutMillis)`; cancel:
`manager.requestWorkloadCancellation(runIdOrWorkloadId, "reason")`.

## Next steps

- [execution/contracts.md](../execution/contracts.md) — every `Lx*Int` role and context member
- [execution/configuration.md](../execution/configuration.md) — resolution chain, defaults, all `EXECUTION_MODULE_*` vars
- [execution/batch-and-data-strategies.md](../execution/batch-and-data-strategies.md) — data/execution/scheduling strategies
- [execution/multi-task-and-cancellation.md](../execution/multi-task-and-cancellation.md) — lifecycle, tokens, drain
- [execution/observability.md](../execution/observability.md) — progress bars, per-task logs, metrics, `$ exe-stats`/`$ exe-status`
- [execution/examples/](../execution/examples/) — minimal, batched, multi-task, cancelling workloads
