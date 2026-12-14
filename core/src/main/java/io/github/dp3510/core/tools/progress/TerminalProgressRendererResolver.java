package io.github.dp3510.core.tools.progress;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererResolverInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;
import io.github.dp3510.core.terminal.tools.ConsoleController;
import io.github.dp3510.core.terminal.tools.TerminalWidthProbe;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalProgressRendererResolver implements LxTerminalProgressRendererResolverInt {

    // VARIABLES
    private long nextSessionId;

    // CONSTRUCTORS
    public TerminalProgressRendererResolver() {
        this.nextSessionId = 0;
    }

    // IMPL
    @Override
    public ProcessingResult<LxTerminalProgressRendererInt> processing() {
        try {
            Terminal terminal = ModuleManager.fetchTerminal();
            ConsoleController consoleController = terminal == null ? null : terminal.fetchConsoleController();

            // the enhanced console can outlive the terminal input loop, so ownership is
            // decided by the actual installed console streams, not by terminalEnabled
            if (consoleController != null && consoleController.fetchConsoleStreamsInstalled()) {
                int consoleWidth = consoleController.fetchTerminalWidth();

                if (consoleWidth >= TerminalProgressLineBuilder.MIN_TERMINAL_WIDTH)
                    return ProcessingResult.success(LogStatus.INFO, "Interactive terminal progress renderer was resolved.", new InteractiveTerminalProgressRenderer(consoleController));

                return ProcessingResult.success(LogStatus.INFO, "Simple terminal progress renderer was resolved for a narrow terminal.", new SimpleTerminalProgressRenderer(consoleWidth));
            }

            if (terminal != null && terminal.fetchTerminalEnabled())
                return ProcessingResult.success(LogStatus.INFO, "Simple terminal progress renderer was resolved for simple terminal mode.", new SimpleTerminalProgressRenderer(TerminalProgressLineBuilder.DEFAULT_TERMINAL_WIDTH));

            boolean consoleAttached = System.console() != null;
            int terminalWidth = TerminalProgressLineBuilder.DEFAULT_TERMINAL_WIDTH;

            if (consoleAttached) {
                TerminalWidthProbe terminalWidthProbe = new TerminalWidthProbe();
                ProcessingResult<Integer> terminalWidthResult = terminalWidthProbe.processing();

                if (terminalWidthResult.getSuccess() && terminalWidthResult.getData() != null && terminalWidthResult.getData() > 0)
                    terminalWidth = terminalWidthResult.getData();
            }

            if (consoleAttached && terminalWidth < TerminalProgressLineBuilder.MIN_TERMINAL_WIDTH)
                return ProcessingResult.success(LogStatus.INFO, "Simple terminal progress renderer was resolved for a narrow pre-terminal console.", new SimpleTerminalProgressRenderer(terminalWidth));

            return ProcessingResult.success(LogStatus.INFO, "Pre-terminal progress renderer was resolved.", new PreTerminalProgressRenderer(System.out, consoleAttached, terminalWidth));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving terminal progress renderer.", e);
        }
    }

    // IMPL
    // every call resolves one per-session facade of the shared display
    // controller; the display owns the single real backend renderer, so all
    // sessions of one controller multiplex into one composite footer block
    @Override
    public ProcessingResult<LxTerminalProgressRendererInt> processing(
        TerminalProgressDisplayController displayController
    ) {
        try {
            if (displayController == null)
                return processing();

            // session starts can race on different threads, so the id
            // allocation is synchronized to keep display session ids unique
            String sessionId;
            synchronized (this) {
                this.nextSessionId++;
                sessionId = "terminal-progress-session-" + this.nextSessionId;
            }

            NestedTerminalProgressSessionRenderer sessionRenderer = new NestedTerminalProgressSessionRenderer(displayController, sessionId);

            return ProcessingResult.success(LogStatus.INFO, "Nested terminal progress session renderer was resolved.", sessionRenderer);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving nested terminal progress session renderer.", e);
        }
    }
}
