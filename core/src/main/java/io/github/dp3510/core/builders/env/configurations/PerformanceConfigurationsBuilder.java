package io.github.dp3510.core.builders.env.configurations;
// java
// mvn
// own
import io.github.dp3510.core.configs.PerformanceConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class PerformanceConfigurationsBuilder {

    private final Environment environment;

    public PerformanceConfigurationsBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public PerformanceConfigurationsBuilder(
        Environment environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    private boolean validateInputArgs(
        boolean perfStatsLogEnabled,
        long perfStatsLogIntervalMs
    ) {
        if (perfStatsLogEnabled && perfStatsLogIntervalMs <= 0) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [PERF_STATS_LOG_INTERVAL_MS] must be greater than [0].");
            return false;
        }

        return true;
    }

    private PerformanceConfigurations tryToBuild() {
        ProcessingResult<Boolean> perfStatsLogEnabledResult = environment.parseBoolean("PERF_STATS_LOG_ENABLED", true);
        ProcessingResult<Long> perfStatsLogIntervalMsResult = environment.parseLong("PERF_STATS_LOG_INTERVAL_MS", 60000);

        if (perfStatsLogEnabledResult.getSuccess() &&
            perfStatsLogIntervalMsResult.getSuccess() &&
            validateInputArgs(
                perfStatsLogEnabledResult.getData(),
                perfStatsLogIntervalMsResult.getData()
            )
        ) {
            return new PerformanceConfigurations(
                perfStatsLogEnabledResult.getData(),
                perfStatsLogIntervalMsResult.getData()
            );
        }
        return null;
    }

    public static ProcessingResult<PerformanceConfigurations> processing() {
        return new PerformanceConfigurationsBuilder().processingWithResult();
    }

    public static ProcessingResult<PerformanceConfigurations> processing(
        Environment environment
    ) {
        return new PerformanceConfigurationsBuilder(environment).processingWithResult();
    }

    public ProcessingResult<PerformanceConfigurations> processingWithResult() {
        try {
            PerformanceConfigurations PERFORMANCE_CONFIGURATIONS = tryToBuild();
            if (PERFORMANCE_CONFIGURATIONS == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the PERFORMANCE_CONFIGURATIONS module.");

            return ProcessingResult.success(LogStatus.INFO, "The PERFORMANCE_CONFIGURATIONS module was built successfully.", PERFORMANCE_CONFIGURATIONS);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the PERFORMANCE_CONFIGURATIONS module.", e);
        }
    }
}
