package io.github.dp3510.core.interfaces;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressDisplayController;

public interface LxTerminalProgressRendererResolverInt {

    public ProcessingResult<LxTerminalProgressRendererInt> processing();

    // displayController-aware overload; implementations that do not support
    // nested sessions keep compiling by inheriting this delegation
    public default ProcessingResult<LxTerminalProgressRendererInt> processing(
        TerminalProgressDisplayController displayController
    ) {
        return processing();
    }
}
