package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own

/**
 * Engine-internal checkpoint hook registered on a
 * {@link LxCancellationTokenInt}; the token invokes
 * {@link #onCheckpoint(String)} at each registered checkpoint location.
 * Implementations must not block (notification only, like run listeners).
 *
 * @since 2.0.0-beta
 */
public interface LxCancellationCheckpointInt {

    /**
     * Called by the token when execution reaches a checkpoint location.
     *
     * @param location diagnostic name of the checkpoint location
     */
    public void onCheckpoint(
        String location
    );
}
