package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own

/**
 * Opaque in-run checkpoint payload (OQ-4.5): consumers store and restore it
 * through {@link LxExecutionContextInt}/{@link LxExecutionCycleInt} only;
 * restart-resume is out of scope.
 *
 * @since 2.0.0-beta
 */
public interface LxExecutionCheckpointInt {

    /**
     * @return discriminator for the consumer's own payload interpretation
     */
    public String getCheckpointType();

    /**
     * @return sequence index of the checkpoint within the run (0-based)
     */
    public long getCheckpointIndex();

    /**
     * @return the opaque consumer payload — the engine treats it as
     *         {@code Object}
     */
    public Object getPayload();
}
