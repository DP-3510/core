package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import tools.jackson.databind.ObjectMapper;

public class RebuildToolsCommandTest {

    private final ObjectMapper originalObjectMapper = ModuleManager.getObjectMapper();
    private final Scanner originalScanner = ModuleManager.getScanner();
    private final LxProgressControllerInt originalTerminalProgressController = ModuleManager.getTerminalProgressController();
    private final HttpClient originalCustomHttpClient = ModuleManager.getCustomHttpClient();
    private final HttpClient originalDefaultHttpClient = ModuleManager.getDefaultHttpClient();
    private final HttpClient originalTrustEveryOneHttpClient = ModuleManager.getTrustEveryOneHttpClient();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setObjectMapper(this.originalObjectMapper);
        ModuleManager.setScanner(this.originalScanner);
        if (this.originalTerminalProgressController != null)
            ModuleManager.setTerminalProgressController(this.originalTerminalProgressController);
        else
            TestSupport.uninstallFixedRootModule(LxProgressControllerInt.class, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY);
        ModuleManager.setCustomHttpClient(this.originalCustomHttpClient);
        ModuleManager.setDefaultHttpClient(this.originalDefaultHttpClient);
        ModuleManager.setTrustEveryOneHttpClient(this.originalTrustEveryOneHttpClient);
    }

    // SUPPORT
    private String runWithCapturedOutput(
        Runnable commandRun
    ) {
        PrintStream realOut = System.out;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            commandRun.run();
        }
        finally {
            System.setOut(realOut);
        }

        return outputCapture.toString(StandardCharsets.UTF_8);
    }

    // TESTS
    @Test
    public void testRebuildToolsCommandIsRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ rb-tools") instanceof RebuildToolsCommand);
    }

    @Test
    public void testProcessingPrintsCoreToolsRebuildSection() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new RebuildToolsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Core tools rebuild"));
        assertTrue(output.contains("CORE_TOOLS"));
    }

    @Test
    public void testCommandContractDeclaresNonInteractiveDocs() {
        RebuildToolsCommand command = new RebuildToolsCommand();

        assertFalse(command.fetchInteractiveInput());

        TerminalCommandDocs docs = command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Modules & secrets management", docs.fetchGroup());
        assertEquals("rebuilds tools used by core and the application.", docs.fetchShortDescription());
        assertTrue(docs.fetchArgs().isEmpty());
    }
}
