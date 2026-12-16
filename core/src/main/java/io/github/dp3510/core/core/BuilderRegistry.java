package io.github.dp3510.core.core;
// java
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class BuilderRegistry {

    // VARIABLES
    private final ConcurrentHashMap<String, LxBuildableInt<?>> BUILDERS;

    // CONSTRUCTORS
    public BuilderRegistry() {
        this.BUILDERS = new ConcurrentHashMap<>();
    }

    // GETTERS & SETTERS
    public Set<String> getBuilderKeys() {
        return new LinkedHashSet<>(this.BUILDERS.keySet());
    }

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

            return this.BUILDERS.putIfAbsent(key, builder) == null;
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

            if (!this.BUILDERS.containsKey(key)) {
                ProcessingResult.error(LogStatus.WARNING, "The builder [" + key + "] is not registered.");
                return false;
            }

            return this.BUILDERS.replace(key, builder) != null;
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

            return this.BUILDERS.remove(key) != null;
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

            return this.BUILDERS.get(key);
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

            return this.BUILDERS.containsKey(key);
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

            Object builder = this.BUILDERS.get(key);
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
