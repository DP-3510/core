package io.github.dp3510.core.execution;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.DataHandle;
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.interfaces.configuration.LxDataConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxDataHandleInt;
import io.github.dp3510.core.interfaces.execution.LxDataSourceInt;
import io.github.dp3510.core.interfaces.execution.LxDataStrategyInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// base class for the built-in data strategy modules; enforces the §4.5
// scope rule — each concrete module overrides exactly one prepare method
// (prepareSharedData for SHARED_*, prepareTaskData for COPY_PER_TASK /
// RELOAD_PER_TASK) and the other scope returns an error result, never a
// silent fallback. Also centralizes the shared preconditions: non-null
// config/context, DataStrategyType match (null or mismatched strategy is an
// error, never silent fallback), LxDataSourceInt presence, and
// load/reload/copy + validateSource plumbing
public abstract class AbstractDataStrategyModule implements LxDataStrategyInt {

    // VARIABLES
    private final DataStrategyType type;

    // CONSTRUCTORS
    protected AbstractDataStrategyModule(
        DataStrategyType type
    ) {
        this.type = type;
    }

    // GETTERS & SETTERS
    @Override
    public DataStrategyType getType() {
        return this.type;
    }

    // VALIDATORS
    protected boolean validatePrepareArgs(
        LxDataConfigurationInt config,
        LxWorkloadContextInt context
    ) {
        try {
            if (config == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [config] is null.");
                return false;
            }

            if (context == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [context] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating prepare args.", e);
            return false;
        }
    }

    protected boolean validateStrategyMatch(
        LxDataConfigurationInt config
    ) {
        try {
            DataStrategyType requested = config.getDataStrategy();

            if (requested == null) {
                ProcessingResult.error(LogStatus.ERROR, "Data strategy [null] is not set in the data configuration.");
                return false;
            }

            if (requested != this.type) {
                ProcessingResult.error(LogStatus.ERROR, "Data strategy [" + requested + "] does not match strategy module [" + this.type + "].");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating data strategy match.", e);
            return false;
        }
    }

    // READ
    protected ProcessingResult<LxDataSourceInt> resolveDataSource(
        LxDataConfigurationInt config
    ) {
        try {
            LxDataSourceInt source = config.getSource();

            if (source == null)
                return ProcessingResult.error(LogStatus.ERROR, "Data source is not set in the data configuration [sourceId=" + config.getSourceId() + "].");

            return ProcessingResult.success(source);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving data source.", e);
        }
    }

    // WRITE
    protected ProcessingResult<Object> loadAndValidateSourceData(
        LxDataSourceInt source
    ) {
        try {
            ProcessingResult<Object> loadResult = source.load();

            if (!loadResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot load source data.");

            return validateSourceData(source, loadResult.getData());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading source data.", e);
        }
    }

    protected ProcessingResult<Object> reloadAndValidateSourceData(
        LxDataSourceInt source
    ) {
        try {
            ProcessingResult<Object> reloadResult = source.reload();

            if (!reloadResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot reload source data.");

            return validateSourceData(source, reloadResult.getData());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reloading source data.", e);
        }
    }

    protected ProcessingResult<Object> copyAndValidateSourceData(
        LxDataSourceInt source,
        Object baseData
    ) {
        try {
            ProcessingResult<Object> copyResult = source.copyData(baseData);

            if (!copyResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot copy source data.");

            return validateSourceData(source, copyResult.getData());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while copying source data.", e);
        }
    }

    // OTHER
    @Override
    public ProcessingResult<LxDataHandleInt> prepareSharedData(
        LxDataConfigurationInt config,
        LxWorkloadContextInt context
    ) {
        return wrongScopeResult("prepareSharedData");
    }

    @Override
    public ProcessingResult<LxDataHandleInt> prepareTaskData(
        LxDataConfigurationInt config,
        LxExecutionContextInt context
    ) {
        return wrongScopeResult("prepareTaskData");
    }

    @Override
    public ProcessingResult<Boolean> releaseData(
        LxDataHandleInt data,
        LxWorkloadContextInt context
    ) {
        try {
            ProcessingResult.success(LogStatus.INFO, "Data strategy [" + this.type + "] released data handle.", data != null);
            return ProcessingResult.success(true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while releasing data.", e);
        }
    }

    // TOOLS
    private ProcessingResult<LxDataHandleInt> wrongScopeResult(
        String methodName
    ) {
        try {
            return ProcessingResult.error(LogStatus.ERROR, "Data strategy [" + this.type + "] does not support [" + methodName + "] on this scope.");
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building wrong-scope result.", e);
        }
    }

    private ProcessingResult<Object> validateSourceData(
        LxDataSourceInt source,
        Object data
    ) {
        try {
            ProcessingResult<Boolean> validateResult = source.validateSource(data);

            if (!validateResult.getSuccess() || !Boolean.TRUE.equals(validateResult.getData()))
                return ProcessingResult.error(LogStatus.ERROR, "Source data validation failed for source [" + source.getSourceId() + "].");

            return ProcessingResult.success(data);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating source data.", e);
        }
    }

    protected ProcessingResult<LxDataHandleInt> wrapHandle(
        Object data,
        boolean reloadRequired,
        boolean mutable
    ) {
        try {
            return ProcessingResult.success(new DataHandle(data, 1, null, reloadRequired, mutable));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while wrapping data handle.", e);
        }
    }
}
