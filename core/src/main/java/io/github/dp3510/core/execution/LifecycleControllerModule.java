package io.github.dp3510.core.execution;
// java
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.execution.spi.LifecycleControllerInt;
import io.github.dp3510.core.execution.spi.LifecycleListenerInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// per-run lifecycle state machine (sections/05 §5.5) — cheap object created by
// the execution manager per workload run and per task run, NOT a ModuleManager
// module. Thread-safe: volatile state + short synchronized check-and-set; no
// ProcessingResult is constructed inside the transition lock (T-0002 rule) and
// listeners are notified only after the lock is released.
public class LifecycleControllerModule implements LifecycleControllerInt {

    // VARIABLES
    private static final Map<ExecutionLifecycleState, Set<ExecutionLifecycleState>> ALLOWED_TRANSITIONS;

    static {
        Map<ExecutionLifecycleState, Set<ExecutionLifecycleState>> table = new EnumMap<>(ExecutionLifecycleState.class);
        table.put(ExecutionLifecycleState.REGISTERED, Set.of(ExecutionLifecycleState.READY, ExecutionLifecycleState.FAILED));
        table.put(ExecutionLifecycleState.READY, Set.of(ExecutionLifecycleState.RUNNING, ExecutionLifecycleState.FAILED));
        table.put(ExecutionLifecycleState.RUNNING, Set.of(ExecutionLifecycleState.COMPLETED, ExecutionLifecycleState.FAILED, ExecutionLifecycleState.STOP_REQUESTED));
        table.put(ExecutionLifecycleState.STOP_REQUESTED, Set.of(ExecutionLifecycleState.STOPPING, ExecutionLifecycleState.FAILED));
        table.put(ExecutionLifecycleState.STOPPING, Set.of(ExecutionLifecycleState.STOPPED, ExecutionLifecycleState.FAILED));
        table.put(ExecutionLifecycleState.STOPPED, Set.of());
        table.put(ExecutionLifecycleState.COMPLETED, Set.of());
        table.put(ExecutionLifecycleState.FAILED, Set.of());
        ALLOWED_TRANSITIONS = Collections.unmodifiableMap(table);
    }

    private final String runId;
    private final Object transitionLock;
    private final Map<String, LifecycleListenerInt> listeners;
    private final long createdAtNanos;
    private volatile ExecutionLifecycleState state;
    private volatile String stateReason;
    private volatile long stateChangedAtNanos;
    private volatile long finishedAtNanos;

    // CONSTRUCTORS
    public LifecycleControllerModule(
        String runId
    ) {
        this.runId = runId;
        this.transitionLock = new Object();
        this.listeners = new ConcurrentHashMap<>();
        this.createdAtNanos = System.nanoTime();
        this.state = ExecutionLifecycleState.REGISTERED;
        this.stateChangedAtNanos = this.createdAtNanos;
    }

    // GETTERS & SETTERS
    public String getRunId() { return this.runId; }
    public ExecutionLifecycleState getState() { return this.state; }
    public String getStateReason() { return this.stateReason; }
    public long getCreatedAtNanos() { return this.createdAtNanos; }
    public long getStateChangedAtNanos() { return this.stateChangedAtNanos; }
    public long getFinishedAtNanos() { return this.finishedAtNanos; }

    // VALIDATORS
    private boolean validateInputArgs(
        ExecutionLifecycleState targetState
    ) {
        try {
            if (targetState == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [targetState] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating lifecycle transition input args.", e);
            return false;
        }
    }

    private boolean validateListener(
        LifecycleListenerInt listener
    ) {
        try {
            if (listener == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [listener] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating lifecycle listener input args.", e);
            return false;
        }
    }

    private boolean isTransitionAllowed(
        ExecutionLifecycleState fromState,
        ExecutionLifecycleState targetState
    ) {
        Set<ExecutionLifecycleState> allowedTargets = ALLOWED_TRANSITIONS.get(fromState);

        return allowedTargets != null && allowedTargets.contains(targetState);
    }

    private boolean isTerminalState(
        ExecutionLifecycleState state
    ) {
        return state == ExecutionLifecycleState.COMPLETED
            || state == ExecutionLifecycleState.STOPPED
            || state == ExecutionLifecycleState.FAILED;
    }

    // TRANSITION
    public ProcessingResult<ExecutionLifecycleState> transition(
        ExecutionLifecycleState targetState,
        String reason
    ) {
        try {
            if (!validateInputArgs(targetState))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            // short check-and-set critical section — no ProcessingResult is
            // constructed inside the lock (T-0002 rule)
            ExecutionLifecycleState previousState;
            boolean transitionAllowed;
            synchronized (this.transitionLock) {
                previousState = this.state;
                transitionAllowed = isTransitionAllowed(previousState, targetState);

                if (transitionAllowed) {
                    this.state = targetState;
                    this.stateReason = reason;
                    this.stateChangedAtNanos = System.nanoTime();

                    if (isTerminalState(targetState))
                        this.finishedAtNanos = this.stateChangedAtNanos;
                }
            }

            if (!transitionAllowed)
                return ProcessingResult.error(LogStatus.ERROR, "Illegal lifecycle transition [" + previousState + "] -> [" + targetState + "].");

            notifyListeners(previousState, targetState, reason);

            return ProcessingResult.success(LogStatus.INFO, "Lifecycle state [" + this.runId + "] transitioned [" + previousState + "] -> [" + targetState + "].", targetState);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while transitioning lifecycle state.", e);
        }
    }

    // LISTENERS
    public ProcessingResult<String> subscribe(
        LifecycleListenerInt listener
    ) {
        try {
            if (!validateListener(listener))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            String subscriptionId = "lifecycle-listener-" + UUID.randomUUID();
            this.listeners.put(subscriptionId, listener);

            return ProcessingResult.success(LogStatus.INFO, "Lifecycle listener [" + subscriptionId + "] subscribed for run [" + this.runId + "].", subscriptionId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while subscribing lifecycle listener.", e);
        }
    }

    public ProcessingResult<Boolean> unsubscribe(
        String subscriptionId
    ) {
        try {
            if (subscriptionId == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [subscriptionId] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
            }

            LifecycleListenerInt removed = this.listeners.remove(subscriptionId);

            if (removed == null)
                return ProcessingResult.error(LogStatus.WARNING, "Lifecycle listener subscription [" + subscriptionId + "] was not found for run [" + this.runId + "].");

            return ProcessingResult.success(LogStatus.INFO, "Lifecycle listener [" + subscriptionId + "] unsubscribed for run [" + this.runId + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while unsubscribing lifecycle listener.", e);
        }
    }

    // SNAPSHOT
    public ProcessingResult<WorkloadStateSnapshot> fetchSnapshot() {
        try {
            WorkloadStateSnapshot snapshot = new WorkloadStateSnapshot(
                this.runId,
                this.state,
                this.stateReason,
                this.createdAtNanos,
                this.stateChangedAtNanos,
                this.finishedAtNanos
            );

            return ProcessingResult.success(LogStatus.INFO, "Lifecycle snapshot fetched for run [" + this.runId + "].", snapshot);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching lifecycle snapshot.", e);
        }
    }

    // OTHER
    public boolean isTerminal() {
        return isTerminalState(this.state);
    }

    // listener notification runs outside the transition lock; a throwing
    // listener is logged and never propagated into the transitioning thread
    private void notifyListeners(
        ExecutionLifecycleState previousState,
        ExecutionLifecycleState newState,
        String reason
    ) {
        try {
            for (LifecycleListenerInt listener : this.listeners.values()) {
                try {
                    listener.onStateChanged(previousState, newState, reason);
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.EXCEPTION, "Exception while notifying lifecycle listener for run [" + this.runId + "].", e);
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while notifying lifecycle listeners.", e);
        }
    }
}
