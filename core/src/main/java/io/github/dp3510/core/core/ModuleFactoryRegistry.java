package io.github.dp3510.core.core;
// java
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.modules.LxModuleFactoryInt;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Keyed registry of {@link LxModuleFactoryInt} factories used for
 * on-demand module creation; exposed through
 * {@code LxModuleRegistryInt#getModuleFactoryRegistry()}.
 *
 * <p>ur-05: backed by a dedicated NON-ROOT {@link RegistryModule}
 * (consumer-owned lock domain, UNLOCKED for the process lifetime) — the
 * public add/replace/remove/get/exist/require semantics are preserved on
 * top of the universal-registry storage, locking and entry metadata.
 * Key sets are returned as registration-ordered snapshots.
 *
 * @since 2.0.0-beta
 */
public class ModuleFactoryRegistry {

    // VARIABLES
    private static final String REGISTRY_STORE_ID = "core-module-factory-registry";
    private static final String OWNER = "core-module-factory-registry";

    private final RegistryModule STORE;

    // CONSTRUCTORS
    public ModuleFactoryRegistry() {
        this.STORE = new RegistryModule(REGISTRY_STORE_ID, false);
    }

    // GETTERS & SETTERS
    public Set<String> getFactoryKeys() {
        return this.STORE.getRegisteredKeys();
    }

    // ur-05: the universal-registry store backing this registry; exposed so
    // the registry bootstrap wiring can register it with the registry
    // manager and the test-scoped reset can clear it
    public RegistryModule getRegistryStore() { return this.STORE; }

    // VALIDATORS
    private boolean validateKey(
        String key
    ) {
        try {
            if (key == null || key.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [module factory key] is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating module factory key.", e);
            return false;
        }
    }

    // WRITE
    public boolean addFactory(
        String key,
        LxModuleFactoryInt<?> factory
    ) {
        try {
            if (!validateKey(key))
                return false;

            if (factory == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [module factory] is null.");
                return false;
            }

            // putIfAbsent semantics: an existing ACTIVE entry rejects
            // silently, exactly like the former ConcurrentHashMap
            if (this.STORE.exists(key))
                return false;

            return this.STORE.register(OWNER, key, factory).getSuccess();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while adding module factory [" + key + "].", e);
            return false;
        }
    }

    public boolean replaceFactory(
        String key,
        LxModuleFactoryInt<?> factory
    ) {
        try {
            if (!validateKey(key))
                return false;

            if (factory == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [module factory] is null.");
                return false;
            }

            // the universal replace() is an upsert; the update-only
            // semantics of the former ConcurrentHashMap.replace are kept
            // by checking existence first
            if (!this.STORE.exists(key)) {
                ProcessingResult.error(LogStatus.WARNING, "The module factory [" + key + "] is not registered.");
                return false;
            }

            return this.STORE.replace(OWNER, key, factory).getSuccess();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while replacing module factory [" + key + "].", e);
            return false;
        }
    }

    public boolean removeFactory(
        String key
    ) {
        try {
            if (!validateKey(key))
                return false;

            if (!this.STORE.exists(key))
                return false;

            return this.STORE.remove(key).getSuccess();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while removing module factory [" + key + "].", e);
            return false;
        }
    }

    // READ
    public LxModuleFactoryInt<?> getFactory(
        String key
    ) {
        try {
            if (!validateKey(key))
                return null;

            Object factory = this.STORE.get(key);
            if (factory == null)
                return null;

            return (LxModuleFactoryInt<?>) factory;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching module factory [" + key + "].", e);
            return null;
        }
    }

    public boolean existFactory(
        String key
    ) {
        try {
            if (!validateKey(key))
                return false;

            return this.STORE.exists(key);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking module factory [" + key + "].", e);
            return false;
        }
    }

    public <T> ProcessingResult<T> requireFactory(
        String key,
        Class<T> type
    ) {
        try {
            if (!validateKey(key))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require module factory because variable [key] is null or empty.");

            if (type == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require module factory [" + key + "] because variable [type] is null.");

            Object factory = this.STORE.get(key);
            if (factory == null)
                return ProcessingResult.error(LogStatus.ERROR, "The required module factory [" + key + "] is not registered.");

            if (!type.isInstance(factory))
                return ProcessingResult.error(LogStatus.ERROR, "The required module factory [" + key + "] has type [" + factory.getClass().getName() + "], expected [" + type.getName() + "].");

            return ProcessingResult.success(LogStatus.INFO, "The required module factory [" + key + "] was retrieved.", type.cast(factory));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requiring module factory [" + key + "].", e);
        }
    }
}
