package io.github.dp3510.core.interfaces.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Executable-unit contract: a self-contained unit of work invoked through a
 * single {@link #execute()} call, typically wired into command dispatch or
 * processing pipelines.
 *
 * @since 1.5.0
 */
public interface LxExecutableInt {

    /**
     * Runs the unit of work.
     *
     * @return {@code true} when execution completed successfully; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> execute();
}
