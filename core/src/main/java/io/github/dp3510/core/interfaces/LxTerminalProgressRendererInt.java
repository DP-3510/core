package io.github.dp3510.core.interfaces;
// java
// mvn
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxTerminalProgressRendererInt {

    public ProcessingResult<Boolean> render(
        TerminalFooterLine footerLine
    );

    public ProcessingResult<Boolean> commitFinal(
        TerminalFooterLine footerLine
    );

    public ProcessingResult<Boolean> renderCaption(
        TerminalFooterLine captionLine
    );

    public ProcessingResult<Boolean> clearCaption();

    public boolean isLive();

    public int fetchTerminalWidth();

    public String fetchRendererName();
}
