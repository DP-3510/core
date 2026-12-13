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
import io.github.dp3510.core.configs.NetworkConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;

public class NetworkStatusCommandTest {

    private final NetworkConfigurations originalNetworkConfigurations = ModuleManager.getNetworkConfigurations();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setNetworkConfigurations(this.originalNetworkConfigurations);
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
    public void testNetworkStatsCommandsAreRegistered() {
        Terminal terminal = new Terminal();

        assertTrue(terminal.fetchCommand("$ network-stats") instanceof NetworkStatusCommand);
        assertTrue(terminal.fetchCommand("$ ntw-stats") instanceof NetworkStatusCommand);
    }

    @Test
    public void testProcessingPrintsMissingRowWhenConfigurationsAreNotBuilt() {
        ModuleManager.setNetworkConfigurations(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new NetworkStatusCommand().processing();
            }
        });

        assertTrue(output.contains("=== Network configurations"));
        assertTrue(output.contains("NETWORK_CONFIGURATIONS"));
    }

    @Test
    public void testProcessingPrintsLoadedConfigurationsSection() {
        ModuleManager.setNetworkConfigurations(new NetworkConfigurations(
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
                new NetworkStatusCommand().processing();
            }
        });

        assertTrue(output.contains("=== Network configurations"));
        assertTrue(output.contains("APP_PORT"));
        assertTrue(output.contains("SSL_ENABLED"));
        assertTrue(output.contains("KEY_STORE_PATH"));
        assertTrue(output.contains("TRUST_STORE_PATH"));
        assertTrue(output.contains("Module integration"));
    }
}
