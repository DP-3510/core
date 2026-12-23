package io.github.dp3510.core.tools.network;
// java
// mvn
// own

// Immutable point-in-time snapshot of an OkHttpHttpClientImpl's live
// admission + async-dispatcher readings, exposed for `$ cli-stats`
// introspection (the same concrete-module-getter pattern
// ExecutionWorkerPoolModule uses for its leaked-permit gauges). All
// fields are captured at construction; callers re-fetch for a fresh
// reading. Values are approximate under concurrency by design — the
// admission semaphore and the executor counters are sampled, not
// locked, so a snapshot never blocks an in-flight exchange.
public final class OkHttpAdmissionStats {

    // VARIABLES
    public final int MAX_REQUESTS;
    public final int IN_FLIGHT_REQUESTS;
    public final long REJECTED_REQUESTS;
    public final int ASYNC_POOL_SIZE;
    public final int ASYNC_ACTIVE_THREADS;
    public final int ASYNC_QUEUED_TASKS;

    // CONSTRUCTORS
    public OkHttpAdmissionStats(
        int maxRequests,
        int inFlightRequests,
        long rejectedRequests,
        int asyncPoolSize,
        int asyncActiveThreads,
        int asyncQueuedTasks
    ) {
        this.MAX_REQUESTS = maxRequests;
        this.IN_FLIGHT_REQUESTS = inFlightRequests;
        this.REJECTED_REQUESTS = rejectedRequests;
        this.ASYNC_POOL_SIZE = asyncPoolSize;
        this.ASYNC_ACTIVE_THREADS = asyncActiveThreads;
        this.ASYNC_QUEUED_TASKS = asyncQueuedTasks;
    }
}
