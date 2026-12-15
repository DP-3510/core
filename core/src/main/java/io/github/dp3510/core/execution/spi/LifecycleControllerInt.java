package io.github.dp3510.core.execution.spi;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// per-run lifecycle state machine SPI — one instance per workload run and per
// task run; implemented only by LifecycleControllerModule and consumed by the
// execution manager/sibling engine modules. NOT a consumer contract.
public interface LifecycleControllerInt {

    public String getRunId();

    public ExecutionLifecycleState getState();

    public String getStateReason();

    public long getCreatedAtNanos();

    public long getStateChangedAtNanos();

    public long getFinishedAtNanos();

    public boolean isTerminal();

    // check-and-set against the allowed-transition table; illegal transitions
    // return ProcessingResult.error naming [from] -> [to]
    public ProcessingResult<ExecutionLifecycleState> transition(
        ExecutionLifecycleState targetState,
        String reason
    );

    // returns the subscription id
    public ProcessingResult<String> subscribe(
        LifecycleListenerInt listener
    );

    public ProcessingResult<Boolean> unsubscribe(
        String subscriptionId
    );

    // immutable copy for stats surfaces (fetchWorkloadStates aggregation)
    public ProcessingResult<WorkloadStateSnapshot> fetchSnapshot();
}
