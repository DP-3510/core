package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// cooperative cancellation token exposed to consumers through the execution
// contexts; tokens form a parent/child hierarchy — a child observes its own
// cancellation plus every ancestor's (cascade check at checkpoint time)
public interface LxCancellationTokenInt {

    public boolean isCancellationRequested();

    // null until cancellation was requested
    public String getCancellationReason();

    // pure hot-path cooperative check — returns true to continue, false once
    // cancellation was requested; records the location for diagnostics.
    // Cannot fail -> plain boolean; MUST NOT allocate/log per call, safe for
    // per-batch/per-cycle hot loops
    public boolean checkpoint(
        String location
    );

    // idempotent; the single-arg form escalates via Thread.interrupt() on
    // tracked threads (interruptThreads=true)
    public ProcessingResult<Boolean> requestCancellation(
        String reason
    );

    // interruptThreads=true escalates via Thread.interrupt() on tracked
    // threads — for long ops stuck in I/O; cooperative polling remains the
    // primary mechanism
    public ProcessingResult<Boolean> requestCancellation(
        String reason,
        boolean interruptThreads
    );

    // engine-internal hooks notified at checkpoint locations
    public void registerCheckpoint(
        LxCancellationCheckpointInt checkpoint
    );

    // blocking wait variant for long ops — parks until a checkpoint fires on
    // THIS token, cancellation is requested (self or ancestor), or the timeout
    // elapses. Pinned result semantics (EXE-08): success=true + data=true ->
    // a checkpoint fired during the wait; success=true + data=false -> timeout
    // elapsed; success=false (WARNING) -> cancellation requested or the wait
    // was interrupted (interrupt flag restored). timeoutMillis <= 0 performs
    // a single non-parking check
    public ProcessingResult<Boolean> awaitCheckpoint(
        long timeoutMillis
    );

    // parent token in the hierarchy; null for root (workload/global) tokens
    public LxCancellationTokenInt getParentToken();
}
