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

/**
 * Centralized cycle loop SPI (sections/05 §5.6) — engine-internal
 * contract implemented only by {@code CycleControllerModule} and
 * consumed by the execution manager/sibling engine modules; references
 * internal run models so it lives in {@code execution/spi/} WITHOUT the
 * {@code Lx} prefix and is NOT a consumer contract.
 *
 * @since 2.0.0-beta
 */
public interface CycleControllerInt {

    /**
     * Runs the resolved cycle loop for one task run. The loop outcome
     * ({@code COMPLETED|CANCELLED|TERMINATED|FAILED}) is returned as a
     * SUCCESS payload — outcome {@code FAILED} still yields
     * {@code success=true} so the manager maps it onto the task outcome
     * uniformly; {@code success=false} is reserved for contract
     * violations detected before the loop started (bad args, missing
     * data strategy module, data preparation failure, missing
     * cancellation token).
     *
     * @param taskRun the task run being cycled
     * @param processor the consumer-supplied cycle processor
     * @param context the task-scoped execution context
     * @return the {@link CycleRunOutcome} as success payload, or an error
     *         {@link ProcessingResult} for pre-loop contract violations
     */
    public ProcessingResult<CycleRunOutcome> runCycles(
        TaskRun taskRun,
        LxCycleProcessorInt processor,
        LxExecutionContextInt context
    );

    /**
     * Workload-finalization hook (sections/04 §4.5 scope rule):
     * {@code SHARED_*} strategies prepare data once per workload run
     * inside {@link #runCycles} and the matching {@code releaseData}
     * call runs once here, on success AND failure paths. Task-scope data
     * ({@code COPY_PER_TASK} / {@code RELOAD_PER_TASK}) is released by
     * {@link #runCycles} itself and never passes through this method.
     *
     * <p>Idempotent — safe to call for workloads that prepared no shared
     * data or were already released; the manager MUST call it during
     * workload finalization and MUST NOT call {@link #runCycles} for a
     * runId afterwards.
     *
     * @param workloadRun the workload run being finalized
     * @return {@code true} when release completed; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> releaseWorkloadData(
        WorkloadRun workloadRun
    );
}
