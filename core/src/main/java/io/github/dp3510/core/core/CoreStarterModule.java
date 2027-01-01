package io.github.dp3510.core.core;
// java
// mvn
// own
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.JvmLivenessSentinelModule;
import io.github.dp3510.core.lifecycle.TerminalKeepAliveModule;
import io.github.dp3510.core.loaders.DataLoadControllerModule;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.interfaces.lifecycle.LxAppActivityInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.interfaces.performance.LxPerfModuleInt;
import io.github.dp3510.core.tools.debugging.CoreOperationEvent;
import io.github.dp3510.core.tools.debugging.CoreOperationEventEmitter;
import io.github.dp3510.core.tools.debugging.CoreOperationKind;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.MemoryReserveModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.builders.ModuleBuilderControllerModule;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.interfaces.secrets.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;

public class CoreStarterModule {

    // layer-colored-output s05a (api-contract §2): core self-seeds ONLY
    // its own layer descriptor — the keyed "layer-output"
    // LayerDescriptorRegistry is latched during bootstrap and carries
    // {layerId:"core", displayName:"CORE", styleHint:"cyan"}; every
    // other layer is declared by its own owner at ITS bootstrap
    private static final LayerDescriptorRegistry.Descriptor CORE_LAYER_DESCRIPTOR =
        new LayerDescriptorRegistry.Descriptor("core", "CORE", "cyan");

    private final String APP_VERSION;
    private final LxVariablesInt variables;

    public CoreStarterModule() {
        this.APP_VERSION = null;
        this.variables = ModuleManager.getVariables();
    }

    public CoreStarterModule(
        String appVersion
    ) {
        this(appVersion, ModuleManager.getVariables());
    }

    public CoreStarterModule(
        String appVersion,
        LxVariablesInt variables
    ) {
        this.APP_VERSION = appVersion;
        this.variables = variables == null ? ModuleManager.getVariables() : variables;

        if (appVersion != null)
            ModuleManager.setAppVersion(appVersion);
    }

    public String getAppVersion() { return this.APP_VERSION; }
    public LxVariablesInt getVariables() { return this.variables; }

    // VALIDATORS
    // the variables is the only seeded module the bootstrap cannot rebuild;
    // an explicit variables argument re-registers it during processing, so
    // a null effective variables means the seeded module is gone.
    // lifecycle-hardening a-03: failures return QUIET results — the
    // FAILED mark and the single emitted event are owned by
    // failBootstrap(), which runs the transaction rollback FIRST (the
    // a-02 mutation gate would deny the undo mutations under a latched
    // FAILED) and only then marks the lifecycle
    private ProcessingResult<Boolean> validateSeededModules(
        LxVariablesInt variables
    ) {
        try {
            if (variables == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Cannot start core bootstrap because the seeded module [LxVariablesInt] is not registered.");

            return ProcessingResult.success(LogStatus.INFO, "The seeded modules required for core bootstrap are registered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while validating seeded modules for core bootstrap.", e);
        }
    }

    public ProcessingResult<Boolean> processingWithResult() {
        return processing(this.variables);
    }

    public ProcessingResult<Boolean> processing(
        LxVariablesInt variables
    ) {
        LxVariablesInt currentVariables = variables == null ? this.variables : variables;
        CoreBootstrapProgressModule bootstrapProgressModule = null;
        BootstrapTransactionModule bootstrapTransaction = null;

        try {
            // lifecycle-hardening a-03: the bootstrap is a transaction —
            // the single-flight claim and the pre-bootstrap snapshots are
            // taken BEFORE any step runs. A concurrent processing() call
            // is rejected with a WARNING result and must NOT mark FAILED:
            // the in-flight bootstrap owns the lifecycle trajectory
            ProcessingResult<BootstrapTransactionModule> transactionResult = BootstrapTransactionModule.begin();

            if (transactionResult == null || transactionResult.getData() == null) {
                LogStatus rejectionStatus = transactionResult != null && transactionResult.getLogStatus() != null
                    ? transactionResult.getLogStatus()
                    : LogStatus.WARNING;
                String rejectionMessage = transactionResult != null && transactionResult.getMessage() != null
                    ? transactionResult.getMessage()
                    : "Core bootstrap was rejected.";

                if (rejectionStatus == LogStatus.WARNING)
                    return emitBootstrapResult(false, LogStatus.WARNING, rejectionMessage, null, null, "bootstrap-transaction");

                // a non-contention begin failure (snapshot capture) still
                // fails the bootstrap honestly — no transaction exists to
                // roll back, so the FAILED mark is written directly
                ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "Core bootstrap failed while opening the bootstrap transaction.");
                return emitBootstrapResult(false, rejectionStatus, rejectionMessage, null, null, "bootstrap-transaction");
            }

            bootstrapTransaction = transactionResult.getData();

            ProcessingResult<Boolean> seededModulesResult = validateSeededModules(currentVariables);

            if (!seededModulesResult.getSuccess())
                return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "seeded-modules", seededModulesResult, "Core bootstrap failed while validating seeded modules.", null);

            ModuleManager.initTerminalProgressController();
            bootstrapProgressModule = new CoreBootstrapProgressModule();
            bootstrapProgressModule.start();

            ModuleManager.setVariables(currentVariables);
            bootstrapProgressModule.advance();

            // ur-03 (spec section 16): open the registry bootstrap window
            // before any module building; the phase closes after the last
            // core registration step below, ahead of upper-layer starters
            RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
            ProcessingResult<LxRegistryManagerInt> registryManagerResult = registryBootstrap.processing();

            if (!registryManagerResult.getSuccess())
                return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "registry-bootstrap-phase", registryManagerResult, "Core bootstrap failed while opening the registry bootstrap phase. Core startup was stopped.", null);

            // a-03 (F4): arm the phase-guarded window-close compensation —
            // it runs during rollback only while the phase is still
            // IN_PROGRESS; COMPLETED/TERMINATED phases are success notes
            bootstrapTransaction.recordCompensation("registry-bootstrap-phase", bootstrapTransaction::closeRegistryWindow);

            ModuleBuilderControllerModule moduleBuilderController = new ModuleBuilderControllerModule();

            ProcessingResult<Boolean> basicModuleResult = moduleBuilderController.buildBasicModules(currentVariables);
            bootstrapProgressModule.advance();

            ProcessingResult<Boolean> basicToolsResult = moduleBuilderController.buildBasicToolsWithResult();
            bootstrapProgressModule.advance();

            if (!basicModuleResult.getSuccess() || !basicToolsResult.getSuccess()) {
                // the FIRST failing result's message/cause is preserved as
                // the original failure; the other's message is appended
                // as detail instead of being discarded
                ProcessingResult<Boolean> firstFailure = !basicModuleResult.getSuccess() ? basicModuleResult : basicToolsResult;
                ProcessingResult<Boolean> secondFailure = !basicModuleResult.getSuccess() ? basicToolsResult : basicModuleResult;
                return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "basic-modules", firstFailure, "Core bootstrap failed while building basic modules. Core startup was stopped.", null, secondFailure);
            }

            // lifecycle-hardening c-02: commit the emergency memory
            // reserve while the heap is still healthy — right after the
            // basic modules (RuntimeResilienceConfigurationsModule
            // included) are built and BEFORE file logging, additional
            // modules, secret loading, HTTP clients and the perf
            // daemons allocate their working sets. Deliberately
            // non-fatal: initialize() converts every failure —
            // including OutOfMemoryError during the reserve allocation
            // itself — into a logged line and continues WITHOUT a
            // reserve; degraded-but-running beats failed bootstrap for
            // a protective, non-functional allocation
            MemoryReserveModule.initialize();

            // a-03: the committed reserve is a bootstrap side effect
            // outside the module stores — release it on rollback so a
            // failed bootstrap returns the bytes to the heap for error
            // handling and teardown
            bootstrapTransaction.recordCompensation("memory-reserve", () -> {
                MemoryReserveModule.releaseForEmergency();
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The emergency memory reserve was released during bootstrap rollback.", true);
            });

            // layer-colored-output s05a: latch the keyed "layer-output"
            // LayerDescriptorRegistry and seed ONLY core's own
            // descriptor — placed before the CORE_AUTO_START branch so
            // BOTH the basic-only and full bootstrap paths cover it.
            // Deliberately non-fatal: an absent/failed registry degrades
            // layer styling to the built-in core->cyan fallback, never
            // to a failed bootstrap
            seedLayerDescriptorRegistry();

            // app activity propagation over the IS_APP_ACTIVE flag; MainModule
            // already exists at this point, so the watchdog can start now
            ModuleManager.initAppActivity();

            // a-03: the watchdog thread started by initAppActivity is a
            // side effect outside the module stores — its stop is a
            // recorded compensation (snapshot restore covers the entry)
            bootstrapTransaction.recordCompensation("app-activity", () -> {
                Object appActivity = ModuleManager.getModule(LxAppActivityInt.class);
                if (appActivity instanceof LxStoppableInt stoppable)
                    return stoppable.stop();

                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The app-activity watchdog was not engaged.", true);
            });

            FileLoggingModule fileLoggingModule = ModuleManager.getFileLoggingModule();

            if (fileLoggingModule == null)
                return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "file-logging-module", null, "Core bootstrap failed because the seeded module [FileLoggingModule] is not registered. Core startup was stopped.", null);

            FileLoggingControllerModule fileLoggingController = new FileLoggingControllerModule(fileLoggingModule);
            ProcessingResult<Boolean> fileLoggingStartResult = fileLoggingController.start();
            if (!fileLoggingStartResult.getSuccess()) {
                bootstrapProgressModule.advance();
                return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "file-logging-start", fileLoggingStartResult, "Core bootstrap failed while starting file logging. Core startup was stopped.", null);
            }
            ModuleManager.setFileLoggingControllerModule(fileLoggingController);

            // a-03: stop the file-logging controller on rollback — recorded
            // right after the start it undoes
            bootstrapTransaction.recordCompensation("file-logging-start", fileLoggingController::stop);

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
            // survivable-mode flags are build-time configuration on
            // MainModule (parsed once by MainModuleBuilder, audit B6a) —
            // an absent module or unparsable flag falls back to off,
            // the same contract the shutdown suppression layer applies
            MainModule livenessMainModule = ModuleManager.getMainModule();
            boolean failsafeModeEnabled = livenessMainModule != null && livenessMainModule.FAILSAFE_MODE;
            boolean neverTerminateModeEnabled = livenessMainModule != null && livenessMainModule.NEVER_TERMINATE_MODE;

            if (failsafeModeEnabled || neverTerminateModeEnabled) {
                JvmLivenessSentinelModule.ensureSentinelEngaged();

                // a-03: the sentinel pin is a side effect outside the
                // module stores — disengage it on rollback through the
                // shared production teardown seam (same mechanism the
                // shutdown walk uses)
                bootstrapTransaction.recordCompensation("liveness-sentinel", JvmLivenessSentinelModule::stopTeardown);
            }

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

                // a-03: same shared teardown seam — a keep-alive session
                // engaged by THIS bootstrap is disengaged on rollback
                bootstrapTransaction.recordCompensation("terminal-keep-alive", TerminalKeepAliveModule::stopTeardown);
            }

            MainModule mainModule = ModuleManager.getMainModule();

            if (mainModule == null)
                return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "main-module", null, "Core bootstrap failed because the seeded module [MainModule] is not registered. Core startup was stopped.", null);

            boolean coreAutoStart = mainModule.CORE_AUTO_START;
            bootstrapProgressModule.advance();

            if (!coreAutoStart) {
                // basic bootstrap only: no further core registrations will
                // run, so the registry bootstrap window closes here
                registryBootstrap.completeBootstrap();
                bootstrapProgressModule.skipFullBootstrapUnits();
                bootstrapProgressModule.completeNormally();
                bootstrapTransaction.commit();
                return ProcessingResult.success(LogStatus.CORE, "Core basic bootstrap completed. Full bootstrap is disabled.", true);
            }

            ProcessingResult<Boolean> additionalModuleResult = moduleBuilderController.buildAdditionalModules(currentVariables);
            bootstrapProgressModule.advance();

            if (!additionalModuleResult.getSuccess())
                return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "additional-modules", additionalModuleResult, "Core bootstrap failed while building additional modules. Core startup was stopped.", null);

            // the secret store is dereferenced by every SSL/Vault secret path
            // below; verify it before the loaders and client builders use it
            // instead of failing with an NPE
            NetworkModule networkModule = ModuleManager.getNetworkModule();

            if (networkModule != null &&
                networkModule.SSL_ENABLED &&
                ModuleManager.getSecretManager() == null
            )
                return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "secret-store", null, "Core bootstrap failed because the seeded module [LxSecretStoreInt] is not registered while SSL is enabled. Core startup was stopped.", null);

            DataLoadControllerModule dataLoadController = new DataLoadControllerModule(currentVariables);
            ProcessingResult<Boolean> varSecretsResult = dataLoadController.loadVarSecrets();
            bootstrapProgressModule.advance();

            if (!varSecretsResult.getSuccess())
                return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "var-secrets", varSecretsResult, "Core bootstrap failed while loading variable secrets. Core startup was stopped.", null);

            ProcessingResult<Boolean> defaultHttpClientResult = moduleBuilderController.buildDefaultHttpClient();
            bootstrapProgressModule.advance();

            if (!defaultHttpClientResult.getSuccess())
                return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "default-http-client", defaultHttpClientResult, "Core bootstrap failed while building DEFAULT_HTTP_CLIENT. Core startup was stopped.", null);

            ProcessingResult<Boolean> trustEveryOneHttpClientResult = moduleBuilderController.buildTrustEveryOneHttpClient();
            bootstrapProgressModule.advance();

            if (!trustEveryOneHttpClientResult.getSuccess())
                return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "trust-every-one-http-client", trustEveryOneHttpClientResult, "Core bootstrap failed while building TRUST_EVERY_ONE_HTTP_CLIENT. Core startup was stopped.", null);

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
                // a-03 (LOW finding fix): the result was previously
                // discarded — capture it; on failure log a WARNING and
                // continue because buildHttpClientsWithResult() below
                // rebuilds all three clients anyway, and failing the whole
                // bootstrap here would be a behavior change beyond the
                // audit finding
                ProcessingResult<Boolean> customHttpClientResult = moduleBuilderController.buildCustomHttpClient();

                if (customHttpClientResult == null || !customHttpClientResult.getSuccess())
                    ProcessingResult.error(LogStatus.WARNING, "Core bootstrap could not build CUSTOM_HTTP_CLIENT ahead of remote secret loading; it will be retried by the configured HTTP clients step." + (customHttpClientResult != null && customHttpClientResult.getMessage() != null ? " Cause: " + customHttpClientResult.getMessage() : ""));
            }

            ProcessingResult<Boolean> remoteSecretsResult = dataLoadController.loadRemoteSecrets();
            bootstrapProgressModule.advance();

            if (!remoteSecretsResult.getSuccess())
                return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "remote-secrets", remoteSecretsResult, "Core bootstrap failed while loading remote secrets. Core startup was stopped.", null);

            ProcessingResult<Boolean> httpClientsResult = moduleBuilderController.buildHttpClientsWithResult();
            bootstrapProgressModule.advance();

            if (!httpClientsResult.getSuccess())
                return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "http-clients", httpClientsResult, "Core bootstrap failed while building configured HTTP clients. Core startup was stopped.", null);

            ModuleManager.initNetworkClient();

            // perf-module assembly (sections/07 §5): live ceilings +
            // coordinator registered as typed modules after all configs are
            // built and before the STARTED state
            ProcessingResult<Boolean> perfModuleResult = moduleBuilderController.assemblePerfModuleWithResult();
            bootstrapProgressModule.advance();

            if (!perfModuleResult.getSuccess())
                return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "perf-module", perfModuleResult, "Core bootstrap failed while assembling the perf module. Core startup was stopped.", null);

            // a-03: the perf coordinator starts engine daemons (sampler,
            // metrics, GC, adaptive) — a side effect outside the module
            // stores, stopped on rollback through the LxStoppableInt seam
            bootstrapTransaction.recordCompensation("perf-module", () -> {
                LxPerfModuleInt perfModule = ModuleManager.getPerfModule();

                if (perfModule == null)
                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The perf module is not registered; there is nothing to stop.", true);

                return perfModule.stop();
            });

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
            bootstrapTransaction.commit();
            return ProcessingResult.success(LogStatus.CORE, "Core bootstrap completed successfully.", true);
        }
        catch (Throwable t) {
            // a-03: catch Throwable (not just Exception) so an Error
            // anywhere in the bootstrap still runs the transaction
            // rollback, marks FAILED and returns an honest result —
            // previously an Error escaped processing() leaving the
            // registry window open and no FAILED mark (mat-09d finding)
            ProcessingResult<Boolean> exceptionResult = ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while starting core.", t);
            return failBootstrap(bootstrapTransaction, bootstrapProgressModule, "core-bootstrap", exceptionResult, "Exception while starting core.", t);
        }
    }

    // LAYER DESCRIPTOR REGISTRY SEED (layer-colored-output s05a /
    // api-contract §2/§9 — RESOLVE-FIRST, NEVER RE-LATCH): an
    // already-latched registry (upper-layer pre-registration or a
    // repeated bootstrap) is REUSED and the core descriptor upserted
    // idempotently — addAdditionalModule silently returns false on a
    // duplicate key, so re-latching would drop registrations. Only an
    // absent registry is created, seeded and latched; a second
    // invocation is a no-op by construction. Package-private so the
    // hermetic seed test can invoke the bootstrap path directly.
    static void seedLayerDescriptorRegistry() {
        try {
            LayerDescriptorRegistry registry = LayerDescriptorRegistry.resolve();

            if (registry == null) {
                LayerDescriptorRegistry seeded = new LayerDescriptorRegistry();

                ProcessingResult<Boolean> seedResult = seeded.register(CORE_LAYER_DESCRIPTOR);

                if (seedResult == null || !seedResult.getSuccess()) {
                    ProcessingResult.error(LogStatus.WARNING,
                        "Core bootstrap could not seed the core layer descriptor; layer styling falls back to built-in defaults."
                            + (seedResult != null && seedResult.getMessage() != null ? " Cause: " + seedResult.getMessage() : ""));
                    return;
                }

                if (!ModuleManager.addAdditionalModule(
                    LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY, seeded)) {
                    ProcessingResult.error(LogStatus.WARNING,
                        "Core bootstrap could not latch the [layer-output] LayerDescriptorRegistry; layer styling falls back to built-in defaults.");
                    return;
                }

                return;
            }

            // existing registry: idempotent upsert of core's own
            // descriptor (never a re-latch — see the contract note above)
            ProcessingResult<Boolean> upsertResult = registry.register(CORE_LAYER_DESCRIPTOR);

            if (upsertResult == null || !upsertResult.getSuccess())
                ProcessingResult.error(LogStatus.WARNING,
                    "Core bootstrap could not upsert the core layer descriptor into the existing [layer-output] registry."
                        + (upsertResult != null && upsertResult.getMessage() != null ? " Cause: " + upsertResult.getMessage() : ""));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while seeding the core layer descriptor.", e);
        }
    }

    // BOOTSTRAP FAILURE PATH (lifecycle-hardening a-03)
    // every bootstrap failure branch funnels here so the ordering
    // invariant holds: transaction.rollback() runs FIRST (the a-02
    // mutation gate still permits the undo mutations), THEN the FAILED
    // mark lands, THEN the progress session completes and the result is
    // emitted. The ORIGINAL step failure's message/cause/stack-trace is
    // preserved in the emitted result and event detail; rollback
    // failures are aggregated inside the BootstrapRollbackReport and
    // emitted once as a BOOTSTRAP_ROLLBACK event — rollback never masks
    // the original failure. Under a concurrent SHUTTING_DOWN the rollback
    // compensations are best-effort (gate denials land in the report)
    // and the FAILED mark is rejected by the transition table — the
    // lifecycle correctly stays on the SHUTTING_DOWN -> TERMINATED
    // trajectory (pinned C-9 semantics)
    private ProcessingResult<Boolean> failBootstrap(
        BootstrapTransactionModule bootstrapTransaction,
        CoreBootstrapProgressModule bootstrapProgressModule,
        String stepName,
        ProcessingResult<?> originalResult,
        String contextMessage,
        Throwable cause
    ) {
        return failBootstrap(bootstrapTransaction, bootstrapProgressModule, stepName, originalResult, contextMessage, cause, null);
    }

    private ProcessingResult<Boolean> failBootstrap(
        BootstrapTransactionModule bootstrapTransaction,
        CoreBootstrapProgressModule bootstrapProgressModule,
        String stepName,
        ProcessingResult<?> originalResult,
        String contextMessage,
        Throwable cause,
        ProcessingResult<?> secondaryResult
    ) {
        BootstrapRollbackReport rollbackReport = null;

        if (bootstrapTransaction != null) {
            try {
                rollbackReport = bootstrapTransaction.rollback(stepName, originalResult, cause);
            }
            catch (Throwable t) {
                // rollback() never throws by contract — this guard only
                // protects the FAILED mark and the emitted result
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running the core bootstrap rollback for step [" + stepName + "].", t);
            }
        }

        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, contextMessage);

        if (bootstrapProgressModule != null)
            bootstrapProgressModule.completeFailed();

        LogStatus resultStatus = originalResult != null && originalResult.getLogStatus() != null
            ? originalResult.getLogStatus()
            : (cause != null ? LogStatus.EXCEPTION : LogStatus.ERROR);

        String message = contextMessage;
        if (originalResult != null && originalResult.getMessage() != null && !originalResult.getMessage().equals(contextMessage))
            message = contextMessage + " | cause: " + originalResult.getMessage();

        if (secondaryResult != null && secondaryResult.getMessage() != null)
            message = message + " | also failed: " + secondaryResult.getMessage();

        String detail = stepName
            + (rollbackReport != null ? " | rollback: " + rollbackReport.summary() : "")
            + (originalResult != null && originalResult.getStackTrace() != null ? " | original stack trace: " + originalResult.getStackTrace() : "");

        return emitBootstrapResult(false, resultStatus, message, null, cause, detail);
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
