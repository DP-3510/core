package io.github.dp3510.core.core;
// java
// mvn
// own
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.JvmLivenessSentinelModule;
import io.github.dp3510.core.lifecycle.TerminalKeepAliveModule;
import io.github.dp3510.core.loaders.DataLoadControllerModule;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.debugging.CoreOperationEvent;
import io.github.dp3510.core.tools.debugging.CoreOperationEventEmitter;
import io.github.dp3510.core.tools.debugging.CoreOperationKind;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.builders.ModuleBuilderControllerModule;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;

public class CoreStarterModule {

    private final String APP_VERSION;
    private final LxEnvironmentInt environment;

    public CoreStarterModule() {
        this.APP_VERSION = null;
        this.environment = ModuleManager.getEnvironment();
    }

    public CoreStarterModule(
        String appVersion
    ) {
        this(appVersion, ModuleManager.getEnvironment());
    }

    public CoreStarterModule(
        String appVersion,
        LxEnvironmentInt environment
    ) {
        this.APP_VERSION = appVersion;
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;

        if (appVersion != null)
            ModuleManager.setAppVersion(appVersion);
    }

    public String getAppVersion() { return this.APP_VERSION; }
    public LxEnvironmentInt getEnvironment() { return this.environment; }

    // VALIDATORS
    // the environment is the only seeded module the bootstrap cannot rebuild;
    // an explicit environment argument re-registers it during processing, so
    // a null effective environment means the seeded module is gone
    private ProcessingResult<Boolean> validateSeededModules(
        LxEnvironmentInt environment
    ) {
        try {
            if (environment == null) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed because the seeded module [LxEnvironmentInt] is not registered.");
                return emitBootstrapResult(false, LogStatus.ERROR, "Cannot start core bootstrap because the seeded module [LxEnvironmentInt] is not registered.", null, null, "seeded-modules");
            }

            return ProcessingResult.success(LogStatus.INFO, "The seeded modules required for core bootstrap are registered.", true);
        }
        catch (Exception e) {
            return emitBootstrapResult(false, LogStatus.EXCEPTION, "Exception while validating seeded modules for core bootstrap.", null, e, "seeded-modules");
        }
    }

    public ProcessingResult<Boolean> processingWithResult() {
        return processing(this.environment);
    }

    public ProcessingResult<Boolean> processing(
        LxEnvironmentInt environment
    ) {
        LxEnvironmentInt currentEnvironment = environment == null ? this.environment : environment;
        CoreBootstrapProgressModule bootstrapProgressModule = null;

        try {
            ProcessingResult<Boolean> seededModulesResult = validateSeededModules(currentEnvironment);

            if (!seededModulesResult.getSuccess())
                return seededModulesResult;

            ModuleManager.initTerminalProgressController();
            bootstrapProgressModule = new CoreBootstrapProgressModule();
            bootstrapProgressModule.start();

            ModuleManager.setEnvironment(currentEnvironment);
            bootstrapProgressModule.advance();

            // ur-03 (spec section 16): open the registry bootstrap window
            // before any module building; the phase closes after the last
            // core registration step below, ahead of upper-layer starters
            RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
            ProcessingResult<LxRegistryManagerInt> registryManagerResult = registryBootstrap.processing();

            if (!registryManagerResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while opening the registry bootstrap phase.");
                bootstrapProgressModule.completeFailed();
                return emitBootstrapResult(false, LogStatus.ERROR, "Core bootstrap failed while opening the registry bootstrap phase. Core startup was stopped.", null, null, "registry-bootstrap-phase");
            }

            ModuleBuilderControllerModule moduleBuilderController = new ModuleBuilderControllerModule();

            ProcessingResult<Boolean> basicModuleResult = moduleBuilderController.buildBasicModules(currentEnvironment);
            bootstrapProgressModule.advance();

            ProcessingResult<Boolean> basicToolsResult = moduleBuilderController.buildBasicToolsWithResult();
            bootstrapProgressModule.advance();

            if (!basicModuleResult.getSuccess() || !basicToolsResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building basic modules.");
                bootstrapProgressModule.completeFailed();
                return emitBootstrapResult(false, LogStatus.ERROR, "Core bootstrap failed while building basic modules. Core startup was stopped.", null, null, "basic-modules");
            }

            // app activity propagation over the IS_APP_ACTIVE flag; MainModule
            // already exists at this point, so the watchdog can start now
            ModuleManager.initAppActivity();

            FileLoggingModule fileLoggingModule = ModuleManager.getFileLoggingModule();

            if (fileLoggingModule == null) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while starting file logging.");
                bootstrapProgressModule.completeFailed();
                return emitBootstrapResult(false, LogStatus.ERROR, "Core bootstrap failed because the seeded module [FileLoggingModule] is not registered. Core startup was stopped.", null, null, "file-logging-module");
            }

            FileLoggingControllerModule fileLoggingController = new FileLoggingControllerModule(fileLoggingModule);
            ProcessingResult<Boolean> fileLoggingStartResult = fileLoggingController.start();
            if (!fileLoggingStartResult.getSuccess()) {
                bootstrapProgressModule.advance();
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while starting file logging.");
                bootstrapProgressModule.completeFailed();
                return emitBootstrapResult(false, LogStatus.ERROR, "Core bootstrap failed while starting file logging. Core startup was stopped.", null, null, "file-logging-start");
            }
            ModuleManager.setFileLoggingControllerModule(fileLoggingController);
            bootstrapProgressModule.advance();

            ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.BASIC_STARTED, "Core basic bootstrap completed.");

            ProcessingResult.success(LogStatus.CORE, "<=== L0 CORE STARTED ===>");
            bootstrapProgressModule.advance();

            // jvm-liveness sentinel (core-survivable-liveness): when
            // either survivable-mode flag is set the JVM must not exit
            // on a main()-return over an all-daemon thread set, so a
            // dedicated NON-DAEMON park thread pins the process for the
            // app lifetime; flags off or unparsable engage nothing.
            // Installed here — right after BASIC_STARTED and before the
            // CORE_AUTO_START early return — so BOTH bootstrap paths
            // (CoreBootstrapModule and the L1 direct CoreStarterModule
            // path) and both auto-start modes are covered
            boolean failsafeModeEnabled = isJvmLivenessFlagEnabled(currentEnvironment, "MAIN_MODULE_FAILSAFE_MODE");
            boolean neverTerminateModeEnabled = isJvmLivenessFlagEnabled(currentEnvironment, "MAIN_MODULE_NEVER_TERMINATE_MODE");

            if (failsafeModeEnabled || neverTerminateModeEnabled)
                JvmLivenessSentinelModule.ensureSentinelEngaged();

            // never-terminate workability (core-survivable-liveness):
            // staying alive is only half the contract — the operator
            // terminal must actually WORK after main()-return, so
            // NEVER_TERMINATE also engages the non-daemon terminal
            // keep-alive at bootstrap for the app lifetime. FAILSAFE
            // deliberately does NOT get proactive engagement: its
            // keep-alive stays failure-path only (bootstrap failure
            // handlers and the shutdown suppression re-invoke).
            // ensureNonDaemonTerminalAlive is single-flight and
            // idempotent; a failure is logged loudly but never fails
            // bootstrap — the sentinel pin above still holds the JVM
            if (neverTerminateModeEnabled) {
                ProcessingResult<Boolean> keepAliveResult = TerminalKeepAliveModule.ensureNonDaemonTerminalAlive();

                if (keepAliveResult == null || !keepAliveResult.getSuccess())
                    ProcessingResult.error(LogStatus.WARNING, "The NEVER_TERMINATE terminal keep-alive could not be engaged during core bootstrap; the JVM liveness sentinel still pins the process but the operator terminal may not survive a main()-return.");
            }

            MainModule mainModule = ModuleManager.getMainModule();

            if (mainModule == null) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed because the seeded module [MainModule] is not registered.");
                bootstrapProgressModule.completeFailed();
                return emitBootstrapResult(false, LogStatus.ERROR, "Core bootstrap failed because the seeded module [MainModule] is not registered. Core startup was stopped.", null, null, "main-module");
            }

            boolean coreAutoStart = mainModule.CORE_AUTO_START;
            bootstrapProgressModule.advance();

            if (!coreAutoStart) {
                // basic bootstrap only: no further core registrations will
                // run, so the registry bootstrap window closes here
                registryBootstrap.completeBootstrap();
                bootstrapProgressModule.skipFullBootstrapUnits();
                bootstrapProgressModule.completeNormally();
                return ProcessingResult.success(LogStatus.CORE, "Core basic bootstrap completed. Full bootstrap is disabled.", true);
            }

            ProcessingResult<Boolean> additionalModuleResult = moduleBuilderController.buildAdditionalModules(currentEnvironment);
            bootstrapProgressModule.advance();

            if (!additionalModuleResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building additional modules.");
                bootstrapProgressModule.completeFailed();
                return emitBootstrapResult(false, LogStatus.ERROR, "Core bootstrap failed while building additional modules. Core startup was stopped.", null, null, "additional-modules");
            }

            // the secret store is dereferenced by every SSL/Vault secret path
            // below; verify it before the loaders and client builders use it
            // instead of failing with an NPE
            NetworkModule networkModule = ModuleManager.getNetworkModule();

            if (networkModule != null &&
                networkModule.SSL_ENABLED &&
                ModuleManager.getSecretManager() == null
            ) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed because the seeded module [LxSecretStoreInt] is not registered.");
                bootstrapProgressModule.completeFailed();
                return emitBootstrapResult(false, LogStatus.ERROR, "Core bootstrap failed because the seeded module [LxSecretStoreInt] is not registered while SSL is enabled. Core startup was stopped.", null, null, "secret-store");
            }

            DataLoadControllerModule dataLoadController = new DataLoadControllerModule(currentEnvironment);
            ProcessingResult<Boolean> envSecretsResult = dataLoadController.loadEnvSecrets();
            bootstrapProgressModule.advance();

            if (!envSecretsResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while loading environment secrets.");
                bootstrapProgressModule.completeFailed();
                return emitBootstrapResult(false, LogStatus.ERROR, "Core bootstrap failed while loading environment secrets. Core startup was stopped.", null, null, "env-secrets");
            }

            ProcessingResult<Boolean> defaultHttpClientResult = moduleBuilderController.buildDefaultHttpClient();
            bootstrapProgressModule.advance();

            if (!defaultHttpClientResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building DEFAULT_HTTP_CLIENT.");
                bootstrapProgressModule.completeFailed();
                return emitBootstrapResult(false, LogStatus.ERROR, "Core bootstrap failed while building DEFAULT_HTTP_CLIENT. Core startup was stopped.", null, null, "default-http-client");
            }

            ProcessingResult<Boolean> trustEveryOneHttpClientResult = moduleBuilderController.buildTrustEveryOneHttpClient();
            bootstrapProgressModule.advance();

            if (!trustEveryOneHttpClientResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building TRUST_EVERY_ONE_HTTP_CLIENT.");
                bootstrapProgressModule.completeFailed();
                return emitBootstrapResult(false, LogStatus.ERROR, "Core bootstrap failed while building TRUST_EVERY_ONE_HTTP_CLIENT. Core startup was stopped.", null, null, "trust-every-one-http-client");
            }

            // build CUSTOM_HTTP_CLIENT ahead of remote loading when its secrets are already available,
            // so Vault can be reached through it even when it is the only configured client
            LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
            ClientsModule clientsModule = ModuleManager.getClientsModule();

            if (clientsModule != null &&
                clientsModule.BUILD_CUSTOM_HTTP_CLIENT &&
                networkModule != null &&
                networkModule.SSL_ENABLED &&
                ModuleManager.getCustomHttpClient() == null &&
                secretManager != null &&
                secretManager.exist("TRUST_STORE_PWD") &&
                (!networkModule.mTLS_ENABLED || secretManager.exist("KEY_STORE_PWD"))
            ) {
                moduleBuilderController.buildCustomHttpClient();
            }

            ProcessingResult<Boolean> remoteSecretsResult = dataLoadController.loadRemoteSecrets();
            bootstrapProgressModule.advance();

            if (!remoteSecretsResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while loading remote secrets.");
                bootstrapProgressModule.completeFailed();
                return emitBootstrapResult(false, LogStatus.ERROR, "Core bootstrap failed while loading remote secrets. Core startup was stopped.", null, null, "remote-secrets");
            }

            ProcessingResult<Boolean> httpClientsResult = moduleBuilderController.buildHttpClientsWithResult();
            bootstrapProgressModule.advance();

            if (!httpClientsResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while building configured HTTP clients.");
                bootstrapProgressModule.completeFailed();
                return emitBootstrapResult(false, LogStatus.ERROR, "Core bootstrap failed while building configured HTTP clients. Core startup was stopped.", null, null, "http-clients");
            }

            ModuleManager.initNetworkClient();

            // perf-module assembly (sections/07 §5): live ceilings +
            // coordinator registered as typed modules after all configs are
            // built and before the STARTED state
            ProcessingResult<Boolean> perfModuleResult = moduleBuilderController.assemblePerfModuleWithResult();
            bootstrapProgressModule.advance();

            if (!perfModuleResult.getSuccess()) {
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while assembling the perf module.");
                bootstrapProgressModule.completeFailed();
                return emitBootstrapResult(false, LogStatus.ERROR, "Core bootstrap failed while assembling the perf module. Core startup was stopped.", null, null, "perf-module");
            }

            // ur-03 (spec section 16): every seedDefaults/fixed-root store
            // and module build is done — close the registry bootstrap window
            // before upper layers register their modules. A repeated starter
            // run hits the idempotent WARNING rejection inside
            // completeBootstrap; that is non-fatal because the post-bootstrap
            // root LOCK enforcement is owned by ur-04, not this step. Any
            // other non-success is practically unreachable (the manager was
            // opened earlier in this method; only an exception path fails)
            // and is logged by the discarded ProcessingResult, never fatal
            registryBootstrap.completeBootstrap();

            ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.STARTED, "Core bootstrap completed successfully.");
            bootstrapProgressModule.completeNormally();
            ProcessingResult.success(LogStatus.CORE, "<=== L0 CORE LAYER LOGS ENDS HERE ===>");
            return ProcessingResult.success(LogStatus.CORE, "Core bootstrap completed successfully.", true);
        }
        catch (Exception e) {
            ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Exception while starting core.");

            if (bootstrapProgressModule != null)
                bootstrapProgressModule.completeFailed();

            return emitBootstrapResult(false, LogStatus.EXCEPTION, "Exception while starting core.", null, e, "core-bootstrap");
        }
    }

    // survivable-mode flags for the JVM liveness sentinel are read from
    // the effective bootstrap environment at install time through
    // parseBoolean(name, false) — an unset, null or unparsable flag falls
    // back to the default (off), the same contract the shutdown
    // suppression layer applies in isShutdownModeFlagEnabled
    private boolean isJvmLivenessFlagEnabled(
        LxEnvironmentInt environment,
        String flagName
    ) {
        try {
            if (environment == null)
                return false;

            ProcessingResult<Boolean> flagResult = environment.parseBoolean(flagName, false);

            if (flagResult == null ||
                !flagResult.getSuccess() ||
                flagResult.getData() == null)
                return false;

            return flagResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the JVM liveness flag [" + flagName + "].", e);
            return false;
        }
    }

    // CORE-3 (section 03 D7): core bootstrap step failures are
    // management state changes — emitted as CORE-category pipeline
    // events via CoreOperationEventEmitter; the returned quiet
    // *WithoutOutput result preserves message, severity, payload and
    // stack trace byte-for-byte while the event carries the structured
    // CoreOperationEvent payload (one event per outcome, no duplicate
    // lines). The LogStatus.CORE milestone banners stay plain
    // ProcessingResult emissions (category ROUTINE) per D5 — they are
    // severity milestones, not management operation events
    private ProcessingResult<Boolean> emitBootstrapResult(
        boolean success,
        LogStatus logStatus,
        String message,
        Boolean data,
        Throwable cause,
        String detail
    ) {
        return CoreOperationEventEmitter.emit(
            success,
            logStatus,
            message,
            data,
            cause,
            new CoreOperationEvent(CoreOperationKind.LIFECYCLE_STATE_CHANGED, "core-bootstrap", detail, success, logStatus)
        );
    }
}
