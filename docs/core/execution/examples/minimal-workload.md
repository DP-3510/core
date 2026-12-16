# Example — minimal workload

A single-task workload with default configuration: sequential execution, one
cycle pass, `SHARED_READ_ONLY` data. This is the smallest complete consumer
implementation.

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.TaskRunResult;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.interfaces.lifecycle.LxAppStarterInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import java.util.List;

public class MinimalWorkloadExample implements LxAppStarterInt {

    @Override
    public void processing() {
        try {
            LxExecutionManagerInt manager = ModuleManager.getExecutionManager();

            // register the workload definition (validation runs here)
            ProcessingResult<String> registerResult = manager.registerWorkload(new MinimalWorkload());
            if (!registerResult.getSuccess())
                return;

            String workloadId = registerResult.getData();

            // optional: observe completion through a run listener
            manager.addRunListener(workloadId, new MinimalRunListener());

            // async dispatch — returns the workload RUN id on acceptance
            ProcessingResult<String> runResult = manager.runWorkload(workloadId);
            if (!runResult.getSuccess())
                return;

            // blocking variant for callers that need the terminal outcome:
            // ProcessingResult<String> syncResult = manager.runWorkloadSync(workloadId);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running the minimal workload example.", e);
        }
    }
}
```

## Workload

```java
public class MinimalWorkload implements LxWorkloadInt {

    @Override
    public String getWorkloadId() {
        return "minimal-workload";
    }

    @Override
    public String getWorkloadName() {
        return "Minimal workload";
    }

    @Override
    public ProcessingResult<List<LxTaskInt>> fetchTasks() {
        try {
            // called once per run — return a fresh list every time
            return ProcessingResult.success(LogStatus.INFO, "Tasks fetched.",
                List.of(new MinimalTask()));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching tasks.", e);
        }
    }

    @Override
    public LxWorkloadConfigurationInt getConfiguration() {
        return null; // no workload-level overrides — resolver uses core defaults
    }

    @Override
    public ProcessingResult<Boolean> validate() {
        try {
            return ProcessingResult.success(LogStatus.INFO, "Workload validated.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating workload.", e);
        }
    }
}
```

## Task — implements BOTH `LxTaskInt` and `LxTaskProcessorInt`

```java
public class MinimalTask implements LxTaskInt, LxTaskProcessorInt {

    @Override
    public String getTaskId() {
        return "minimal-task";
    }

    @Override
    public LxTaskConfigurationInt getConfiguration() {
        return null; // highest precedence level — omitted here
    }

    @Override
    public ProcessingResult<Boolean> validate() {
        try {
            return ProcessingResult.success(LogStatus.INFO, "Task validated.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating task.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> processTask(LxExecutionContextInt context) {
        try {
            // cooperative cancellation check — safe in hot loops
            LxCancellationTokenInt token = context.getTaskCancellationToken();
            if (!token.checkpoint("minimal-task-start"))
                return ProcessingResult.error(LogStatus.WARNING, "Task cancelled before start.");

            // resolved per-task profile (non-null at task scope)
            long maxCycles = context.getProfile().getMaxCycles();   // default: 1

            // progress session is NULLABLE — always null-check
            if (context.getTaskProgress() != null)
                context.getTaskProgress().advanceStep();

            // quiet-path consumer metrics
            context.getMetrics().incrementCounter("minimal.items", 1);

            return ProcessingResult.success(LogStatus.INFO, "Task finished.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing task.", e);
        }
    }
}
```

## Run listener

```java
public class MinimalRunListener implements LxExecutionListenerInt {

    @Override
    public void onTaskRunFinished(TaskRunResult result) {
        // exactly once per task run, on the worker thread; never throw
        ProcessingResult.success(LogStatus.MESSAGE,
            "Task [" + result.getTaskId() + "] finished with outcome [" + result.getOutcome() + "].");
    }

    @Override
    public void onWorkloadFinished(WorkloadRunResult result) {
        // once per workload run, after all task runs are terminal
        ProcessingResult.success(LogStatus.MESSAGE,
            "Workload [" + result.getWorkloadId() + "] finished with outcome [" + result.getOutcome() +
            "], tasks [" + result.getCompletedTasks() + "/" + result.getTotalTasks() + "].");
    }
}
```

With no configuration anywhere, the resolved profile is: `maxCycles=1`,
`maxParallelTasks=1` (→ `SEQUENTIAL_SINGLE`), `dataStrategy=SHARED_READ_ONLY`,
`cancellationEnabled=true`. See [configuration.md](../configuration.md) for the
full defaults table.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
