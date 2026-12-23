package io.github.dp3510.core.execution.spi;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Engine SPI — deterministic hierarchical configuration resolution
 * (sections/04 §4.4); implemented only by
 * {@code ExecutionProfileResolverModule}, consumed by the execution
 * manager once per task per run. NOT a consumer contract.
 *
 * <p><b>Purity contract:</b> {@link #resolve} is a pure function of its
 * arguments — same inputs always produce an equal
 * {@link LxExecutionProfileInt}; static configuration performs NO
 * {@code ModuleManager} reads and no time/random access. The
 * perf-plane ceilings arrive as the explicit {@code perfConstraints}
 * parameter (the caller fetches {@link LxPerformanceConstraintsInt}
 * once per run and passes the Unconstrained sentinel when the perf
 * module is absent); a {@code null} {@code perfConstraints} is treated
 * identically to the sentinel. The single pinned ambient exception
 * (adaptive-policy-targets s10) is the live adaptive {@code BATCH_SIZE}
 * directive: the implementation performs one quiet, fail-safe
 * {@code ModuleManager.getAdaptiveRuntimeState()} read per resolution
 * and min-clamps the resolved batch size against it — the same
 * consumer-side adaptive-read class as the worker pool's
 * {@code resolveLiveCeiling()}. It affects only subsequently resolved
 * profiles.
 *
 * @since 2.0.0-beta
 */
public interface ConfigurationResolverInt {

    /**
     * Resolves the effective per-task execution profile through the
     * task &gt; workload &gt; core defaults &gt; global constraints
     * hierarchy.
     *
     * @param workload the workload definition
     * @param task the task definition
     * @param global the global {@link ExecutionModule} configuration
     * @param perfConstraints the perf-plane ceilings, or {@code null}/
     *        sentinel when the perf module is absent
     * @return the resolved {@link LxExecutionProfileInt}; an error
     *         {@link ProcessingResult} on invalid arguments or resolution
     *         failure
     */
    public ProcessingResult<LxExecutionProfileInt> resolve(
        LxWorkloadInt workload,
        LxTaskInt task,
        ExecutionModule global,
        LxPerformanceConstraintsInt perfConstraints
    );
}
