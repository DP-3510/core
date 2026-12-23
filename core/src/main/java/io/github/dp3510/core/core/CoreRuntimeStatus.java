package io.github.dp3510.core.core;
// java
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.logging.LogSaturationSnapshot;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;

public final class CoreRuntimeStatus {

    public final ZonedDateTime CREATED_AT;

    public final String CORE_VERSION;
    public final boolean CORE_AUTO_START;
    public final CoreLifecycleState CORE_STATE;
    public final String CORE_STATE_MESSAGE;

    public final boolean IS_APP_ACTIVE;
    public final String APP_NAME;
    public final String APP_VERSION;

    public final boolean TERMINAL_AVAILABLE;
    public final boolean TERMINAL_ENABLED;
    public final boolean OBJECT_MAPPER_AVAILABLE;
    public final boolean SCANNER_AVAILABLE;

    public final boolean CUSTOM_HTTP_CLIENT_AVAILABLE;
    public final boolean DEFAULT_HTTP_CLIENT_AVAILABLE;
    public final boolean TRUST_EVERY_ONE_HTTP_CLIENT_AVAILABLE;

    public final boolean MAIN_MODULE_AVAILABLE;
    public final boolean CORE_LIFECYCLE_STATUS_AVAILABLE;
    public final boolean SECRET_MANAGER_AVAILABLE;

    public final int ADDITIONAL_MODULE_COUNT;
    public final Set<String> ADDITIONAL_MODULE_KEYS;
    public final int TYPED_MODULE_COUNT;
    public final Set<Class<?>> TYPED_MODULE_TYPES;

    public final int SECRET_COUNT;
    public final Set<String> SECRET_KEYS;

    // ki-10/D4 — true once an OutOfMemoryError was caught and reported;
    // observability shed guards are active while set. c-01: derived —
    // true for every degraded state (PRESSURE and EMERGENCY) while the
    // controller module is registered, legacy boolean otherwise
    public final boolean OUT_OF_MEMORY_DETECTED;

    // lifecycle-hardening c-01 — the explicit degraded-state model
    // (NORMAL/PRESSURE/EMERGENCY) backing OUT_OF_MEMORY_DETECTED; when
    // no LxDegradedModeInt module is registered the legacy boolean maps
    // to EMERGENCY/NORMAL so the field is never null
    public final RuntimeDegradedState DEGRADED_STATE;

    // lifecycle-hardening c-04 — async logging saturation counters
    // (counts only, allocation-cheap reads off the shared
    // LogSaturationMetrics of LogOutputModule): every drop/defer/
    // rejection on the log path is surfaced here so saturation is
    // observable without log archaeology
    public final long LOG_SATURATION_ENQUEUED_TOTAL;
    public final long LOG_SATURATION_WRITTEN_TOTAL;
    public final long LOG_SATURATION_DROPPED_CORE_TIMEOUT;
    public final long LOG_SATURATION_DROPPED_ROUTINE_EVICTED;
    public final long LOG_SATURATION_DROPPED_ROUTINE_TIMEOUT;
    public final long LOG_SATURATION_ROUTE_SINK_FAILURES;
    public final long LOG_SATURATION_ROUTE_SINK_TIMEBOXED_DROPS;
    public final long LOG_SATURATION_CONSOLE_DROPS;
    public final long LOG_SATURATION_CONSOLE_SINK_FAILURES;

    private CoreRuntimeStatus() {
        this.CREATED_AT = ZonedDateTime.now();

        MainModule mainModule = ModuleManager.getMainModule();
        CoreLifecycleStatus lifecycleStatus = ModuleManager.getCoreLifecycleStatus();
        TerminalModule terminal = ModuleManager.getTerminal();
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();

        this.MAIN_MODULE_AVAILABLE = mainModule != null;
        this.CORE_LIFECYCLE_STATUS_AVAILABLE = lifecycleStatus != null;
        this.SECRET_MANAGER_AVAILABLE = secretManager != null;

        this.CORE_VERSION = mainModule != null ? mainModule.CORE_VERSION : "not-set";
        this.CORE_AUTO_START = mainModule != null && mainModule.CORE_AUTO_START;
        this.CORE_STATE = lifecycleStatus != null ? lifecycleStatus.getState() : null;
        this.CORE_STATE_MESSAGE = lifecycleStatus != null ? lifecycleStatus.getMessage() : "not-set";

        this.IS_APP_ACTIVE = mainModule != null && mainModule.IS_APP_ACTIVE;
        this.APP_NAME = mainModule != null ? mainModule.APP_NAME : "not-set";
        this.APP_VERSION = ModuleManager.getAppVersion();

        this.TERMINAL_AVAILABLE = terminal != null;
        this.TERMINAL_ENABLED = terminal != null && terminal.fetchTerminalEnabled();
        this.OBJECT_MAPPER_AVAILABLE = ModuleManager.getObjectMapper() != null;
        this.SCANNER_AVAILABLE = ModuleManager.getScanner() != null;

        this.CUSTOM_HTTP_CLIENT_AVAILABLE = ModuleManager.getCustomHttpClient() != null;
        this.DEFAULT_HTTP_CLIENT_AVAILABLE = ModuleManager.getDefaultHttpClient() != null;
        this.TRUST_EVERY_ONE_HTTP_CLIENT_AVAILABLE = ModuleManager.getTrustEveryOneHttpClient() != null;

        this.ADDITIONAL_MODULE_KEYS = Collections.unmodifiableSet(new LinkedHashSet<>(ModuleManager.getAdditionalModulesKeySet()));
        this.ADDITIONAL_MODULE_COUNT = this.ADDITIONAL_MODULE_KEYS.size();
        this.TYPED_MODULE_TYPES = Collections.unmodifiableSet(new LinkedHashSet<>(ModuleManager.getTypedModuleTypes()));
        this.TYPED_MODULE_COUNT = this.TYPED_MODULE_TYPES.size();

        this.SECRET_KEYS = secretManager != null
            ? Collections.unmodifiableSet(new LinkedHashSet<>(secretManager.keySet()))
            : Collections.emptySet();
        this.SECRET_COUNT = this.SECRET_KEYS.size();

        this.OUT_OF_MEMORY_DETECTED = ModuleManager.isOutOfMemoryDetected();

        LxDegradedModeInt degradedMode = ModuleManager.getDegradedMode();
        this.DEGRADED_STATE = degradedMode != null
            ? degradedMode.getState()
            : (this.OUT_OF_MEMORY_DETECTED ? RuntimeDegradedState.EMERGENCY : RuntimeDegradedState.NORMAL);

        // c-04: one snapshot read off the shared pipeline counters —
        // plain long copies, no allocation beyond the snapshot itself
        LogSaturationSnapshot logSaturation = LogOutputModule.getInstance().getLogSaturationMetrics().snapshot();
        this.LOG_SATURATION_ENQUEUED_TOTAL = logSaturation.ENQUEUED_TOTAL;
        this.LOG_SATURATION_WRITTEN_TOTAL = logSaturation.WRITTEN_TOTAL;
        this.LOG_SATURATION_DROPPED_CORE_TIMEOUT = logSaturation.DROPPED_CORE_TIMEOUT;
        this.LOG_SATURATION_DROPPED_ROUTINE_EVICTED = logSaturation.DROPPED_ROUTINE_EVICTED;
        this.LOG_SATURATION_DROPPED_ROUTINE_TIMEOUT = logSaturation.DROPPED_ROUTINE_TIMEOUT;
        this.LOG_SATURATION_ROUTE_SINK_FAILURES = logSaturation.ROUTE_SINK_FAILURES;
        this.LOG_SATURATION_ROUTE_SINK_TIMEBOXED_DROPS = logSaturation.ROUTE_SINK_TIMEBOXED_DROPS;
        this.LOG_SATURATION_CONSOLE_DROPS = logSaturation.CONSOLE_DROPS;
        this.LOG_SATURATION_CONSOLE_SINK_FAILURES = logSaturation.CONSOLE_SINK_FAILURES;
    }

    public static CoreRuntimeStatus capture() {
        return new CoreRuntimeStatus();
    }
}
