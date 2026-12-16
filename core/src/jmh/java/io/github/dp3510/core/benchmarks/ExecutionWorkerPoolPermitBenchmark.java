package io.github.dp3510.core.benchmarks;
// java
// mvn
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.infra.Blackhole;
// own
import io.github.dp3510.core.execution.ExecutionWorkerPoolModule;
import io.github.dp3510.core.execution.spi.ExecutionPermitInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// mat-11 (D26): hot path "permit acquisition" — the synchronized
// permitGate check-and-grant every submitted execution task passes
// through before its runnable runs. Each iteration acquires one unit and
// releases it so the semaphore stays balanced across the whole run; the
// release path is included because production always pairs the two.
@State(Scope.Benchmark)
public class ExecutionWorkerPoolPermitBenchmark {

    private ExecutionWorkerPoolModule pool;

    @Setup
    public void setup() {
        this.pool = new ExecutionWorkerPoolModule("jmh-pool", new ExecutionModule());
    }

    @TearDown
    public void tearDown() {
        this.pool.shutdown(1000L);
    }

    @Benchmark
    public void acquireAndReleasePermit(
        Blackhole blackhole
    ) {
        ProcessingResult<ExecutionPermitInt> permitResult = this.pool.acquirePermit("jmh-owner", 1);
        blackhole.consume(permitResult);

        if (permitResult.getSuccess())
            blackhole.consume(this.pool.releasePermit(permitResult.getData()));
    }
}
