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
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;

public class ClientsStatusCommandTest {

    private final ClientsModule originalClientsModule = ModuleManager.getClientsModule();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setClientsModule(this.originalClientsModule);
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
        ClientsStatusCommand command = new ClientsStatusCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("outputs clients modules.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testClientsStatsCommandsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ cli-stats") instanceof ClientsStatusCommand);
        assertNull(terminal.fetchCommand("$ clients-stats"));
        assertNull(terminal.fetchCommand("$ clnts-stats"));
        assertNull(terminal.fetchCommand("$ clnt-stats"));
    }

    @Test
    public void testProcessingPrintsMissingRowWhenModulesAreNotBuilt() {
        ModuleManager.setClientsModule(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ClientsStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Clients modules"));
        assertTrue(output.contains("CLIENTS_MODULE"));
    }

    @Test
    public void testProcessingPrintsLoadedModulesSection() {
        ModuleManager.setClientsModule(new ClientsModule(
            1000L,
            "TLSv1.3",
            true,
            2000L,
            "TLSv1.2",
            true,
            3000L,
            "TLSv1.3",
            true,
            5000L
        ));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ClientsStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Clients modules"));
        assertTrue(output.contains("Module integration"));
        assertTrue(output.contains("Custom HTTP client"));
        assertTrue(output.contains("Default HTTP client"));
        assertTrue(output.contains("Trust every one HTTP client"));
        assertTrue(output.contains("HTTP_REQUESTS_TIME_OUT_MS"));
        assertTrue(output.contains("OkHttp transport"));
        assertTrue(output.contains("HTTP_CLIENT_PROTOCOLS"));
        assertTrue(output.contains("HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS"));
        assertTrue(output.contains("HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS"));
        assertTrue(output.contains("HTTP_CLIENT_MAX_REQUESTS"));
        assertTrue(output.contains("HTTP_CLIENT_MAX_REQUESTS_PER_HOST"));
        assertTrue(output.contains("HTTP_CLIENT_ASYNC_POOL_SIZE"));
        assertTrue(output.contains("HTTP_CLIENT_READ_TIMEOUT_MS"));
        assertTrue(output.contains("HTTP_CLIENT_WRITE_TIMEOUT_MS"));
        assertTrue(output.contains("HTTP_CLIENT_CALL_TIMEOUT_MS"));
        assertTrue(output.contains("HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE"));
        assertTrue(output.contains("HTTP_CLIENT_REDIRECT_POLICY"));
        assertTrue(output.contains("HTTP_CLIENT_REQUEST_MAX_BODY_BYTES"));
    }
}
