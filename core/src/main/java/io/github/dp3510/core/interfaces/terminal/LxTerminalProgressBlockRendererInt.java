package io.github.dp3510.core.interfaces.terminal;
// java
// mvn
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// block-capable renderer contract used by the composite display controller;
// per-session facades keep the single-line LxTerminalProgressRendererInt
// surface while the display pushes whole footer blocks through this contract
public interface LxTerminalProgressBlockRendererInt extends LxTerminalProgressRendererInt {

    public ProcessingResult<Boolean> renderFooterBlock(
        TerminalFooterBlock footerBlock
    );

    // erases the live footer frame without ending the renderer session so a
    // composite display can hide the footer while sessions without frames remain
    public ProcessingResult<Boolean> clearFooterBlock();
}
