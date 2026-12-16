package io.github.dp3510.core.core;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.modules.LxModuleRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.registry.RegistryManagerModule;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.registry.RegistryUnlockToken;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// registry bootstrap wiring (ur-03, spec section 16): owns the single
// RegistryManagerModule instance of the process — created while the
// bootstrap phase is IN_PROGRESS with the root registry self-registered —
// stores it as the keyed additional module ModuleManagerModule
// .REGISTRY_MANAGER_KEY (a reserved fixed-root key, so consumer
// add/replace/remove is rejected with WARNING and only this composition
// root can populate it) and closes the phase exactly once when the core
// starter finishes its registration window, ahead of upper-layer module
// registration. ur-04 (D-UR-2): closing the window also LOCKs the root
// registry — the bootstrap availability window is the ONLY unprotected
// interval; every later root mutation requires an explicit UNLOCK via a
// RegistryUnlockToken issued by issueRootUnlockToken()
//
// the manager is built OUTSIDE the ModuleManager monitor because its
// factory emits ProcessingResult logs; the keyed store inside the monitor
// goes through storeFixedRootModule. ur-05 note on T-0002: the store now
// delegates to the universal RegistryModule, so a ProcessingResult IS
// constructed while the ModuleManager.class monitor is held — this is
// safe because the only locks acquired underneath are the store's
// MUTATION_LOCK and LogOutputModule's OUTPUT_LOCK, both leaf locks that
// never acquire ModuleManager.class while held (no ABBA cycle); the
// check+store stays atomic inside the monitor exactly as before
public class RegistryBootstrapModule {

    // VARIABLES
    public static final String REGISTRY_MANAGER_KEY = ModuleManagerModule.REGISTRY_MANAGER_KEY;
    public static final String ROOT_REGISTRY_ID = "core-root";

    // CONSTRUCTORS
    public RegistryBootstrapModule(

    ) {
    }

    // BOOTSTRAP PHASE
    // opens (or re-enters) the bootstrap window: idempotent — an already
    // registered manager is returned unchanged so repeated starter runs and
    // resetForTests cycles stay consistent; while IN_PROGRESS the manager
    // gate allows every registry-set mutation, which is the bootstrap-time
    // registration window of spec section 16
    public ProcessingResult<LxRegistryManagerInt> processing() {
        try {
            LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
            boolean managerWasAlreadyOpen = registryManager != null;

            if (!managerWasAlreadyOpen) {
                ProcessingResult<RegistryManagerModule> createResult = RegistryManagerModule.createWithRootRegistry(ROOT_REGISTRY_ID);
                if (!createResult.getSuccess())
                    return ProcessingResult.error(createResult.getLogStatus(), "Cannot open the registry bootstrap phase because the registry manager was not created: " + createResult.getMessage());

                RegistryManagerModule registryManagerModule = createResult.getData();

                synchronized (ModuleManager.class) {
                    if (ModuleManager.getRegistryManager() == null)
                        ((ModuleManagerModule) ModuleManager.getModuleRegistry()).storeFixedRootModule(REGISTRY_MANAGER_KEY, registryManagerModule);
                }

                registryManager = ModuleManager.getRegistryManager();
                if (registryManager == null)
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot open the registry bootstrap phase because the registry manager was not stored.");
            }

            // ur-05 (spec section 11): the module registry itself runs on
            // the universal system — its typed/keyed store plus the
            // builder and module-factory stores are NON-ROOT registries
            // registered with the registry-of-registries; registration is
            // idempotent (an already-registered store id is skipped) so
            // repeated starter runs and resetForTests cycles stay
            // consistent
            ProcessingResult<Boolean> storesResult = registerModuleRegistryStores(registryManager);
            if (!storesResult.getSuccess())
                return ProcessingResult.error(storesResult.getLogStatus(), "Cannot open the registry bootstrap phase because the module registry stores were not registered: " + storesResult.getMessage());

            if (managerWasAlreadyOpen)
                return ProcessingResult.success(LogStatus.INFO, "The registry manager [" + REGISTRY_MANAGER_KEY + "] is already registered.", registryManager);

            return ProcessingResult.success(LogStatus.INFO, "The registry bootstrap phase was opened with root registry [" + ROOT_REGISTRY_ID + "].", registryManager);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while opening the registry bootstrap phase.", e);
        }
    }

    // closes the bootstrap window exactly once AND engages root protection
    // (ur-04): requires processing() to have opened the manager first —
    // closing an unopened bootstrap is an error, not an implicit open.
    // ORDERING INVARIANT (review-ur-04 F1): the root LOCK is re-asserted
    // BEFORE the phase flip — entry mutations gate only on LOCK_STATE, so
    // flipping to COMPLETED while the root is still UNLOCKED would leave a
    // window where a concurrent root mutation succeeds with no token.
    // requestLock is unprivileged and idempotent (already-LOCKED -> success
    // WARNING), so a repeated starter run stays safe; if the LOCK fails the
    // ERROR return happens while the phase is still IN_PROGRESS, keeping
    // the completion retryable instead of COMPLETED-but-UNLOCKED. The
    // returned result stays the phase result, preserving the ur-03 contract
    // (double completion -> WARNING); a missing root or a failed LOCK is
    // reported as ERROR because root protection cannot be engaged
    public ProcessingResult<RegistryBootstrapPhase> completeBootstrap() {
        try {
            LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
            if (registryManager == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot complete the registry bootstrap phase because the registry manager was not opened.");

            LxRegistryInt rootRegistry = registryManager.getRootRegistry();
            if (rootRegistry == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot complete the registry bootstrap phase because the root registry is not installed.");

            ProcessingResult<RegistryLockState> lockResult = rootRegistry.requestLock();
            if (!lockResult.getSuccess())
                return ProcessingResult.error(lockResult.getLogStatus(), "Cannot complete the registry bootstrap phase because the root registry was not LOCKED: " + lockResult.getMessage());

            return registryManager.completeBootstrap();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while completing the registry bootstrap phase.", e);
        }
    }

    // UNLOCK PRIVILEGE (ur-04, D-UR-2)
    // the ONLY supported issuance path for root UNLOCK privilege: mints a
    // RegistryUnlockToken bound to the core root registry through the
    // concrete RegistryManagerModule (issueUnlockToken is deliberately
    // absent from LxRegistryManagerInt). Callers still need the concrete
    // RegistryModule to consume the token (requestUnlock(token) /
    // mutateUnlocked(token, batch)) — the cast to the implementation IS
    // the second half of the privilege boundary, same trust model as the
    // fixed-root store bypass. Legitimate holders: core composition-root
    // code performing an explicitly authorized root mutation
    public ProcessingResult<RegistryUnlockToken> issueRootUnlockToken() {
        try {
            LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
            if (registryManager == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot issue a root unlock token because the registry manager was not opened.");

            if (!(registryManager instanceof RegistryManagerModule))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot issue a root unlock token because the registry manager is not the universal registry manager.");

            return ((RegistryManagerModule) registryManager).issueUnlockToken(ROOT_REGISTRY_ID);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while issuing the root unlock token.", e);
        }
    }

    // INTERNAL
    // registers the three module-registry stores (typed/keyed module
    // entries, builders, module factories) with the registry-of-registries;
    // each store is a NON-ROOT RegistryModule whose lock domain stays
    // consumer-owned, so registration is allowed both inside the bootstrap
    // window and after COMPLETED. Already-registered store ids are skipped
    // so the call is idempotent across repeated starter runs
    private ProcessingResult<Boolean> registerModuleRegistryStores(
        LxRegistryManagerInt registryManager
    ) {
        try {
            LxModuleRegistryInt moduleRegistry = ModuleManager.getModuleRegistry();
            if (!(moduleRegistry instanceof ModuleManagerModule))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot register the module registry stores because the module registry is not a ModuleManagerModule.");

            ModuleManagerModule moduleManagerModule = (ModuleManagerModule) moduleRegistry;

            RegistryModule[] stores = {
                moduleManagerModule.getRegistryStore(),
                moduleManagerModule.getBuilderRegistry().getRegistryStore(),
                moduleManagerModule.getModuleFactoryRegistry().getRegistryStore()
            };

            for (int i = 0; i < stores.length; i++) {
                RegistryModule store = stores[i];

                if (registryManager.getRegistry(store.getRegistryId()) != null)
                    continue;

                ProcessingResult<Boolean> registrationResult = registryManager.registerRegistry(store);
                if (!registrationResult.getSuccess())
                    return ProcessingResult.error(registrationResult.getLogStatus(), "Cannot register the module registry store [" + store.getRegistryId() + "]: " + registrationResult.getMessage());
            }

            return ProcessingResult.success(LogStatus.INFO, "The module registry stores were registered with the registry manager.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the module registry stores.", e);
        }
    }
}
