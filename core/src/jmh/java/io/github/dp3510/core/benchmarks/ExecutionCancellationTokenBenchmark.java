package io.github.dp3510.core.benchmarks;
// java
// mvn
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
// own
import io.github.dp3510.core.execution.ExecutionCancellationToken;
import io.github.dp3510.core.interfaces.execution.LxCancellationCheckpointInt;

// mat-11 (D26): hot path "checkpoint()" — the per-batch/per-cycle boolean
// check every execution loop calls. Measures the leaf token, a two-level
// parent chain (isCancellationRequested walks ancestors) and a token with
// one registered no-op checkpoint hook (CopyOnWriteArrayList dispatch).
@State(Scope.Benchmark)
public class ExecutionCancellationTokenBenchmark {

    private ExecutionCancellationToken leafToken;
    private ExecutionCancellationToken chainedToken;
    private ExecutionCancellationToken hookedToken;

    public ExecutionCancellationTokenBenchmark(

    ) {
        this.leafToken = new ExecutionCancellationToken("jmh-leaf", null);
        this.chainedToken = new ExecutionCancellationToken(
            "jmh-child",
            new ExecutionCancellationToken("jmh-parent", null)
        );
        this.hookedToken = new ExecutionCancellationToken("jmh-hooked", null);
        this.hookedToken.registerCheckpoint(new LxCancellationCheckpointInt() {
            @Override
            public void onCheckpoint(
                String location
            ) {
            }
        });
    }

    @Benchmark
    public boolean checkpointLeafToken() {
        return this.leafToken.checkpoint("jmh-cycle");
    }

    @Benchmark
    public boolean checkpointChainedToken() {
        return this.chainedToken.checkpoint("jmh-cycle");
    }

    @Benchmark
    public boolean checkpointWithRegisteredHook() {
        return this.hookedToken.checkpoint("jmh-cycle");
    }
}
