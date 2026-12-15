package io.github.dp3510.core.execution.spi;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// engine SPI — bounded worker pool for execution dispatch (sections/05
// §5.3); implemented only by ExecutionWorkerPoolModule, consumed by the
// strategy/scheduler modules and the execution scheduler. NOT a consumer
// contract. The pool owns permit gating, daemon worker threads and drain
// shutdown; submitters only queue ExecutionTask units of work
public interface WorkerPoolInt {

    // blocks with cancellation checks until a permit is granted or the wait
    // is cancelled; the granted count is min(demand, pool ceiling, live perf
    // ceiling) — see sections/05 §5.3
    public ProcessingResult<ExecutionPermitInt> acquirePermit(
        String ownerId,
        int maxConcurrency
    );

    public ProcessingResult<Boolean> releasePermit(
        ExecutionPermitInt permit
    );

    // queues one unit of work; the pool wrapper acquires the permit, runs
    // the task and releases the permit in finally — outcomes flow back via
    // LxExecutionListenerInt callbacks, never through the return value
    public ProcessingResult<Boolean> submit(
        ExecutionTask task
    );

    public ProcessingResult<Integer> getActiveWorkerCount();

    public ProcessingResult<Integer> getQueuedCount();

    // drain + stop; idempotent
    public ProcessingResult<Boolean> shutdown(
        long timeoutMillis
    );

    public ProcessingResult<Boolean> isShutdown();
}
