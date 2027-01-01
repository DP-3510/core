package io.github.dp3510.core.terminal.available_commands.main;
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
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class GcCommandTest {

    private ProcessingResult<Boolean> lastResult;

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        // typed addModule is putIfAbsent and typed replaceModule is
        // update-only, so a faithful restore is remove-then-add
        ModuleManager.removeModule(TerminalConfigurationsModule.class);

        if (this.originalTerminalConfigurations != null)
            ModuleManager.addModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);
    }

    // SUPPORT
    private <T> void installModule(
        Class<T> type,
        T module
    ) {
        ModuleManager.removeModule(type);
        ModuleManager.addModule(type, module);
    }

    // the expected decorated header for the section title — the layer
    // overload styles the title through LayerOutput.applyStyle, which
    // stays honest under any TERMINAL_OUTPUT_* config (plain text when
    // styling is disabled)
    private String styledHeader(
        String title
    ) {
        return "=== " + LayerOutput.applyStyle(
            LayerOutput.resolveCommand(new GcCommand()), title);
    }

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
    public void testGcCommandsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ gc") instanceof GcCommand);
        assertNull(terminal.fetchCommand("$ gc-collect"));
    }

    @Test
    public void testProcessingInvokesGcAndPrintsHeapSection() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new GcCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains(styledHeader("Garbage collection")));
        assertTrue(output.contains("HEAP_USED_BEFORE"));
        assertTrue(output.contains("HEAP_USED_AFTER"));
        assertTrue(output.contains("HEAP_FREED"));
        assertTrue(output.contains("GC_COLLECTION_COUNT"));
        // the freed-heap MESSAGE is a ProcessingResult log line — it
        // travels the (async) console log channel, not
        // printCommandOutput, so the honest assertion is on the result
        // payload rather than the captured stream
        assertNotNull(this.lastResult);
        assertTrue(this.lastResult.getMessage().contains("Garbage collection invoked"));
    }

    @Test
    public void testCommandContractDeclaresMainDocs() {
        GcCommand command = new GcCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("invokes the garbage collector and reports freed heap.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Main", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    // TESTS — layer-colored-output s12: the "Garbage collection" section
    // title goes through the layer overload with LayerOutput.resolveCommand
    // ("core" -> cyan under the default style map);
    // TERMINAL_OUTPUT_STYLING_ENABLED=false is the plain fallback
    @Test
    public void testSectionTitleCarriesCoreLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new GcCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the command lives in io.github.dp3510.core.* so the expected
        // layer is "core"
        String commandLayer = LayerOutput.resolveCommand(new GcCommand());
        assertEquals("core", commandLayer);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Garbage collection")), output);
    }

    @Test
    public void testSectionTitlePlainWhenStylingDisabled() {
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new GcCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // plain fallback intact: the title renders without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== Garbage collection"), output);
        assertFalse(output.contains("\u001B[36mGarbage collection"), output);
    }
}
