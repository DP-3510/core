package io.github.dp3510.core.core;
// java
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Keyed registry of {@link LxBuildableInt} builders used during
 * bootstrap module construction; exposed through
 * {@code LxModuleRegistryInt#getBuilderRegistry()}.
 *
 * <p>ur-05: backed by a dedicated NON-ROOT {@link RegistryModule}
 * (consumer-owned lock domain, UNLOCKED for the process lifetime) — the
 * public add/replace/remove/get/exist/require semantics are preserved on
 * top of the universal-registry storage, locking and entry metadata.
 * Key sets are returned as registration-ordered snapshots.
 *
 * @since 2.0.0-beta
 */
public class BuilderRegistry {

    // VARIABLES
    private static final String REGISTRY_STORE_ID = "core-builder-registry";
    private static final String OWNER = "core-builder-registry";

    private final RegistryModule STORE;

    // CONSTRUCTORS
    public BuilderRegistry() {
        this.STORE = new RegistryModule(REGISTRY_STORE_ID, false);
    }

    // GETTERS & SETTERS
    public Set<String> getBuilderKeys() {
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
                ProcessingResult.error(LogStatus.ERROR, "Variable [builder key] is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating builder key.", e);
            return false;
        }
    }

    // WRITE
    public boolean addBuilder(
        String key,
        LxBuildableInt<?> builder
    ) {
        try {
            if (!validateKey(key))
                return false;

            if (builder == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [builder] is null.");
                return false;
            }

            // putIfAbsent semantics: an existing ACTIVE entry rejects
            // silently, exactly like the former ConcurrentHashMap
            if (this.STORE.exists(key))
                return false;

            return this.STORE.register(OWNER, key, builder).getSuccess();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while adding builder [" + key + "].", e);
            return false;
        }
    }

    public boolean replaceBuilder(
        String key,
        LxBuildableInt<?> builder
    ) {
        try {
            if (!validateKey(key))
                return false;

            if (builder == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [builder] is null.");
                return false;
            }

            // the universal replace() is an upsert; the update-only
            // semantics of the former ConcurrentHashMap.replace are kept
            // by checking existence first
            if (!this.STORE.exists(key)) {
                ProcessingResult.error(LogStatus.WARNING, "The builder [" + key + "] is not registered.");
                return false;
            }

            return this.STORE.replace(OWNER, key, builder).getSuccess();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while replacing builder [" + key + "].", e);
            return false;
        }
    }

    public boolean removeBuilder(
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
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while removing builder [" + key + "].", e);
            return false;
        }
    }

    // READ
    public LxBuildableInt<?> getBuilder(
        String key
    ) {
        try {
            if (!validateKey(key))
                return null;

            Object builder = this.STORE.get(key);
            if (builder == null)
                return null;

            return (LxBuildableInt<?>) builder;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching builder [" + key + "].", e);
            return null;
        }
    }

    public boolean existBuilder(
        String key
    ) {
        try {
            if (!validateKey(key))
                return false;

            return this.STORE.exists(key);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking builder [" + key + "].", e);
            return false;
        }
    }

    public <T> ProcessingResult<T> requireBuilder(
        String key,
        Class<T> type
    ) {
        try {
            if (!validateKey(key))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require builder because variable [key] is null or empty.");

            if (type == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require builder [" + key + "] because variable [type] is null.");

            Object builder = this.STORE.get(key);
            if (builder == null)
                return ProcessingResult.error(LogStatus.ERROR, "The required builder [" + key + "] is not registered.");

            if (!type.isInstance(builder))
                return ProcessingResult.error(LogStatus.ERROR, "The required builder [" + key + "] has type [" + builder.getClass().getName() + "], expected [" + type.getName() + "].");

            return ProcessingResult.success(LogStatus.INFO, "The required builder [" + key + "] was retrieved.", type.cast(builder));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requiring builder [" + key + "].", e);
        }
    }
}
