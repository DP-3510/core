package io.github.dp3510.core.interfaces.terminal;
// java
// mvn
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Metrics row provider contract: supplies one terminal footer line of
 * live metrics for the stats display, width-constrained to the terminal.
 *
 * <p>Implemented by live display modules such as
 * {@code PerformanceMonitorModule} (via
 * {@link io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt}).
 *
 * @since 2.0.0-beta
 */
public interface LxMetricsRowProviderInt {

    /**
     * Produces the current metrics row.
     *
     * @param terminalWidth the available terminal width in columns
     * @return the current {@link TerminalFooterLine}; an error
     *         {@link ProcessingResult} when no row is available
     */
    public ProcessingResult<TerminalFooterLine> fetchMetricsRow(
        int terminalWidth
    );
}
