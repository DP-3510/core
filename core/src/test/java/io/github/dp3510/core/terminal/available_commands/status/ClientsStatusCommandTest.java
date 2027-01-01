package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.net.http.HttpClient;
import javax.net.ssl.SSLContext;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.network.OkHttpHttpClientConfig;
import io.github.dp3510.core.tools.network.OkHttpHttpClientImpl;

public class ClientsStatusCommandTest {

    private final ClientsModule originalClientsModule = ModuleManager.getClientsModule();
    private final HttpClient originalDefaultHttpClient = ModuleManager.getDefaultHttpClient();

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setClientsModule(this.originalClientsModule);
        ModuleManager.setDefaultHttpClient(this.originalDefaultHttpClient);
        restoreModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);
    }

    // SUPPORT
    private <T> void restoreModule(
        Class<T> type,
        T module
    ) {
        // typed addModule is putIfAbsent and typed replaceModule is
        // update-only, so a faithful restore is remove-then-add
        ModuleManager.removeModule(type);

        if (module != null)
            ModuleManager.addModule(type, module);
    }

    private <T> void installModule(
        Class<T> type,
        T module
    ) {
        ModuleManager.removeModule(type);
        ModuleManager.addModule(type, module);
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
    public void testCommandContractDeclaresNonInteractiveDocs() {
        ClientsStatusCommand command = new ClientsStatusCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("outputs clients modules.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testClientsStatsCommandsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ cli-stats") instanceof ClientsStatusCommand);
        assertNull(terminal.fetchCommand("$ clients-stats"));
        assertNull(terminal.fetchCommand("$ clnts-stats"));
        assertNull(terminal.fetchCommand("$ clnt-stats"));
    }

    @Test
    public void testProcessingPrintsMissingRowWhenModulesAreNotBuilt() {
        ModuleManager.setClientsModule(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ClientsStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== " + LayerOutput.applyStyle("core", "Clients modules")));
        assertTrue(output.contains("CLIENTS_MODULE"));
    }

    @Test
    public void testProcessingPrintsLoadedModulesSection() {
        ModuleManager.setClientsModule(new ClientsModule(
            1000L,
            "TLSv1.3",
            true,
            2000L,
            "TLSv1.2",
            true,
            3000L,
            "TLSv1.3",
            true,
            5000L
        ));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ClientsStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== " + LayerOutput.applyStyle("core", "Clients modules")));
        assertTrue(output.contains("Module integration"));
        assertTrue(output.contains("Custom HTTP client"));
        assertTrue(output.contains("Default HTTP client"));
        assertTrue(output.contains("Trust every one HTTP client"));
        assertTrue(output.contains("HTTP_REQUESTS_TIME_OUT_MS"));
        assertTrue(output.contains("OkHttp transport"));
        assertTrue(output.contains("HTTP_CLIENT_PROTOCOLS"));
        assertTrue(output.contains("HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS"));
        assertTrue(output.contains("HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS"));
        assertTrue(output.contains("HTTP_CLIENT_MAX_REQUESTS"));
        assertTrue(output.contains("HTTP_CLIENT_MAX_REQUESTS_PER_HOST"));
        assertTrue(output.contains("HTTP_CLIENT_ASYNC_POOL_SIZE"));
        assertTrue(output.contains("HTTP_CLIENT_READ_TIMEOUT_MS"));
        assertTrue(output.contains("HTTP_CLIENT_WRITE_TIMEOUT_MS"));
        assertTrue(output.contains("HTTP_CLIENT_CALL_TIMEOUT_MS"));
        assertTrue(output.contains("HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE"));
        assertTrue(output.contains("HTTP_CLIENT_REDIRECT_POLICY"));
        assertTrue(output.contains("HTTP_CLIENT_REQUEST_MAX_BODY_BYTES"));
    }

    @Test
    public void testProcessingPrintsLiveOkHttpAdmissionCounters() throws Exception {
        ModuleManager.setClientsModule(new ClientsModule(
            1000L,
            "TLSv1.3",
            false,
            2000L,
            "TLSv1.2",
            true,
            3000L,
            "TLSv1.3",
            false,
            5000L
        ));

        OkHttpHttpClientImpl defaultClient = new OkHttpHttpClientImpl(
            OkHttpHttpClientConfig.builder()
                .sslContext(SSLContext.getDefault())
                .tlsVersion("TLSv1.2")
                .maxRequests(3)
                .build());
        ModuleManager.setDefaultHttpClient(defaultClient);

        String output;
        try {
            output = runWithCapturedOutput(new Runnable() {
                @Override
                public void run() {
                    new ClientsStatusCommand().processing(TerminalCommandInvocation.EMPTY);
                }
            });
        }
        finally {
            defaultClient.shutdownNow();
        }

        assertTrue(output.contains("=== " + LayerOutput.applyStyle("core", "Clients modules")));
        assertTrue(output.contains("OkHttp admission (live)"));
        assertTrue(output.contains("ADMISSION_MAX_REQUESTS"));
        assertTrue(output.contains("ADMISSION_IN_FLIGHT"));
        assertTrue(output.contains("ADMISSION_REJECTED"));
        assertTrue(output.contains("ASYNC_ACTIVE_THREADS"));
        assertTrue(output.contains("ASYNC_QUEUED_TASKS"));
    }

    // ==================== layer-colored output (s11) ====================

    @Test
    public void testSectionTitleCarriesCommandLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());

        ClientsStatusCommand command = new ClientsStatusCommand();
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                command.processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the title resolves through LayerOutput.resolveCommand(this) —
        // the command lives in io.github.dp3510.core.* so the expected
        // layer is "core"; applyStyle computes the effective SGR so the
        // assertion stays honest under any TERMINAL_OUTPUT_* config
        String commandLayer = LayerOutput.resolveCommand(command);
        assertEquals("core", commandLayer);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Clients modules")), output);
    }

    @Test
    public void testSectionTitlePlainWhenStylingDisabled() {
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));

        ClientsStatusCommand command = new ClientsStatusCommand();
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                command.processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // plain fallback intact: the title renders without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== Clients modules"), output);
        assertFalse(output.contains("\u001B[36mClients modules"), output);
    }
}
