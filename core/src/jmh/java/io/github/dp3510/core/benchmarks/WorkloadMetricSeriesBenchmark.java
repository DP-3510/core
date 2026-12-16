package io.github.dp3510.core.benchmarks;
// java
// mvn
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
// own
import io.github.dp3510.core.modules.perf.WorkloadMetricSeries;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// mat-11 (D26): hot path "metrics recording" — the quiet-path record*
// calls the perf engine issues per task/batch on a live
// WorkloadMetricSeries (SERIES_LOCK-guarded counter/timer/lifecycle
// updates, successWithoutOutput results so routine records never reach
// the sinks).
@State(Scope.Benchmark)
public class WorkloadMetricSeriesBenchmark {

    private static final String SCOPE_KEY = "jmh-workload/jmh-task";
    private static final String METRIC_NAME = "jmh.counter";

    private final WorkloadMetricSeries series = new WorkloadMetricSeries(SCOPE_KEY, null);

    @Benchmark
    public ProcessingResult<Boolean> recordNamedCounter() {
        return this.series.recordNamedCounter(METRIC_NAME, 1L);
    }

    @Benchmark
    public ProcessingResult<Boolean> recordNamedTimer() {
        return this.series.recordNamedTimer(METRIC_NAME, 1_000L);
    }

    @Benchmark
    public ProcessingResult<Boolean> recordLifecycleEvent() {
        return this.series.recordLifecycle("jmh-phase", "jmh-outcome");
    }
}
