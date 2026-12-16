package io.github.dp3510.core.interfaces.lifecycle;
// java
// mvn
// own

/**
 * Processing contract: the uniform entry method of every command, module
 * and orchestrator in the codebase. Like {@link LxAppStarterInt}, the
 * method returns {@code void} and reports outcomes through
 * {@link io.github.dp3510.core.tools.debugging.ProcessingResult}-producing
 * helper calls inside the implementation rather than a return value.
 *
 * <p>{@link Processing} is the marker sub-interface used for terminal
 * commands and main processing flows.
 *
 * @since 1.5.0
 */
public interface LxProcessingInt {

    /**
     * Runs the processing logic of the implementing module/command.
     */
    public void processing();
}
