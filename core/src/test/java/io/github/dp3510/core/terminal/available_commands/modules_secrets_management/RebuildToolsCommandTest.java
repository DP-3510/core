package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import tools.jackson.databind.ObjectMapper;

public class RebuildToolsCommandTest {

    private final ObjectMapper originalObjectMapper = ModuleManager.getObjectMapper();
    private final Scanner originalScanner = ModuleManager.getScanner();
    private final LxProgressControllerInt originalTerminalProgressController = ModuleManager.getTerminalProgressController();
    private final HttpClient originalCustomHttpClient = ModuleManager.getCustomHttpClient();
    private final HttpClient originalDefaultHttpClient = ModuleManager.getDefaultHttpClient();
    private final HttpClient originalTrustEveryOneHttpClient = ModuleManager.getTrustEveryOneHttpClient();
    private final ClientsModule originalClientsModule = ModuleManager.getClientsModule();
    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setObjectMapper(this.originalObjectMapper);
        ModuleManager.setScanner(this.originalScanner);
        if (this.originalTerminalProgressController != null)
            ModuleManager.setTerminalProgressController(this.originalTerminalProgressController);
        else
            TestSupport.uninstallFixedRootModule(LxProgressControllerInt.class, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY);
        // release test-built clients still in the slots before restoring —
        // the restoring setters discard displaced refs without shutdown
        shutdownIfForeign(ModuleManager.getCustomHttpClient(), this.originalCustomHttpClient);
        shutdownIfForeign(ModuleManager.getDefaultHttpClient(), this.originalDefaultHttpClient);
        shutdownIfForeign(ModuleManager.getTrustEveryOneHttpClient(), this.originalTrustEveryOneHttpClient);
        ModuleManager.setCustomHttpClient(this.originalCustomHttpClient);
        ModuleManager.setDefaultHttpClient(this.originalDefaultHttpClient);
        ModuleManager.setTrustEveryOneHttpClient(this.originalTrustEveryOneHttpClient);
        ModuleManager.setClientsModule(this.originalClientsModule);
        // typed addModule is putIfAbsent and typed replaceModule is
        // update-only, so a faithful restore is remove-then-add
        ModuleManager.removeModule(TerminalConfigurationsModule.class);

        if (this.originalTerminalConfigurations != null)
            ModuleManager.addModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);
    }

    private static void shutdownIfForeign(
        HttpClient current,
        HttpClient original
    ) {
        try {
            if (current != null && current != original)
                current.shutdownNow();
        }
        catch (Throwable ignored) {
        }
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

    private void installConfigurationsModule(
        TerminalConfigurationsModule module
    ) {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class, module);
    }

    // the expected decorated header for the section title — the layer
    // overload styles the title through LayerOutput.applyStyle, which
    // stays honest under any TERMINAL_OUTPUT_* config (plain text when
    // styling is disabled)
    private String styledHeader(
        String title
    ) {
        return "=== " + LayerOutput.applyStyle(
            LayerOutput.resolveCommand(new RebuildToolsCommand()), title);
    }

    // TESTS
    @Test
    public void testRebuildToolsCommandIsRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ rb-tools") instanceof RebuildToolsCommand);
    }

    @Test
    public void testProcessingPrintsCoreToolsRebuildSection() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new RebuildToolsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains(styledHeader("Core tools rebuild")));
        assertTrue(output.contains("CORE_TOOLS"));
    }

    // okhttp-http-clients s6: a second $ rb-tools run rebuilds the HTTP
    // client set through buildHttpClientsWithResult — the displaced
    // clients must be shut down (leak fix) while the slot holds the new
    // instances
    @Test
    public void testSecondRunTerminatesFirstHttpClientSet() {
        ModuleManager.setClientsModule(new ClientsModule(
            5000,
            "TLSv1.3",
            false,

            5000,
            "TLSv1.3",
            true,

            5000,
            "TLSv1.3",
            false,

            30000
        ));
        // clear ambient slots through the non-shutdown setter path so the
        // first run cannot displace another fixture's client
        ModuleManager.setCustomHttpClient(null);
        ModuleManager.setDefaultHttpClient(null);
        ModuleManager.setTrustEveryOneHttpClient(null);

        RebuildToolsCommand command = new RebuildToolsCommand();

        assertTrue(command.processing(TerminalCommandInvocation.EMPTY).getSuccess());
        HttpClient firstDefault = ModuleManager.getDefaultHttpClient();
        assertNotNull(firstDefault);

        assertTrue(command.processing(TerminalCommandInvocation.EMPTY).getSuccess());
        HttpClient secondDefault = ModuleManager.getDefaultHttpClient();
        assertNotNull(secondDefault);
        assertNotSame(firstDefault, secondDefault);

        try {
            assertTrue(firstDefault.awaitTermination(java.time.Duration.ofSeconds(10)),
                "The first rebuild's HTTP client set was not terminated by the second run.");
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Interrupted while awaiting the displaced HTTP client termination.");
        }
    }

    @Test
    public void testCommandContractDeclaresNonInteractiveDocs() {
        RebuildToolsCommand command = new RebuildToolsCommand();

        assertFalse(command.fetchInteractiveInput());

        TerminalCommandDocs docs = command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Modules", docs.fetchGroup());
        assertEquals("rebuilds tools used by core and the application.", docs.fetchShortDescription());
        assertTrue(docs.fetchArgs().isEmpty());
    }

    // TESTS — layer-colored-output s12: the "Core tools rebuild" section
    // title goes through the layer overload with LayerOutput.resolveCommand
    // ("core" -> cyan under the default style map);
    // TERMINAL_OUTPUT_STYLING_ENABLED=false is the plain fallback
    @Test
    public void testSectionTitleCarriesCoreLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installConfigurationsModule(new TerminalConfigurationsModule());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new RebuildToolsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the command lives in io.github.dp3510.core.* so the expected
        // layer is "core"
        String commandLayer = LayerOutput.resolveCommand(new RebuildToolsCommand());
        assertEquals("core", commandLayer);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Core tools rebuild")), output);
    }

    @Test
    public void testSectionTitlePlainWhenStylingDisabled() {
        installConfigurationsModule(new TerminalConfigurationsModule(
            100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
            false, 2000,
            false, "core=cyan", "gray"));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new RebuildToolsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // plain fallback intact: the title renders without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== Core tools rebuild"), output);
        assertFalse(output.contains("\u001B[36mCore tools rebuild"), output);
    }
}
