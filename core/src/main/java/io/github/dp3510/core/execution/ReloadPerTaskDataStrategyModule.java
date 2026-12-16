package io.github.dp3510.core.execution;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.interfaces.configuration.LxDataConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxDataHandleInt;
import io.github.dp3510.core.interfaces.execution.LxDataSourceInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// RELOAD_PER_TASK — LxDataSourceInt.reload() is invoked before each task (and
// again per cycle when isReloadPerCycle() — the engine re-invokes the
// scope-correct prepare method between cycles); freshest data at the highest
// I/O cost. The produced handle is flagged reloadRequired. Nothing is cached,
// so releaseData is the inherited no-op success
public class ReloadPerTaskDataStrategyModule extends AbstractDataStrategyModule {

    // CONSTRUCTORS
    public ReloadPerTaskDataStrategyModule(

    ) {
        super(DataStrategyType.RELOAD_PER_TASK);
    }

    // WRITE
    @Override
    public ProcessingResult<LxDataHandleInt> prepareTaskData(
        LxDataConfigurationInt config,
        LxExecutionContextInt context
    ) {
        try {
            // input validation
            if (!validatePrepareArgs(config, context))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (!validateStrategyMatch(config))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, validations are not passed.");

            // data source resolve
            ProcessingResult<LxDataSourceInt> sourceResult = resolveDataSource(config);

            if (!sourceResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to resolve data source.");

            // data reload + validate (freshest data, per task / per cycle)
            ProcessingResult<Object> dataResult = reloadAndValidateSourceData(sourceResult.getData());

            if (!dataResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to reload source data.");

            // data handle wrap (reloadRequired flag)
            return wrapHandle(dataResult.getData(), true, false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while preparing reload-per-task data.", e);
        }
    }
}
