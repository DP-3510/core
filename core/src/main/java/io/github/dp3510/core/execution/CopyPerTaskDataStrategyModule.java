package io.github.dp3510.core.execution;
// java
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
// mvn
// own
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.interfaces.configuration.LxDataConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxDataHandleInt;
import io.github.dp3510.core.interfaces.execution.LxDataSourceInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// COPY_PER_TASK — each task gets its own copy produced by
// LxDataSourceInt.copyData(); isolation is guaranteed at the cost of memory
// (documented in the consumer docs). The base dataset is loaded once per
// workload run and cached per workloadId (load-once-then-copy-per-task); when
// isDataReusedAcrossTasks() is false the base is re-loaded for every task.
// The cache is evicted by releaseData at workload finalization
public class CopyPerTaskDataStrategyModule extends AbstractDataStrategyModule {

    // VARIABLES
    private final Map<String, Object> sharedBaseData;

    // CONSTRUCTORS
    public CopyPerTaskDataStrategyModule(

    ) {
        super(DataStrategyType.COPY_PER_TASK);
        this.sharedBaseData = new ConcurrentHashMap<>();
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

            LxDataSourceInt source = sourceResult.getData();
            String workloadId = context.getWorkloadId();
            boolean reuseBase = config.isDataReusedAcrossTasks() && workloadId != null;

            // base data load (once per workload when reuse is enabled)
            Object baseData = null;

            if (reuseBase)
                baseData = this.sharedBaseData.get(workloadId);

            if (baseData == null) {
                ProcessingResult<Object> baseResult = loadAndValidateSourceData(source);

                if (!baseResult.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to load base source data.");

                baseData = baseResult.getData();

                if (reuseBase) {
                    Object existing = this.sharedBaseData.putIfAbsent(workloadId, baseData);

                    if (existing != null)
                        baseData = existing;
                }
            }

            // per-task copy + validate
            ProcessingResult<Object> copyResult = copyAndValidateSourceData(source, baseData);

            if (!copyResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to copy source data.");

            // data handle wrap
            return wrapHandle(copyResult.getData(), false, false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while preparing copy-per-task data.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> releaseData(
        LxDataHandleInt data,
        LxWorkloadContextInt context
    ) {
        try {
            // workload-scope cache eviction — best effort, release must not fail
            if (context != null && context.getWorkloadId() != null) {
                try {
                    this.sharedBaseData.remove(context.getWorkloadId());
                }
                catch (Exception evictionException) {
                    ProcessingResult.error(LogStatus.WARNING, "Exception while evicting cached base data for workload [" + context.getWorkloadId() + "].", evictionException);
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while releasing copy-per-task data.", e);
        }

        return super.releaseData(data, context);
    }
}
