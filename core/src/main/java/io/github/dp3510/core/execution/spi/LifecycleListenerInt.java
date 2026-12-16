package io.github.dp3510.core.execution.spi;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;

/**
 * Lifecycle listener contract — notified by
 * {@code LifecycleControllerModule} AFTER the transition lock is
 * released; implementations must not block (they set flags / cancel
 * tokens) and must never throw into the transitioning thread.
 *
 * @since 2.0.0-beta
 */
public interface LifecycleListenerInt {

    /**
     * Called after a lifecycle transition completes and the transition
     * lock has been released.
     *
     * @param previousState the state before the transition
     * @param newState the state after the transition
     * @param reason the reason recorded for the transition, may be
     *        {@code null}
     */
    public void onStateChanged(
        ExecutionLifecycleState previousState,
        ExecutionLifecycleState newState,
        String reason
    );
}
