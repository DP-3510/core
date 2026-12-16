package io.github.dp3510.core.execution.spi;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.CycleRunOutcome;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.interfaces.execution.LxCycleProcessorInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// centralized cycle loop SPI (sections/05 §5.6) — engine-internal contract
// implemented only by CycleControllerModule and consumed by the execution
// manager/sibling engine modules; references internal run models so it lives
// in execution/spi/ WITHOUT the Lx prefix and is NOT a consumer contract.
public interface CycleControllerInt {

    // runs the resolved cycle loop for one task run. The loop outcome
    // (COMPLETED|CANCELLED|TERMINATED|FAILED) is returned as a SUCCESS payload
    // — outcome FAILED still yields success=true so the manager maps it onto
    // the task outcome uniformly; success=false is reserved for contract
    // violations detected before the loop started (bad args, missing data
    // strategy module, data preparation failure, missing cancellation token)
    public ProcessingResult<CycleRunOutcome> runCycles(
        TaskRun taskRun,
        LxCycleProcessorInt processor,
        LxExecutionContextInt context
    );

    // workload-finalization hook (sections/04 §4.5 scope rule): SHARED_*
    // strategies prepare data once per workload run inside runCycles and the
    // matching releaseData call runs once here, on success AND failure paths.
    // Task-scope data (COPY_PER_TASK / RELOAD_PER_TASK) is released by
    // runCycles itself and never passes through this method. Idempotent —
    // safe to call for workloads that prepared no shared data or were
    // already released; the manager MUST call it during workload
    // finalization and MUST NOT call runCycles for a runId afterwards
    public ProcessingResult<Boolean> releaseWorkloadData(
        WorkloadRun workloadRun
    );
}
