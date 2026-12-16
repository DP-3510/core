package io.github.dp3510.core.interfaces.terminal;
// java
// mvn
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Block-capable renderer contract used by the composite display
 * controller; per-session facades keep the single-line
 * {@link LxTerminalProgressRendererInt} surface while the display pushes
 * whole footer blocks through this contract.
 *
 * @since 2.0.0-beta
 */
public interface LxTerminalProgressBlockRendererInt extends LxTerminalProgressRendererInt {

    /**
     * Renders a whole footer block (multi-line) as the live footer.
     *
     * @param footerBlock the {@link TerminalFooterBlock} to render
     * @return {@code true} when rendered; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> renderFooterBlock(
        TerminalFooterBlock footerBlock
    );

    /**
     * Erases the live footer frame without ending the renderer session so
     * a composite display can hide the footer while sessions without
     * frames remain.
     *
     * @return {@code true} when cleared; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> clearFooterBlock();
}
