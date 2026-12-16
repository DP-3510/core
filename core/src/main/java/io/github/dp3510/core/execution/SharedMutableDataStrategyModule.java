package io.github.dp3510.core.execution;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.interfaces.configuration.LxDataConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxDataHandleInt;
import io.github.dp3510.core.interfaces.execution.LxDataSourceInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// SHARED_MUTABLE — one shared dataset instance for the whole workload run;
// mutation is serialized engine-side by the single-writer gate (worker-pool
// mutation lane, §4.5 OQ-4.3) and the produced handle is flagged mutable so
// the engine knows access must go through the gate. This module only loads
// and validates the dataset once at workload scope
public class SharedMutableDataStrategyModule extends AbstractDataStrategyModule {

    // CONSTRUCTORS
    public SharedMutableDataStrategyModule(

    ) {
        super(DataStrategyType.SHARED_MUTABLE);
    }

    // WRITE
    @Override
    public ProcessingResult<LxDataHandleInt> prepareSharedData(
        LxDataConfigurationInt config,
        LxWorkloadContextInt context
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

            // data load + validate
            ProcessingResult<Object> dataResult = loadAndValidateSourceData(sourceResult.getData());

            if (!dataResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to load source data.");

            // data handle wrap (mutable flag — engine applies the writer gate)
            return wrapHandle(dataResult.getData(), false, true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while preparing shared mutable data.", e);
        }
    }
}
