package io.github.dp3510.core.interfaces.progress;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Progress-task contract: a unit of work executed under a progress
 * session — the session is passed in so the task can report percent/step
 * updates.
 *
 * @since 2.0.0-beta
 */
public interface LxProgressTaskInt {

    /**
     * Runs the task under the given progress session.
     *
     * @param progress the session to report progress into; may be
     *        {@code null} when no progress controller is available
     * @return {@code true} when the task completed; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> processing(
        LxProgressSessionInt progress
    );
}
