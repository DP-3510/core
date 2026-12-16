package io.github.dp3510.core.interfaces.modules;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Module builder controller contract: orchestrates construction of the
 * built-in modules and tools during bootstrap.
 *
 * <p>Implemented by {@code ModuleBuilderControllerModule}; invoked from
 * the module-building phase before the modules are registered.
 *
 * @since 2.0.0-beta
 */
public interface LxModuleBuilderControllerInt {

    /**
     * Builds all {@code Lx*Module} instances.
     *
     * @return {@code true} when every module was built; an error
     *         {@link ProcessingResult} when a builder failed
     */
    public ProcessingResult<Boolean> buildLxModules();

    /**
     * Builds all tool modules (adapters, loaders, helpers).
     *
     * @return {@code true} when every tool was built; an error
     *         {@link ProcessingResult} when a builder failed
     */
    public ProcessingResult<Boolean> buildLxTools();
}
