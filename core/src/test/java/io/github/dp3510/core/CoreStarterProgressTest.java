package io.github.dp3510.core;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Scanner;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
// own
import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.configs.MainConfigurations;
import io.github.dp3510.core.configs.NetworkConfigurations;
import io.github.dp3510.core.configs.VaultConfigurations;
import io.github.dp3510.core.interfaces.LxTerminalProgressControllerInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.main.CoreBootstrap;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.FileLoggingController;
import io.github.dp3510.core.tools.debugging.LogOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressController;
import io.github.dp3510.core.tools.progress.TerminalProgressLineBuilder;

public class CoreStarterProgressTest {

    private final Environment originalEnvironment = ModuleManager.getEnvironment();
    private final String originalAppVersion = ModuleManager.getAppVersion();
    private final MainConfigurations originalMainConfigurations = ModuleManager.getMainConfigurations();
    private final DebuggingConfigurations originalDebuggingConfigurations = ModuleManager.getDebuggingConfigurations();
    private final FileLoggingConfigurations originalFileLoggingConfigurations = ModuleManager.getFileLoggingConfigurations();
    private final FileLoggingController originalFileLoggingController = ModuleManager.getFileLoggingController();
    private final NetworkConfigurations originalNetworkConfigurations = ModuleManager.getNetworkConfigurations();
    private final VaultConfigurations originalVaultConfigurations = ModuleManager.getVaultConfigurations();
    private final ClientsConfigurations originalClientsConfigurations = ModuleManager.getClientsConfigurations();
    private final ObjectMapper originalObjectMapper = ModuleManager.getObjectMapper();
    private final Scanner originalScanner = ModuleManager.getScanner();
    private final HttpClient originalCustomClient = ModuleManager.getCustomHttpClient();
    private final HttpClient originalDefaultClient = ModuleManager.getDefaultHttpClient();
    private final HttpClient originalTrustClient = ModuleManager.getTrustEveryOneHttpClient();
    private final LxTerminalProgressControllerInt originalProgressController = ModuleManager.getTerminalProgressController();
    private final CoreLifecycleState originalLifecycleState = ModuleManager.getCoreLifecycleStatus().getState();
    private final String originalLifecycleMessage = ModuleManager.getCoreLifecycleStatus().getMessage();

    private final StringBuilder captured = new StringBuilder();

    private PrintStream originalStdOut;
    private final ByteArrayOutputStream capturedStdOutBytes = new ByteArrayOutputStream();

    private RecordingTerminalProgressRendererResolver resolver;

    @BeforeEach
    public void installProgressCapture() {
        ModuleManager.setDebuggingConfigurations(TestSupport.allOutputEnabledConfigurations());
        TestSupport.installCaptureSink(captured);

        // the final progress bar is printed directly to System.out, so the
        // console stream is captured alongside the log sink
        this.originalStdOut = System.out;
        System.setOut(new PrintStream(this.capturedStdOutBytes, true, StandardCharsets.UTF_8));

        this.resolver = new RecordingTerminalProgressRendererResolver(80);
        ModuleManager.setTerminalProgressController(new TerminalProgressController(this.resolver, new TerminalProgressLineBuilder()));
    }

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalStdOut != null)
            System.setOut(this.originalStdOut);

        LogOutput.resetSink();

        ModuleManager.setTerminalProgressController(originalProgressController);
        ModuleManager.setEnvironment(originalEnvironment);
        ModuleManager.setAppVersion(originalAppVersion);
        ModuleManager.setMainConfigurations(originalMainConfigurations);
        ModuleManager.setDebuggingConfigurations(originalDebuggingConfigurations);
        ModuleManager.setFileLoggingConfigurations(originalFileLoggingConfigurations);
        ModuleManager.setFileLoggingController(originalFileLoggingController);
        ModuleManager.setNetworkConfigurations(originalNetworkConfigurations);
        ModuleManager.setVaultConfigurations(originalVaultConfigurations);
        ModuleManager.setClientsConfigurations(originalClientsConfigurations);
        ModuleManager.setObjectMapper(originalObjectMapper);
        ModuleManager.setScanner(originalScanner == null ? new Scanner(System.in) : originalScanner);
        ModuleManager.setCustomHttpClient(originalCustomClient);
        ModuleManager.setDefaultHttpClient(originalDefaultClient);
        ModuleManager.setTrustEveryOneHttpClient(originalTrustClient);
        ModuleManager.setCoreLifecycleStatus(originalLifecycleState, originalLifecycleMessage);
    }

    // SUPPORT
    private ArrayList<String> fetchRenderedPercentSequence() {
        ArrayList<TerminalFooterLine> renderedLines = this.resolver.fetchAllRenderedLines();
        ArrayList<String> percentSequence = new ArrayList<>();

        for (int i = 0; i < renderedLines.size(); i++) {
            String plainText = renderedLines.get(i).getPlainText();
            int percentStart = plainText.lastIndexOf(']') + 2;
            int percentEnd = plainText.indexOf('%', percentStart);
            percentSequence.add(plainText.substring(percentStart, percentEnd + 1).trim());
        }

        return percentSequence;
    }

    private String fetchFinalProgressEmissionLine(
        String token
    ) {
        String capturedOutput = TestSupport.fetchCapturedText(captured);
        String[] outputLines = capturedOutput.split("\n");

        for (int i = 0; i < outputLines.length; i++) {
            if (outputLines[i].contains(token))
                return outputLines[i];
        }

        return null;
    }

    private String fetchCapturedStdOutText() {
        return new String(this.capturedStdOutBytes.toByteArray(), StandardCharsets.UTF_8);
    }

    // TESTS
    @Test
    public void testBasicBootstrapCompletesWithSevenCompletedAndSixSkippedSteps() {
        Map<String, String> values = new HashMap<>();
        values.put("CORE_AUTO_START", "false");
        values.put("IS_APP_ACTIVE", "true");
        values.put("APP_NAME", "progress-test");

        ProcessingResult<Boolean> result = CoreBootstrap.builder()
            .appVersion("progress-test")
            .environment(Environment.of(values))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess());
        assertEquals(CoreLifecycleState.BASIC_STARTED, ModuleManager.getCoreLifecycleStatus().getState());

        assertEquals(1, this.resolver.fetchCreatedRenderers().size());

        ArrayList<String> percentSequence = fetchRenderedPercentSequence();
        ArrayList<String> expectedSequence = new ArrayList<>();
        expectedSequence.add("0.000000000%");
        expectedSequence.add("7.692307692%");
        expectedSequence.add("15.384615384%");
        expectedSequence.add("23.076923076%");
        expectedSequence.add("30.769230769%");
        expectedSequence.add("38.461538461%");
        expectedSequence.add("46.153846153%");
        expectedSequence.add("92.307692307%");

        assertEquals(expectedSequence, percentSequence);

        assertEquals(1, this.resolver.fetchTotalCommitInvocationCount());
        assertTrue(this.resolver.fetchAllCommittedLines().get(0).getPlainText().contains("100.000000000%"));

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertTrue(capturedOutput.contains("Core bootstrap progress completed."));
        assertTrue(capturedOutput.contains("completed [7], skipped [6], total [13]"));

        // the final bar is printed directly to stdout as one colored line
        String stdOutText = fetchCapturedStdOutText();
        assertEquals(1, TestSupport.countOccurrences(TestSupport.stripAnsiSequences(stdOutText), "100.000000000%"));
        assertTrue(stdOutText.contains("\u001B[32m"));

        int progressCompletionPosition = capturedOutput.indexOf("Core bootstrap progress completed.");
        int bootstrapCompletionPosition = capturedOutput.indexOf("Core basic bootstrap completed. Full bootstrap is disabled.");
        assertTrue(progressCompletionPosition >= 0);
        assertTrue(bootstrapCompletionPosition > progressCompletionPosition);

        String finalEmissionLine = fetchFinalProgressEmissionLine("Core bootstrap progress completed.");
        assertNotNull(finalEmissionLine);
        assertFalse(finalEmissionLine.contains("\r"));
        assertFalse(finalEmissionLine.matches("(?s).*\u001B\\[[0-9;]*[A-Z].*"), "final emission must not contain cursor or erase sequences: " + finalEmissionLine);
    }

    @Test
    public void testFullBootstrapCompletesWithThirteenCompletedAndZeroSkippedSteps() {
        Map<String, String> values = new HashMap<>();
        values.put("CORE_AUTO_START", "true");
        values.put("IS_APP_ACTIVE", "true");
        values.put("APP_NAME", "progress-test");
        values.put("SSL_ENABLED", "false");
        values.put("VAULT_USE", "false");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");

        ProcessingResult<Boolean> result = CoreBootstrap.builder()
            .appVersion("progress-test")
            .environment(Environment.of(values))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess());
        assertEquals(CoreLifecycleState.STARTED, ModuleManager.getCoreLifecycleStatus().getState());

        ArrayList<String> percentSequence = fetchRenderedPercentSequence();
        ArrayList<String> expectedSequence = new ArrayList<>();
        expectedSequence.add("0.000000000%");
        expectedSequence.add("7.692307692%");
        expectedSequence.add("15.384615384%");
        expectedSequence.add("23.076923076%");
        expectedSequence.add("30.769230769%");
        expectedSequence.add("38.461538461%");
        expectedSequence.add("46.153846153%");
        expectedSequence.add("53.846153846%");
        expectedSequence.add("61.538461538%");
        expectedSequence.add("69.230769230%");
        expectedSequence.add("76.923076923%");
        expectedSequence.add("84.615384615%");
        expectedSequence.add("92.307692307%");

        assertEquals(expectedSequence, percentSequence);

        assertEquals(1, this.resolver.fetchTotalCommitInvocationCount());
        assertTrue(this.resolver.fetchAllCommittedLines().get(0).getPlainText().contains("100.000000000%"));

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertTrue(capturedOutput.contains("completed [13], skipped [0], total [13]"));

        int progressCompletionPosition = capturedOutput.indexOf("Core bootstrap progress completed.");
        int bootstrapCompletionPosition = capturedOutput.indexOf("Core bootstrap completed successfully.");
        assertTrue(progressCompletionPosition >= 0);
        assertTrue(bootstrapCompletionPosition > progressCompletionPosition);

        // exactly one 100% progress line exists: the one printed directly to
        // stdout at finalization (the final message itself is stats-only)
        String stdOutText = fetchCapturedStdOutText();
        assertEquals(1, TestSupport.countOccurrences(TestSupport.stripAnsiSequences(stdOutText), "100.000000000%"));
        assertEquals(1, TestSupport.countOccurrences(TestSupport.fetchCapturedText(captured), "Final state:"));
    }

    @Test
    public void testBasicModuleFailureFinalizesFailedAtAttemptedPercentage() {
        Map<String, String> values = new HashMap<>();
        values.put("CORE_AUTO_START", "false");
        values.put("IS_APP_ACTIVE", "true");
        values.put("APP_NAME", "progress-test");
        values.put("TOGGLE_TIME_HOURS", "not-a-number");

        ProcessingResult<Boolean> result = CoreBootstrap.builder()
            .appVersion("progress-test")
            .environment(Environment.of(values))
            .startTerminal(false)
            .build()
            .start();

        assertFalse(result.getSuccess());
        assertEquals("Cannot complete core bootstrap because core startup failed.", result.getMessage());
        assertTrue(TestSupport.fetchCapturedText(captured).contains("Core bootstrap failed while building basic modules. Core startup was stopped."));
        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleStatus().getState());

        ArrayList<String> percentSequence = fetchRenderedPercentSequence();
        ArrayList<String> expectedSequence = new ArrayList<>();
        expectedSequence.add("0.000000000%");
        expectedSequence.add("7.692307692%");
        expectedSequence.add("15.384615384%");
        expectedSequence.add("23.076923076%");

        assertEquals(expectedSequence, percentSequence);

        assertEquals(1, this.resolver.fetchTotalCommitInvocationCount());
        assertTrue(this.resolver.fetchAllCommittedLines().get(0).getPlainText().contains("23.076923076%"));

        // failure visual uses red progress cells, never green completion
        String committedColoredText = this.resolver.fetchAllCommittedLines().get(0).getColoredText();
        assertTrue(committedColoredText.contains("\u001B[" + "31m"));

        // the failed final bar is printed directly to stdout in red
        String stdOutText = fetchCapturedStdOutText();
        assertEquals(1, TestSupport.countOccurrences(TestSupport.stripAnsiSequences(stdOutText), "23.076923076%"));
        assertTrue(stdOutText.contains("\u001B[31m"));
        assertFalse(stdOutText.contains("\u001B[32m"));

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Core bootstrap progress failed before completion."));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "Core bootstrap progress completed."));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "Core bootstrap progress was interrupted."));
    }

    @Test
    public void testBootstrapProgressNestsUnderActiveSession() {
        Map<String, String> values = new HashMap<>();
        values.put("CORE_AUTO_START", "false");
        values.put("IS_APP_ACTIVE", "true");
        values.put("APP_NAME", "progress-test");

        ProcessingResult<io.github.dp3510.core.interfaces.LxTerminalProgressInt> blockingStartResult = ModuleManager.getTerminalProgressController().startStepProgress("blocking-progress", 3);
        assertTrue(blockingStartResult.getSuccess());

        ProcessingResult<Boolean> result = CoreBootstrap.builder()
            .appVersion("progress-test")
            .environment(Environment.of(values))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess());

        // the bootstrap progress no longer conflicts: it nests under the
        // blocking session, completes its own session and leaves the blocker live
        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Core bootstrap progress completed."));
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Final state: completed [7], skipped [6], total [13]."));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "core-bootstrap] completed."));
        assertTrue(ModuleManager.getTerminalProgressController().hasActiveProgress());

        assertTrue(blockingStartResult.getData().complete().getSuccess());
    }
}
