package io.github.dp3510.core.interfaces.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Initializable contract: one-time setup performed before a module becomes
 * usable (resource acquisition, configuration resolution, wiring).
 *
 * @since 1.5.0
 */
public interface LxInitializableInt {

    /**
     * Initializes the module.
     *
     * @return {@code true} when initialization completed; an error
     *         {@link ProcessingResult} when a precondition failed
     */
    public ProcessingResult<Boolean> initialize();
}
