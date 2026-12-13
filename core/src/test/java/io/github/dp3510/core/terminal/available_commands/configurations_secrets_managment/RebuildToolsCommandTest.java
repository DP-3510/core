package io.github.dp3510.core.terminal.available_commands.configurations_secrets_managment;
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
import io.github.dp3510.core.interfaces.LxTerminalProgressControllerInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;
import tools.jackson.databind.ObjectMapper;

public class RebuildToolsCommandTest {

    private final ObjectMapper originalObjectMapper = ModuleManager.getObjectMapper();
    private final Scanner originalScanner = ModuleManager.getScanner();
    private final LxTerminalProgressControllerInt originalTerminalProgressController = ModuleManager.getTerminalProgressController();
    private final HttpClient originalCustomHttpClient = ModuleManager.getCustomHttpClient();
    private final HttpClient originalDefaultHttpClient = ModuleManager.getDefaultHttpClient();
    private final HttpClient originalTrustEveryOneHttpClient = ModuleManager.getTrustEveryOneHttpClient();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setObjectMapper(this.originalObjectMapper);
        ModuleManager.setScanner(this.originalScanner);
        ModuleManager.setTerminalProgressController(this.originalTerminalProgressController);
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
        Terminal terminal = new Terminal();

        assertTrue(terminal.fetchCommand("$ rebuild-tools") instanceof RebuildToolsCommand);
    }

    @Test
    public void testProcessingPrintsCoreToolsRebuildSection() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new RebuildToolsCommand().processing();
            }
        });

        assertTrue(output.contains("=== Core tools rebuild"));
        assertTrue(output.contains("CORE_TOOLS"));
    }
}
