package io.github.dp3510.core.benchmarks;
// java
// mvn
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// mat-11 (D26): hot path "log print" — ProcessingResult construction is
// the universal logging mechanism: every operational method builds one,
// and the constructor runs the output-toggle checks plus the lazy log
// line format. Measured here are the two dominant call shapes:
// the common emitting factory (console/file emission stays suppressed
// under default toggles) and the quiet bulk-processor variant, plus the
// getLog() formatting pass (timestamp + colored prefix + message).
@State(Scope.Benchmark)
public class ProcessingResultLogBenchmark {

    private static final String BENCHMARK_MESSAGE = "JMH benchmark log line.";
    private static final String BENCHMARK_PAYLOAD = "benchmark-payload";

    @Benchmark
    public ProcessingResult<String> constructEmittingResult() {
        return ProcessingResult.success(LogStatus.INFO, BENCHMARK_MESSAGE, BENCHMARK_PAYLOAD);
    }

    @Benchmark
    public ProcessingResult<String> constructQuietResult() {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, BENCHMARK_MESSAGE, BENCHMARK_PAYLOAD);
    }

    @Benchmark
    public String formatLogLine() {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, BENCHMARK_MESSAGE, BENCHMARK_PAYLOAD).getLog();
    }
}
