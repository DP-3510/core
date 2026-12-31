package io.github.dp3510.core.core;
// java
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.Set;
// mvn
import tools.jackson.databind.ObjectMapper;
// own
import io.github.dp3510.core.modules.*;
import io.github.dp3510.core.execution.AdaptiveDirectiveApplierModule;
import io.github.dp3510.core.execution.AppActivityControllerModule;
import io.github.dp3510.core.execution.BatchDistributionStrategyModule;
import io.github.dp3510.core.execution.CopyPerTaskDataStrategyModule;
import io.github.dp3510.core.execution.CycleControllerModule;
import io.github.dp3510.core.execution.ExecutionCancellationTokenModule;
import io.github.dp3510.core.execution.ExecutionManagerModule;
import io.github.dp3510.core.execution.ExecutionMetricsRegistryModule;
import io.github.dp3510.core.execution.ExecutionProfileResolverModule;
import io.github.dp3510.core.execution.ExecutionSchedulerModule;
import io.github.dp3510.core.execution.ExecutionWorkerPoolModule;
import io.github.dp3510.core.execution.ParallelTaskSchedulerModule;
import io.github.dp3510.core.execution.PartitioningStrategyModule;
import io.github.dp3510.core.execution.ReloadPerTaskDataStrategyModule;
import io.github.dp3510.core.execution.SequentialTaskSchedulerModule;
import io.github.dp3510.core.execution.SharedMutableDataStrategyModule;
import io.github.dp3510.core.execution.SharedReadOnlyDataStrategyModule;
import io.github.dp3510.core.execution.spi.ConfigurationResolverInt;
import io.github.dp3510.core.execution.spi.CycleControllerInt;
import io.github.dp3510.core.execution.spi.ExecutionSchedulerInt;
import io.github.dp3510.core.execution.spi.ExecutionStrategyInt;
import io.github.dp3510.core.execution.spi.TaskSchedulerInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.lifecycle.LxAppActivityInt;
import io.github.dp3510.core.interfaces.execution.LxAdaptiveRuntimeStateInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxDataStrategyInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.modules.LxModuleRegistryInt;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.interfaces.performance.LxPerfModuleInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.security.LxModuleSecInt;
import io.github.dp3510.core.interfaces.security.LxTokenManagerInt;
import io.github.dp3510.core.interfaces.secrets.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.terminal.LxSecretInputInt;
import io.github.dp3510.core.terminal.tools.SecretInputModule;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.interfaces.execution.LxAdmissionPolicyInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.lifecycle.JvmLivenessSentinelModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.tools.SecretVarKeys;
import io.github.dp3510.core.tools.SecretVarProbe;
import io.github.dp3510.core.tools.debugging.CoreOperationEvent;
import io.github.dp3510.core.tools.debugging.CoreOperationEventEmitter;
import io.github.dp3510.core.tools.debugging.CoreOperationKind;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.MemoryReserveModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.execution.DefaultAdmissionPolicyModule;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeControllerModule;
import io.github.dp3510.core.tools.performance.PerformanceMonitorModule;
import io.github.dp3510.core.tools.network.NetworkRequestSenderModule;
import io.github.dp3510.core.tools.progress.TerminalProgressControllerModule;

public class ModuleManager {

    private static volatile ModuleManagerModule REGISTRY;

    private static ModuleManagerModule registry() {
        ModuleManagerModule registry = REGISTRY;
        if (registry == null) {
            synchronized (ModuleManager.class) {
                registry = REGISTRY;
                if (registry == null) {
                    registry = new ModuleManagerModule();
                    REGISTRY = registry;
                }
            }
        }

        return registry;
    }

    public static LxModuleRegistryInt getModuleRegistry() {
        return registry();
    }

    // lifecycle teardown walk (b-02): non-building peek at the module
    // registry — returns the ModuleManagerModule instance only when it
    // was already created; null means no registry exists, so the
    // shutdown teardown walk is a no-op. Unlike getModuleRegistry()
    // this NEVER lazily constructs ModuleManagerModule during JVM exit,
    // where the ctor's seedDefaults() writes would hit the
    // SHUTTING_DOWN mutation gate anyway
    public static ModuleManagerModule peekModuleRegistry() {
        return REGISTRY;
    }

    public static BuilderRegistry getBuilderRegistry() {
        return registry().getBuilderRegistry();
    }

    public static ModuleFactoryRegistry getModuleFactoryRegistry() {
        return registry().getModuleFactoryRegistry();
    }

    // Module registry security contract (sec-07): the LxModuleSecInt
    // surface of the core-module-registry MODULE_STORE. READ/WRITE module
    // operations stay token-free — the contract gates only the
    // LOCK/UNLOCK/PROTECT/UNPROTECT protection transitions through
    // checkPermission
    public static LxModuleSecInt getModuleRegistrySecurity() {
        return registry().getSecurityContract();
    }

    // Universal registry manager (ur-03): stored as the keyed additional
    // module ModuleManagerModule.REGISTRY_MANAGER_KEY — a reserved
    // fixed-root key — when the core starter opens the registry bootstrap
    // phase; null before that
    public static LxRegistryManagerInt getRegistryManager() {
        Object registryManager = getAdditionalModules(ModuleManagerModule.REGISTRY_MANAGER_KEY);
        if (registryManager instanceof LxRegistryManagerInt)
            return (LxRegistryManagerInt) registryManager;

        return null;
    }

    // ur-07: consumer-owned NON-ROOT registry stores (terminal commands,
    // the secret store, ...) self-register with the registry-of-registries
    // lazily on first use — their owning module instances are created both
    // inside and after the core bootstrap window, so registration cannot
    // live in the bootstrap wiring alone. No-op while the bootstrap manager
    // is not open, the store carries the root flag, or the store id is
    // already registered; the check+register pair runs under the store's
    // own monitor so concurrent first-uses cannot double-register (a lost
    // race degrades to the manager's rejection log, never to a wrong store).
    //
    // COLLISION CONTRACT (audit L1/S6): the void signature is kept for BC —
    // callers that need the outcome must use tryRegisterConsumerRegistryStore,
    // which returns a ProcessingResult. A DIFFERENT store instance already
    // occupying the same registry id loses the race: the registered store
    // wins, the collision is logged at SECURITY level, and the caller's
    // store is NOT registered. Consumers fetching shared modules should
    // prefer the typed requireAdditionalModule(key, Class) accessor over
    // the raw-Object getAdditionalModules(key) cast.
    public static void registerConsumerRegistryStore(
        LxRegistryInt registryStore
    ) {
        tryRegisterConsumerRegistryStore(registryStore);
    }

    // result-returning variant of registerConsumerRegistryStore: SUCCESS
    // when the store is registered or already present (idempotent re-use of
    // the same instance), FAILURE with a SECURITY log on a foreign-instance
    // id collision; null/root stores and a closed bootstrap window report
    // success-without-registration semantics via a WARNING-free skip — they
    // return success because there is nothing to register, matching the
    // historical no-op contract
    public static ProcessingResult<Boolean> tryRegisterConsumerRegistryStore(
        LxRegistryInt registryStore
    ) {
        try {
            if (registryStore == null || registryStore.isRoot())
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The consumer registry store registration was skipped.", true);

            LxRegistryManagerInt registryManager = getRegistryManager();
            if (registryManager == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The consumer registry store registration was skipped because the registry bootstrap manager is not open.", true);

            synchronized (registryStore) {
                LxRegistryInt existingStore = registryManager.getRegistry(registryStore.getRegistryId());

                if (existingStore != null) {
                    // audit F39: the same instance re-registering is an
                    // idempotent no-op, but a DIFFERENT instance already
                    // occupying the id is a collision — the registered
                    // store wins and the violation is surfaced as
                    // SECURITY instead of silently dropping the caller's
                    // store (the void signature is kept for BC)
                    if (existingStore != registryStore)
                        return ProcessingResult.error(LogStatus.SECURITY, "Registry id [" + registryStore.getRegistryId() + "] collision: a different registry store instance is already registered.");

                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The consumer registry store is already registered.", true);
                }

                // lifecycle-hardening a-02 (C-2 follow-up): the manager's
                // registerRegistry result was previously discarded — a
                // post-COMPLETED/TERMINATED rejection (a-04 manager gate)
                // or any other denial was silently reported as success.
                // The rejection is now propagated as this method's error
                // result; consumer stores themselves carry NO lifecycle
                // gate (F1 ruling — drain-window writes are legitimate),
                // so this propagation is the only new behavior here
                ProcessingResult<Boolean> registration = registryManager.registerRegistry(registryStore);

                if (registration == null || !Boolean.TRUE.equals(registration.getSuccess()))
                    return registration != null
                        ? registration
                        : ProcessingResult.error(LogStatus.ERROR, "The consumer registry store [" + registryStore.getRegistryId() + "] registration was rejected by the registry manager.");

                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The consumer registry store was registered.", true);
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the consumer registry store.", e);
        }
    }

    // TEST SUPPORT — test-scoped only, not a production API: restores the
    // shared registry to its post-seed state (see ModuleManagerModule) and
    // resets the facade-level APP_VERSION static, so tests do not depend on
    // static state left by earlier classes.
    // Production code must never call this.
    public static void resetForTests() {
        // the JVM liveness sentinel is a NON-daemon thread — it must be
        // stopped BEFORE the registry reset or a leaked pin would keep
        // the surefire JVM alive forever; guarded so the common
        // not-engaged path stays log-noise free
        if (JvmLivenessSentinelModule.isSentinelEngaged())
            JvmLivenessSentinelModule.resetForTests();

        // mirror reset BEFORE the registry reset (lifecycle-hardening
        // a-02): registry().resetForTests() reseeds through
        // applySeedBatch -> the gated apply* bodies, which consult this
        // mirror — a terminal state left by the previous test would deny
        // every seed op and leave an EMPTY registry behind. The mirror
        // write stays under CORE_LIFECYCLE_LOCK like the sanctioned
        // writers so the write domain remains uniform and a racing gate
        // read can never observe a torn mirror/store pair
        synchronized (CORE_LIFECYCLE_LOCK) {
            CORE_LIFECYCLE_STATE_MIRROR = CoreLifecycleState.NOT_STARTED;
        }

        // lifecycle-hardening c-01: stop the seeded degraded-mode probe
        // BEFORE the registry wipe — resetForTests() reseeds a fresh
        // controller and an unstopped probe would leak a daemon thread
        // per reset (bounded join, interrupt wakes the sleep at once)
        LxDegradedModeInt degradedMode = getDegradedMode();
        if (degradedMode instanceof RuntimeDegradedModeControllerModule controller)
            controller.stop();

        // lifecycle-hardening c-02: release and clear the committed
        // emergency memory reserve + its statics before the registry
        // wipe so a bootstrap that ran initialize() does not leak a
        // held reserve (or a stale "already initialized" latch) into
        // the next test's fresh registry
        MemoryReserveModule.resetForTests();

        registry().resetForTests();

        APP_VERSION = "not-set";
        OUT_OF_MEMORY_DETECTED = false;
        KEEP_ALIVE_TERMINAL_ENGAGED = false;
        NORMAL_TERMINAL_SESSION_ESTABLISHED = false;
    }

    // TEST SUPPORT — test-scoped only, not a production API: clears just
    // the degraded-mode flag without touching the module registry, for
    // tests that must simulate a recovered runtime mid-test.
    // Production code must never call this; the public
    // setOutOfMemoryDetected is mark-only (audit F44).
    public static void resetOutOfMemoryDetectedForTests() {
        OUT_OF_MEMORY_DETECTED = false;

        // lifecycle-hardening c-01: also restore the degraded-state
        // controller to NORMAL/epoch 0 so tests can simulate a recovered
        // runtime mid-test; the probe keeps running on the seeded
        // instance. Foreign LxDegradedModeInt implementations have no
        // test-reset contract — documented bound
        LxDegradedModeInt degradedMode = getDegradedMode();
        if (degradedMode instanceof RuntimeDegradedModeControllerModule controller)
            controller.resetForTests();
    }

    // Degraded-mode flag (ki-10 / D4): set on the first caught
    // OutOfMemoryError by RuntimeDegradedModeModule.reportOutOfMemory;
    // shed guards on the observability hot paths read it as a single
    // allocation-free volatile read. The flag is a one-way latch
    // (audit F44): the public setter ignores false writes so no
    // in-process caller can silently un-degrade the shed guards; the
    // only reset paths are the test-scoped resetForTests() and
    // resetOutOfMemoryDetectedForTests().
    private static volatile boolean OUT_OF_MEMORY_DETECTED = false;

        // Getters
    // lifecycle-hardening c-01: derived read — when the degraded-mode
    // controller module is registered the state machine is authoritative
    // (state != NORMAL, i.e. PRESSURE or EMERGENCY both shed); before
    // module wiring completes the legacy volatile boolean is the
    // zero-cost fallback so shed guards keep working
    public static boolean isOutOfMemoryDetected() {
        LxDegradedModeInt degradedMode = getDegradedMode();
        if (degradedMode != null)
            return degradedMode.isDegraded();

        return OUT_OF_MEMORY_DETECTED;
    }

        // Setters
    // mark-only by contract: true latches the degraded flag, false is
    // ignored — a JVM that survived an OutOfMemoryError stays degraded.
    // c-01: a true write also routes into the controller's EMERGENCY
    // latch (upward transitionTo — allocation happens on this rare
    // manual path, never on the OOM hot path which uses the
    // allocation-free tryLatchEmergency inside RuntimeDegradedModeModule)
    public static void setOutOfMemoryDetected(
        boolean outOfMemoryDetected
    ) {
        if (!outOfMemoryDetected)
            return;

        OUT_OF_MEMORY_DETECTED = true;

        LxDegradedModeInt degradedMode = getDegradedMode();
        if (degradedMode != null)
            degradedMode.transitionTo(RuntimeDegradedState.EMERGENCY, "manual degraded-mode latch via ModuleManager.setOutOfMemoryDetected");
    }

    // Sticky terminal-session markers (failsafe-survivable-modes):
    // KEEP_ALIVE_TERMINAL_ENGAGED latches when the keep-alive helper
    // (TerminalKeepAliveModule) engages a non-daemon terminal to survive a
    // bootstrap failure; NORMAL_TERMINAL_SESSION_ESTABLISHED latches when a
    // normal TerminalModule.start() starts a session while the keep-alive
    // is NOT engaged. Both are one-way latches for the session — the
    // setters ignore false writes exactly like the degraded-mode flag —
    // and are cleared only by the test-scoped resetForTests(). The
    // shutdown suppression layer reads them to tell a keep-alive session
    // apart from a normal app terminal session.
    private static volatile boolean KEEP_ALIVE_TERMINAL_ENGAGED = false;
    private static volatile boolean NORMAL_TERMINAL_SESSION_ESTABLISHED = false;

        // Getters
    public static boolean isKeepAliveTerminalEngaged() {
        return KEEP_ALIVE_TERMINAL_ENGAGED;
    }

    public static boolean isNormalTerminalSessionEstablished() {
        return NORMAL_TERMINAL_SESSION_ESTABLISHED;
    }

        // Setters
    // mark-only by contract: true latches the sticky session marker,
    // false is ignored — a keep-alive engagement or a normal terminal
    // session, once observed, is never un-observed in-process
    public static void setKeepAliveTerminalEngaged(
        boolean keepAliveTerminalEngaged
    ) {
        if (!keepAliveTerminalEngaged)
            return;

        KEEP_ALIVE_TERMINAL_ENGAGED = true;
    }

    public static void setNormalTerminalSessionEstablished(
        boolean normalTerminalSessionEstablished
    ) {
        if (!normalTerminalSessionEstablished)
            return;

        NORMAL_TERMINAL_SESSION_ESTABLISHED = true;
    }

    // Variables
    public static LxVariablesInt getVariables() {
        return getModule(LxVariablesInt.class);
    }

    public static synchronized void setVariables(
        LxVariablesInt variables
    ) {
        if (variables == null)
            return;

        if (rejectModuleWriteOnTerminalLifecycle("The VARIABLES module set", CoreOperationKind.MODULE_REPLACED, LxVariablesInt.class.getName()))
            return;

        storeModule(LxVariablesInt.class, variables);

        emitModuleEvent(
            true,
            LogStatus.INFO,
            "The VARIABLES module was set.",
            CoreOperationKind.MODULE_REPLACED,
            LxVariablesInt.class.getName(),
            null
        );
    }

    public static boolean existsVariable(
        String key
    ) {
        if (key == null || key.isEmpty())
            return false;

        LxVariablesInt variables = getModule(LxVariablesInt.class);
        if (variables == null)
            return false;

        if (variables.asMap().containsKey(key))
            return true;

        // secret-zero s4: VariablesModule.system() excludes declared
        // secret keys from its snapshot, so asMap() alone reports them
        // absent even though the live process variables still provides them.
        // Runtime overrides already land in asMap() and are covered
        // above; the probe decides live-source existence without ever
        // materializing the value.
        if (SecretVarKeys.DECLARED_SECRET_VAR_KEYS.contains(key))
            return SecretVarProbe.exists(key);

        return false;
    }

    public static synchronized ProcessingResult<LxVariablesInt> setVariable(
        String key,
        String value
    ) {
        try {
            if (key == null || key.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Variable [variable name] is null or empty.");

            if (value == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [variable value] is null.");

            LxVariablesInt variables = getModule(LxVariablesInt.class);
            if (variables == null)
                return ProcessingResult.error(LogStatus.ERROR, "The VARIABLES module is not registered.");

            if (rejectModuleWriteOnTerminalLifecycle("The variable set [" + key + "]", CoreOperationKind.MODULE_REPLACED, LxVariablesInt.class.getName()))
                return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Cannot set variable [" + key + "]: the core lifecycle does not permit module mutations.");

            LxVariablesInt updatedVariables = variables.with(key, value);
            storeModule(LxVariablesInt.class, updatedVariables);

            return ProcessingResult.success(LogStatus.INFO, "Variable [" + key + "] was set.", updatedVariables);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while setting variable [" + key + "].", e);
        }
    }

    // Modules
        // Getters
    public static MainModule getMainModule() {
        return getModule(MainModule.class);
    }
    public static DebuggingModule getDebuggingModule() {
        return getModule(DebuggingModule.class);
    }
    public static FileLoggingModule getFileLoggingModule() {
        return getModule(FileLoggingModule.class);
    }
    public static FileLoggingControllerModule getFileLoggingControllerModule() {
        return getModule(FileLoggingControllerModule.class);
    }

    public static NetworkModule getNetworkModule() {
        return getModule(NetworkModule.class);
    }
    public static VaultModule getVaultModule() {
        return getModule(VaultModule.class);
    }

    public static ClientsModule getClientsModule() {
        return getModule(ClientsModule.class);
    }

    public static PerformanceModule getPerformanceModule() {
        return getModule(PerformanceModule.class);
    }

    public static PerformanceTuningModule getPerformanceTuningModule() {
        return getModule(PerformanceTuningModule.class);
    }

    public static ExecutionModule getExecutionModule() {
        return getModule(ExecutionModule.class);
    }

        // Setters
    public static void setMainModule(MainModule mainModule) {
        if (rejectModuleWriteOnTerminalLifecycle("The MAIN_MODULE module set", CoreOperationKind.MODULE_REPLACED, MainModule.class.getName()))
            return;

        storeModule(MainModule.class, mainModule);
        emitModuleEvent(true, LogStatus.INFO, "The MAIN_MODULE module was set.", CoreOperationKind.MODULE_REPLACED, MainModule.class.getName(), null);
    }
    public static void setDebuggingModule(DebuggingModule debuggingModule) {
        if (rejectModuleWriteOnTerminalLifecycle("The DEBUGGING_MODULE module set", CoreOperationKind.MODULE_REPLACED, DebuggingModule.class.getName()))
            return;

        storeModule(DebuggingModule.class, debuggingModule);
        emitModuleEvent(true, LogStatus.INFO, "The DEBUGGING_MODULE module was set.", CoreOperationKind.MODULE_REPLACED, DebuggingModule.class.getName(), null);
    }
    public static void setFileLoggingModule(FileLoggingModule fileLoggingModule) {
        if (rejectModuleWriteOnTerminalLifecycle("The FILE_LOGGING_MODULE module set", CoreOperationKind.MODULE_REPLACED, FileLoggingModule.class.getName()))
            return;

        storeModule(FileLoggingModule.class, fileLoggingModule);
        emitModuleEvent(true, LogStatus.INFO, "The FILE_LOGGING_MODULE module was set.", CoreOperationKind.MODULE_REPLACED, FileLoggingModule.class.getName(), null);
    }
    public static void setFileLoggingControllerModule(FileLoggingControllerModule fileLoggingController) {
        if (rejectModuleWriteOnTerminalLifecycle("The FILE_LOGGING_CONTROLLER module set", CoreOperationKind.MODULE_REPLACED, FileLoggingControllerModule.class.getName()))
            return;

        storeModule(FileLoggingControllerModule.class, fileLoggingController);
        emitModuleEvent(true, LogStatus.INFO, "The FILE_LOGGING_CONTROLLER module was set.", CoreOperationKind.MODULE_REPLACED, FileLoggingControllerModule.class.getName(), null);
    }

    public static void setNetworkModule(NetworkModule networkModule) {
        if (rejectModuleWriteOnTerminalLifecycle("The NETWORK_MODULE module set", CoreOperationKind.MODULE_REPLACED, NetworkModule.class.getName()))
            return;

        storeModule(NetworkModule.class, networkModule);
        emitModuleEvent(true, LogStatus.INFO, "The NETWORK_MODULE module was set.", CoreOperationKind.MODULE_REPLACED, NetworkModule.class.getName(), null);
    }
    public static void setVaultModule(VaultModule vaultModule) {
        if (rejectModuleWriteOnTerminalLifecycle("The VAULT_MODULE module set", CoreOperationKind.MODULE_REPLACED, VaultModule.class.getName()))
            return;

        storeModule(VaultModule.class, vaultModule);
        emitModuleEvent(true, LogStatus.INFO, "The VAULT_MODULE module was set.", CoreOperationKind.MODULE_REPLACED, VaultModule.class.getName(), null);
    }

    public static void setClientsModule(ClientsModule clientsModule) {
        if (rejectModuleWriteOnTerminalLifecycle("The CLIENTS_MODULE module set", CoreOperationKind.MODULE_REPLACED, ClientsModule.class.getName()))
            return;

        storeModule(ClientsModule.class, clientsModule);
        emitModuleEvent(true, LogStatus.INFO, "The CLIENTS_MODULE module was set.", CoreOperationKind.MODULE_REPLACED, ClientsModule.class.getName(), null);
    }

    public static void setPerformanceModule(PerformanceModule performanceModule) {
        if (rejectModuleWriteOnTerminalLifecycle("The PERFORMANCE_MODULE module set", CoreOperationKind.MODULE_REPLACED, PerformanceModule.class.getName()))
            return;

        storeModule(PerformanceModule.class, performanceModule);
        emitModuleEvent(true, LogStatus.INFO, "The PERFORMANCE_MODULE module was set.", CoreOperationKind.MODULE_REPLACED, PerformanceModule.class.getName(), null);
    }

    public static void setPerformanceTuningModule(PerformanceTuningModule performanceTuningModule) {
        if (rejectModuleWriteOnTerminalLifecycle("The PERFORMANCE_TUNING_MODULE module set", CoreOperationKind.MODULE_REPLACED, PerformanceTuningModule.class.getName()))
            return;

        storeModule(PerformanceTuningModule.class, performanceTuningModule);
        emitModuleEvent(true, LogStatus.INFO, "The PERFORMANCE_TUNING_MODULE module was set.", CoreOperationKind.MODULE_REPLACED, PerformanceTuningModule.class.getName(), null);
    }

    public static void setExecutionModule(ExecutionModule executionModule) {
        if (rejectModuleWriteOnTerminalLifecycle("The EXECUTION_MODULE module set", CoreOperationKind.MODULE_REPLACED, ExecutionModule.class.getName()))
            return;

        storeModule(ExecutionModule.class, executionModule);
        emitModuleEvent(true, LogStatus.INFO, "The EXECUTION_MODULE module was set.", CoreOperationKind.MODULE_REPLACED, ExecutionModule.class.getName(), null);
    }

    // Lifecycle
    private static final Object CORE_LIFECYCLE_LOCK = new Object();

    // Allocation-free lifecycle-state MIRROR (lifecycle-hardening a-01):
    // written only while holding CORE_LIFECYCLE_LOCK by the sanctioned
    // lifecycle writers (setCoreLifecycleStatus,
    // setCoreLifecycleStatusForTests) and reset by resetForTests();
    // read lock-free by registry mutation gates inside a store's
    // MUTATION_LOCK, where re-entering the module store would recurse on
    // the same monitor. This is a MIRROR, not the source of truth —
    // getCoreLifecycleStatus() (the registry entry) remains
    // authoritative. Divergence bound: a foreign writer storing a
    // CoreLifecycleStatus entry directly through MODULE_STORE bypasses
    // the mirror — acceptable because the store is composition-root
    // trusted and every sanctioned writer goes through this facade.
    private static volatile CoreLifecycleState CORE_LIFECYCLE_STATE_MIRROR = CoreLifecycleState.NOT_STARTED;

    public static CoreLifecycleStatus getCoreLifecycleStatus() {
        return getModule(CoreLifecycleStatus.class);
    }

    // Lock-free mirror read for mutation gates: returns
    // CORE_LIFECYCLE_STATE_MIRROR, NOT the registry entry — see the field
    // javadoc for the divergence bound
    public static CoreLifecycleState getCoreLifecycleState() {
        return CORE_LIFECYCLE_STATE_MIRROR;
    }

    // lifecycle-hardening a-02 facade fast-path: true while the core
    // lifecycle still permits module-domain mutations — NOT_STARTED,
    // BASIC_STARTED and STARTED. FAILED, SHUTTING_DOWN and TERMINATED
    // latch the module stores' mutation gate (installed on
    // MODULE_STORE + the builder/factory stores inside
    // ModuleManagerModule's ctor), so every facade write below would be
    // denied at the store anyway; the facade check exists for HONEST
    // REPORTING — it suppresses the misleading "was set/initialized"
    // success event and skips wasted work. Reads (getModule,
    // existModule, getAdditionalModules, require*) are NEVER gated, and
    // the store-level gate inside MUTATION_LOCK remains the authoritative
    // enforcement point — a lost race between this check and the store
    // degrades to the store's WARNING rejection.
    // Public since the config-overlay reload consumers (L1/L2 *ConfigurationsReloader
    // keyed-swap paths) need the SAME predicate to fail honestly BEFORE
    // attempting a swap the store gate would deny anyway — one canonical
    // source, no per-consumer lifecycle-state drift
    public static boolean isModuleRegistryWritable() {
        CoreLifecycleState state = getCoreLifecycleState();

        return state == null
            || state == CoreLifecycleState.NOT_STARTED
            || state == CoreLifecycleState.BASIC_STARTED
            || state == CoreLifecycleState.STARTED;
    }

    // emits the single WARNING rejection event for a facade write that
    // the latched lifecycle forbids; returns true when the caller must
    // bail out WITHOUT touching the store. Never constructs a
    // ProcessingResult — facade setters stay void/event-based
    private static boolean rejectModuleWriteOnTerminalLifecycle(
        String action,
        CoreOperationKind kind,
        String subject
    ) {
        if (isModuleRegistryWritable())
            return false;

        emitModuleEvent(
            false,
            LogStatus.WARNING,
            action + " was rejected: the core lifecycle [" + getCoreLifecycleState() + "] does not permit module mutations.",
            kind,
            subject,
            null
        );
        return true;
    }

    public static void setCoreLifecycleStatus(
        CoreLifecycleState state,
        String message
    ) {
        CoreLifecycleState effectiveState = state == null ? CoreLifecycleState.NOT_STARTED : state;

        // the read-check-write pair runs under CORE_LIFECYCLE_LOCK so two
        // concurrent writers cannot both pass validation on a stale
        // current state (audit F45)
        synchronized (CORE_LIFECYCLE_LOCK) {
            CoreLifecycleStatus currentStatus = getCoreLifecycleStatus();
            CoreLifecycleState currentState = currentStatus == null || currentStatus.getState() == null
                ? CoreLifecycleState.NOT_STARTED
                : currentStatus.getState();

            if (!isCoreLifecycleTransitionPermitted(currentState, effectiveState)) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot transition the core lifecycle from [" + currentState.name() + "] to [" + effectiveState.name() + "].");
                return;
            }

            // mirror update BEFORE storeModule, inside the same
            // CORE_LIFECYCLE_LOCK hold: storeModule acquires+releases the
            // store's MUTATION_LOCK internally, so writing the mirror
            // after it would leave a window where the terminal status is
            // committed but the mirror still reads the pre-terminal state
            // — a concurrent gate check on another store would then
            // PERMIT a mutation that must be denied (TOCTOU, audit
            // area-3). Deny-early is the safe direction: a mirror that
            // briefly reads a NEWER state than the store is conservative
            // (it can only over-deny a racing pre-terminal writer, never
            // under-deny a terminal one), and the store write immediately
            // follows inside the same monitor hold so the divergence is
            // bounded to nanoseconds on the trusted composition-root path
            CORE_LIFECYCLE_STATE_MIRROR = effectiveState;

            storeModule(CoreLifecycleStatus.class, new CoreLifecycleStatus(effectiveState, message));
        }

        // FAILED is the terminal bootstrap boundary — emit it once as a CORE
        // milestone regardless of which bootstrap step produced it
        if (effectiveState == CoreLifecycleState.FAILED)
            emitModuleEvent(
                true,
                LogStatus.CORE,
                "Core lifecycle entered the terminal [FAILED] state: " + message,
                CoreOperationKind.LIFECYCLE_STATE_CHANGED,
                effectiveState.name(),
                message
            );
    }

    // TEST SUPPORT — test-scoped only, not a production API: writes the
    // lifecycle status WITHOUT transition validation so tests can
    // restore an arbitrary captured state (the production setter rejects
    // backward and terminal-latched transitions, audit F45). The FAILED
    // milestone event is not re-emitted. Production code must never call
    // this.
    public static void setCoreLifecycleStatusForTests(
        CoreLifecycleState state,
        String message
    ) {
        // store + mirror under the same CORE_LIFECYCLE_LOCK so the pair is
        // atomic against a concurrent production writer; validation is
        // bypassed by contract (test-scoped restore of an arbitrary state)
        synchronized (CORE_LIFECYCLE_LOCK) {
            // mirror BEFORE store for the same deny-early rationale as
            // setCoreLifecycleStatus: no stale-read window where the
            // stored status is terminal but the mirror still permits
            CORE_LIFECYCLE_STATE_MIRROR = state == null ? CoreLifecycleState.NOT_STARTED : state;

            storeModule(CoreLifecycleStatus.class, new CoreLifecycleStatus(state, message));
        }
    }

    // F45 transition contract (audit-remediation-c mm-1): the lifecycle
    // is forward-only — NOT_STARTED < BASIC_STARTED < STARTED; FAILED is
    // reachable from any pre-terminal state and latches like TERMINATED
    // (no outgoing transitions at all — a FAILED->STARTED bootstrap retry
    // is not permitted); SHUTTING_DOWN is reachable from any
    // pre-terminal state and only leads to TERMINATED; a same-state
    // write on a non-terminal state is an idempotent re-mark, not a
    // transition
    private static boolean isCoreLifecycleTransitionPermitted(
        CoreLifecycleState from,
        CoreLifecycleState to
    ) {
        if (from == CoreLifecycleState.FAILED || from == CoreLifecycleState.TERMINATED)
            return false;

        if (from == to)
            return true;

        if (from == CoreLifecycleState.SHUTTING_DOWN)
            return to == CoreLifecycleState.TERMINATED;

        if (to == CoreLifecycleState.FAILED || to == CoreLifecycleState.SHUTTING_DOWN)
            return true;

        if (to == CoreLifecycleState.TERMINATED)
            return false;

        return lifecycleProgressRank(to) > lifecycleProgressRank(from);
    }

    private static int lifecycleProgressRank(
        CoreLifecycleState state
    ) {
        if (state == CoreLifecycleState.BASIC_STARTED)
            return 1;

        if (state == CoreLifecycleState.STARTED)
            return 2;

        return 0;
    }

    // App version
    private volatile static String APP_VERSION = "not-set";

        // Getters
        public static String getAppVersion() {
            return APP_VERSION;
        }

        // Setters
        public static void setAppVersion(String appVersion) {
            APP_VERSION = appVersion;

            ProcessingResult.success(LogStatus.INFO, "APP_VERSION was set.");
        }

    // Type-safe modules for upper layers
    public static <T> boolean addModule(Class<T> type, T module) {
        return registry().addModule(type, module);
    }

    public static <T> boolean replaceModule(Class<T> type, T module) {
        return registry().replaceModule(type, module);
    }

    public static <T> T getModule(Class<T> type) {
        return registry().getModule(type);
    }

    public static boolean removeModule(Class<?> type) {
        return registry().removeModule(type);
    }

    public static boolean existModule(Class<?> type) {
        return registry().existModule(type);
    }

    public static Set<Class<?>> getTypedModuleTypes() {
        return registry().getTypedModuleTypes();
    }

    public static <T> ProcessingResult<T> requireModule(Class<T> type) {
        return registry().requireModule(type);
    }

    public static <T> ProcessingResult<T> requireAdditionalModule(
        String key,
        Class<T> type
    ) {
        return registry().requireModule(key, type);
    }

    // Additional modules
    public static boolean existAdditionalModules(String key) {
        ProcessingResult.success(LogStatus.INFO, "The ADDITIONAL_MODULES [exist] function was invoked.");

        return registry().existModule(key);
    }

    public static Set<String> getAdditionalModulesKeySet() {
        return registry().getModuleKeys();
    }

    public static Object getAdditionalModules(String key) {
        return registry().getModule(key);
    }

    public static boolean addAdditionalModule(String key, Object moduleObject) {
        ProcessingResult.success(LogStatus.INFO, "The ADDITIONAL_MODULES [add] function was invoked.");

        if (key != null && !key.isEmpty())
            ProcessingResult.success(LogStatus.INFO, "[add] function argument: [" + key + "].");

        // a-02 facade honesty — same pre-check the typed setters run:
        // post-terminal lifecycle the store gate would deny anyway, so
        // report the truthful lifecycle reason instead of letting the
        // caller surface a bare "registry rejected" false
        if (rejectModuleWriteOnTerminalLifecycle("The ADDITIONAL_MODULES [add]", CoreOperationKind.MODULE_REGISTERED, key))
            return false;

        return registry().addModule(key, moduleObject);
    }

    public static boolean replaceAdditionalModule(String key, Object moduleObject) {
        ProcessingResult.success(LogStatus.INFO, "The ADDITIONAL_MODULES [replace] function was invoked.");

        if (key != null && !key.isEmpty())
            ProcessingResult.success(LogStatus.INFO, "[replace] function argument: [" + key + "].");

        if (rejectModuleWriteOnTerminalLifecycle("The ADDITIONAL_MODULES [replace]", CoreOperationKind.MODULE_REPLACED, key))
            return false;

        return registry().replaceModule(key, moduleObject);
    }

    public static boolean removeAdditionalModule(String key) {
        ProcessingResult.success(LogStatus.INFO, "The ADDITIONAL_MODULES [remove] function was invoked.");

        if (key != null && !key.isEmpty())
            ProcessingResult.success(LogStatus.INFO, "[remove] function argument: [" + key + "].");

        if (rejectModuleWriteOnTerminalLifecycle("The ADDITIONAL_MODULES [remove]", CoreOperationKind.MODULE_REMOVED, key))
            return false;

        return registry().removeModule(key);
    }

    // Secrets
    public static LxSecretStoreInt getSecretManager() {
        return getModule(LxSecretStoreInt.class);
    }

    // Secret input lane (lifecycle-hardening c-05): the seeded
    // LxSecretInputInt typed module — replaceable through the standard
    // typed-module replaceModule path so L1/L2 can substitute their own
    // masked reader; absent-module default is a shared SecretInputModule
    // instance so the lane can never silently turn off (same fail-safe
    // pattern as getAdmissionPolicy)
    private static final LxSecretInputInt SECRET_INPUT_DEFAULT =
        new SecretInputModule();

    public static LxSecretInputInt getSecretInput() {
        LxSecretInputInt secretInput = getModule(LxSecretInputInt.class);
        return secretInput != null ? secretInput : SECRET_INPUT_DEFAULT;
    }

    // Degraded mode (lifecycle-hardening c-01): the seeded
    // LxDegradedModeInt typed module — replaceable through the standard
    // typed-module replaceModule path so L1/L2 can substitute their own
    // policy; null only when a consumer removed the entry (shed guards
    // then fall back to the legacy OUT_OF_MEMORY_DETECTED boolean)
    public static LxDegradedModeInt getDegradedMode() {
        return getModule(LxDegradedModeInt.class);
    }

    // Admission policy (lifecycle-hardening c-03): the seeded
    // LxAdmissionPolicyInt typed module — replaceable through the
    // standard typed-module replaceModule path so L1/L2 can substitute
    // their own policy. Absent-module default is the DEFAULT policy
    // (fail-safe — never permissive-null): a removed entry still
    // yields a working DefaultAdmissionPolicyModule so admission can
    // never silently turn off
    private static final LxAdmissionPolicyInt ADMISSION_POLICY_DEFAULT =
        new DefaultAdmissionPolicyModule();

    public static LxAdmissionPolicyInt getAdmissionPolicy() {
        LxAdmissionPolicyInt policy = getModule(LxAdmissionPolicyInt.class);
        return policy != null ? policy : ADMISSION_POLICY_DEFAULT;
    }

    // Runtime-resilience configurations (lifecycle-hardening c-01):
    // the shared RUNTIME_RESILIENCE_* knob module built by
    // RuntimeResilienceConfigurationsModuleBuilder during basic-module
    // build; absent-module default reproduces the hardcoded values
    // exactly (shared immutable instance — never null)
    private static final RuntimeResilienceConfigurationsModule RUNTIME_RESILIENCE_CONFIGURATIONS_DEFAULT =
        new RuntimeResilienceConfigurationsModule();

    public static RuntimeResilienceConfigurationsModule getRuntimeResilienceConfigurations() {
        RuntimeResilienceConfigurationsModule configurations = getModule(RuntimeResilienceConfigurationsModule.class);
        return configurations != null ? configurations : RUNTIME_RESILIENCE_CONFIGURATIONS_DEFAULT;
    }

    // Variables/configuration knobs (variables-config standardization):
    // the shared VARIABLES_* bound module built by
    // VariablesConfigurationsModuleBuilder during basic-module build;
    // absent-module default reproduces the previously hardcoded
    // constants exactly (shared immutable instance — never null).
    //
    // PEEK-BASED READ (deliberate divergence from the sibling getters):
    // the config machinery's own consumers — VarFileParserRegistry,
    // DotConfSpecRegistry, DotConfOverlay — resolve this module at USE
    // time, and some of those uses run DURING CoreVarBootstrap before
    // the starter has touched ModuleManager at all. A constructing
    // getModule() there would seed the whole registry (and start the
    // degraded-mode probe) earlier than the bootstrap intends; the
    // peek returns null pre-registry and the absent-module default
    // applies, which is exactly the documented absent-module contract.
    private static final VariablesConfigurationsModule VARIABLES_CONFIGURATIONS_DEFAULT =
        new VariablesConfigurationsModule();

    public static VariablesConfigurationsModule getVariablesConfigurations() {
        ModuleManagerModule registry = peekModuleRegistry();
        VariablesConfigurationsModule configurations = registry == null
            ? null
            : registry.getModule(VariablesConfigurationsModule.class);
        return configurations != null ? configurations : VARIABLES_CONFIGURATIONS_DEFAULT;
    }

    // Security — token manager (sec-04): the seeded LxTokenManagerInt
    // typed module; replaceable through the standard typed-module
    // replaceModule path like any other seeded module (Q-4), null only
    // when a consumer removed the entry
    public static LxTokenManagerInt getTokenManager() {
        return getModule(LxTokenManagerInt.class);
    }

    // Network client (fixed root)
        // Getters
    public static LxNetworkClientInt getNetworkClient() {
        LxNetworkClientInt networkClient = getModule(LxNetworkClientInt.class);
        if (networkClient == null)
            initNetworkClient();

        return getModule(LxNetworkClientInt.class);
    }

    // the shared HttpClient used by client-agnostic modules: CUSTOM first,
    // then DEFAULT, then the insecure TRUST_EVERY_ONE fallback; null when none is built
    public static HttpClient getPreferredHttpClient() {
        HttpClient customHttpClient = getCustomHttpClient();
        if (customHttpClient != null)
            return customHttpClient;

        HttpClient defaultHttpClient = getDefaultHttpClient();
        if (defaultHttpClient != null)
            return defaultHttpClient;

        return getTrustEveryOneHttpClient();
    }

        // Setters
    public static void setNetworkClient(
        LxNetworkClientInt networkClient
    ) {
        if (rejectModuleWriteOnTerminalLifecycle("The NETWORK_CLIENT module set", CoreOperationKind.MODULE_REPLACED, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY))
            return;

        registry().storeFixedRootModule(LxNetworkClientInt.class, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY, networkClient);

        emitModuleEvent(true, LogStatus.INFO, "The NETWORK_CLIENT module was set.", CoreOperationKind.MODULE_REPLACED, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY, null);
    }

    public static void initNetworkClient() {
        if (getModule(LxNetworkClientInt.class) != null)
            return;

        if (rejectModuleWriteOnTerminalLifecycle("The NETWORK_CLIENT module initialization", CoreOperationKind.MODULE_REGISTERED, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY))
            return;

        boolean wasInitialized = false;
        synchronized (ModuleManager.class) {
            if (getModule(LxNetworkClientInt.class) == null) {
                // the no-arg sender resolves the preferred shared HttpClient per send,
                // so it stays correct across HTTP client rebuilds
                registry().storeFixedRootModule(LxNetworkClientInt.class, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY, new NetworkRequestSenderModule());
                wasInitialized = true;
            }
        }

        // a-02: re-check before emitting — a lifecycle latch racing the
        // store leaves wasInitialized true with the entry still absent,
        // and the store's WARNING rejection already reported the denial
        if (wasInitialized && getModule(LxNetworkClientInt.class) != null)
            emitModuleEvent(true, LogStatus.INFO, "The NETWORK_CLIENT module was initialized.", CoreOperationKind.MODULE_REGISTERED, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY, null);
    }

    // Tools
        // Getters
    public static ObjectMapper getObjectMapper() {
        return getModule(ObjectMapper.class);
    }
    public static Scanner getScanner() {
        return getModule(Scanner.class);
    }

    public static HttpClient getCustomHttpClient() {
        ModuleManagerModule.HttpClientModules httpClientModules = getModule(ModuleManagerModule.HttpClientModules.class);
        if (httpClientModules == null)
            return null;

        return httpClientModules.getCustomHttpClient();
    }
    public static HttpClient getDefaultHttpClient() {
        ModuleManagerModule.HttpClientModules httpClientModules = getModule(ModuleManagerModule.HttpClientModules.class);
        if (httpClientModules == null)
            return null;

        return httpClientModules.getDefaultHttpClient();
    }
    public static HttpClient getTrustEveryOneHttpClient() {
        ModuleManagerModule.HttpClientModules httpClientModules = getModule(ModuleManagerModule.HttpClientModules.class);
        if (httpClientModules == null)
            return null;

        return httpClientModules.getTrustEveryOneHttpClient();
    }

        // Setters
    public static void setObjectMapper(ObjectMapper objectMapper) {
        if (rejectModuleWriteOnTerminalLifecycle("The OBJECT_MAPPER module set", CoreOperationKind.MODULE_REPLACED, ObjectMapper.class.getName()))
            return;

        storeModule(ObjectMapper.class, objectMapper);

        emitModuleEvent(true, LogStatus.INFO, "OBJECT_MAPPER was set.", CoreOperationKind.MODULE_REPLACED, ObjectMapper.class.getName(), null);
    }
    public static void setScanner(Scanner scanner) {
        if (rejectModuleWriteOnTerminalLifecycle("The SCANNER module set", CoreOperationKind.MODULE_REPLACED, Scanner.class.getName()))
            return;

        storeModule(Scanner.class, scanner);

        emitModuleEvent(true, LogStatus.INFO, "SCANNER was set.", CoreOperationKind.MODULE_REPLACED, Scanner.class.getName(), null);
    }

    public static void setCustomHttpClient(HttpClient customHttpClient) {
        // okhttp-http-clients s6: delegates to replaceCustomHttpClient and
        // DISCARDS the displaced client — the setter contract stays a bare
        // swap + event so tests and runtime code can install/restore stub
        // or shared clients without killing them; shutdown of a displaced
        // client lives ONLY in ModuleBuilderControllerModule.placeHttpClient
        replaceCustomHttpClient(customHttpClient);
    }

    // okhttp-http-clients s6: swap-and-return variant of the HTTP client
    // setters — emits the same MODULE_REPLACED event, performs the same
    // atomic swap through the synchronized HttpClientModules.replace*,
    // and returns the DISPLACED client (null when the slot was empty, the
    // holder module is absent, or the lifecycle gate rejected the write).
    // Callers that own rebuild semantics (placeHttpClient) shut the
    // returned client down; every other caller should use the plain
    // setter and drop the reference.
    public static HttpClient replaceCustomHttpClient(HttpClient customHttpClient) {
        // a-02: these setters mutate the HttpClientModules POJO rather
        // than the store, so the store gate cannot see them — the facade
        // check is their only lifecycle guard
        if (rejectModuleWriteOnTerminalLifecycle("The CUSTOM_HTTP_CLIENT module set", CoreOperationKind.MODULE_REPLACED, "CUSTOM_HTTP_CLIENT"))
            return null;

        emitModuleEvent(true, LogStatus.INFO, "The CUSTOM_HTTP_CLIENT module was set.", CoreOperationKind.MODULE_REPLACED, "CUSTOM_HTTP_CLIENT", null);

        ModuleManagerModule.HttpClientModules httpClientModules = getModule(ModuleManagerModule.HttpClientModules.class);
        if (httpClientModules == null)
            return null;

        return httpClientModules.replaceCustomHttpClient(customHttpClient);
    }
    public static void setDefaultHttpClient(HttpClient defaultHttpClient) {
        // see setCustomHttpClient: swap + event only, displaced client is
        // intentionally NOT shut down on this path
        replaceDefaultHttpClient(defaultHttpClient);
    }

    public static HttpClient replaceDefaultHttpClient(HttpClient defaultHttpClient) {
        if (rejectModuleWriteOnTerminalLifecycle("The DEFAULT_HTTP_CLIENT module set", CoreOperationKind.MODULE_REPLACED, "DEFAULT_HTTP_CLIENT"))
            return null;

        emitModuleEvent(true, LogStatus.INFO, "The DEFAULT_HTTP_CLIENT module was set.", CoreOperationKind.MODULE_REPLACED, "DEFAULT_HTTP_CLIENT", null);

        ModuleManagerModule.HttpClientModules httpClientModules = getModule(ModuleManagerModule.HttpClientModules.class);
        if (httpClientModules == null)
            return null;

        return httpClientModules.replaceDefaultHttpClient(defaultHttpClient);
    }
    public static void setTrustEveryOneHttpClient(HttpClient trustEveryOneHttpClient) {
        // see setCustomHttpClient: swap + event only, displaced client is
        // intentionally NOT shut down on this path
        replaceTrustEveryOneHttpClient(trustEveryOneHttpClient);
    }

    public static HttpClient replaceTrustEveryOneHttpClient(HttpClient trustEveryOneHttpClient) {
        if (rejectModuleWriteOnTerminalLifecycle("The TRUST_EVERY_ONE_HTTP_CLIENT module set", CoreOperationKind.MODULE_REPLACED, "TRUST_EVERY_ONE_HTTP_CLIENT"))
            return null;

        emitModuleEvent(true, LogStatus.INFO, "The TRUST_EVERY_ONE_HTTP_CLIENT module was set.", CoreOperationKind.MODULE_REPLACED, "TRUST_EVERY_ONE_HTTP_CLIENT", null);

        ModuleManagerModule.HttpClientModules httpClientModules = getModule(ModuleManagerModule.HttpClientModules.class);
        if (httpClientModules == null)
            return null;

        return httpClientModules.replaceTrustEveryOneHttpClient(trustEveryOneHttpClient);
    }

    // Terminal progress
    public static LxProgressControllerInt getTerminalProgressController() {
        return getModule(LxProgressControllerInt.class);
    }

    public static void setTerminalProgressController(
        LxProgressControllerInt terminalProgressController
    ) {
        if (rejectModuleWriteOnTerminalLifecycle("The TERMINAL_PROGRESS_CONTROLLER module set", CoreOperationKind.MODULE_REPLACED, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY))
            return;

        // LxProgressControllerInt is a fixed-root type: the typed and keyed
        // entries must be written atomically through the 3-arg fixed-root store
        registry().storeFixedRootModule(LxProgressControllerInt.class, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY, terminalProgressController);

        emitModuleEvent(true, LogStatus.INFO, "The TERMINAL_PROGRESS_CONTROLLER module was set.", CoreOperationKind.MODULE_REPLACED, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY, null);
    }

    public static void initTerminalProgressController() {
        if (getModule(LxProgressControllerInt.class) != null)
            return;

        if (rejectModuleWriteOnTerminalLifecycle("The TERMINAL_PROGRESS_CONTROLLER module initialization", CoreOperationKind.MODULE_REGISTERED, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY))
            return;

        boolean wasInitialized = false;
        synchronized (ModuleManager.class) {
            if (getModule(LxProgressControllerInt.class) == null) {
                TerminalProgressControllerModule terminalProgressController = new TerminalProgressControllerModule();
                registry().storeFixedRootModule(LxProgressControllerInt.class, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY, terminalProgressController);
                wasInitialized = true;
            }
        }

        if (wasInitialized && getModule(LxProgressControllerInt.class) != null)
            emitModuleEvent(true, LogStatus.INFO, "The TERMINAL_PROGRESS_CONTROLLER module was initialized.", CoreOperationKind.MODULE_REGISTERED, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY, null);
    }

    // Performance monitor
    public static LxPerformanceMonitorInt getPerformanceMonitor() {
        return getModule(LxPerformanceMonitorInt.class);
    }

    public static void setPerformanceMonitor(
        LxPerformanceMonitorInt performanceMonitor
    ) {
        if (rejectModuleWriteOnTerminalLifecycle("The PERFORMANCE_MONITOR module set", CoreOperationKind.MODULE_REPLACED, LxPerformanceMonitorInt.class.getName()))
            return;

        storeModule(LxPerformanceMonitorInt.class, performanceMonitor);

        emitModuleEvent(true, LogStatus.INFO, "The PERFORMANCE_MONITOR module was set.", CoreOperationKind.MODULE_REPLACED, LxPerformanceMonitorInt.class.getName(), null);
    }

    public static void initPerformanceMonitor() {
        if (getModule(LxPerformanceMonitorInt.class) != null)
            return;

        if (rejectModuleWriteOnTerminalLifecycle("The PERFORMANCE_MONITOR module initialization", CoreOperationKind.MODULE_REGISTERED, LxPerformanceMonitorInt.class.getName()))
            return;

        boolean wasInitialized = false;
        synchronized (ModuleManager.class) {
            if (getModule(LxPerformanceMonitorInt.class) == null) {
                storeModule(LxPerformanceMonitorInt.class, new PerformanceMonitorModule());
                wasInitialized = true;
            }
        }

        if (wasInitialized && getModule(LxPerformanceMonitorInt.class) != null)
            emitModuleEvent(true, LogStatus.INFO, "The PERFORMANCE_MONITOR module was initialized.", CoreOperationKind.MODULE_REGISTERED, LxPerformanceMonitorInt.class.getName(), null);
    }

    // Perf module umbrella + live ceilings (PERF-03)
    public static LxPerfModuleInt getPerfModule() {
        return getModule(LxPerfModuleInt.class);
    }

    public static LxPerformanceConstraintsInt getPerformanceConstraints() {
        return getModule(LxPerformanceConstraintsInt.class);
    }

    // Applied adaptive directives read seam (adaptive-policy-targets s1) —
    // quiet getModule, may return null before initWorkerPool runs; consumers
    // treat absence as "unconstrained" (pre-initiative behavior)
    public static LxAdaptiveRuntimeStateInt getAdaptiveRuntimeState() {
        return getModule(LxAdaptiveRuntimeStateInt.class);
    }

    // App activity
        // Getters
    public static LxAppActivityInt getAppActivity() {
        LxAppActivityInt appActivity = getModule(LxAppActivityInt.class);
        if (appActivity == null)
            initAppActivity();

        return getModule(LxAppActivityInt.class);
    }

    public static void initAppActivity() {
        if (getModule(LxAppActivityInt.class) != null)
            return;

        if (rejectModuleWriteOnTerminalLifecycle("The APP_ACTIVITY module initialization", CoreOperationKind.MODULE_REGISTERED, LxAppActivityInt.class.getName()))
            return;

        AppActivityControllerModule appActivityController = null;

        synchronized (ModuleManager.class) {
            if (getModule(LxAppActivityInt.class) == null) {
                appActivityController = new AppActivityControllerModule();
                storeModule(LxAppActivityInt.class, appActivityController);
            }
        }

        // a-02: start()+emit only when OUR instance actually landed in
        // the store — a lifecycle latch racing the write leaves the
        // entry absent (the store already reported its WARNING denial)
        // and an unstored controller must never be started
        if (appActivityController != null && getModule(LxAppActivityInt.class) == appActivityController) {
            appActivityController.start();
            emitModuleEvent(true, LogStatus.INFO, "The APP_ACTIVITY module was initialized.", CoreOperationKind.MODULE_REGISTERED, LxAppActivityInt.class.getName(), null);
        }
    }

    // Execution metrics
        // Getters
    public static LxExecutionMetricsInt getExecutionMetrics() {
        LxExecutionMetricsInt executionMetrics = getModule(LxExecutionMetricsInt.class);
        if (executionMetrics == null)
            initExecutionMetrics();

        return getModule(LxExecutionMetricsInt.class);
    }

    public static void initExecutionMetrics() {
        if (getModule(LxExecutionMetricsInt.class) != null)
            return;

        if (rejectModuleWriteOnTerminalLifecycle("The EXECUTION_METRICS module initialization", CoreOperationKind.MODULE_REGISTERED, LxExecutionMetricsInt.class.getName()))
            return;

        // ExecutionModule values are pushed into the registry at init so the
        // throttled metrics file line honors EXECUTION_MODULE_METRICS_ENABLED
        // and EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS; field reads are plain
        // volatile-free POJO access and happen outside the registry lock
        boolean metricsEnabled = ExecutionMetricsRegistryModule.DEFAULT_METRICS_ENABLED;
        long metricsLogIntervalMs = ExecutionMetricsRegistryModule.DEFAULT_METRICS_LOG_INTERVAL_MS;

        ExecutionModule executionModule = getExecutionModule();
        if (executionModule != null) {
            metricsEnabled = executionModule.EXECUTION_MODULE_METRICS_ENABLED;
            metricsLogIntervalMs = executionModule.EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS;
        }

        ExecutionMetricsRegistryModule executionMetricsRegistry = null;

        synchronized (ModuleManager.class) {
            if (getModule(LxExecutionMetricsInt.class) == null) {
                executionMetricsRegistry = new ExecutionMetricsRegistryModule(metricsEnabled, metricsLogIntervalMs);
                storeModule(LxExecutionMetricsInt.class, executionMetricsRegistry);
            }
        }

        if (executionMetricsRegistry != null && getModule(LxExecutionMetricsInt.class) != null)
            emitModuleEvent(true, LogStatus.INFO, "The EXECUTION_METRICS module was initialized.", CoreOperationKind.MODULE_REGISTERED, LxExecutionMetricsInt.class.getName(), null);
    }

    // Execution cancellation (global root token; engine internals fetch it
    // via ModuleManager and derive per-scope tokens through the module's
    // createToken/createChildToken factories — EXE-08 deferred this slot)
        // Getters
    public static LxCancellationTokenInt getExecutionCancellationToken() {
        LxCancellationTokenInt cancellationToken = getModule(LxCancellationTokenInt.class);
        if (cancellationToken == null)
            initExecutionCancellationToken();

        return getModule(LxCancellationTokenInt.class);
    }

    public static void initExecutionCancellationToken() {
        if (getModule(LxCancellationTokenInt.class) != null)
            return;

        if (rejectModuleWriteOnTerminalLifecycle("The EXECUTION_CANCELLATION_TOKEN module initialization", CoreOperationKind.MODULE_REGISTERED, LxCancellationTokenInt.class.getName()))
            return;

        ExecutionCancellationTokenModule cancellationToken = null;

        synchronized (ModuleManager.class) {
            if (getModule(LxCancellationTokenInt.class) == null) {
                cancellationToken = new ExecutionCancellationTokenModule();
                storeModule(LxCancellationTokenInt.class, cancellationToken);
                // the concrete type is registered too so engine internals can
                // reach the createToken/createChildToken factories without a cast
                storeModule(ExecutionCancellationTokenModule.class, cancellationToken);
            }
        }

        if (cancellationToken != null && getModule(LxCancellationTokenInt.class) != null)
            emitModuleEvent(true, LogStatus.INFO, "The EXECUTION_CANCELLATION_TOKEN module was initialized.", CoreOperationKind.MODULE_REGISTERED, LxCancellationTokenInt.class.getName(), null);
    }

    // Execution engine wiring (EXE-11 — completes the EXE-17 deferred §6.5
    // inits). Engine modules are constructed OUTSIDE the ModuleManager
    // monitor because their constructors build ProcessingResult logs
    // (T-0002 rule); a lost init race just discards an inert instance —
    // worker-pool threads only spawn lazily on first submit. Strategy and
    // task-scheduler SPIs are multi-impl roles: they are ctor-injected
    // lists into ExecutionSchedulerModule, NOT singleton typed slots.
    // LifecycleControllerInt is a per-run object created by the manager,
    // never a ModuleManager module.
        // Getters
    public static LxExecutionManagerInt getExecutionManager() {
        LxExecutionManagerInt executionManager = getModule(LxExecutionManagerInt.class);
        if (executionManager == null)
            initExecutionManager();

        return getModule(LxExecutionManagerInt.class);
    }

    public static ExecutionSchedulerInt getExecutionScheduler() {
        ExecutionSchedulerInt executionScheduler = getModule(ExecutionSchedulerInt.class);
        if (executionScheduler == null)
            initExecutionScheduler();

        return getModule(ExecutionSchedulerInt.class);
    }

    public static CycleControllerInt getExecutionCycleController() {
        CycleControllerInt cycleController = getModule(CycleControllerInt.class);
        if (cycleController == null)
            initCycleController();

        return getModule(CycleControllerInt.class);
    }

    public static ConfigurationResolverInt getExecutionResolver() {
        ConfigurationResolverInt configurationResolver = getModule(ConfigurationResolverInt.class);
        if (configurationResolver == null)
            initExecutionResolver();

        return getModule(ConfigurationResolverInt.class);
    }

        // Inits
    public static void initWorkerPool() {
        // prod-audit L-2: the worker-pool slot and the adaptive-applier
        // slot are INDEPENDENT — a foreign WorkerPoolInt pre-registered
        // by an embedding must not silently disarm the whole adaptive
        // directive pipeline, so each slot gets-or-inits on its own and
        // the fast-path return requires BOTH to be satisfied
        if (getModule(WorkerPoolInt.class) != null && getModule(LxAdaptiveRuntimeStateInt.class) != null)
            return;

        if (rejectModuleWriteOnTerminalLifecycle("The EXECUTION_WORKER_POOL module initialization", CoreOperationKind.MODULE_REGISTERED, WorkerPoolInt.class.getName()))
            return;

        // constructed outside the monitor — the pool ctor resolves
        // ExecutionModule and perf constraints and logs ProcessingResults;
        // only the slots still absent are built (a present slot's
        // instance is never replaced here — foreign registrations win)
        ExecutionWorkerPoolModule workerPool = getModule(WorkerPoolInt.class) == null ? new ExecutionWorkerPoolModule() : null;
        // adaptive-policy-targets s1 — the directive applier is the sole
        // LxAdaptiveDirectiveConsumerInt and the only writer of applied
        // directive state; its ctor is trivial (no ModuleManager reads, no
        // logging) so it is constructed outside the monitor exactly like
        // the pool, then dual-stored inside the same guarded block
        AdaptiveDirectiveApplierModule adaptiveApplier = getModule(LxAdaptiveRuntimeStateInt.class) == null ? new AdaptiveDirectiveApplierModule() : null;
        boolean wasPoolInitialized = false;
        boolean wasApplierInitialized = false;

        synchronized (ModuleManager.class) {
            if (workerPool != null && getModule(WorkerPoolInt.class) == null) {
                storeModule(WorkerPoolInt.class, workerPool);
                storeModule(ExecutionWorkerPoolModule.class, workerPool);
                wasPoolInitialized = true;
            }

            if (adaptiveApplier != null && getModule(LxAdaptiveRuntimeStateInt.class) == null) {
                // typed read seam for every effect path + concrete lookup
                // for tests/diagnostics — same instance
                storeModule(LxAdaptiveRuntimeStateInt.class, adaptiveApplier);
                storeModule(AdaptiveDirectiveApplierModule.class, adaptiveApplier);
                wasApplierInitialized = true;
            }
        }

        if (wasPoolInitialized && getModule(WorkerPoolInt.class) != null)
            emitModuleEvent(true, LogStatus.INFO, "The EXECUTION_WORKER_POOL module was initialized.", CoreOperationKind.MODULE_REGISTERED, WorkerPoolInt.class.getName(), null);

        if (wasApplierInitialized && getModule(LxAdaptiveRuntimeStateInt.class) != null)
            emitModuleEvent(true, LogStatus.INFO, "The ADAPTIVE_DIRECTIVE_APPLIER module was initialized.", CoreOperationKind.MODULE_REGISTERED, LxAdaptiveRuntimeStateInt.class.getName(), null);
    }

    public static void initExecutionScheduler() {
        if (getModule(ExecutionSchedulerInt.class) != null)
            return;

        if (rejectModuleWriteOnTerminalLifecycle("The EXECUTION_SCHEDULER module initialization", CoreOperationKind.MODULE_REGISTERED, ExecutionSchedulerInt.class.getName()))
            return;

        // get-or-init the worker pool through the module registry directly —
        // consumers must go through LxExecutionManagerInt, never the raw pool
        initWorkerPool();
        WorkerPoolInt workerPool = getModule(WorkerPoolInt.class);

        if (workerPool == null) {
            emitModuleEvent(false, LogStatus.ERROR, "Cannot initialize the execution scheduler, the worker pool is not available.", CoreOperationKind.MODULE_REGISTERED, ExecutionSchedulerInt.class.getName(), null);
            return;
        }

        // multi-impl SPIs are wired as ctor-injected lists — one module per
        // ExecutionStrategyType / TaskSchedulingMode role
        List<ExecutionStrategyInt> strategies = new ArrayList<>();
        strategies.add(new BatchDistributionStrategyModule(workerPool));
        strategies.add(new PartitioningStrategyModule(workerPool));

        List<TaskSchedulerInt> taskSchedulers = new ArrayList<>();
        taskSchedulers.add(new SequentialTaskSchedulerModule(workerPool));
        taskSchedulers.add(new ParallelTaskSchedulerModule(workerPool));

        ExecutionSchedulerModule executionScheduler = new ExecutionSchedulerModule(strategies, taskSchedulers);
        boolean wasInitialized = false;

        synchronized (ModuleManager.class) {
            if (getModule(ExecutionSchedulerInt.class) == null) {
                storeModule(ExecutionSchedulerInt.class, executionScheduler);
                storeModule(ExecutionSchedulerModule.class, executionScheduler);
                wasInitialized = true;
            }
        }

        if (wasInitialized && getModule(ExecutionSchedulerInt.class) != null)
            emitModuleEvent(true, LogStatus.INFO, "The EXECUTION_SCHEDULER module was initialized.", CoreOperationKind.MODULE_REGISTERED, ExecutionSchedulerInt.class.getName(), null);
    }

    public static void initCycleController() {
        if (getModule(CycleControllerInt.class) != null)
            return;

        if (rejectModuleWriteOnTerminalLifecycle("The CYCLE_CONTROLLER module initialization", CoreOperationKind.MODULE_REGISTERED, CycleControllerInt.class.getName()))
            return;

        // one strategy module per DataStrategyType — the cycle controller
        // selects by the RESOLVED profile type at run time
        List<LxDataStrategyInt> dataStrategies = new ArrayList<>();
        dataStrategies.add(new SharedReadOnlyDataStrategyModule());
        dataStrategies.add(new SharedMutableDataStrategyModule());
        dataStrategies.add(new CopyPerTaskDataStrategyModule());
        dataStrategies.add(new ReloadPerTaskDataStrategyModule());

        CycleControllerModule cycleController = new CycleControllerModule(dataStrategies);
        boolean wasInitialized = false;

        synchronized (ModuleManager.class) {
            if (getModule(CycleControllerInt.class) == null) {
                storeModule(CycleControllerInt.class, cycleController);
                storeModule(CycleControllerModule.class, cycleController);
                wasInitialized = true;
            }
        }

        if (wasInitialized && getModule(CycleControllerInt.class) != null)
            emitModuleEvent(true, LogStatus.INFO, "The CYCLE_CONTROLLER module was initialized.", CoreOperationKind.MODULE_REGISTERED, CycleControllerInt.class.getName(), null);
    }

    public static void initExecutionResolver() {
        if (getModule(ConfigurationResolverInt.class) != null)
            return;

        if (rejectModuleWriteOnTerminalLifecycle("The EXECUTION_RESOLVER module initialization", CoreOperationKind.MODULE_REGISTERED, ConfigurationResolverInt.class.getName()))
            return;

        ExecutionProfileResolverModule configurationResolver = new ExecutionProfileResolverModule();
        boolean wasInitialized = false;

        synchronized (ModuleManager.class) {
            if (getModule(ConfigurationResolverInt.class) == null) {
                storeModule(ConfigurationResolverInt.class, configurationResolver);
                storeModule(ExecutionProfileResolverModule.class, configurationResolver);
                wasInitialized = true;
            }
        }

        if (wasInitialized && getModule(ConfigurationResolverInt.class) != null)
            emitModuleEvent(true, LogStatus.INFO, "The EXECUTION_RESOLVER module was initialized.", CoreOperationKind.MODULE_REGISTERED, ConfigurationResolverInt.class.getName(), null);
    }

    public static void initExecutionManager() {
        if (getModule(LxExecutionManagerInt.class) != null)
            return;

        if (rejectModuleWriteOnTerminalLifecycle("The EXECUTION_MANAGER module initialization", CoreOperationKind.MODULE_REGISTERED, LxExecutionManagerInt.class.getName()))
            return;

        // dependency order: pool -> scheduler (needs pool) -> cycle
        // controller -> resolver -> manager composition root
        initWorkerPool();
        initExecutionScheduler();
        initCycleController();
        initExecutionResolver();
        initExecutionMetrics();
        initExecutionCancellationToken();

        WorkerPoolInt workerPool = getModule(WorkerPoolInt.class);
        ExecutionSchedulerInt executionScheduler = getModule(ExecutionSchedulerInt.class);
        CycleControllerInt cycleController = getModule(CycleControllerInt.class);
        ConfigurationResolverInt configurationResolver = getModule(ConfigurationResolverInt.class);

        if (workerPool == null || executionScheduler == null || cycleController == null || configurationResolver == null) {
            emitModuleEvent(false, LogStatus.ERROR, "Cannot initialize the execution manager, engine dependencies are not available.", CoreOperationKind.MODULE_REGISTERED, LxExecutionManagerInt.class.getName(), null);
            return;
        }

        ExecutionManagerModule executionManager = new ExecutionManagerModule(
            workerPool,
            executionScheduler,
            cycleController,
            configurationResolver
        );
        boolean wasInitialized = false;

        synchronized (ModuleManager.class) {
            if (getModule(LxExecutionManagerInt.class) == null) {
                storeModule(LxExecutionManagerInt.class, executionManager);
                storeModule(ExecutionManagerModule.class, executionManager);
                wasInitialized = true;
            }
        }

        if (wasInitialized && getModule(LxExecutionManagerInt.class) != null)
            emitModuleEvent(true, LogStatus.INFO, "The EXECUTION_MANAGER module was initialized.", CoreOperationKind.MODULE_REGISTERED, LxExecutionManagerInt.class.getName(), null);
    }

    // Terminal
        // Getters
        public static TerminalModule fetchTerminal() {
            return getModule(TerminalModule.class);
        }

        public static TerminalModule getTerminal() {
            return getModule(TerminalModule.class);
        }

        public static void setTerminal(
            TerminalModule terminal
        ) {
            if (rejectModuleWriteOnTerminalLifecycle("The TERMINAL module set", CoreOperationKind.MODULE_REPLACED, ModuleManagerModule.TERMINAL_KEY))
                return;

            registry().storeFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY, terminal);

            emitModuleEvent(true, LogStatus.MESSAGE, "The TERMINAL module was set.", CoreOperationKind.MODULE_REPLACED, ModuleManagerModule.TERMINAL_KEY, null);
        }

        // daemon by default: the interactive input loop must not pin JVM
        // exit on its own; keep-alive paths use
        // initTerminalForKeepAlive(false) — the sanctioned post-terminal
        // install — while regular post-terminal initTerminal stays gated
        public static void initTerminal() {
            initTerminal(true);
        }

        public static void initTerminal(
            boolean daemonThread
        ) {
            if (getModule(TerminalModule.class) != null)
                return;

            if (rejectModuleWriteOnTerminalLifecycle("The TERMINAL module initialization", CoreOperationKind.MODULE_REGISTERED, ModuleManagerModule.TERMINAL_KEY))
                return;

            initTerminalStore(daemonThread);
        }

        // lifecycle-hardening a-02 survivable-modes seam: the SANCTIONED
        // post-terminal terminal install used exclusively by
        // TerminalKeepAliveModule.ensureNonDaemonTerminalAlive (failsafe
        // bootstrap-failure keep-alive, NEVER_TERMINATE engagement,
        // shutdown-suppression re-invoke). It deliberately skips the
        // facade fast-path rejection because those approved modes exist
        // precisely to keep a working operator terminal alive AFTER the
        // lifecycle latches FAILED/SHUTTING_DOWN; the store-level gate
        // remains the authoritative check and whitelists ONLY the
        // TERMINAL fixed-root pair, so this path can never smuggle any
        // other module mutation past the lifecycle denial. Regular
        // initTerminal callers stay gated — post-terminal initialization
        // is still rejected for them
        public static void initTerminalForKeepAlive(
            boolean daemonThread
        ) {
            if (getModule(TerminalModule.class) != null)
                return;

            initTerminalStore(daemonThread);
        }

        // shared check-and-store body of initTerminal /
        // initTerminalForKeepAlive; construction and the registration
        // event run OUTSIDE synchronized(ModuleManager.class) — same
        // discipline as initExecutionManager above: the monitor guards
        // only the check-and-store pair so module construction and event
        // emission (which can log) never execute inside the class
        // monitor. A racing loser simply discards its unused instance;
        // TerminalModule construction starts no threads, so the
        // discarded instance has no side effects to leak.
        private static void initTerminalStore(
            boolean daemonThread
        ) {
            TerminalModule terminal = new TerminalModule(daemonThread);
            boolean wasInitialized = false;

            synchronized (ModuleManager.class) {
                if (getModule(TerminalModule.class) == null) {
                    registry().storeFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY, terminal);
                    wasInitialized = true;
                }
            }

            if (wasInitialized && getModule(TerminalModule.class) != null)
                emitModuleEvent(true, LogStatus.MESSAGE, "The TERMINAL module was initialized. Wait until it is enabled.", CoreOperationKind.MODULE_REGISTERED, ModuleManagerModule.TERMINAL_KEY, null);
        }

    // Tools
    private static <T> void storeModule(
        Class<T> type,
        T module
    ) {
        registry().storeModule(type, module);
    }

    // CORE-3 (section 03 D7): module-registry state announcements are
    // management events — emitted as CORE-category pipeline events via
    // CoreOperationEventEmitter; the returned quiet result is discarded,
    // exactly like the former fire-and-forget ProcessingResult.success/
    // error call. message, logStatus and outcome are preserved
    // byte-for-byte; only the output category changes (ROUTINE -> CORE)
    private static void emitModuleEvent(
        boolean success,
        LogStatus logStatus,
        String message,
        CoreOperationKind kind,
        String subject,
        String detail
    ) {
        CoreOperationEventEmitter.emit(
            success,
            logStatus,
            message,
            null,
            null,
            new CoreOperationEvent(kind, subject, detail, success, logStatus)
        );
    }
}
