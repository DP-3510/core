package io.github.dp3510.core.execution.models;
// java
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
// mvn
// own
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;

// engine-internal registration record for one consumer workload — plain
// internal type, NOT a consumer contract. Holds the workload definition plus
// the consumer-registered run listeners that every WorkloadRun of this
// workload inherits (addRunListener targeting a registered workload id).
// Registration persists until explicit unregisterWorkload; runs never
// auto-remove the definition.
public final class RegisteredWorkload {

    // VARIABLES
    private final LxWorkloadInt workload;
    private final List<LxExecutionListenerInt> listeners;
    private final long registeredAtNanos;

    // CONSTRUCTORS
    public RegisteredWorkload(
        LxWorkloadInt workload
    ) {
        this.workload = workload;
        this.listeners = new CopyOnWriteArrayList<>();
        this.registeredAtNanos = System.nanoTime();
    }

    // GETTERS & SETTERS
    public LxWorkloadInt getWorkload() { return this.workload; }
    public long getRegisteredAtNanos() { return this.registeredAtNanos; }

    // OTHER
    public void addListener(LxExecutionListenerInt listener) {
        if (listener != null)
            this.listeners.add(listener);
    }

    public List<LxExecutionListenerInt> getListeners() { return this.listeners; }
}
