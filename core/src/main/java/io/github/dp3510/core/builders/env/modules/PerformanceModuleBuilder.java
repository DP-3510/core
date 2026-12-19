package io.github.dp3510.core.builders.env.modules;
// java
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.modules.PerformanceModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class PerformanceModuleBuilder implements LxBuildableInt<PerformanceModule> {

    private final LxEnvironmentInt environment;

    public PerformanceModuleBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public PerformanceModuleBuilder(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    private boolean validateInputArgs(
        boolean perfStatsLogEnabled,
        long perfStatsLogIntervalMs
    ) {
        if (perfStatsLogEnabled && perfStatsLogIntervalMs <= 0) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS] must be greater than [0].");
            return false;
        }

        return true;
    }

    private PerformanceModule tryToBuild() {
        ProcessingResult<Boolean> isCustomResult = environment.parseBoolean("PERFORMANCE_MODULE_IS_CUSTOM", true);

        if (!isCustomResult.getSuccess())
            return null;

        if (!isCustomResult.getData())
            return new PerformanceModuleBuilder(EnvironmentModule.of(Map.of())).tryToBuild();

        ProcessingResult<Boolean> perfStatsLogEnabledResult = environment.parseBoolean("PERFORMANCE_MODULE_STATS_LOG_ENABLED", true);
        ProcessingResult<Long> perfStatsLogIntervalMsResult = environment.parseLong("PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS", 60000);

        if (perfStatsLogEnabledResult.getSuccess() &&
            perfStatsLogIntervalMsResult.getSuccess() &&
            validateInputArgs(
                perfStatsLogEnabledResult.getData(),
                perfStatsLogIntervalMsResult.getData()
            )
        ) {
            return new PerformanceModule(
                perfStatsLogEnabledResult.getData(),
                perfStatsLogIntervalMsResult.getData()
            );
        }
        return null;
    }

    @Override
    public ProcessingResult<PerformanceModule> build() {
        try {
            PerformanceModule PERFORMANCE_MODULE = tryToBuild();
            if (PERFORMANCE_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the PERFORMANCE_MODULE module.");

            return ProcessingResult.success(LogStatus.INFO, "The PERFORMANCE_MODULE module was built successfully.", PERFORMANCE_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the PERFORMANCE_MODULE module.", e);
        }
    }

    @Override
    public ProcessingResult<PerformanceModule> buildDefaultPreset() {
        try {
            return new PerformanceModuleBuilder(EnvironmentModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the PERFORMANCE_MODULE module.", e);
        }
    }
}
