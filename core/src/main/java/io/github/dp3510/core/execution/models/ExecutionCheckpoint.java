package io.github.dp3510.core.execution.models;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt;

// engine-produced in-run checkpoint payload (OQ-4.5: opaque Object payload +
// String checkpointType discriminator; in-run resume only, restart-resume is
// out of scope). CycleControllerModule saves one per completed cycle boundary
// through LxExecutionContextInt.saveCheckpoint; checkpointIndex is the index
// of the NEXT cycle to execute and payload carries the same value as Long —
// the resume hint a consumer reads back via fetchCheckpoint
public final class ExecutionCheckpoint implements LxExecutionCheckpointInt {

    // VARIABLES
    public static final String CHECKPOINT_TYPE_CYCLE_BOUNDARY = "cycle-boundary";

    private final String checkpointType;
    private final long checkpointIndex;
    private final Object payload;

    // CONSTRUCTORS
    public ExecutionCheckpoint(
        String checkpointType,
        long checkpointIndex,
        Object payload
    ) {
        this.checkpointType = checkpointType;
        this.checkpointIndex = checkpointIndex;
        this.payload = payload;
    }

    // GETTERS & SETTERS — LxExecutionCheckpointInt
    @Override
    public String getCheckpointType() {
        return this.checkpointType;
    }

    @Override
    public long getCheckpointIndex() {
        return this.checkpointIndex;
    }

    @Override
    public Object getPayload() {
        return this.payload;
    }
}
