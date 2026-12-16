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
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.InteractiveTerminalProgressRendererModule;
import io.github.dp3510.core.tools.progress.PreTerminalProgressRendererModule;
import io.github.dp3510.core.tools.progress.SimpleTerminalProgressRendererModule;
import io.github.dp3510.core.tools.progress.TerminalProgressRendererResolverModule;

public class TerminalProgressRendererResolverLifecycleTest {

    private final TerminalModule originalTerminal = ModuleManager.fetchTerminal();

    @AfterEach
    public void restoreTerminalModule() {
        if (this.originalTerminal != null)
            ModuleManager.setTerminal(this.originalTerminal);
        else
            TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);
    }

    // SUPPORT
    private ConsoleControllerModule installedConsoleController(
        int terminalWidth
    ) {
        return new ConsoleControllerModule(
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
        TerminalModule terminal = new TerminalModule(true);
        terminal.setConsoleController(installedConsoleController(80));
        ModuleManager.setTerminal(terminal);

        ProcessingResult<LxTerminalProgressRendererInt> resolverResult = new TerminalProgressRendererResolverModule().processing();

        assertTrue(resolverResult.getSuccess());
        assertTrue(resolverResult.getData() instanceof InteractiveTerminalProgressRendererModule);
        assertTrue(resolverResult.getData().isLive());
    }

    @Test
    public void testNarrowInstalledConsoleResolvesSimpleRenderer() {
        TerminalModule terminal = new TerminalModule(true);
        terminal.setConsoleController(installedConsoleController(10));
        ModuleManager.setTerminal(terminal);

        ProcessingResult<LxTerminalProgressRendererInt> resolverResult = new TerminalProgressRendererResolverModule().processing();

        assertTrue(resolverResult.getSuccess());
        assertTrue(resolverResult.getData() instanceof SimpleTerminalProgressRendererModule);
        assertFalse(resolverResult.getData().isLive());
    }

    @Test
    public void testTerminalModuleReplacementDropsInteractiveResolution() {
        TerminalModule terminalWithConsole = new TerminalModule(true);
        terminalWithConsole.setConsoleController(installedConsoleController(80));
        ModuleManager.setTerminal(terminalWithConsole);

        ProcessingResult<LxTerminalProgressRendererInt> firstResolution = new TerminalProgressRendererResolverModule().processing();
        assertTrue(firstResolution.getData() instanceof InteractiveTerminalProgressRendererModule);

        // replacing the terminal module removes the installed console, so the
        // resolver must not keep resolving the interactive renderer
        ModuleManager.setTerminal(new TerminalModule(true));

        ProcessingResult<LxTerminalProgressRendererInt> secondResolution = new TerminalProgressRendererResolverModule().processing();
        assertTrue(secondResolution.getSuccess());
        assertTrue(secondResolution.getData() instanceof PreTerminalProgressRendererModule);
        assertFalse(secondResolution.getData().isLive());
    }
}
