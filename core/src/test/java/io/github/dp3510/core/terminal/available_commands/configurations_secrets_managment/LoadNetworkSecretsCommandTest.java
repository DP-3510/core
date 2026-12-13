package io.github.dp3510.core.terminal.available_commands.configurations_secrets_managment;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;
import io.github.dp3510.core.tools.Environment;

public class LoadNetworkSecretsCommandTest {

    private final Environment originalEnvironment = ModuleManager.getEnvironment();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setEnvironment(this.originalEnvironment);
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
    public void testLoadNetworkSecretsCommandsAreRegistered() {
        Terminal terminal = new Terminal();

        assertTrue(terminal.fetchCommand("$ load-network-secrets") instanceof LoadNetworkSecretsCommand);
        assertTrue(terminal.fetchCommand("$ load-ntw-secrets") instanceof LoadNetworkSecretsCommand);
    }

    @Test
    public void testProcessingInvokesSecretLoadingAndPrintsMarker() {
        // empty environment keeps both loaders on their deterministic skip paths
        ModuleManager.setEnvironment(Environment.of(new HashMap<String, String>()));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new LoadNetworkSecretsCommand().processing();
            }
        });

        assertTrue(output.contains("=== Network secret loading was invoked ==="));
    }
}
