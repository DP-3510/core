package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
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
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;

public class LoadNetworkSecretsCommandTest {

    private final LxEnvironmentInt originalEnvironment = ModuleManager.getEnvironment();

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
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ ld-ntw-sec") instanceof LoadNetworkSecretsCommand);
        assertNull(terminal.fetchCommand("$ load-ntw-secrets"));
    }

    @Test
    public void testProcessingInvokesSecretLoadingAndPrintsMarker() {
        // empty environment keeps both loaders on their deterministic skip paths
        ModuleManager.setEnvironment(EnvironmentModule.of(new HashMap<String, String>()));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new LoadNetworkSecretsCommand().processing();
            }
        });

        assertTrue(output.contains("=== Network secret loading was invoked ==="));
    }
}
