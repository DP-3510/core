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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
// own
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressControllerModule;
import io.github.dp3510.core.tools.progress.TerminalProgressLineBuilderModule;

@Tag("integration")
public class CoreStarterModuleProgressTest {

    private final LxEnvironmentInt originalEnvironment = ModuleManager.getEnvironment();
    private final String originalAppVersion = ModuleManager.getAppVersion();
    private final MainModule originalMainModule = ModuleManager.getMainModule();
    private final DebuggingModule originalDebuggingModule = ModuleManager.getDebuggingModule();
    private final FileLoggingModule originalFileLoggingModule = ModuleManager.getFileLoggingModule();
    private final FileLoggingControllerModule originalFileLoggingControllerModule = ModuleManager.getFileLoggingControllerModule();
    private final NetworkModule originalNetworkModule = ModuleManager.getNetworkModule();
    private final VaultModule originalVaultModule = ModuleManager.getVaultModule();
    private final ClientsModule originalClientsModule = ModuleManager.getClientsModule();
    private final ObjectMapper originalObjectMapper = ModuleManager.getObjectMapper();
    private final Scanner originalScanner = ModuleManager.getScanner();
    private final HttpClient originalCustomClient = ModuleManager.getCustomHttpClient();
    private final HttpClient originalDefaultClient = ModuleManager.getDefaultHttpClient();
    private final HttpClient originalTrustClient = ModuleManager.getTrustEveryOneHttpClient();
    private final LxProgressControllerInt originalProgressController = ModuleManager.getTerminalProgressController();
    private final CoreLifecycleState originalLifecycleState = ModuleManager.getCoreLifecycleStatus().getState();
    private final String originalLifecycleMessage = ModuleManager.getCoreLifecycleStatus().getMessage();

    private final StringBuilder captured = new StringBuilder();

    private PrintStream originalStdOut;
    private final ByteArrayOutputStream capturedStdOutBytes = new ByteArrayOutputStream();

    private RecordingTerminalProgressRendererResolver resolver;

    @BeforeEach
    public void installProgressCapture() {
        // c-04 ordering: the capture sink MUST be installed before the
        // first emit — while SINK is still the built-in console the
        // dispatch takes the bounded ASYNC console channel
        // (RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED defaults on) and the
        // deferred System.out.println can land AFTER the System.setOut
        // redirect below, leaking a green [INFO] line into
        // capturedStdOutBytes. With the custom sink in place every
        // dispatch is the synchronous custom-sink path, so nothing
        // console-side can bleed into the stdout capture
        TestSupport.installCaptureSink(captured);
        ModuleManager.setDebuggingModule(TestSupport.allOutputEnabledModule());

        // the final progress bar is printed directly to System.out, so the
        // console stream is captured alongside the log sink
        this.originalStdOut = System.out;
        System.setOut(new PrintStream(this.capturedStdOutBytes, true, StandardCharsets.UTF_8));

        this.resolver = new RecordingTerminalProgressRendererResolver(80);
        ModuleManager.setTerminalProgressController(new TerminalProgressControllerModule(this.resolver, new TerminalProgressLineBuilderModule()));
    }

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalStdOut != null)
            System.setOut(this.originalStdOut);

        LogOutputModule.getInstance().resetSink();

        if (originalProgressController != null)
            ModuleManager.setTerminalProgressController(originalProgressController);
        else
            TestSupport.uninstallFixedRootModule(LxProgressControllerInt.class, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY);
        ModuleManager.setEnvironment(originalEnvironment);
        ModuleManager.setAppVersion(originalAppVersion);
        ModuleManager.setMainModule(originalMainModule);
        ModuleManager.setDebuggingModule(originalDebuggingModule);
        ModuleManager.setFileLoggingModule(originalFileLoggingModule);
        ModuleManager.setFileLoggingControllerModule(originalFileLoggingControllerModule);
        ModuleManager.setNetworkModule(originalNetworkModule);
        ModuleManager.setVaultModule(originalVaultModule);
        ModuleManager.setClientsModule(originalClientsModule);
        ModuleManager.setObjectMapper(originalObjectMapper);
        ModuleManager.setScanner(originalScanner == null ? new Scanner(System.in) : originalScanner);
        ModuleManager.setCustomHttpClient(originalCustomClient);
        ModuleManager.setDefaultHttpClient(originalDefaultClient);
        ModuleManager.setTrustEveryOneHttpClient(originalTrustClient);
        ModuleManager.setCoreLifecycleStatusForTests(originalLifecycleState, originalLifecycleMessage);
    }

    // SUPPORT
    private ArrayList<String> fetchRenderedPercentSequence() {
        ArrayList<TerminalFooterLine> renderedLines = this.resolver.fetchAllRenderedLines();
        ArrayList<String> percentSequence = new ArrayList<>();

        for (int i = 0; i < renderedLines.size(); i++) {
            String plainText = renderedLines.get(i).getPlainText();
            int percentStart = plainText.lastIndexOf(']') + 2;
            int percentEnd = plainText.indexOf('%', percentStart);
            String percent = plainText.substring(percentStart, percentEnd + 1).trim();

            // the shared blink clock re-renders the live bar on its 500 ms
            // tick without advancing steps, producing consecutive duplicate
            // percent frames on slow runs; only step transitions belong to
            // the expected sequence
            if (!percentSequence.isEmpty() && percentSequence.get(percentSequence.size() - 1).equals(percent))
                continue;

            percentSequence.add(percent);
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
    public void testBasicBootstrapCompletesWithSevenCompletedAndSevenSkippedSteps() {
        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", "false");
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "progress-test");

        ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
            .appVersion("progress-test")
            .environment(EnvironmentModule.of(values))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess());
        assertEquals(CoreLifecycleState.BASIC_STARTED, ModuleManager.getCoreLifecycleStatus().getState());

        assertEquals(1, this.resolver.fetchCreatedRenderers().size());

        ArrayList<String> percentSequence = fetchRenderedPercentSequence();
        ArrayList<String> expectedSequence = new ArrayList<>();
        expectedSequence.add("0.000000000%");
        expectedSequence.add("7.142857142%");
        expectedSequence.add("14.285714285%");
        expectedSequence.add("21.428571428%");
        expectedSequence.add("28.571428571%");
        expectedSequence.add("35.714285714%");
        expectedSequence.add("42.857142857%");
        expectedSequence.add("92.857142857%");

        assertEquals(expectedSequence, percentSequence);

        assertEquals(1, this.resolver.fetchTotalCommitInvocationCount());
        assertTrue(this.resolver.fetchAllCommittedLines().get(0).getPlainText().contains("100.000000000%"));

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertTrue(capturedOutput.contains("Core bootstrap progress completed."));
        assertTrue(capturedOutput.contains("completed [7], skipped [7], total [14]"));

        // the final bar is printed directly to stdout as one colored line
        String stdOutText = fetchCapturedStdOutText();
        assertEquals(1, TestSupport.countOccurrences(TestSupport.stripAnsiSequences(stdOutText), "100.000000000%"));
        assertTrue(stdOutText.contains("\u001B[32m"));

        int progressCompletionPosition = capturedOutput.indexOf("Core bootstrap progress completed.");
        // c-06 — the SecretRedactionInterceptor scrubs the ROUTED event
        // text: the auth-scheme heuristic reads "basic bootstrap" as
        // "Basic <credential>" and masks it ("Core basic <redacted>
        // completed. ..."), an accepted over-redaction. The
        // ProcessingResult payload itself stays unscrubbed — assert it
        // verbatim — and the ordering check uses the scrub-stable tail
        // fragment of the milestone message
        assertEquals("Core basic bootstrap completed. Full bootstrap is disabled.", result.getMessage());
        int bootstrapCompletionPosition = capturedOutput.indexOf("Full bootstrap is disabled.");
        assertTrue(progressCompletionPosition >= 0);
        assertTrue(bootstrapCompletionPosition > progressCompletionPosition);

        String finalEmissionLine = fetchFinalProgressEmissionLine("Core bootstrap progress completed.");
        assertNotNull(finalEmissionLine);
        assertFalse(finalEmissionLine.contains("\r"));
        assertFalse(finalEmissionLine.matches("(?s).*\u001B\\[[0-9;]*[A-Z].*"), "final emission must not contain cursor or erase sequences: " + finalEmissionLine);
    }

    @Test
    public void testFullBootstrapCompletesWithFourteenCompletedAndZeroSkippedSteps() {
        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", "true");
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "progress-test");
        values.put("NETWORK_MODULE_SSL_ENABLED", "false");
        values.put("VAULT_MODULE_USE", "false");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");

        ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
            .appVersion("progress-test")
            .environment(EnvironmentModule.of(values))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess());
        assertEquals(CoreLifecycleState.STARTED, ModuleManager.getCoreLifecycleStatus().getState());

        ArrayList<String> percentSequence = fetchRenderedPercentSequence();
        ArrayList<String> expectedSequence = new ArrayList<>();
        expectedSequence.add("0.000000000%");
        expectedSequence.add("7.142857142%");
        expectedSequence.add("14.285714285%");
        expectedSequence.add("21.428571428%");
        expectedSequence.add("28.571428571%");
        expectedSequence.add("35.714285714%");
        expectedSequence.add("42.857142857%");
        expectedSequence.add("50.000000000%");
        expectedSequence.add("57.142857142%");
        expectedSequence.add("64.285714285%");
        expectedSequence.add("71.428571428%");
        expectedSequence.add("78.571428571%");
        expectedSequence.add("85.714285714%");
        expectedSequence.add("92.857142857%");

        assertEquals(expectedSequence, percentSequence);

        assertEquals(1, this.resolver.fetchTotalCommitInvocationCount());
        assertTrue(this.resolver.fetchAllCommittedLines().get(0).getPlainText().contains("100.000000000%"));

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertTrue(capturedOutput.contains("completed [14], skipped [0], total [14]"));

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
        values.put("MAIN_MODULE_CORE_AUTO_START", "false");
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "progress-test");
        values.put("DEBUGGING_MODULE_TOGGLE_TIME_HOURS", "not-a-number");

        ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
            .appVersion("progress-test")
            .environment(EnvironmentModule.of(values))
            .startTerminal(false)
            .build()
            .start();

        assertFalse(result.getSuccess());
        assertEquals("Cannot complete core bootstrap because core startup failed.", result.getMessage());
        // c-06 — "basic modules" trips the auth-scheme scrubber heuristic
        // ("basic <redacted>") on the routed event text; assert the
        // scrub-stable fragments of the failure milestone
        String failureOutput = TestSupport.fetchCapturedText(captured);
        assertTrue(failureOutput.contains("Core bootstrap failed while building"));
        assertTrue(failureOutput.contains("Core startup was stopped."));
        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleStatus().getState());

        ArrayList<String> percentSequence = fetchRenderedPercentSequence();
        ArrayList<String> expectedSequence = new ArrayList<>();
        expectedSequence.add("0.000000000%");
        expectedSequence.add("7.142857142%");
        expectedSequence.add("14.285714285%");
        expectedSequence.add("21.428571428%");

        assertEquals(expectedSequence, percentSequence);

        assertEquals(1, this.resolver.fetchTotalCommitInvocationCount());
        assertTrue(this.resolver.fetchAllCommittedLines().get(0).getPlainText().contains("21.428571428%"));

        // failure visual uses red progress cells, never green completion
        String committedColoredText = this.resolver.fetchAllCommittedLines().get(0).getColoredText();
        assertTrue(committedColoredText.contains("\u001B[" + "31m"));

        // the failed final bar is printed directly to stdout in red
        String stdOutText = fetchCapturedStdOutText();
        assertEquals(1, TestSupport.countOccurrences(TestSupport.stripAnsiSequences(stdOutText), "21.428571428%"));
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
        values.put("MAIN_MODULE_CORE_AUTO_START", "false");
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "progress-test");

        ProcessingResult<io.github.dp3510.core.interfaces.progress.LxProgressSessionInt> blockingStartResult = ModuleManager.getTerminalProgressController().startStepProgress("blocking-progress", 3);
        assertTrue(blockingStartResult.getSuccess());

        ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
            .appVersion("progress-test")
            .environment(EnvironmentModule.of(values))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess());

        // the bootstrap progress no longer conflicts: it nests under the
        // blocking session, completes its own session and leaves the blocker live
        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Core bootstrap progress completed."));
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Final state: completed [7], skipped [7], total [14]."));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "core-bootstrap] completed."));
        assertTrue(ModuleManager.getTerminalProgressController().hasActiveProgress());

        assertTrue(blockingStartResult.getData().complete().getSuccess());
    }
}
