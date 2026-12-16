package io.github.dp3510.core.interfaces.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Startable contract: begins active operation of a module (threads,
 * listeners, periodic tasks). Pairs with {@link LxStoppableInt}.
 *
 * @since 2.0.0-beta
 */
public interface LxStartableInt {

    /**
     * Starts the module.
     *
     * @return {@code true} when the module is running; an error
     *         {@link ProcessingResult} when a precondition failed
     */
    public ProcessingResult<Boolean> start();
}
