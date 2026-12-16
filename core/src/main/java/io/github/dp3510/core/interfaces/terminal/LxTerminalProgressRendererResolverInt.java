package io.github.dp3510.core.interfaces.terminal;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressDisplayControllerModule;

/**
 * Terminal progress renderer resolver contract: picks the
 * {@link LxTerminalProgressRendererInt} implementation appropriate for
 * the current terminal/display environment.
 *
 * <p>Implemented by {@code TerminalProgressRendererResolverModule}.
 *
 * @since 1.5.0
 */
public interface LxTerminalProgressRendererResolverInt {

    /**
     * Resolves the renderer without display-controller context.
     *
     * @return the resolved {@link LxTerminalProgressRendererInt}; an error
     *         {@link ProcessingResult} when no renderer is available
     */
    public ProcessingResult<LxTerminalProgressRendererInt> processing();

    /**
     * Display-controller-aware overload; implementations that do not
     * support nested sessions keep compiling by inheriting this
     * delegation to {@link #processing()}.
     *
     * @param displayController the display controller requesting the
     *        renderer
     * @return the resolved {@link LxTerminalProgressRendererInt}; an error
     *         {@link ProcessingResult} when no renderer is available
     */
    public default ProcessingResult<LxTerminalProgressRendererInt> processing(
        TerminalProgressDisplayControllerModule displayController
    ) {
        return processing();
    }
}
