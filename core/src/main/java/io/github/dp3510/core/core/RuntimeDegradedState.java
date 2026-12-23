package io.github.dp3510.core.core;
// java
// mvn
// own

/**
 * Degraded-state model of the core runtime (lifecycle-hardening c-01,
 * plan/lifecycle-hardening): replaces the single one-way
 * {@code OUT_OF_MEMORY_DETECTED} boolean with an explicit,
 * allocation-free state machine {@code NORMAL -> PRESSURE -> EMERGENCY}
 * plus graded recovery {@code EMERGENCY -> PRESSURE -> NORMAL}.
 *
 * <p>The enum is deliberately tiny: every method is a pure ordinal
 * comparison so shed guards can call {@link #isDegraded()} /
 * {@link #worseThan(RuntimeDegradedState)} on hot paths under real heap
 * exhaustion without allocating (T-0002 spirit). State transitions
 * themselves live in {@code RuntimeDegradedModeControllerModule}; this
 * type only defines the ordering.
 *
 * @since 2.0.0
 */
public enum RuntimeDegradedState {

    /**
     * Healthy runtime: no memory pressure observed, no shed guards
     * active. This is also the post-recovery resting state.
     */
    NORMAL,

    /**
     * Memory pressure observed (heap probe above the pressure
     * threshold, or a manual {@code reportMemoryPressure} call): shed
     * guards are active — {@code ModuleManager.isOutOfMemoryDetected()}
     * returns {@code true} for every state except {@link #NORMAL} —
     * but the runtime has not yet survived an actual
     * {@link OutOfMemoryError}.
     */
    PRESSURE,

    /**
     * An {@link OutOfMemoryError} was caught and reported (or the
     * degraded-mode latch was set manually): maximum shedding, sticky
     * for the session once the core lifecycle reaches a terminal
     * shutdown state.
     */
    EMERGENCY;

    /**
     * @return {@code true} when the runtime is shedding work — every
     *         state except {@link #NORMAL}; allocation-free ordinal
     *         comparison, safe on hot paths
     */
    public boolean isDegraded() {
        return this != NORMAL;
    }

    /**
     * Severity rank used for monotonic-upward transition checks:
     * {@code NORMAL < PRESSURE < EMERGENCY}. Allocation-free.
     *
     * @return the rank of this state; higher means more degraded
     */
    public int rank() {
        return this.ordinal();
    }

    /**
     * @param other the state to compare against
     * @return {@code true} when this state is strictly more degraded
     *         than {@code other}; allocation-free ordinal comparison.
     *         A {@code null} argument is treated as {@link #NORMAL}
     *         (the least degraded state) so {@code x.worseThan(null)}
     *         is {@code x != NORMAL}
     */
    public boolean worseThan(
        RuntimeDegradedState other
    ) {
        return rank() > (other == null ? NORMAL.rank() : other.rank());
    }
}
