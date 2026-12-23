package io.github.dp3510.core.modules;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.configuration.LxConfigurableInt;

// runtime-resilience configuration module (lifecycle-hardening c-01,
// plan/lifecycle-hardening): the shared configurations module every
// RUNTIME_RESILIENCE_* knob lands on — c-01 owns the module, its env
// builder and the stats command; sibling steps APPEND further fields
// to this same module instead of creating parallel ones (c-03 adds
// RUNTIME_RESILIENCE_ADMISSION_ENABLED +
// RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS; c-04 adds
// RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED /
// RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED /
// RUNTIME_RESILIENCE_LOG_MAX_ROUTES /
// RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY /
// RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY — see their spec
// sections and the c-10 audit list).
//
// Only operator-facing knobs live here; consumers resolve the latched
// module lazily at use time with absent-module defaults, so a missing
// module reproduces the hardcoded defaults exactly
// (TerminalConfigurationsModule precedent). Hot-path consumers MUST
// resolve the effective value at use time — either re-read the env var
// through LxEnvironmentInt per use or via a RebuildToolsCommand-style
// rebuild — and document the choice per knob; the stats command prints
// the EFFECTIVE value either way.
public class RuntimeResilienceConfigurationsModule implements LxConfigurableInt {

    // c-01 — degraded-state model + heap probe (consumed by
    // RuntimeDegradedModeControllerModule)
    public final int RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT;   // recovery probe qualifies below this used%, 1..99
    public final int RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT;              // consecutive qualifying probes per downgrade step, >= 1
    public final long RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS;       // probe daemon tick interval, >= 1000
    public final int RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT;             // NORMAL -> PRESSURE threshold, 1..99

    // c-02 — emergency memory reserve (consumed by the reserve release path)
    public final long RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES;         // preallocated emergency reserve, >= 0

    // c-03 — degraded admission control (consumed by the admission gate)
    public final long RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS;       // workload defer budget under PRESSURE, 0 = reject, >= 0
    public final boolean RUNTIME_RESILIENCE_ADMISSION_ENABLED;             // admission-policy escape hatch, default true
    public final String RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS;// comma-separated embedder extension of the control-plane allowlist, default empty

    // c-04 — async logging lock discipline (consumed by the log sinks/routes)
    public final long RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS;           // bounded enqueue wait, >= 0
    public final long RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS;// saturation counter report cadence, >= 1
    public final boolean RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED;        // bounded async console sink toggle (live)
    public final boolean RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED;      // async route-sink dispatcher toggle (live)
    public final int RUNTIME_RESILIENCE_LOG_MAX_ROUTES;                    // hard cap on registered log routes, >= 1
    public final int RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY;          // per-route sub-queue bound, >= 1
    public final int RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY;                // file-sink queue bound at construction, >= 1

    // c-05/c-06 — secret lifecycle (consumed by the secret input lane + redaction pipeline)
    public final boolean RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED;     // structured redaction toggle
    public final int RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH;  // secret-input lane buffer cap, >= 1

    public final boolean ARE_SET;

    // absent-module defaults reproduce the hardcoded values exactly
    public RuntimeResilienceConfigurationsModule() {
        this.RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT = 70;
        this.RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT = 3;
        this.RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS = 30000L;
        this.RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT = 85;
        this.RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES = 4194304L;
        this.RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS = 0L;
        this.RUNTIME_RESILIENCE_ADMISSION_ENABLED = true;
        this.RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS = "";
        this.RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS = 250L;
        this.RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS = 60000L;
        this.RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED = true;
        this.RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED = true;
        this.RUNTIME_RESILIENCE_LOG_MAX_ROUTES = 32;
        this.RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY = 1024;
        this.RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY = 8192;
        this.RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED = true;
        this.RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH = 1024;

        this.ARE_SET = false;
    }

    // BC-preserving overload: callers built before the c-04 knobs keep
    // compiling; the new knobs fall back to their documented defaults
    public RuntimeResilienceConfigurationsModule(
        int RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT,
        int RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT,
        long RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS,
        int RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT,
        long RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES,
        long RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS,
        boolean RUNTIME_RESILIENCE_ADMISSION_ENABLED,
        String RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS,
        long RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS,
        long RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS,
        boolean RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED,
        int RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH
    ) {
        this(
            RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT,
            RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT,
            RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS,
            RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT,
            RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES,
            RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS,
            RUNTIME_RESILIENCE_ADMISSION_ENABLED,
            RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS,
            RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS,
            RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS,
            true,
            true,
            32,
            1024,
            8192,
            RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED,
            RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH
        );
    }

    public RuntimeResilienceConfigurationsModule(
        int RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT,
        int RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT,
        long RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS,
        int RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT,
        long RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES,
        long RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS,
        boolean RUNTIME_RESILIENCE_ADMISSION_ENABLED,
        String RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS,
        long RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS,
        long RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS,
        boolean RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED,
        boolean RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED,
        int RUNTIME_RESILIENCE_LOG_MAX_ROUTES,
        int RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY,
        int RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY,
        boolean RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED,
        int RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH
    ) {
        this.RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT = RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT;
        this.RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT = RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT;
        this.RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS = RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS;
        this.RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT = RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT;
        this.RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES = RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES;
        this.RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS = RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS;
        this.RUNTIME_RESILIENCE_ADMISSION_ENABLED = RUNTIME_RESILIENCE_ADMISSION_ENABLED;
        this.RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS = RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS == null
            ? ""
            : RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS;
        this.RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS = RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS;
        this.RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS = RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS;
        this.RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED = RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED;
        this.RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED = RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED;
        this.RUNTIME_RESILIENCE_LOG_MAX_ROUTES = RUNTIME_RESILIENCE_LOG_MAX_ROUTES;
        this.RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY = RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY;
        this.RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY = RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY;
        this.RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED = RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED;
        this.RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH = RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH;

        this.ARE_SET = true;
    }
}
