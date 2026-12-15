package io.github.dp3510.core.execution.spi;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;

// lifecycle listener contract — notified by LifecycleControllerModule AFTER the
// transition lock is released; implementations must not block (they set flags /
// cancel tokens) and must never throw into the transitioning thread
public interface LifecycleListenerInt {

    public void onStateChanged(
        ExecutionLifecycleState previousState,
        ExecutionLifecycleState newState,
        String reason
    );
}
