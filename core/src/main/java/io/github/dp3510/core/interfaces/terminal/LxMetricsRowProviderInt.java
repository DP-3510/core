package io.github.dp3510.core.interfaces.terminal;
// java
// mvn
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxMetricsRowProviderInt {

    public ProcessingResult<TerminalFooterLine> fetchMetricsRow(
        int terminalWidth
    );
}
