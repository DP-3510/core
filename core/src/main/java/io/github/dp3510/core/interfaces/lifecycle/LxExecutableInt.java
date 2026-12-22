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
 * <p>Terminal commands adapt to this contract through
 * {@code io.github.dp3510.core.interfaces.commands.LxCommandInt}: its
 * {@code execute()} bridge delegates to the invocation-aware
 * {@code processing(TerminalCommandInvocation)} and maps thrown
 * exceptions to an error {@link ProcessingResult}.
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
