package io.github.dp3510.core.core;
// java
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.modules.LxModuleFactoryInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ModuleFactoryRegistry {

    // VARIABLES
    private final ConcurrentHashMap<String, LxModuleFactoryInt<?>> FACTORIES;

    // CONSTRUCTORS
    public ModuleFactoryRegistry() {
        this.FACTORIES = new ConcurrentHashMap<>();
    }

    // GETTERS & SETTERS
    public Set<String> getFactoryKeys() {
        return new LinkedHashSet<>(this.FACTORIES.keySet());
    }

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

            return this.FACTORIES.putIfAbsent(key, factory) == null;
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

            if (!this.FACTORIES.containsKey(key)) {
                ProcessingResult.error(LogStatus.WARNING, "The module factory [" + key + "] is not registered.");
                return false;
            }

            return this.FACTORIES.replace(key, factory) != null;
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

            return this.FACTORIES.remove(key) != null;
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

            return this.FACTORIES.get(key);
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

            return this.FACTORIES.containsKey(key);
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

            Object factory = this.FACTORIES.get(key);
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
