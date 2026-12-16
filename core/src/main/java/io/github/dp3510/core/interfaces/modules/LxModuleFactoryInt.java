package io.github.dp3510.core.interfaces.modules;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Module factory contract: a registered factory that produces module
 * instances on demand, looked up through
 * {@link LxModuleRegistryInt#getModuleFactoryRegistry()}.
 *
 * @param <T> the module type produced by {@link #create()}
 * @since 2.0.0-beta
 */
public interface LxModuleFactoryInt<T> {

    /**
     * Creates a new module instance.
     *
     * @return the created instance; an error {@link ProcessingResult} when
     *         creation fails
     */
    public ProcessingResult<T> create();
}
