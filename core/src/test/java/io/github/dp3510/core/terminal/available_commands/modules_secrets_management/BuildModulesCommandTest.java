package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicInteger;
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
import io.github.dp3510.core.core.ModuleRebuildRegistry;
import io.github.dp3510.core.interfaces.modules.LxModuleRebuildInt;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;

public class BuildModulesCommandTest {

    private final LxVariablesInt originalVariables = ModuleManager.getVariables();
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
        ModuleManager.setVariables(this.originalVariables);
        ModuleManager.setMainModule(this.originalMainModule);
        ModuleManager.setDebuggingModule(this.originalDebuggingModule);
        ModuleManager.setFileLoggingModule(this.originalFileLoggingModule);
        ModuleManager.setPerformanceModule(this.originalPerformanceModule);
        ModuleManager.setVaultModule(this.originalVaultModule);
        ModuleManager.setNetworkModule(this.originalNetworkModule);
        ModuleManager.setClientsModule(this.originalClientsModule);
        ModuleManager.setFileLoggingControllerModule(this.originalFileLoggingControllerModule);

        if (ModuleManager.existAdditionalModules(ModuleRebuildRegistry.ADDITIONAL_MODULE_KEY))
            ModuleManager.removeAdditionalModule(ModuleRebuildRegistry.ADDITIONAL_MODULE_KEY);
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
        // empty variables keeps the module builders on their
        // deterministic defaults path
        ModuleManager.setVariables(VariablesModule.of(new HashMap<String, String>()));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // section title carries the command layer style since s09
        assertTrue(output.contains("=== " + LayerOutput.applyStyle(
            LayerOutput.resolveCommand(new BuildModulesCommand()),
            "Modules rebuild")));
        assertTrue(output.contains("MODULES"));
    }

    @Test
    public void testSectionTitleCarriesCommandLayerStyle() {
        // s09: the "Modules rebuild" section title goes through the
        // layer overload — the command lives in io.github.dp3510.core.*
        // so the expected layer is "core"; applyStyle computes the
        // effective SGR so the assertion stays honest under any
        // TERMINAL_OUTPUT_* config
        ModuleManager.setVariables(VariablesModule.of(new HashMap<String, String>()));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        String commandLayer =
            LayerOutput.resolveCommand(new BuildModulesCommand());
        assertEquals("core", commandLayer);
        assertTrue(output.contains(
            LayerOutput.applyStyle(commandLayer, "Modules rebuild")));
    }

    @Test
    public void testCommandContractDeclaresNonInteractiveDocs() {
        BuildModulesCommand command = new BuildModulesCommand();

        assertFalse(command.fetchInteractiveInput());

        TerminalCommandDocs docs = command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Modules", docs.fetchGroup());
        assertEquals("rebuilds modules and registered reloaders from variables.", docs.fetchShortDescription());
        assertTrue(docs.fetchArgs().isEmpty());
    }

    // ==================== registered module rebuilders ====================

    private static LxModuleRebuildInt countingBuilder(
        AtomicInteger counter
    ) {
        return () -> {
            counter.incrementAndGet();
            return io.github.dp3510.core.tools.debugging.ProcessingResult
                .successWithoutOutput(
                    io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus.INFO,
                    "reloaded.", true);
        };
    }

    private ModuleRebuildRegistry latchRegistry(
        LxModuleRebuildInt... builders
    ) {
        ModuleRebuildRegistry registry = new ModuleRebuildRegistry();
        String[] keys = { "gpu-sdk", "ui-component-lab", "other-app" };

        for (int i = 0; i < builders.length; i++)
            assertTrue(registry.register(keys[i], builders[i]).getSuccess());

        assertTrue(ModuleManager.addAdditionalModule(
            ModuleRebuildRegistry.ADDITIONAL_MODULE_KEY, registry));

        return registry;
    }

    @Test
    public void testRegisteredRebuildersRunAfterCoreRebuild() {
        ModuleManager.setVariables(VariablesModule.of(new HashMap<String, String>()));

        AtomicInteger first = new AtomicInteger();
        AtomicInteger second = new AtomicInteger();
        latchRegistry(countingBuilder(first), countingBuilder(second));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertEquals(1, first.get());
        assertEquals(1, second.get());
        assertTrue(output.contains("MODULE_REBUILD_GPU_SDK"));
        assertTrue(output.contains("MODULE_REBUILD_UI_COMPONENT_LAB"));
        assertTrue(output.contains("MODULE_REBUILD_BUILDERS"));
    }

    @Test
    public void testFailingRebuilderDoesNotVetoTheOthers() {
        ModuleManager.setVariables(VariablesModule.of(new HashMap<String, String>()));

        AtomicInteger survivor = new AtomicInteger();
        latchRegistry(
            () -> { throw new RuntimeException("boom"); },
            countingBuilder(survivor));

        io.github.dp3510.core.tools.debugging.ProcessingResult<Boolean> result =
            new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        // the surviving builder still ran; the aggregate reports the
        // failure honestly for the && chain gate
        assertEquals(1, survivor.get());
        assertNotNull(result);
        assertFalse(result.getSuccess());
    }

    @Test
    public void testAbsentRegistryKeepsCoreOnlyBehavior() {
        ModuleManager.setVariables(VariablesModule.of(new HashMap<String, String>()));

        // no keyed module latched — resolve() is null and the command
        // takes the pre-registry core-only path without a rebuild row
        assertNull(ModuleManager.getAdditionalModules(
            ModuleRebuildRegistry.ADDITIONAL_MODULE_KEY));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== " + LayerOutput.applyStyle(
            LayerOutput.resolveCommand(new BuildModulesCommand()),
            "Modules rebuild")));
        assertFalse(output.contains("MODULE_REBUILD_"));
    }
}
