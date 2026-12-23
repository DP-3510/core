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
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.PerformanceModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;

public class BuildModulesCommandTest {

    private final LxEnvironmentInt originalEnvironment = ModuleManager.getEnvironment();
    private final MainModule originalMainModule = ModuleManager.getMainModule();
    private final DebuggingModule originalDebuggingModule = ModuleManager.getDebuggingModule();
    private final FileLoggingModule originalFileLoggingModule = ModuleManager.getFileLoggingModule();
    private final PerformanceModule originalPerformanceModule = ModuleManager.getPerformanceModule();
    private final VaultModule originalVaultModule = ModuleManager.getVaultModule();
    private final NetworkModule originalNetworkModule = ModuleManager.getNetworkModule();
    private final ClientsModule originalClientsModule = ModuleManager.getClientsModule();
    private final FileLoggingControllerModule originalFileLoggingControllerModule = ModuleManager.getFileLoggingControllerModule();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setEnvironment(this.originalEnvironment);
        ModuleManager.setMainModule(this.originalMainModule);
        ModuleManager.setDebuggingModule(this.originalDebuggingModule);
        ModuleManager.setFileLoggingModule(this.originalFileLoggingModule);
        ModuleManager.setPerformanceModule(this.originalPerformanceModule);
        ModuleManager.setVaultModule(this.originalVaultModule);
        ModuleManager.setNetworkModule(this.originalNetworkModule);
        ModuleManager.setClientsModule(this.originalClientsModule);
        ModuleManager.setFileLoggingControllerModule(this.originalFileLoggingControllerModule);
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
    public void testBuildModulesCommandIsRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ rb-modules") instanceof BuildModulesCommand);
        assertNull(terminal.fetchCommand("$ rebuild-conf"));
    }

    @Test
    public void testProcessingPrintsModulesRebuildSection() {
        // empty environment keeps the module builders on their
        // deterministic defaults path
        ModuleManager.setEnvironment(EnvironmentModule.of(new HashMap<String, String>()));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Modules rebuild"));
        assertTrue(output.contains("MODULES"));
    }

    @Test
    public void testCommandContractDeclaresNonInteractiveDocs() {
        BuildModulesCommand command = new BuildModulesCommand();

        assertFalse(command.fetchInteractiveInput());

        TerminalCommandDocs docs = command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Modules & secrets management", docs.fetchGroup());
        assertEquals("rebuilds core modules from environment.", docs.fetchShortDescription());
        assertTrue(docs.fetchArgs().isEmpty());
    }
}
