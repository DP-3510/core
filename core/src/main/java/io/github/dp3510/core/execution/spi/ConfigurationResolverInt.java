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

// engine SPI — deterministic hierarchical configuration resolution
// (sections/04 §4.4); implemented only by ExecutionProfileResolverModule,
// consumed by the execution manager once per task per run. NOT a consumer
// contract.
// Purity contract: resolve is a pure function of its arguments — same
// inputs always produce an equal LxExecutionProfileInt; it performs NO
// ModuleManager reads, no time/random access. The perf-plane ceilings
// arrive as the explicit perfConstraints parameter (the caller fetches
// LxPerformanceConstraintsInt once per run and passes the Unconstrained
// sentinel when the perf module is absent); a null perfConstraints is
// treated identically to the sentinel.
public interface ConfigurationResolverInt {

    public ProcessingResult<LxExecutionProfileInt> resolve(
        LxWorkloadInt workload,
        LxTaskInt task,
        ExecutionModule global,
        LxPerformanceConstraintsInt perfConstraints
    );
}
