package io.github.dp3510.core.interfaces.terminal;
// java
// mvn
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.performance.PerformanceMetrics;

public interface LxMetricsLineBuilderInt {

    public ProcessingResult<TerminalFooterLine> build(
        PerformanceMetrics metrics,
        int terminalWidth
    );
}
