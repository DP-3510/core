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
import io.github.dp3510.core.configs.VaultConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;

public class VaultStatusCommandTest {

    private final VaultConfigurations originalVaultConfigurations = ModuleManager.getVaultConfigurations();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setVaultConfigurations(this.originalVaultConfigurations);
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
    public void testVaultStatsCommandsAreRegistered() {
        Terminal terminal = new Terminal();

        assertTrue(terminal.fetchCommand("$ vault-stats") instanceof VaultStatusCommand);
        assertTrue(terminal.fetchCommand("$ vlt-stats") instanceof VaultStatusCommand);
    }

    @Test
    public void testProcessingPrintsMissingRowWhenConfigurationsAreNotBuilt() {
        ModuleManager.setVaultConfigurations(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VaultStatusCommand().processing();
            }
        });

        assertTrue(output.contains("=== Vault configurations"));
        assertTrue(output.contains("VAULT_CONFIGURATIONS"));
    }

    @Test
    public void testProcessingPrintsLoadedConfigurationsSection() {
        ModuleManager.setVaultConfigurations(new VaultConfigurations(
            true,
            "https",
            "vault-host",
            8200
        ));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VaultStatusCommand().processing();
            }
        });

        assertTrue(output.contains("=== Vault configurations"));
        assertTrue(output.contains("VAULT_USE"));
        assertTrue(output.contains("VAULT_HOST"));
        assertTrue(output.contains("VAULT_ADDR"));
        assertTrue(output.contains("Module integration"));
    }
}
