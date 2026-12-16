package io.github.dp3510.core.benchmarks;
// java
// mvn
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.infra.Blackhole;
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressLineBuilderModule;
import io.github.dp3510.core.tools.progress.TerminalProgressMode;
import io.github.dp3510.core.tools.progress.TerminalProgressState;
import io.github.dp3510.core.tools.progress.TerminalProgressStatus;

// mat-11 (D26): hot path "progress render" — one footer line build per
// progress update (bar fill math, ETA field, ANSI/plain text assembly,
// padding). The state fixture is a valid RUNNING PERCENT session so the
// validator passes and the full build path is measured.
@State(Scope.Benchmark)
public class TerminalProgressLineBuilderBenchmark {

    private static final int TERMINAL_WIDTH = 80;

    private TerminalProgressLineBuilderModule lineBuilder;
    private TerminalProgressState state;

    public TerminalProgressLineBuilderBenchmark(

    ) {
        this.lineBuilder = new TerminalProgressLineBuilderModule();
        this.state = new TerminalProgressState(
            "jmh-progress",
            "JMH Benchmark",
            TerminalProgressMode.PERCENT,
            42,
            0L,
            0L,
            0L,
            TerminalProgressStatus.RUNNING,
            false,
            7L,
            System.nanoTime(),
            "benchmark description",
            0.0,
            0L,
            System.nanoTime()
        );
    }

    @Benchmark
    public void buildProgressLine(
        Blackhole blackhole
    ) {
        ProcessingResult<TerminalFooterLine> lineResult = this.lineBuilder.processing(this.state, TERMINAL_WIDTH, true);
        blackhole.consume(lineResult);
    }
}
