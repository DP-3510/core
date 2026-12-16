package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.configuration.LxDataConfigurationInt;

// role interface for dataset preparation strategies; consumers select a
// strategy via DataStrategyType (resolved into LxExecutionProfileInt) and the
// engine invokes the scope-correct prepare method. Scope rule: SHARED_*
// strategies implement prepareSharedData (workload scope, once per workload
// run); COPY_PER_TASK / RELOAD_PER_TASK implement prepareTaskData (task scope,
// per task or per cycle when reloadPerCycle). A strategy invoked on the wrong
// scope must return ProcessingResult.error — never silently share mutable
// state across the scope boundary
public interface LxDataStrategyInt {

    public DataStrategyType getType();

    // SHARED_* strategies, once per workload run
    public ProcessingResult<LxDataHandleInt> prepareSharedData(
        LxDataConfigurationInt config,
        LxWorkloadContextInt context
    );

    // COPY_PER_TASK / RELOAD_PER_TASK, per task (or per cycle when
    // isReloadPerCycle())
    public ProcessingResult<LxDataHandleInt> prepareTaskData(
        LxDataConfigurationInt config,
        LxExecutionContextInt context
    );

    // cleanup hook, workload scope — always runs during workload
    // finalization, on success AND failure paths
    public ProcessingResult<Boolean> releaseData(
        LxDataHandleInt data,
        LxWorkloadContextInt context
    );
}
