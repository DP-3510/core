package io.github.dp3510.core.terminal;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.tools.ConsoleController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.InteractiveTerminalProgressRenderer;
import io.github.dp3510.core.tools.progress.PreTerminalProgressRenderer;
import io.github.dp3510.core.tools.progress.SimpleTerminalProgressRenderer;
import io.github.dp3510.core.tools.progress.TerminalProgressRendererResolver;

public class TerminalProgressRendererResolverLifecycleTest {

    private final Terminal originalTerminal = ModuleManager.fetchTerminal();

    @AfterEach
    public void restoreTerminalModule() {
        ModuleManager.setTerminal(this.originalTerminal);
    }

    // SUPPORT
    private ConsoleController installedConsoleController(
        int terminalWidth
    ) {
        return new ConsoleController(
            new PrintStream(new ByteArrayOutputStream()),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0])
        ) {
            @Override
            public boolean fetchConsoleStreamsInstalled() {
                return true;
            }

            @Override
            public int fetchTerminalWidth() {
                return terminalWidth;
            }
        };
    }

    // TESTS
    @Test
    public void testStoppedTerminalWithInstalledConsoleResolvesInteractiveRenderer() {
        // the terminal input loop was never started, but the enhanced console
        // streams are installed, so the interactive footer renderer must be used
        Terminal terminal = new Terminal(true);
        terminal.setConsoleController(installedConsoleController(80));
        ModuleManager.setTerminal(terminal);

        ProcessingResult<LxTerminalProgressRendererInt> resolverResult = new TerminalProgressRendererResolver().processing();

        assertTrue(resolverResult.getSuccess());
        assertTrue(resolverResult.getData() instanceof InteractiveTerminalProgressRenderer);
        assertTrue(resolverResult.getData().isLive());
    }

    @Test
    public void testNarrowInstalledConsoleResolvesSimpleRenderer() {
        Terminal terminal = new Terminal(true);
        terminal.setConsoleController(installedConsoleController(10));
        ModuleManager.setTerminal(terminal);

        ProcessingResult<LxTerminalProgressRendererInt> resolverResult = new TerminalProgressRendererResolver().processing();

        assertTrue(resolverResult.getSuccess());
        assertTrue(resolverResult.getData() instanceof SimpleTerminalProgressRenderer);
        assertFalse(resolverResult.getData().isLive());
    }

    @Test
    public void testTerminalModuleReplacementDropsInteractiveResolution() {
        Terminal terminalWithConsole = new Terminal(true);
        terminalWithConsole.setConsoleController(installedConsoleController(80));
        ModuleManager.setTerminal(terminalWithConsole);

        ProcessingResult<LxTerminalProgressRendererInt> firstResolution = new TerminalProgressRendererResolver().processing();
        assertTrue(firstResolution.getData() instanceof InteractiveTerminalProgressRenderer);

        // replacing the terminal module removes the installed console, so the
        // resolver must not keep resolving the interactive renderer
        ModuleManager.setTerminal(new Terminal(true));

        ProcessingResult<LxTerminalProgressRendererInt> secondResolution = new TerminalProgressRendererResolver().processing();
        assertTrue(secondResolution.getSuccess());
        assertTrue(secondResolution.getData() instanceof PreTerminalProgressRenderer);
        assertFalse(secondResolution.getData().isLive());
    }
}
