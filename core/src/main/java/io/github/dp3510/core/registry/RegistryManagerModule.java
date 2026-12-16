package io.github.dp3510.core.registry;
// java
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// registry-of-registries implementation: owns every universal registry,
// exposes registry enumeration and carries the bootstrap-phase marker
// (spec section 16); registry-set mutations are gated so the D-UR-2 root
// protection cannot be bypassed through the manager
//
// concurrency: a single monitor (REGISTRIES_LOCK) guards the registry map
// and the bootstrap phase; critical sections only compute an outcome and
// the ProcessingResult is constructed AFTER the monitor is released —
// ProcessingResult construction prints through OUTPUT_LOCK and must never
// run inside a registry lock (T-0002 ABBA rule). Lock ordering is strictly
// manager -> registry: the manager may read a registry's getLockState()
// while holding REGISTRIES_LOCK, a registry never calls back into the
// manager
public class RegistryManagerModule implements LxRegistryManagerInt {

    // VARIABLES
    private final Object REGISTRIES_LOCK;

    private final LinkedHashMap<String, LxRegistryInt> REGISTRIES;
    private RegistryBootstrapPhase BOOTSTRAP_PHASE;

    // CONSTRUCTORS
    // the bootstrap phase always starts IN_PROGRESS; completeBootstrap()
    // performs the single allowed transition to COMPLETED
    public RegistryManagerModule() {
        this.REGISTRIES_LOCK = new Object();
        this.REGISTRIES = new LinkedHashMap<>();
        this.BOOTSTRAP_PHASE = RegistryBootstrapPhase.IN_PROGRESS;
    }

    // REGISTRY OF REGISTRIES
    // gate contract (binding, review-ur-01):
    // - IN_PROGRESS: any registration or unregistration is allowed, except a
    //   second root registry (exactly one root may ever exist);
    // - COMPLETED: only non-root registries may be registered or
    //   unregistered; registering a root-flagged registry is rejected;
    // - unregisterRegistry on the root registry after COMPLETED is a
    //   root-registry mutation and is rejected unless the root registry's
    //   own getLockState() is UNLOCKED — the manager consults the registry
    //   lock state and never keeps a parallel gate
    @Override
    public ProcessingResult<Boolean> registerRegistry(
        LxRegistryInt registry
    ) {
        try {
            if (registry == null)
                return rejectOperation(LogStatus.ERROR, "Variable [registry] is null.", RegistryOperationKind.REGISTRY_REGISTER, null, null);

            String registryId = registry.getRegistryId();
            if (registryId == null || registryId.isEmpty())
                return rejectOperation(LogStatus.ERROR, "Variable [registry id] is null or empty.", RegistryOperationKind.REGISTRY_REGISTER, null, null);

            DeferredResult<Boolean> result = new DeferredResult<>();

            synchronized (this.REGISTRIES_LOCK) {
                applyRegisterRegistry(registry, registryId, result);
            }

            return toOperationResult(result, RegistryOperationKind.REGISTRY_REGISTER, registryId, registry.isRoot() ? "root-registry" : null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while registering a registry.", e, RegistryOperationKind.REGISTRY_REGISTER, null, null);
        }
    }

    @Override
    public ProcessingResult<Boolean> unregisterRegistry(
        String registryId
    ) {
        try {
            if (registryId == null || registryId.isEmpty())
                return rejectOperation(LogStatus.ERROR, "Variable [registry id] is null or empty.", RegistryOperationKind.REGISTRY_UNREGISTER, registryId, null);

            DeferredResult<Boolean> result = new DeferredResult<>();

            synchronized (this.REGISTRIES_LOCK) {
                applyUnregisterRegistry(registryId, result);
            }

            return toOperationResult(result, RegistryOperationKind.REGISTRY_UNREGISTER, registryId, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while unregistering registry [" + registryId + "].", e, RegistryOperationKind.REGISTRY_UNREGISTER, registryId, null);
        }
    }

    @Override
    public LxRegistryInt getRegistry(
        String registryId
    ) {
        try {
            if (registryId == null)
                return null;

            synchronized (this.REGISTRIES_LOCK) {
                return this.REGISTRIES.get(registryId);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching registry [" + registryId + "].", e);
            return null;
        }
    }

    @Override
    public ProcessingResult<LxRegistryInt> requireRegistry(
        String registryId
    ) {
        try {
            if (registryId == null || registryId.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require registry because variable [registry id] is null or empty.");

            LxRegistryInt registry;
            synchronized (this.REGISTRIES_LOCK) {
                registry = this.REGISTRIES.get(registryId);
            }

            if (registry == null)
                return ProcessingResult.error(LogStatus.ERROR, "The required registry [" + registryId + "] is not registered.");

            return ProcessingResult.success(LogStatus.INFO, "The required registry [" + registryId + "] was retrieved.", registry);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requiring registry [" + registryId + "].", e);
        }
    }

    @Override
    public Set<String> getRegistryIds() {
        try {
            synchronized (this.REGISTRIES_LOCK) {
                return new LinkedHashSet<>(this.REGISTRIES.keySet());
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while listing registry ids.", e);
            return new LinkedHashSet<>();
        }
    }

    @Override
    public LxRegistryInt getRootRegistry() {
        try {
            synchronized (this.REGISTRIES_LOCK) {
                return findRootRegistry();
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the root registry.", e);
            return null;
        }
    }

    // BOOTSTRAP PHASE
    // the phase transitions exactly once IN_PROGRESS -> COMPLETED;
    // completeBootstrap on an already-COMPLETED phase is rejected with a
    // WARNING ProcessingResult. The root-registry LOCK transition that the
    // spec ties to bootstrap completion is owned by ur-04 and lives in
    // RegistryBootstrapModule.completeBootstrap — this step only tracks
    // the phase marker
    @Override
    public RegistryBootstrapPhase getBootstrapPhase() {
        try {
            synchronized (this.REGISTRIES_LOCK) {
                return this.BOOTSTRAP_PHASE;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the bootstrap phase.", e);
            return RegistryBootstrapPhase.COMPLETED;
        }
    }

    @Override
    public ProcessingResult<RegistryBootstrapPhase> completeBootstrap() {
        try {
            DeferredResult<RegistryBootstrapPhase> result = new DeferredResult<>();

            synchronized (this.REGISTRIES_LOCK) {
                if (this.BOOTSTRAP_PHASE == RegistryBootstrapPhase.COMPLETED) {
                    result.reject(LogStatus.WARNING, "The bootstrap phase is already COMPLETED.");
                }
                else {
                    this.BOOTSTRAP_PHASE = RegistryBootstrapPhase.COMPLETED;
                    result.complete(true, LogStatus.CORE, "The bootstrap phase was completed.", this.BOOTSTRAP_PHASE);
                }
            }

            return toOperationResult(result, RegistryOperationKind.BOOTSTRAP_COMPLETE, null, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while completing the bootstrap phase.", e, RegistryOperationKind.BOOTSTRAP_COMPLETE, null, null);
        }
    }

    // UNLOCK PRIVILEGE (ur-04, D-UR-2)
    // mints a RegistryUnlockToken bound to one registered registry; the
    // token is the UNLOCK privilege consumed by RegistryModule
    // .requestUnlock(token) and .mutateUnlocked(token, batch). This method
    // exists ONLY on the concrete class — it is deliberately not part of
    // LxRegistryManagerInt, so consumers holding the interface cannot mint
    // tokens without an explicit implementation cast. Composition-root
    // only: the supported issuance path is
    // RegistryBootstrapModule.issueRootUnlockToken; direct calls on a
    // concrete manager are the same trust level as
    // ModuleManagerModule.storeFixedRootModule
    public ProcessingResult<RegistryUnlockToken> issueUnlockToken(
        String registryId
    ) {
        try {
            if (registryId == null || registryId.isEmpty())
                return rejectOperation(LogStatus.ERROR, "Cannot issue an unlock token because variable [registry id] is null or empty.", RegistryOperationKind.UNLOCK_TOKEN_ISSUED, registryId, null);

            DeferredResult<RegistryUnlockToken> result = new DeferredResult<>();

            synchronized (this.REGISTRIES_LOCK) {
                if (!this.REGISTRIES.containsKey(registryId)) {
                    result.reject(LogStatus.ERROR, "Cannot issue an unlock token because the registry [" + registryId + "] is not registered.");
                }
                else {
                    result.complete(true, LogStatus.INFO, "An unlock token for registry [" + registryId + "] was issued.", new RegistryUnlockToken(registryId));
                }
            }

            return toOperationResult(result, RegistryOperationKind.UNLOCK_TOKEN_ISSUED, registryId, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while issuing an unlock token for registry [" + registryId + "].", e, RegistryOperationKind.UNLOCK_TOKEN_ISSUED, registryId, null);
        }
    }

    // BOOTSTRAP WIRING
    // convenience factory covering the "root registry self-registration"
    // deliverable of ur-02: builds a manager, installs a fresh root
    // RegistryModule while the phase is still IN_PROGRESS and returns the
    // wired manager; ur-03 replaces this ad-hoc wiring with the real
    // CoreStarter bootstrap boundary
    public static ProcessingResult<RegistryManagerModule> createWithRootRegistry(
        String rootRegistryId
    ) {
        try {
            if (rootRegistryId == null || rootRegistryId.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Variable [root registry id] is null or empty.");

            RegistryManagerModule manager = new RegistryManagerModule();
            RegistryModule rootRegistry = new RegistryModule(rootRegistryId, true);

            ProcessingResult<Boolean> registrationResult = manager.registerRegistry(rootRegistry);
            if (!registrationResult.getSuccess())
                return ProcessingResult.error(registrationResult.getLogStatus(), "Cannot create the registry manager because the root registry [" + rootRegistryId + "] was not registered: " + registrationResult.getMessage());

            return ProcessingResult.success(LogStatus.INFO, "The registry manager was created with root registry [" + rootRegistryId + "].", manager);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating the registry manager with root registry [" + rootRegistryId + "].", e);
        }
    }

    // INTERNAL — lock-guarded mutation bodies; they only fill the deferred
    // outcome and never construct a ProcessingResult inside REGISTRIES_LOCK
    private void applyRegisterRegistry(
        LxRegistryInt registry,
        String registryId,
        DeferredResult<Boolean> result
    ) {
        if (this.REGISTRIES.containsKey(registryId)) {
            result.reject(LogStatus.WARNING, "The registry [" + registryId + "] is already registered.");
            return;
        }

        if (registry.isRoot()) {
            if (this.BOOTSTRAP_PHASE == RegistryBootstrapPhase.COMPLETED) {
                result.reject(LogStatus.WARNING, "The registry [" + registryId + "] is root-flagged; root registry registration is closed after bootstrap COMPLETED.");
                return;
            }

            LxRegistryInt existingRoot = findRootRegistry();
            if (existingRoot != null) {
                result.reject(LogStatus.WARNING, "The registry [" + registryId + "] is root-flagged; a root registry [" + existingRoot.getRegistryId() + "] is already registered.");
                return;
            }
        }

        this.REGISTRIES.put(registryId, registry);

        result.complete(true, LogStatus.INFO, "The registry [" + registryId + "] was registered.", Boolean.TRUE);
    }

    private void applyUnregisterRegistry(
        String registryId,
        DeferredResult<Boolean> result
    ) {
        LxRegistryInt registry = this.REGISTRIES.get(registryId);

        if (registry == null) {
            result.reject(LogStatus.ERROR, "The registry [" + registryId + "] is unknown.");
            return;
        }

        // root unregister after bootstrap is a root-registry mutation: it
        // is rejected unless the root registry's own lock state is
        // UNLOCKED; during IN_PROGRESS the initial availability window
        // allows it. ur-04 TOCTOU fix: for RegistryModule instances the
        // UNLOCKED check and the LOCK consume are ONE atomic step
        // (lockIfUnlocked under the registry's MUTATION_LOCK), so a
        // concurrent requestLock cannot land between check and removal —
        // and the removed root is left LOCKED so stale references cannot
        // keep mutating it. Foreign LxRegistryInt implementations fall
        // back to the plain getLockState() check; the residual window
        // only exists for non-RegistryModule registries
        if (registry.isRoot() && this.BOOTSTRAP_PHASE == RegistryBootstrapPhase.COMPLETED) {
            boolean unlocked;
            if (registry instanceof RegistryModule)
                unlocked = ((RegistryModule) registry).lockIfUnlocked();
            else
                unlocked = registry.getLockState() == RegistryLockState.UNLOCKED;

            if (!unlocked) {
                result.reject(LogStatus.WARNING, "The root registry [" + registryId + "] is LOCKED; it cannot be unregistered after bootstrap COMPLETED.");
                return;
            }
        }

        this.REGISTRIES.remove(registryId);

        result.complete(true, LogStatus.INFO, "The registry [" + registryId + "] was unregistered.", Boolean.TRUE);
    }

    private LxRegistryInt findRootRegistry() {
        LxRegistryInt[] registries = this.REGISTRIES.values().toArray(new LxRegistryInt[0]);
        for (int i = 0; i < registries.length; i++) {
            if (registries[i].isRoot())
                return registries[i];
        }

        return null;
    }

    // ur-13: every registry-of-registries mutation outcome is emitted as
    // ONE structured RegistryOperationEvent through the log event pipeline;
    // these helpers run strictly AFTER REGISTRIES_LOCK release
    // (DeferredResult pattern) or on pre-lock rejection paths holding no
    // monitor, preserving T-0002. The manager itself has no registry id —
    // the affected registry id travels as the event entry id
    private <T> ProcessingResult<T> toOperationResult(
        DeferredResult<T> result,
        RegistryOperationKind operation,
        String entryId,
        String detail
    ) {
        return RegistryOperationEventEmitter.emit(
            result.success,
            result.logStatus,
            result.message,
            result.data,
            null,
            new RegistryOperationEvent(
                null,
                operation,
                entryId,
                null,
                null,
                null,
                detail,
                result.success,
                result.logStatus
            )
        );
    }

    private <T> ProcessingResult<T> rejectOperation(
        LogStatus logStatus,
        String message,
        RegistryOperationKind operation,
        String entryId,
        String detail
    ) {
        return RegistryOperationEventEmitter.emit(
            false,
            logStatus,
            message,
            null,
            null,
            new RegistryOperationEvent(
                null,
                operation,
                entryId,
                null,
                null,
                null,
                detail,
                false,
                logStatus
            )
        );
    }

    private <T> ProcessingResult<T> failOperation(
        LogStatus logStatus,
        String message,
        Throwable cause,
        RegistryOperationKind operation,
        String entryId,
        String detail
    ) {
        return RegistryOperationEventEmitter.emit(
            false,
            logStatus,
            message,
            null,
            cause,
            new RegistryOperationEvent(
                null,
                operation,
                entryId,
                null,
                null,
                null,
                detail,
                false,
                logStatus
            )
        );
    }

    // INTERNAL TYPES
    // deferred outcome carrier: critical sections fill it under
    // REGISTRIES_LOCK and the ProcessingResult is built only after the
    // monitor is released
    private static final class DeferredResult<T> {

        private boolean success;
        private LogStatus logStatus;
        private String message;
        private T data;

        public void complete(
            boolean success,
            LogStatus logStatus,
            String message,
            T data
        ) {
            this.success = success;
            this.logStatus = logStatus;
            this.message = message;
            this.data = data;
        }

        public void reject(
            LogStatus logStatus,
            String message
        ) {
            complete(false, logStatus, message, null);
        }

    }
}
