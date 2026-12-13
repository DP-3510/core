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
import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;

public class ClientsStatusCommandTest {

    private final ClientsConfigurations originalClientsConfigurations = ModuleManager.getClientsConfigurations();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setClientsConfigurations(this.originalClientsConfigurations);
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
    public void testClientsStatsCommandsAreRegistered() {
        Terminal terminal = new Terminal();

        assertTrue(terminal.fetchCommand("$ clients-stats") instanceof ClientsStatusCommand);
        assertTrue(terminal.fetchCommand("$ clnts-stats") instanceof ClientsStatusCommand);
        assertTrue(terminal.fetchCommand("$ clnt-stats") instanceof ClientsStatusCommand);
    }

    @Test
    public void testProcessingPrintsMissingRowWhenConfigurationsAreNotBuilt() {
        ModuleManager.setClientsConfigurations(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ClientsStatusCommand().processing();
            }
        });

        assertTrue(output.contains("=== Clients configurations"));
        assertTrue(output.contains("CLIENTS_CONFIGURATIONS"));
    }

    @Test
    public void testProcessingPrintsLoadedConfigurationsSection() {
        ModuleManager.setClientsConfigurations(new ClientsConfigurations(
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
                new ClientsStatusCommand().processing();
            }
        });

        assertTrue(output.contains("=== Clients configurations"));
        assertTrue(output.contains("Module integration"));
        assertTrue(output.contains("Custom HTTP client"));
        assertTrue(output.contains("Default HTTP client"));
        assertTrue(output.contains("Trust every one HTTP client"));
        assertTrue(output.contains("HTTP_REQUESTS_TIME_OUT_MS"));
    }
}
