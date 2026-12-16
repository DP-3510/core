package io.github.dp3510.core.execution.models;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.execution.LxCycleTerminationConditionInt;
import io.github.dp3510.core.interfaces.execution.LxDataSourceInt;

/**
 * Core-defaults level of the hierarchical configuration resolution
 * (task &gt; workload &gt; core defaults &gt; global constraints —
 * section 04 §4.4): a compiled-in default for EVERY resolvable key so
 * resolution never fails on absence.
 *
 * <p>Per-key trailing comments document the clamp direction against the
 * global {@code ExecutionModule} constraints: {@code "min"}/
 * {@code "max"} = the resolved value is clamped by that global key,
 * {@code "override"} = the global value wins unconditionally,
 * {@code "none"} = no global key constrains the value,
 * {@code "validate"} = the value is checked, never clamped.
 * Object-valued keys without a meaningful scalar default resolve to
 * {@code null}. Consumed by the configuration resolver (EXE-05); this
 * table is data only — no logic.
 *
 * @since 2.0.0-beta
 */
public final class ExecutionDefaults {

    // BATCH — LxBatchConfigurationInt aspect
    // clamp: none — no ExecutionModule key bounds batch generation
    public static final int DEFAULT_BATCH_SIZE = 0;                  // 0 = unbounded/adaptive per contract
    public static final int DEFAULT_MAX_BATCHES_PER_CYCLE = 0;       // 0 = no per-cycle cap
    public static final BatchDistributionMode DEFAULT_BATCH_DISTRIBUTION_MODE = BatchDistributionMode.DYNAMIC; // work-conserving default (§4.6)
    public static final boolean DEFAULT_DYNAMIC_REBALANCE_ENABLED = true;

    // CONCURRENCY — LxConcurrencyConfigurationInt aspect
    // clamp: min(resolved, EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD), then the composed §4.4 step-7 formula
    public static final int DEFAULT_MAX_PARALLEL_TASKS = 1;           // conservative sequential default; parallelism is opt-in
    // clamp: bounded by the composed concurrency ceiling (§4.4 step-7 formula) at enforcement time
    public static final int DEFAULT_MAX_PARALLEL_SUBTASKS = 1;        // sequential subtasks default (§4.2)
    public static final int DEFAULT_PREFERRED_WORKER_COUNT = 0;      // 0 = no preference; hint only, never authoritative, no clamp

    // DATA — LxDataConfigurationInt aspect
    // clamp: validate — strategy/source correctness is checked, values are not clamped
    public static final DataStrategyType DEFAULT_DATA_STRATEGY = DataStrategyType.SHARED_READ_ONLY; // cheapest safe default; consumers override per isolation need
    public static final String DEFAULT_DATA_SOURCE_ID = null;        // no default source id — strategies requiring one fail validation
    public static final LxDataSourceInt DEFAULT_DATA_SOURCE = null;  // no default source instance — resolved source comes from task/workload config
    public static final boolean DEFAULT_RELOAD_PER_TASK = false;
    public static final boolean DEFAULT_RELOAD_PER_CYCLE = false;
    public static final boolean DEFAULT_DATA_REUSED_ACROSS_TASKS = true;

    // CYCLE — LxCycleConfigurationInt aspect
    // clamp: min(resolved, EXECUTION_MODULE_MAX_CYCLES) when the global cap is >= 0
    public static final long DEFAULT_MAX_CYCLES = 1;                  // single pass unless the consumer opts into looping; -1 = unbounded when configured
    public static final long DEFAULT_CYCLE_INTERVAL_MILLIS = 0;      // no delay between cycles; clamp: none (>= 0 validated)
    public static final long DEFAULT_MAX_DURATION_MILLIS = 0;        // 0 = unlimited per contract; clamp: none
    public static final LxCycleTerminationConditionInt DEFAULT_TERMINATION_CONDITION = null;

    // RESOURCE — LxResourceConfigurationInt aspect
    // advisory to the perf module only; core enforces no per-key ceiling here
    public static final int DEFAULT_MAX_HEAP_PERCENT = 80;           // advisory heap target percent
    public static final long DEFAULT_MAX_DIRECT_MEMORY_MB = 0;       // 0 = no explicit direct-memory budget
    public static final double DEFAULT_CPU_SHARE = 0.0;              // 0 = no preference; 0..1 advisory hint
    public static final boolean DEFAULT_GC_PRESSURE_ADAPTIVE = false; // default-disabled, matching the perf dangerous-features gate

    // CANCELLATION — LxCancellationConfigurationInt aspect
    public static final long DEFAULT_CHECKPOINT_INTERVAL_MILLIS = 0; // 0 = engine-mandated checkpoint locations only; clamp: none (>= 0 validated)
    // clamp: override — EXECUTION_MODULE_CANCELLATION_ENABLED=false wins unconditionally (global safety)
    public static final boolean DEFAULT_CANCELLATION_ENABLED = true;
    // clamp: min(resolved, EXECUTION_MODULE_SHUTDOWN_DRAIN_MS)
    public static final long DEFAULT_SHUTDOWN_TIMEOUT_MILLIS = 5000; // per-workload drain budget, aligned with the §6.3 global default

    // CONSTRUCTORS
    private ExecutionDefaults(

    ) {
    }
}
