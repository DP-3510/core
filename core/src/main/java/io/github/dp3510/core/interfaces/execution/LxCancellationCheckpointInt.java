package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own

// engine-internal checkpoint hook registered on a cancellation token;
// the token invokes onCheckpoint at each registered checkpoint location —
// implementations must not block (notification only, like run listeners)
public interface LxCancellationCheckpointInt {

    public void onCheckpoint(
        String location
    );
}
