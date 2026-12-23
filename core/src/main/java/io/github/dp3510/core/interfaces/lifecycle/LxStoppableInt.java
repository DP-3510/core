package io.github.dp3510.core.interfaces.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Stoppable contract: ends active operation of a module started through
 * {@link LxStartableInt}, releasing threads, listeners and periodic tasks.
 *
 * <p>{@link LxTeardownInt} narrows this contract to modules that opt in
 * to shutdown-sequence teardown; a plain {@link LxStoppableInt} keeps
 * the same {@link #stop()} obligations documented below.
 *
 * @since 2.0.0-beta
 */
public interface LxStoppableInt {

    /**
     * Stops the module.
     *
     * <p><b>Contract (hardened for the shutdown teardown walk):</b>
     * <ul>
     *   <li>{@code stop()} MUST be idempotent and safe to invoke any
     *       number of times, including concurrently; the second and
     *       later calls return success (or the stored first result)
     *       without repeating side effects.</li>
     *   <li>{@code stop()} MUST be safe to call after a prior failed
     *       {@code stop()} — retry is allowed and must not observe a
     *       corrupted half-stopped state.</li>
     *   <li>{@code stop()} MUST NOT block indefinitely; bounded waits
     *       only, documented per implementation.</li>
     * </ul>
     * Violations are contract defects: the shutdown walk invokes
     * {@code stop()} on every discovered implementor without per-module
     * guards, and a module may observe {@code stop()} more than once in
     * a single shutdown (the walk plus an explicit orchestration step).
     *
     * @return {@code true} when the module stopped cleanly; an error
     *         {@link ProcessingResult} when shutdown failed
     */
    public ProcessingResult<Boolean> stop();
}
