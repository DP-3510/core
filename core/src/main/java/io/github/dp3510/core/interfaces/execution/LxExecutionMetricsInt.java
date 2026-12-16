package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Consumer-facing metrics handle injected through the execution contexts;
 * consumers record their own counters/timers against named metrics — the
 * engine aggregates them into the per-workload/task metrics registry.
 * Metric writes are quiet-path operations and must never flood logs.
 *
 * @since 2.0.0-beta
 */
public interface LxExecutionMetricsInt {

    /**
     * @param metricName the name of the counter metric
     * @param delta the increment; may be negative for decrementing
     *        counters
     * @return {@code true} when the sample was recorded; an error
     *         {@link ProcessingResult} on invalid arguments
     */
    public ProcessingResult<Boolean> incrementCounter(
        String metricName,
        long delta
    );

    /**
     * @param metricName the name of the timer metric
     * @param durationNanos one duration sample in nanoseconds
     * @return {@code true} when the sample was recorded; an error
     *         {@link ProcessingResult} on invalid arguments
     */
    public ProcessingResult<Boolean> recordDurationNanos(
        String metricName,
        long durationNanos
    );

    /**
     * @param metricName the name of the gauge metric
     * @param value the current gauge value
     * @return {@code true} when the value was recorded; an error
     *         {@link ProcessingResult} on invalid arguments
     */
    public ProcessingResult<Boolean> setGauge(
        String metricName,
        long value
    );
}
