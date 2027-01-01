package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.execution.DefaultAdmissionPolicyModule;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.execution.AdmissionDecision;
import io.github.dp3510.core.interfaces.execution.LxAdmissionPolicyInt;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.interfaces.logging.LogSaturationSnapshot;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.MemoryReserveModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeControllerModule;

// "$ res-stats" — prints EVERY effective RUNTIME_RESILIENCE_* value
// (lifecycle-hardening c-01): the knob module resolved through
// ModuleManager with the absent-module-defaults fallback (the section
// reports INACTIVE so the operator can tell var-resolved values from
// hardcoded defaults), plus the LIVE degraded-state model — current
// state, epoch, recovery streak and probe counters when the default
// controller is registered. Sibling steps (c-03/c-04/c-05/c-06) append
// their own knobs to the same module; this command prints every field
// the module carries at acceptance time.
// This command never reads interactive input, so it explicitly
// overrides fetchInteractiveInput() to false.
public class RuntimeResilienceStatsCommand implements LxCommandInt {

    // c-04 — previous saturation snapshot for the since-last-report
    // delta; null until the first invocation (delta = cumulative)
    private LogSaturationSnapshot lastLogSaturationSnapshot;

    // CONSTRUCTORS
    public RuntimeResilienceStatsCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            printRuntimeResilienceSection();
            printDegradedStateSection();
            printAdmissionSection();
            printLogSaturationSection();

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The runtime resilience stats were printed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [RuntimeResilienceStatsCommand].", e);
        }
    }

    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "Prints every effective RUNTIME_RESILIENCE_* configuration value plus the live degraded state.",
            "Prints the \"Runtime resilience\" and \"Degraded state\" sections: every effective RUNTIME_RESILIENCE_* var knob from RuntimeResilienceConfigurationsModule with module registration state and ARE_SET flag, plus the live degraded-state model (state, epoch, recovery streak, probe counters) from the LxDegradedModeInt controller and the emergency memory reserve held/released state. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private void printRuntimeResilienceSection() {
        try {
            RuntimeResilienceConfigurationsModule configurationsModule =
                ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);

            boolean moduleRegistered = configurationsModule != null;

            if (!moduleRegistered)
                configurationsModule = new RuntimeResilienceConfigurationsModule();

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("RUNTIME_RESILIENCE_CONFIGURATIONS_MODULE",
                moduleRegistered ? Output.OutputStatus.ACTIVE : Output.OutputStatus.INACTIVE);
            rows.put("RUNTIME_RESILIENCE_CONFIGURATIONS_ARE_SET", configurationsModule.ARE_SET);
            rows.put("RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT", configurationsModule.RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT);
            rows.put("RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT", configurationsModule.RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT);
            rows.put("RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS", configurationsModule.RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS);
            rows.put("RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT", configurationsModule.RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT);
            rows.put("RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES", configurationsModule.RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES);
            rows.put("RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS", configurationsModule.RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS);
            rows.put("RUNTIME_RESILIENCE_ADMISSION_ENABLED", configurationsModule.RUNTIME_RESILIENCE_ADMISSION_ENABLED);
            rows.put("RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS", configurationsModule.RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS);
            rows.put("RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS", configurationsModule.RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS);
            rows.put("RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS", configurationsModule.RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS);
            rows.put("RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED", configurationsModule.RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED);
            rows.put("RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED", configurationsModule.RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED);
            rows.put("RUNTIME_RESILIENCE_LOG_MAX_ROUTES", configurationsModule.RUNTIME_RESILIENCE_LOG_MAX_ROUTES);
            rows.put("RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY", configurationsModule.RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY);
            rows.put("RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY", configurationsModule.RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY);
            rows.put("RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED", configurationsModule.RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED);
            rows.put("RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH", configurationsModule.RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH);

            Output.printSection(LayerOutput.resolveCommand(this), "Runtime resilience", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the runtime resilience stats section.", e);
        }
    }

    private void printDegradedStateSection() {
        try {
            LxDegradedModeInt degradedMode = ModuleManager.getDegradedMode();

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("DEGRADED_MODE_MODULE",
                degradedMode != null ? Output.OutputStatus.ACTIVE : Output.OutputStatus.INACTIVE);
            rows.put("OUT_OF_MEMORY_DETECTED", ModuleManager.isOutOfMemoryDetected());
            rows.put("DEGRADED_STATE", degradedMode != null
                ? degradedMode.getState()
                : (ModuleManager.isOutOfMemoryDetected() ? RuntimeDegradedState.EMERGENCY : RuntimeDegradedState.NORMAL));

            // probe counters are a default-controller surface; a foreign
            // LxDegradedModeInt implementation reports its own contract
            // only — the state read above already went through the
            // polymorphic interface
            if (degradedMode instanceof RuntimeDegradedModeControllerModule controller) {
                rows.put("DEGRADED_EPOCH", controller.getRecoveryEpoch());
                rows.put("RECOVERY_STREAK", controller.getRecoveryStreak());
                rows.put("PROBE_TICK_COUNT", controller.getProbeTickCount());
                rows.put("UPWARD_TRANSITIONS", controller.getUpwardTransitionCount());
                rows.put("DOWNWARD_TRANSITIONS", controller.getDownwardTransitionCount());
                rows.put("PROBE_THREAD_RUNNING", controller.isProbeRunning());
            }

            // lifecycle-hardening c-02: the emergency memory reserve —
            // committed ONCE at bootstrap (NOT reloadable: changing
            // RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES requires a
            // restart), held until the first caught OutOfMemoryError
            // releases it before the emergency report runs
            rows.put("MEMORY_RESERVE_MODULE",
                ModuleManager.getAdditionalModules(MemoryReserveModule.MODULE_KEY) != null
                    ? Output.OutputStatus.ACTIVE
                    : Output.OutputStatus.INACTIVE);
            rows.put("MEMORY_RESERVE_CONFIGURED_BYTES", MemoryReserveModule.getConfiguredReserveBytes());
            rows.put("MEMORY_RESERVE_HELD", MemoryReserveModule.isReserveHeld());
            rows.put("MEMORY_RESERVE_HELD_BYTES", MemoryReserveModule.getReserveBytes());
            rows.put("MEMORY_RESERVE_RELEASED", MemoryReserveModule.isReserveReleased());
            rows.put("MEMORY_RESERVE_ALLOCATION_FAILED", MemoryReserveModule.isReserveAllocationFailed());
            rows.put("MEMORY_RESERVE_EFFECTIVE", "committed at bootstrap — restart required to change");

            Output.printSection(LayerOutput.resolveCommand(this), "Degraded state", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the degraded state stats section.", e);
        }
    }

    // c-03 — admission-control surface: policy id, effective enabled
    // flag + defer timeout (live config resolution), per-kind
    // admit/reject/defer counters when the default policy is
    // registered (a foreign LxAdmissionPolicyInt reports its own
    // contract only — same pattern as the degraded-state section)
    private void printAdmissionSection() {
        try {
            LxAdmissionPolicyInt admissionPolicy = ModuleManager.getAdmissionPolicy();

            RuntimeResilienceConfigurationsModule configurationsModule =
                ModuleManager.getRuntimeResilienceConfigurations();

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("ADMISSION_POLICY_MODULE",
                ModuleManager.getModule(LxAdmissionPolicyInt.class) != null
                    ? Output.OutputStatus.ACTIVE
                    : Output.OutputStatus.INACTIVE);
            rows.put("ADMISSION_POLICY_ID", admissionPolicy.getPolicyId());
            rows.put("RUNTIME_RESILIENCE_ADMISSION_ENABLED", configurationsModule.RUNTIME_RESILIENCE_ADMISSION_ENABLED);
            rows.put("RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS", configurationsModule.RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS);

            if (admissionPolicy instanceof DefaultAdmissionPolicyModule defaultPolicy) {
                rows.put("ADMISSION_ADMIT_COUNT", defaultPolicy.getAdmitCount());
                rows.put("ADMISSION_DEFER_WAIT_COUNT", defaultPolicy.getDeferWaitCount());
                rows.put("ADMISSION_REJECT_DEGRADED", defaultPolicy.getRejectionCount(AdmissionDecision.RejectionKind.DEGRADED));
                rows.put("ADMISSION_REJECT_SHUTTING_DOWN", defaultPolicy.getRejectionCount(AdmissionDecision.RejectionKind.SHUTTING_DOWN));
                rows.put("ADMISSION_REJECT_POLICY", defaultPolicy.getRejectionCount(AdmissionDecision.RejectionKind.POLICY));
                rows.put("ADMISSION_REJECT_DEFER_TIMEOUT", defaultPolicy.getRejectionCount(AdmissionDecision.RejectionKind.DEFER_TIMEOUT));
                rows.put("ADMISSION_REJECT_INTERRUPTED", defaultPolicy.getRejectionCount(AdmissionDecision.RejectionKind.INTERRUPTED));
            }

            Output.printSection(LayerOutput.resolveCommand(this), "Admission control", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the admission control stats section.", e);
        }
    }

    // c-04 — async logging saturation surface: the shared
    // LogSaturationMetrics counters of the whole pipeline (file sink +
    // console sink + route dispatcher aggregate into the ONE instance
    // owned by LogOutputModule). prints the cumulative snapshot plus a
    // since-last-report delta — the command instance is long-lived in
    // the command registry, so repeated "$ res-stats" invocations show
    // the delta; a fresh instance reports cumulative values as its own
    // baseline
    private void printLogSaturationSection() {
        try {
            LogSaturationSnapshot snapshot = LogOutputModule.getInstance().getLogSaturationMetrics().snapshot();
            LogSaturationSnapshot delta = snapshot.deltaSince(this.lastLogSaturationSnapshot);
            this.lastLogSaturationSnapshot = snapshot;

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("LOG_SATURATION_ENQUEUED_TOTAL", snapshot.ENQUEUED_TOTAL);
            rows.put("LOG_SATURATION_WRITTEN_TOTAL", snapshot.WRITTEN_TOTAL);
            rows.put("LOG_SATURATION_DROPPED_CORE_TIMEOUT", snapshot.DROPPED_CORE_TIMEOUT);
            rows.put("LOG_SATURATION_DROPPED_ROUTINE_EVICTED", snapshot.DROPPED_ROUTINE_EVICTED);
            rows.put("LOG_SATURATION_DROPPED_ROUTINE_TIMEOUT", snapshot.DROPPED_ROUTINE_TIMEOUT);
            rows.put("LOG_SATURATION_ROUTE_SINK_FAILURES", snapshot.ROUTE_SINK_FAILURES);
            rows.put("LOG_SATURATION_ROUTE_SINK_TIMEBOXED_DROPS", snapshot.ROUTE_SINK_TIMEBOXED_DROPS);
            rows.put("LOG_SATURATION_CONSOLE_DROPS", snapshot.CONSOLE_DROPS);
            rows.put("LOG_SATURATION_CONSOLE_SINK_FAILURES", snapshot.CONSOLE_SINK_FAILURES);
            rows.put("LOG_SATURATION_DELTA_DROPS", delta.DROPPED_CORE_TIMEOUT + delta.DROPPED_ROUTINE_EVICTED
                + delta.DROPPED_ROUTINE_TIMEOUT + delta.ROUTE_SINK_TIMEBOXED_DROPS + delta.CONSOLE_DROPS);

            Output.printSection(LayerOutput.resolveCommand(this), "Log saturation", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the log saturation stats section.", e);
        }
    }
}
