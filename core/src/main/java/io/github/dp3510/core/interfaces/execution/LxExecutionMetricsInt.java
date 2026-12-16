package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// consumer-facing metrics handle injected through the execution contexts;
// consumers record their own counters/timers against named metrics —
// the engine aggregates them into the per-workload/task metrics registry.
// Metric writes are quiet-path operations and must never flood logs.
public interface LxExecutionMetricsInt {

    // delta may be negative for decrementing counters
    public ProcessingResult<Boolean> incrementCounter(
        String metricName,
        long delta
    );

    // records one duration sample in nanoseconds for the named timer metric
    public ProcessingResult<Boolean> recordDurationNanos(
        String metricName,
        long durationNanos
    );

    // sets the current value of a gauge metric
    public ProcessingResult<Boolean> setGauge(
        String metricName,
        long value
    );
}
