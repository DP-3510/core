package io.github.dp3510.core.interfaces.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Stoppable contract: ends active operation of a module started through
 * {@link LxStartableInt}, releasing threads, listeners and periodic tasks.
 *
 * @since 2.0.0-beta
 */
public interface LxStoppableInt {

    /**
     * Stops the module.
     *
     * @return {@code true} when the module stopped cleanly; an error
     *         {@link ProcessingResult} when shutdown failed
     */
    public ProcessingResult<Boolean> stop();
}
