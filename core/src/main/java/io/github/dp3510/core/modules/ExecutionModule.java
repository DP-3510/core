package io.github.dp3510.core.modules;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.interfaces.configuration.LxConfigurableInt;

// global execution constraints config POJO (section 06 §6.2) — process-wide
// safety ceilings and behavior toggles built once at bootstrap from the
// EXECUTION_MODULE_* variables. Per-workload/task configuration wishes are
// clamped against these values by the configuration resolver and can never
// override them upward. Ceiling semantics: MAX_*/QUEUE_CAPACITY/
// SHUTDOWN_DRAIN_MS are hard clamps; ENABLED=false and
// CANCELLATION_ENABLED=false are unconditional overrides (global safety can
// never be weakened by config — CANCELLATION_ENABLED=false disables local
// cancellation requests only, NOT global IS_APP_ACTIVE shutdown);
// METRICS_*/ACTIVITY_WATCH_INTERVAL_MS/FAILURE_POLICY are pure behavior knobs.
public final class ExecutionModule implements LxConfigurableInt {

    // SAFETY CEILINGS — cannot be overridden upward by workloads
    public final boolean EXECUTION_MODULE_ENABLED;                     // master switch, default true
    public final int EXECUTION_MODULE_MAX_CONCURRENCY;                 // global worker/permit ceiling, default = availableProcessors
    public final int EXECUTION_MODULE_MAX_WORKLOADS;                   // max simultaneously RUNNING workloads, default 8; <= 0 = unlimited
    public final int EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD; // ceiling for ConcurrencyConfiguration, default 4
    public final long EXECUTION_MODULE_MAX_CYCLES;                     // global cycle cap, -1 = unlimited, default -1
    public final int EXECUTION_MODULE_QUEUE_CAPACITY;                  // worker-pool queue bound, default 1024
    // adaptive-policy-targets s6 (K1) — worker-queue starvation aging
    // step: PriorityAwareWorkerQueue promotes an entry's effective
    // priority level by +1 per this many ms of QUEUE WAIT, so a level-1
    // head reaches effective 10 after 9 x step (~4.5 s at the 500 ms
    // default). Latched into the queue at pool construction — same
    // lifecycle as QUEUE_CAPACITY (worker-pool rebuild or restart)
    public final long EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS;     // queue aging step in ms, default 500, must be > 0
    public final long EXECUTION_MODULE_SHUTDOWN_DRAIN_MS;              // drain budget on shutdown, default 5000
    public final int EXECUTION_MODULE_FAILURE_POLICY;                  // ordinal of ExecutionFailurePolicy, default FAIL_FAST

    // BATCH DISTRIBUTOR BOUNDS — residency bound of the BATCH_DISTRIBUTION
    // per-run hand-off queue (audit H3): the queue capacity is a hard
    // ceiling; the offer timeout is pure behavior (<= 0 blocks the
    // producer until a worker frees space — still queue-bounded)
    public final int EXECUTION_MODULE_BATCH_QUEUE_CAPACITY;          // batch-distributor queue bound, default 1024
    public final long EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS;       // batch offer block-with-timeout bound, <=0 = block until space frees, default 30000

    // ABANDONED-RUN AUDIT BOUND (b-05) — residency bound of the
    // force-finalized-run registry: >0 = cap with oldest-by-
    // abandonedAtNanos FIFO eviction (O(cap) min-scan on overflow put
    // only), 0 = registry disabled (no records retained — late outcomes
    // still surface as lookup-miss WARNINGs), -1 = unlimited. -1 is an
    // operator-accepted unbounded-residency escape hatch: the registry
    // then grows O(distinct abandoned runs) with no cap
    public final int EXECUTION_MODULE_ABANDONED_RUNS_MAX;            // abandoned-run audit registry bound, default 1024, -1 = unlimited, 0 = disabled

    // BEHAVIOR TOGGLES
    public final boolean EXECUTION_MODULE_CANCELLATION_ENABLED;        // global kill-switch for local cancel, default true
    public final long EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS; // opt-in abandon deadline for unresponsive cancels, 0 = disabled, default 0
    public final long EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS;     // IS_APP_ACTIVE watchdog poll, default 250
    public final boolean EXECUTION_MODULE_METRICS_ENABLED;             // metrics registry on/off, default true
    public final long EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS;        // throttled metrics file line, default 60000 (0=off)
    public final boolean EXECUTION_MODULE_PERMIT_WAIT_ENABLED;         // bounded permit wait, default false = unbounded (F18)
    public final long EXECUTION_MODULE_PERMIT_WAIT_MILLIS;             // permit wait bound in ms, default 30000, meaningful only when enabled

    public final boolean ARE_SET;

    public ExecutionModule() {
        this.EXECUTION_MODULE_ENABLED = true;
        this.EXECUTION_MODULE_MAX_CONCURRENCY = Runtime.getRuntime().availableProcessors();
        this.EXECUTION_MODULE_MAX_WORKLOADS = 8;
        this.EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD = 4;
        this.EXECUTION_MODULE_MAX_CYCLES = -1;
        this.EXECUTION_MODULE_QUEUE_CAPACITY = 1024;
        this.EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS = 500L;
        this.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS = 5000;
        this.EXECUTION_MODULE_FAILURE_POLICY = ExecutionFailurePolicy.FAIL_FAST.ordinal();
        this.EXECUTION_MODULE_BATCH_QUEUE_CAPACITY = 1024;
        this.EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS = 30000L;
        this.EXECUTION_MODULE_ABANDONED_RUNS_MAX = 1024;

        this.EXECUTION_MODULE_CANCELLATION_ENABLED = true;
        this.EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS = 0;
        this.EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS = 250;
        this.EXECUTION_MODULE_METRICS_ENABLED = true;
        this.EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS = 60000;
        this.EXECUTION_MODULE_PERMIT_WAIT_ENABLED = false;
        this.EXECUTION_MODULE_PERMIT_WAIT_MILLIS = 30000L;

        this.ARE_SET = false;
    }

    public ExecutionModule(
        boolean EXECUTION_MODULE_ENABLED,
        int EXECUTION_MODULE_MAX_CONCURRENCY,
        int EXECUTION_MODULE_MAX_WORKLOADS,
        int EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD,
        long EXECUTION_MODULE_MAX_CYCLES,
        int EXECUTION_MODULE_QUEUE_CAPACITY,
        long EXECUTION_MODULE_SHUTDOWN_DRAIN_MS,
        int EXECUTION_MODULE_FAILURE_POLICY,

        boolean EXECUTION_MODULE_CANCELLATION_ENABLED,
        long EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS,
        boolean EXECUTION_MODULE_METRICS_ENABLED,
        long EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS
    ) {
        this(
            EXECUTION_MODULE_ENABLED,
            EXECUTION_MODULE_MAX_CONCURRENCY,
            EXECUTION_MODULE_MAX_WORKLOADS,
            EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD,
            EXECUTION_MODULE_MAX_CYCLES,
            EXECUTION_MODULE_QUEUE_CAPACITY,
            EXECUTION_MODULE_SHUTDOWN_DRAIN_MS,
            EXECUTION_MODULE_FAILURE_POLICY,

            EXECUTION_MODULE_CANCELLATION_ENABLED,
            0L,
            EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS,
            EXECUTION_MODULE_METRICS_ENABLED,
            EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS
        );
    }

    public ExecutionModule(
        boolean EXECUTION_MODULE_ENABLED,
        int EXECUTION_MODULE_MAX_CONCURRENCY,
        int EXECUTION_MODULE_MAX_WORKLOADS,
        int EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD,
        long EXECUTION_MODULE_MAX_CYCLES,
        int EXECUTION_MODULE_QUEUE_CAPACITY,
        long EXECUTION_MODULE_SHUTDOWN_DRAIN_MS,
        int EXECUTION_MODULE_FAILURE_POLICY,

        boolean EXECUTION_MODULE_CANCELLATION_ENABLED,
        long EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS,
        long EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS,
        boolean EXECUTION_MODULE_METRICS_ENABLED,
        long EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS
    ) {
        this(
            EXECUTION_MODULE_ENABLED,
            EXECUTION_MODULE_MAX_CONCURRENCY,
            EXECUTION_MODULE_MAX_WORKLOADS,
            EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD,
            EXECUTION_MODULE_MAX_CYCLES,
            EXECUTION_MODULE_QUEUE_CAPACITY,
            EXECUTION_MODULE_SHUTDOWN_DRAIN_MS,
            EXECUTION_MODULE_FAILURE_POLICY,

            EXECUTION_MODULE_CANCELLATION_ENABLED,
            EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS,
            EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS,
            EXECUTION_MODULE_METRICS_ENABLED,
            EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS,
            false,
            30000L
        );
    }

    public ExecutionModule(
        boolean EXECUTION_MODULE_ENABLED,
        int EXECUTION_MODULE_MAX_CONCURRENCY,
        int EXECUTION_MODULE_MAX_WORKLOADS,
        int EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD,
        long EXECUTION_MODULE_MAX_CYCLES,
        int EXECUTION_MODULE_QUEUE_CAPACITY,
        long EXECUTION_MODULE_SHUTDOWN_DRAIN_MS,
        int EXECUTION_MODULE_FAILURE_POLICY,

        boolean EXECUTION_MODULE_CANCELLATION_ENABLED,
        long EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS,
        long EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS,
        boolean EXECUTION_MODULE_METRICS_ENABLED,
        long EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS,
        boolean EXECUTION_MODULE_PERMIT_WAIT_ENABLED,
        long EXECUTION_MODULE_PERMIT_WAIT_MILLIS
    ) {
        this(
            EXECUTION_MODULE_ENABLED,
            EXECUTION_MODULE_MAX_CONCURRENCY,
            EXECUTION_MODULE_MAX_WORKLOADS,
            EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD,
            EXECUTION_MODULE_MAX_CYCLES,
            EXECUTION_MODULE_QUEUE_CAPACITY,
            EXECUTION_MODULE_SHUTDOWN_DRAIN_MS,
            EXECUTION_MODULE_FAILURE_POLICY,

            EXECUTION_MODULE_CANCELLATION_ENABLED,
            EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS,
            EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS,
            EXECUTION_MODULE_METRICS_ENABLED,
            EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS,
            EXECUTION_MODULE_PERMIT_WAIT_ENABLED,
            EXECUTION_MODULE_PERMIT_WAIT_MILLIS,
            1024,
            30000L,
            1024,
            500L
        );
    }

    // restored 17-arg ctor — the exact pre-b-05/s6 longest signature
    // (ends at EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS); delegates to
    // the current fullest ctor with the defaults for the two fields
    // appended since (ABANDONED_RUNS_MAX=1024, PRIORITY_AGING_STEP=500 ms)
    public ExecutionModule(
        boolean EXECUTION_MODULE_ENABLED,
        int EXECUTION_MODULE_MAX_CONCURRENCY,
        int EXECUTION_MODULE_MAX_WORKLOADS,
        int EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD,
        long EXECUTION_MODULE_MAX_CYCLES,
        int EXECUTION_MODULE_QUEUE_CAPACITY,
        long EXECUTION_MODULE_SHUTDOWN_DRAIN_MS,
        int EXECUTION_MODULE_FAILURE_POLICY,

        boolean EXECUTION_MODULE_CANCELLATION_ENABLED,
        long EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS,
        long EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS,
        boolean EXECUTION_MODULE_METRICS_ENABLED,
        long EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS,
        boolean EXECUTION_MODULE_PERMIT_WAIT_ENABLED,
        long EXECUTION_MODULE_PERMIT_WAIT_MILLIS,
        int EXECUTION_MODULE_BATCH_QUEUE_CAPACITY,
        long EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS
    ) {
        this(
            EXECUTION_MODULE_ENABLED,
            EXECUTION_MODULE_MAX_CONCURRENCY,
            EXECUTION_MODULE_MAX_WORKLOADS,
            EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD,
            EXECUTION_MODULE_MAX_CYCLES,
            EXECUTION_MODULE_QUEUE_CAPACITY,
            EXECUTION_MODULE_SHUTDOWN_DRAIN_MS,
            EXECUTION_MODULE_FAILURE_POLICY,

            EXECUTION_MODULE_CANCELLATION_ENABLED,
            EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS,
            EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS,
            EXECUTION_MODULE_METRICS_ENABLED,
            EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS,
            EXECUTION_MODULE_PERMIT_WAIT_ENABLED,
            EXECUTION_MODULE_PERMIT_WAIT_MILLIS,
            EXECUTION_MODULE_BATCH_QUEUE_CAPACITY,
            EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS,
            1024,
            500L
        );
    }

    // fullest ctor — the two batch-distributor bounds were appended
    // last so every pre-existing signature keeps compiling unchanged
    // (BC); the b-05 abandoned-runs bound was appended after them, and
    // the s6 priority-aging step after that (same append-last BC rule —
    // this 19-arg signature is preserved and delegates with the 500 ms
    // default)
    public ExecutionModule(
        boolean EXECUTION_MODULE_ENABLED,
        int EXECUTION_MODULE_MAX_CONCURRENCY,
        int EXECUTION_MODULE_MAX_WORKLOADS,
        int EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD,
        long EXECUTION_MODULE_MAX_CYCLES,
        int EXECUTION_MODULE_QUEUE_CAPACITY,
        long EXECUTION_MODULE_SHUTDOWN_DRAIN_MS,
        int EXECUTION_MODULE_FAILURE_POLICY,

        boolean EXECUTION_MODULE_CANCELLATION_ENABLED,
        long EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS,
        long EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS,
        boolean EXECUTION_MODULE_METRICS_ENABLED,
        long EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS,
        boolean EXECUTION_MODULE_PERMIT_WAIT_ENABLED,
        long EXECUTION_MODULE_PERMIT_WAIT_MILLIS,
        int EXECUTION_MODULE_BATCH_QUEUE_CAPACITY,
        long EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS,
        int EXECUTION_MODULE_ABANDONED_RUNS_MAX
    ) {
        this(
            EXECUTION_MODULE_ENABLED,
            EXECUTION_MODULE_MAX_CONCURRENCY,
            EXECUTION_MODULE_MAX_WORKLOADS,
            EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD,
            EXECUTION_MODULE_MAX_CYCLES,
            EXECUTION_MODULE_QUEUE_CAPACITY,
            EXECUTION_MODULE_SHUTDOWN_DRAIN_MS,
            EXECUTION_MODULE_FAILURE_POLICY,

            EXECUTION_MODULE_CANCELLATION_ENABLED,
            EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS,
            EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS,
            EXECUTION_MODULE_METRICS_ENABLED,
            EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS,
            EXECUTION_MODULE_PERMIT_WAIT_ENABLED,
            EXECUTION_MODULE_PERMIT_WAIT_MILLIS,
            EXECUTION_MODULE_BATCH_QUEUE_CAPACITY,
            EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS,
            EXECUTION_MODULE_ABANDONED_RUNS_MAX,
            500L
        );
    }

    // new fullest ctor — s6 appended EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS
    // last so every pre-existing signature keeps compiling unchanged (BC)
    public ExecutionModule(
        boolean EXECUTION_MODULE_ENABLED,
        int EXECUTION_MODULE_MAX_CONCURRENCY,
        int EXECUTION_MODULE_MAX_WORKLOADS,
        int EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD,
        long EXECUTION_MODULE_MAX_CYCLES,
        int EXECUTION_MODULE_QUEUE_CAPACITY,
        long EXECUTION_MODULE_SHUTDOWN_DRAIN_MS,
        int EXECUTION_MODULE_FAILURE_POLICY,

        boolean EXECUTION_MODULE_CANCELLATION_ENABLED,
        long EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS,
        long EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS,
        boolean EXECUTION_MODULE_METRICS_ENABLED,
        long EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS,
        boolean EXECUTION_MODULE_PERMIT_WAIT_ENABLED,
        long EXECUTION_MODULE_PERMIT_WAIT_MILLIS,
        int EXECUTION_MODULE_BATCH_QUEUE_CAPACITY,
        long EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS,
        int EXECUTION_MODULE_ABANDONED_RUNS_MAX,
        long EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS
    ) {
        this.EXECUTION_MODULE_ENABLED = EXECUTION_MODULE_ENABLED;
        this.EXECUTION_MODULE_MAX_CONCURRENCY = EXECUTION_MODULE_MAX_CONCURRENCY;
        this.EXECUTION_MODULE_MAX_WORKLOADS = EXECUTION_MODULE_MAX_WORKLOADS;
        this.EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD = EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD;
        this.EXECUTION_MODULE_MAX_CYCLES = EXECUTION_MODULE_MAX_CYCLES;
        this.EXECUTION_MODULE_QUEUE_CAPACITY = EXECUTION_MODULE_QUEUE_CAPACITY;
        this.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS = EXECUTION_MODULE_SHUTDOWN_DRAIN_MS;
        this.EXECUTION_MODULE_FAILURE_POLICY = EXECUTION_MODULE_FAILURE_POLICY;

        this.EXECUTION_MODULE_CANCELLATION_ENABLED = EXECUTION_MODULE_CANCELLATION_ENABLED;
        this.EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS = EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS;
        this.EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS = EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS;
        this.EXECUTION_MODULE_METRICS_ENABLED = EXECUTION_MODULE_METRICS_ENABLED;
        this.EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS = EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS;
        this.EXECUTION_MODULE_PERMIT_WAIT_ENABLED = EXECUTION_MODULE_PERMIT_WAIT_ENABLED;
        this.EXECUTION_MODULE_PERMIT_WAIT_MILLIS = EXECUTION_MODULE_PERMIT_WAIT_MILLIS;
        this.EXECUTION_MODULE_BATCH_QUEUE_CAPACITY = EXECUTION_MODULE_BATCH_QUEUE_CAPACITY;
        this.EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS = EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS;
        this.EXECUTION_MODULE_ABANDONED_RUNS_MAX = EXECUTION_MODULE_ABANDONED_RUNS_MAX;
        this.EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS = EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS;

        this.ARE_SET = true;
    }
}
