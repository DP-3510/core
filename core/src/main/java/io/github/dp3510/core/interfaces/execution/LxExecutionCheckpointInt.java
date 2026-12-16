package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own

// opaque in-run checkpoint payload (OQ-4.5): consumers store and restore it
// through LxExecutionContextInt/LxExecutionCycleInt only; restart-resume is
// out of scope
public interface LxExecutionCheckpointInt {

    // discriminator for the consumer's own payload interpretation
    public String getCheckpointType();

    // sequence index of the checkpoint within the run (0-based)
    public long getCheckpointIndex();

    // opaque consumer payload — the engine treats it as Object
    public Object getPayload();
}
