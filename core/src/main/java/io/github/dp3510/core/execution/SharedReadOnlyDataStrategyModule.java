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

// SHARED_READ_ONLY — one immutable dataset loaded once per workload run; all
// tasks read concurrently through the same handle, no copy, no reload. The
// source is required to be thread-safe for concurrent reads (consumer
// contract, validated via LxDataSourceInt.validateSource)
public class SharedReadOnlyDataStrategyModule extends AbstractDataStrategyModule {

    // CONSTRUCTORS
    public SharedReadOnlyDataStrategyModule(

    ) {
        super(DataStrategyType.SHARED_READ_ONLY);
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

            // data handle wrap
            return wrapHandle(dataResult.getData(), false, false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while preparing shared read-only data.", e);
        }
    }
}
