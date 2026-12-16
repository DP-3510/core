package io.github.dp3510.core.interfaces.modules;
// java
import java.util.List;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.core.BuilderRegistry;
import io.github.dp3510.core.core.ModuleFactoryRegistry;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxModuleRegistryInt {

    // TYPED REGISTRY
    public <T> boolean addModule(
        Class<T> type,
        T module
    );

    public <T> boolean replaceModule(
        Class<T> type,
        T module
    );

    public <T> T getModule(
        Class<T> type
    );

    public boolean removeModule(
        Class<?> type
    );

    public boolean existModule(
        Class<?> type
    );

    public Set<Class<?>> getTypedModuleTypes();

    public <T> ProcessingResult<T> requireModule(
        Class<T> type
    );

    // KEYED REGISTRY
    public boolean addModule(
        String key,
        Object module
    );

    public boolean replaceModule(
        String key,
        Object module
    );

    public Object getModule(
        String key
    );

    public boolean removeModule(
        String key
    );

    public boolean existModule(
        String key
    );

    public Set<String> getModuleKeys();

    public ProcessingResult<Object> requireModule(
        String key
    );

    // BUILDER & FACTORY REGISTRIES
    public BuilderRegistry getBuilderRegistry();

    public ModuleFactoryRegistry getModuleFactoryRegistry();

    // ADDITIONAL REGISTRY API
    public <T> void storeModule(
        Class<T> type,
        T module
    );

    public <T> ProcessingResult<T> requireModule(
        String key,
        Class<T> type
    );
}
