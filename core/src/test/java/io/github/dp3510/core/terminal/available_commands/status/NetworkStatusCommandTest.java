package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;

public class NetworkStatusCommandTest {

    private final NetworkModule originalNetworkModule = ModuleManager.getNetworkModule();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setNetworkModule(this.originalNetworkModule);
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
    public void testCommandContractDeclaresNonInteractiveDocs() {
        NetworkStatusCommand command = new NetworkStatusCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("outputs network modules.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testNetworkStatsCommandsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertNull(terminal.fetchCommand("$ network-stats"));
        assertTrue(terminal.fetchCommand("$ ntw-stats") instanceof NetworkStatusCommand);
    }

    @Test
    public void testProcessingPrintsMissingRowWhenModulesAreNotBuilt() {
        ModuleManager.setNetworkModule(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new NetworkStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Network modules"));
        assertTrue(output.contains("NETWORK_MODULE"));
    }

    @Test
    public void testProcessingPrintsLoadedModulesSection() {
        ModuleManager.setNetworkModule(new NetworkModule(
            8080,
            true,
            "ssl-context",
            "TLSv1.3",
            true,
            "key-store-path",
            "PKCS12",
            "trust-store-path",
            "PKCS12",
            "key-alias"
        ));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new NetworkStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Network modules"));
        assertTrue(output.contains("MAIN_MODULE_APP_PORT"));
        assertTrue(output.contains("SSL_ENABLED"));
        assertTrue(output.contains("KEY_STORE_PATH"));
        assertTrue(output.contains("TRUST_STORE_PATH"));
        assertTrue(output.contains("Module integration"));
    }
}
