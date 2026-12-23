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
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;

public class VaultStatusCommandTest {

    private final VaultModule originalVaultModule = ModuleManager.getVaultModule();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setVaultModule(this.originalVaultModule);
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
        VaultStatusCommand command = new VaultStatusCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("outputs vault modules.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testVaultStatsCommandsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertNull(terminal.fetchCommand("$ vault-stats"));
        assertTrue(terminal.fetchCommand("$ vlt-stats") instanceof VaultStatusCommand);
    }

    @Test
    public void testProcessingPrintsMissingRowWhenModulesAreNotBuilt() {
        ModuleManager.setVaultModule(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VaultStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Vault modules"));
        assertTrue(output.contains("VAULT_MODULE"));
    }

    @Test
    public void testProcessingPrintsLoadedModulesSection() {
        ModuleManager.setVaultModule(new VaultModule(
            true,
            "https",
            "vault-host",
            8200
        ));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VaultStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Vault modules"));
        assertTrue(output.contains("VAULT_USE"));
        assertTrue(output.contains("VAULT_HOST"));
        assertTrue(output.contains("VAULT_ADDR"));
        assertTrue(output.contains("Module integration"));
    }
}
