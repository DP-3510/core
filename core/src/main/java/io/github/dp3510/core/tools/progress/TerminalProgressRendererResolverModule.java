package io.github.dp3510.core.tools.progress;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererResolverInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.terminal.tools.TerminalWidthProbeModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalProgressRendererResolverModule implements LxTerminalProgressRendererResolverInt {

    // VARIABLES
    private long nextSessionId;

    // CONSTRUCTORS
    public TerminalProgressRendererResolverModule() {
        this.nextSessionId = 0;
    }

    // IMPL
    @Override
    public ProcessingResult<LxTerminalProgressRendererInt> processing() {
        try {
            TerminalModule terminal = ModuleManager.fetchTerminal();
            ConsoleControllerModule consoleController = terminal == null ? null : terminal.fetchConsoleController();

            // the enhanced console can outlive the terminal input loop, so ownership is
            // decided by the actual installed console streams, not by terminalEnabled
            if (consoleController != null && consoleController.fetchConsoleStreamsInstalled()) {
                int consoleWidth = consoleController.fetchTerminalWidth();

                if (consoleWidth >= TerminalProgressLineBuilderModule.resolveMinTerminalWidth())
                    return ProcessingResult.success(LogStatus.INFO, "Interactive terminal progress renderer was resolved.", new InteractiveTerminalProgressRendererModule(consoleController));

                return ProcessingResult.success(LogStatus.INFO, "Simple terminal progress renderer was resolved for a narrow terminal.", new SimpleTerminalProgressRendererModule(consoleWidth));
            }

            if (terminal != null && terminal.fetchTerminalEnabled())
                return ProcessingResult.success(LogStatus.INFO, "Simple terminal progress renderer was resolved for simple terminal mode.", new SimpleTerminalProgressRendererModule(TerminalProgressLineBuilderModule.resolveDefaultTerminalWidth()));

            boolean consoleAttached = System.console() != null;
            int terminalWidth = TerminalProgressLineBuilderModule.resolveDefaultTerminalWidth();

            if (consoleAttached) {
                TerminalWidthProbeModule terminalWidthProbe = new TerminalWidthProbeModule();
                ProcessingResult<Integer> terminalWidthResult = terminalWidthProbe.processing();

                if (terminalWidthResult.getSuccess() && terminalWidthResult.getData() != null && terminalWidthResult.getData() > 0)
                    terminalWidth = terminalWidthResult.getData();
            }

            if (consoleAttached && terminalWidth < TerminalProgressLineBuilderModule.resolveMinTerminalWidth())
                return ProcessingResult.success(LogStatus.INFO, "Simple terminal progress renderer was resolved for a narrow pre-terminal console.", new SimpleTerminalProgressRendererModule(terminalWidth));

            return ProcessingResult.success(LogStatus.INFO, "Pre-terminal progress renderer was resolved.", new PreTerminalProgressRendererModule(System.out, consoleAttached, terminalWidth));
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
        TerminalProgressDisplayControllerModule displayController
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

            NestedTerminalProgressSessionRendererModule sessionRenderer = new NestedTerminalProgressSessionRendererModule(displayController, sessionId);

            return ProcessingResult.success(LogStatus.INFO, "Nested terminal progress session renderer was resolved.", sessionRenderer);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving nested terminal progress session renderer.", e);
        }
    }
}
