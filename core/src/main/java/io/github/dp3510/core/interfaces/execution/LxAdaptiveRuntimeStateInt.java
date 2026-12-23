package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own

/**
 * Read-only view of the currently APPLIED adaptive directives (s1 of
 * plan/adaptive-policy-targets). Implemented by
 * {@code AdaptiveDirectiveApplierModule} (execution plane); consumed by
 * the worker pool, the scheduler/manager and the memory manager through
 * quiet ModuleManager lookups — never through the applier concrete
 * class, never through {@code AdaptiveDirective} objects.
 *
 * <p>Every getter is allocation-free and returns within a single
 * volatile/atomic read; an absent module or an absent/expired directive
 * yields the "unconstrained" sentinel, never {@code null}, never throws.
 * Values are point-in-time snapshots of the LAST accepted directive per
 * target; expiry is evaluated at read time against
 * {@code System.nanoTime()}. There is exactly one writer
 * ({@code AdaptiveDirectiveApplierModule}) so readers need no locking.
 *
 * <p>Sentinel semantics (pinned):
 * <ul>
 *   <li>{@link #getConcurrencyCeiling()} {@code <= 0} -> no directive
 *       constraint</li>
 *   <li>{@link #getWorkerPriorityLevel()} {@code <= 0} -> default lane
 *       (NORM)</li>
 *   <li>{@link #getSchedulingDelayMillis()} {@code <= 0} -> no added
 *       delay</li>
 *   <li>{@link #getMemoryThresholdHeapPercent()} {@code <= 0} ->
 *       threshold disarmed</li>
 *   <li>{@link #getBatchSizeItems()} {@code <= 0} -> no directive
 *       constraint</li>
 * </ul>
 *
 * <p>Sole-consumer invariant (pinned): at most ONE consumer may be
 * registered on {@code LxAdaptivePolicyInt} — this module. The engine's
 * {@code registerDirectiveConsumer} is an unconditional volatile set;
 * a foreign consumer overwriting the registration on the SAME policy
 * instance is unrecoverable by design —
 * {@code ensureConsumerRegistered} detects only policy-INSTANCE changes
 * (module rebuild), not same-instance overwrite. Embedders must not
 * register a competing consumer.
 *
 * @since 2.0.0
 */
public interface LxAdaptiveRuntimeStateInt {

    /**
     * Effective adaptive concurrency ceiling in worker/permit units;
     * {@code <=0} = unconstrained. Consumers still min() it against
     * their own static ceilings — it can only tighten the composed
     * ceiling.
     *
     * @return the applied ceiling, or {@code <=0} when unconstrained
     */
    public int getConcurrencyCeiling();

    /**
     * Applied worker scheduling-priority level, 1..10 (Thread priority
     * scale); {@code <=0} = unspecified (consumers use the default
     * lane).
     *
     * @return the applied priority level, or {@code <=0}
     */
    public int getWorkerPriorityLevel();

    /**
     * Applied per-task scheduling delay in milliseconds; {@code <=0} =
     * none.
     *
     * @return the applied delay in milliseconds, or {@code <=0}
     */
    public int getSchedulingDelayMillis();

    /**
     * Applied admission memory threshold as heap-used percent 1..100;
     * {@code <=0} = disarmed.
     *
     * @return the applied heap-used percent threshold, or {@code <=0}
     */
    public int getMemoryThresholdHeapPercent();

    /**
     * Applied batch-size hint in items; {@code <=0} = no directive
     * constraint. CONSUMED since adaptive-policy-targets s10:
     * {@code ExecutionProfileResolverModule} reads it once per profile
     * resolution (quiet, fail-safe) and min-clamps the resolved
     * {@code ExecutionProfile.batchSize} — {@code configured == 0}
     * (unbounded) takes the directive, {@code configured > 0} takes
     * {@code min(configured, directive)} so a directive can tighten but
     * never raise the configured bound. Applies to subsequently resolved
     * profiles only; already-issued profiles are immutable.
     *
     * @return the applied batch-size hint in items, or {@code <=0}
     */
    public int getBatchSizeItems();

    /**
     * Monotonic count of accepted directive applications — diagnostics
     * and tests only; may wrap, never blocks.
     *
     * @return the applied-directive version counter
     */
    public long getAppliedDirectiveVersion();
}
