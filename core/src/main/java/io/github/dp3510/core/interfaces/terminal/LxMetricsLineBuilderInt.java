package io.github.dp3510.core.interfaces.terminal;
// java
// mvn
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.performance.PerformanceMetrics;

/**
 * Metrics line builder contract: renders one terminal footer line from a
 * {@link PerformanceMetrics} snapshot, width-constrained to the terminal.
 *
 * <p>Implemented by {@code PerformanceLineBuilderModule}.
 *
 * @since 2.0.0-beta
 */
public interface LxMetricsLineBuilderInt {

    /**
     * Builds the footer line for the given metrics snapshot.
     *
     * @param metrics the performance metrics snapshot
     * @param terminalWidth the available terminal width in columns
     * @return the built {@link TerminalFooterLine}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<TerminalFooterLine> build(
        PerformanceMetrics metrics,
        int terminalWidth
    );
}
