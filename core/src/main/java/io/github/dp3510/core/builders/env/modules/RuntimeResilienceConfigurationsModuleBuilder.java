package io.github.dp3510.core.builders.env.modules;
// java
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// env builder for the shared runtime-resilience configurations module
// (lifecycle-hardening c-01): parses every RUNTIME_RESILIENCE_* knob
// via the LxEnvironmentInt parse helpers with the safe defaults, then
// validates all-or-nothing — one invalid value fails the whole build so
// a half-configured resilience policy can never be latched
// (FileLoggingModuleBuilder shape).
public class RuntimeResilienceConfigurationsModuleBuilder implements LxBuildableInt<RuntimeResilienceConfigurationsModule> {

    private final LxEnvironmentInt environment;

    // CONSTRUCTORS
    public RuntimeResilienceConfigurationsModuleBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public RuntimeResilienceConfigurationsModuleBuilder(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    // VALIDATORS
    private boolean validateInputArgs(
        int recoveryHeapThresholdPercent,
        int recoveryProbeCount,
        long recoveryProbeIntervalMs,
        int pressureHeapPercent,
        long oomMemoryReserveBytes,
        long admissionDeferTimeoutMs,
        long logEnqueueTimeoutMs,
        long logSaturationReportIntervalMs,
        int logMaxRoutes,
        int logRouteQueueCapacity,
        int logQueueCapacity,
        int terminalSecretInputMaxLength
    ) {
        if (recoveryHeapThresholdPercent < 1 || recoveryHeapThresholdPercent > 99) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT] must be between [1] and [99].");
            return false;
        }

        if (recoveryProbeCount < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT] must be greater than or equal to [1].");
            return false;
        }

        if (recoveryProbeIntervalMs < 1000L) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS] must be greater than or equal to [1000].");
            return false;
        }

        if (pressureHeapPercent < 1 || pressureHeapPercent > 99) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT] must be between [1] and [99].");
            return false;
        }

        if (oomMemoryReserveBytes < 0L) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES] must be greater than or equal to [0].");
            return false;
        }

        if (admissionDeferTimeoutMs < 0L) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS] must be greater than or equal to [0].");
            return false;
        }

        if (logEnqueueTimeoutMs < 0L) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS] must be greater than or equal to [0].");
            return false;
        }

        if (logSaturationReportIntervalMs < 1L) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS] must be greater than or equal to [1].");
            return false;
        }

        if (logMaxRoutes < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [RUNTIME_RESILIENCE_LOG_MAX_ROUTES] must be greater than or equal to [1].");
            return false;
        }

        if (logRouteQueueCapacity < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY] must be greater than or equal to [1].");
            return false;
        }

        if (logQueueCapacity < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY] must be greater than or equal to [1].");
            return false;
        }

        if (terminalSecretInputMaxLength < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH] must be greater than or equal to [1].");
            return false;
        }

        return true;
    }

    // IMPL
    private RuntimeResilienceConfigurationsModule tryToBuild() {
        // defaults per plan/lifecycle-hardening c-01 §Env knobs
        ProcessingResult<Integer> recoveryHeapThresholdPercentResult = environment.parseInt("RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT", 70);
        ProcessingResult<Integer> recoveryProbeCountResult = environment.parseInt("RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT", 3);
        ProcessingResult<Long> recoveryProbeIntervalMsResult = environment.parseLong("RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS", 30000L);
        ProcessingResult<Integer> pressureHeapPercentResult = environment.parseInt("RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT", 85);
        ProcessingResult<Long> oomMemoryReserveBytesResult = environment.parseBytes("RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES", 4194304L);
        ProcessingResult<Long> admissionDeferTimeoutMsResult = environment.parseLong("RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS", 0L);
        ProcessingResult<Boolean> admissionEnabledResult = environment.parseBoolean("RUNTIME_RESILIENCE_ADMISSION_ENABLED", true);
        ProcessingResult<String> controlPlaneExtraCommandIdsResult = environment.parseString("RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS", "");
        ProcessingResult<Long> logEnqueueTimeoutMsResult = environment.parseLong("RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS", 250L);
        ProcessingResult<Long> logSaturationReportIntervalMsResult = environment.parseLong("RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS", 60000L);
        ProcessingResult<Boolean> consoleAsyncEnabledResult = environment.parseBoolean("RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED", true);
        ProcessingResult<Boolean> logRouteAsyncEnabledResult = environment.parseBoolean("RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED", true);
        ProcessingResult<Integer> logMaxRoutesResult = environment.parseInt("RUNTIME_RESILIENCE_LOG_MAX_ROUTES", 32);
        ProcessingResult<Integer> logRouteQueueCapacityResult = environment.parseInt("RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY", 1024);
        ProcessingResult<Integer> logQueueCapacityResult = environment.parseInt("RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY", 8192);
        ProcessingResult<Boolean> secretRedactionEnabledResult = environment.parseBoolean("RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED", true);
        ProcessingResult<Integer> terminalSecretInputMaxLengthResult = environment.parseInt("RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH", 1024);

        if (!recoveryHeapThresholdPercentResult.getSuccess() ||
            !recoveryProbeCountResult.getSuccess() ||
            !recoveryProbeIntervalMsResult.getSuccess() ||
            !pressureHeapPercentResult.getSuccess() ||
            !oomMemoryReserveBytesResult.getSuccess() ||
            !admissionDeferTimeoutMsResult.getSuccess() ||
            !admissionEnabledResult.getSuccess() ||
            !controlPlaneExtraCommandIdsResult.getSuccess() ||
            !logEnqueueTimeoutMsResult.getSuccess() ||
            !logSaturationReportIntervalMsResult.getSuccess() ||
            !consoleAsyncEnabledResult.getSuccess() ||
            !logRouteAsyncEnabledResult.getSuccess() ||
            !logMaxRoutesResult.getSuccess() ||
            !logRouteQueueCapacityResult.getSuccess() ||
            !logQueueCapacityResult.getSuccess() ||
            !secretRedactionEnabledResult.getSuccess() ||
            !terminalSecretInputMaxLengthResult.getSuccess()
        )
            return null;

        if (!validateInputArgs(
            recoveryHeapThresholdPercentResult.getData(),
            recoveryProbeCountResult.getData(),
            recoveryProbeIntervalMsResult.getData(),
            pressureHeapPercentResult.getData(),
            oomMemoryReserveBytesResult.getData(),
            admissionDeferTimeoutMsResult.getData(),
            logEnqueueTimeoutMsResult.getData(),
            logSaturationReportIntervalMsResult.getData(),
            logMaxRoutesResult.getData(),
            logRouteQueueCapacityResult.getData(),
            logQueueCapacityResult.getData(),
            terminalSecretInputMaxLengthResult.getData()
        ))
            return null;

        return new RuntimeResilienceConfigurationsModule(
            recoveryHeapThresholdPercentResult.getData(),
            recoveryProbeCountResult.getData(),
            recoveryProbeIntervalMsResult.getData(),
            pressureHeapPercentResult.getData(),
            oomMemoryReserveBytesResult.getData(),
            admissionDeferTimeoutMsResult.getData(),
            admissionEnabledResult.getData(),
            controlPlaneExtraCommandIdsResult.getData(),
            logEnqueueTimeoutMsResult.getData(),
            logSaturationReportIntervalMsResult.getData(),
            consoleAsyncEnabledResult.getData(),
            logRouteAsyncEnabledResult.getData(),
            logMaxRoutesResult.getData(),
            logRouteQueueCapacityResult.getData(),
            logQueueCapacityResult.getData(),
            secretRedactionEnabledResult.getData(),
            terminalSecretInputMaxLengthResult.getData()
        );
    }

    @Override
    public ProcessingResult<RuntimeResilienceConfigurationsModule> build() {
        try {
            RuntimeResilienceConfigurationsModule RUNTIME_RESILIENCE_CONFIGURATIONS_MODULE = tryToBuild();
            if (RUNTIME_RESILIENCE_CONFIGURATIONS_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the runtime resilience configurations module.");

            return ProcessingResult.success(LogStatus.INFO, "The runtime resilience configurations module was built successfully.", RUNTIME_RESILIENCE_CONFIGURATIONS_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the runtime resilience configurations module.", e);
        }
    }

    @Override
    public ProcessingResult<RuntimeResilienceConfigurationsModule> buildDefaultPreset() {
        try {
            return new RuntimeResilienceConfigurationsModuleBuilder(EnvironmentModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the runtime resilience configurations module.", e);
        }
    }
}
