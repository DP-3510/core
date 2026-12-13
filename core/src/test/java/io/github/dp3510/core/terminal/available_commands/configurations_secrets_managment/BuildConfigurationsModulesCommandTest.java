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
import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.configs.MainConfigurations;
import io.github.dp3510.core.configs.NetworkConfigurations;
import io.github.dp3510.core.configs.PerformanceConfigurations;
import io.github.dp3510.core.configs.VaultConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.FileLoggingController;

public class BuildConfigurationsModulesCommandTest {

    private final Environment originalEnvironment = ModuleManager.getEnvironment();
    private final MainConfigurations originalMainConfigurations = ModuleManager.getMainConfigurations();
    private final DebuggingConfigurations originalDebuggingConfigurations = ModuleManager.getDebuggingConfigurations();
    private final FileLoggingConfigurations originalFileLoggingConfigurations = ModuleManager.getFileLoggingConfigurations();
    private final PerformanceConfigurations originalPerformanceConfigurations = ModuleManager.getPerformanceConfigurations();
    private final VaultConfigurations originalVaultConfigurations = ModuleManager.getVaultConfigurations();
    private final NetworkConfigurations originalNetworkConfigurations = ModuleManager.getNetworkConfigurations();
    private final ClientsConfigurations originalClientsConfigurations = ModuleManager.getClientsConfigurations();
    private final FileLoggingController originalFileLoggingController = ModuleManager.getFileLoggingController();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setEnvironment(this.originalEnvironment);
        ModuleManager.setMainConfigurations(this.originalMainConfigurations);
        ModuleManager.setDebuggingConfigurations(this.originalDebuggingConfigurations);
        ModuleManager.setFileLoggingConfigurations(this.originalFileLoggingConfigurations);
        ModuleManager.setPerformanceConfigurations(this.originalPerformanceConfigurations);
        ModuleManager.setVaultConfigurations(this.originalVaultConfigurations);
        ModuleManager.setNetworkConfigurations(this.originalNetworkConfigurations);
        ModuleManager.setClientsConfigurations(this.originalClientsConfigurations);
        ModuleManager.setFileLoggingController(this.originalFileLoggingController);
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
    public void testBuildConfigurationsCommandsAreRegistered() {
        Terminal terminal = new Terminal();

        assertTrue(terminal.fetchCommand("$ rebuild-config") instanceof BuildConfigurationsModulesCommand);
        assertTrue(terminal.fetchCommand("$ rebuild-conf") instanceof BuildConfigurationsModulesCommand);
    }

    @Test
    public void testProcessingPrintsConfigurationModulesRebuildSection() {
        // empty environment keeps the configuration builders on their
        // deterministic defaults path
        ModuleManager.setEnvironment(Environment.of(new HashMap<String, String>()));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new BuildConfigurationsModulesCommand().processing();
            }
        });

        assertTrue(output.contains("=== Configuration modules rebuild"));
        assertTrue(output.contains("CONFIGURATION_MODULES"));
    }
}
