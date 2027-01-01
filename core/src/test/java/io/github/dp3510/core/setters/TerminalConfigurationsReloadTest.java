package io.github.dp3510.core.setters;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.PerformanceModule;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.ProgressModule;
import io.github.dp3510.core.modules.RootProtectionModule;
import io.github.dp3510.core.modules.SecurityModule;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.BuildModulesCommand;
import io.github.dp3510.core.terminal.available_commands.status.TerminalStatsCommand;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// "$ rb-modules" runtime reload-path verification for
// TerminalConfigurationsModule (plan/terminal-rework test-03, ruling C2:
// this file owns ONLY the public reload path — builder
// parse/validate/default-preset unit coverage lives in test-02's
// TerminalConfigurationsModuleBuilderTest). Every test drives the real
// BuildModulesCommand (the command "$ rb-modules" is registered to) so
// var change -> rebuild -> ModuleManager.getModule resolution ->
// "$ term-stats" effective values is exercised end to end. The rebuild
// places EVERY basic+additional module, so all of them are snapshotted
// and restored around each test (same convention as
// FileLoggingRebuildIntegrationTest/BuildModulesCommandTest).
public class TerminalConfigurationsReloadTest {

    private final LxVariablesInt originalVariables = ModuleManager.getVariables();
    private final DebuggingModule originalDebuggingModule = ModuleManager.getModule(DebuggingModule.class);
    private final FileLoggingModule originalFileLoggingModule = ModuleManager.getModule(FileLoggingModule.class);
    private final MainModule originalMainModule = ModuleManager.getModule(MainModule.class);
    private final PerformanceModule originalPerformanceModule = ModuleManager.getModule(PerformanceModule.class);
    private final PerformanceTuningModule originalPerformanceTuningModule = ModuleManager.getModule(PerformanceTuningModule.class);
    private final ExecutionModule originalExecutionModule = ModuleManager.getModule(ExecutionModule.class);
    private final RootProtectionModule originalRootProtectionModule = ModuleManager.getModule(RootProtectionModule.class);
    private final SecurityModule originalSecurityModule = ModuleManager.getModule(SecurityModule.class);
    private final ProgressModule originalProgressModule = ModuleManager.getModule(ProgressModule.class);
    private final TerminalConfigurationsModule originalTerminalConfigurationsModule = ModuleManager.getModule(TerminalConfigurationsModule.class);
    private final VaultModule originalVaultModule = ModuleManager.getModule(VaultModule.class);
    private final NetworkModule originalNetworkModule = ModuleManager.getModule(NetworkModule.class);
    private final ClientsModule originalClientsModule = ModuleManager.getModule(ClientsModule.class);
    private final FileLoggingControllerModule originalFileLoggingControllerModule = ModuleManager.getFileLoggingControllerModule();

    @AfterEach
    public void restoreRuntimeState() {
        restoreTyped(LxVariablesInt.class, this.originalVariables);
        restoreTyped(DebuggingModule.class, this.originalDebuggingModule);
        restoreTyped(FileLoggingModule.class, this.originalFileLoggingModule);
        restoreTyped(MainModule.class, this.originalMainModule);
        restoreTyped(PerformanceModule.class, this.originalPerformanceModule);
        restoreTyped(PerformanceTuningModule.class, this.originalPerformanceTuningModule);
        restoreTyped(ExecutionModule.class, this.originalExecutionModule);
        restoreTyped(RootProtectionModule.class, this.originalRootProtectionModule);
        restoreTyped(SecurityModule.class, this.originalSecurityModule);
        restoreTyped(ProgressModule.class, this.originalProgressModule);
        restoreTyped(TerminalConfigurationsModule.class, this.originalTerminalConfigurationsModule);
        restoreTyped(VaultModule.class, this.originalVaultModule);
        restoreTyped(NetworkModule.class, this.originalNetworkModule);
        restoreTyped(ClientsModule.class, this.originalClientsModule);
        restoreTyped(FileLoggingControllerModule.class, this.originalFileLoggingControllerModule);
    }

    // SUPPORT
    private <T> void restoreTyped(
        Class<T> type,
        T module
    ) {
        if (module == null)
            ModuleManager.removeModule(type);
        else
            ModuleManager.getModuleRegistry().storeModule(type, module);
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

        // layer-colored-output: section/table titles carry layer SGR —
        // assertions run on the ANSI-stripped text (s07 precedent)
        return TestSupport.stripAnsiSequences(
            outputCapture.toString(StandardCharsets.UTF_8));
    }

    private HashMap<String, String> fetchVariablesWithAllTerminalKnobs() {
        HashMap<String, String> values = new HashMap<>();
        values.put("TERMINAL_HISTORY_MAX_SIZE", "137");
        values.put("TERMINAL_COMPLETION_MAX_ROWS", "11");
        values.put("TERMINAL_COMPLETION_MAX_CANDIDATES", "321");
        values.put("TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS", "77");
        values.put("TERMINAL_MAX_CHAIN_SEGMENTS", "9");
        values.put("TERMINAL_MAX_SEGMENT_TOKENS", "128");
        values.put("TERMINAL_APPROVAL_MAX_ATTEMPTS", "5");
        values.put("TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS", "45000");
        values.put("TERMINAL_COMMAND_TRACKER_MAX_ENTRIES", "33");
        values.put("TERMINAL_MAX_CONCURRENT_COMMANDS", "17");

        return values;
    }

    private void assertAllTerminalKnobs(
        TerminalConfigurationsModule module,
        int historyMaxSize,
        int completionMaxRows,
        int completionMaxCandidates,
        int escapeSequenceTimeoutMs,
        int maxChainSegments,
        int maxSegmentTokens,
        int approvalMaxAttempts,
        int chainSegmentTimeoutMs,
        int commandTrackerMaxEntries,
        int maxConcurrentCommands
    ) {
        assertEquals(historyMaxSize, module.TERMINAL_HISTORY_MAX_SIZE);
        assertEquals(completionMaxRows, module.TERMINAL_COMPLETION_MAX_ROWS);
        assertEquals(completionMaxCandidates, module.TERMINAL_COMPLETION_MAX_CANDIDATES);
        assertEquals(escapeSequenceTimeoutMs, module.TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS);
        assertEquals(maxChainSegments, module.TERMINAL_MAX_CHAIN_SEGMENTS);
        assertEquals(maxSegmentTokens, module.TERMINAL_MAX_SEGMENT_TOKENS);
        assertEquals(approvalMaxAttempts, module.TERMINAL_APPROVAL_MAX_ATTEMPTS);
        assertEquals(chainSegmentTimeoutMs, module.TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS);
        assertEquals(commandTrackerMaxEntries, module.TERMINAL_COMMAND_TRACKER_MAX_ENTRIES);
        assertEquals(maxConcurrentCommands, module.TERMINAL_MAX_CONCURRENT_COMMANDS);
    }

    private void assertStatsRowContains(
        String output,
        String rowName,
        String expectedContent
    ) {
        String[] lines = output.split("\n");
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].contains(rowName)) {
                assertTrue(lines[i].contains(expectedContent),
                    "Stats row [" + rowName + "] does not contain [" + expectedContent + "]: " + lines[i]);
                return;
            }
        }

        fail("Stats row [" + rowName + "] was not printed.");
    }

    // TESTS
    @Test
    public void testRbModulesRebuildResolvesAllTerminalKnobsFromVariables() {
        ModuleManager.setVariables(VariablesModule.of(fetchVariablesWithAllTerminalKnobs()));

        ProcessingResult<Boolean> result = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        TerminalConfigurationsModule module = ModuleManager.getModule(TerminalConfigurationsModule.class);
        assertNotNull(module);
        assertTrue(module.ARE_SET);
        assertAllTerminalKnobs(module, 137, 11, 321, 77, 9, 128, 5, 45000, 33, 17);
    }

    @Test
    public void testRbModulesRebuildAppliesSpecDefaultsWhenVarKnobsAbsent() {
        ModuleManager.setVariables(VariablesModule.of(new HashMap<String, String>()));

        ProcessingResult<Boolean> result = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertNotNull(result);
        assertTrue(result.getSuccess());

        TerminalConfigurationsModule module = ModuleManager.getModule(TerminalConfigurationsModule.class);
        assertNotNull(module);
        assertAllTerminalKnobs(module, 100, 8, 64, 100, 16, 64, 3, 300000, 64, 32);
    }

    @Test
    public void testRbModulesRebuildPicksUpChangedVariablesValues() {
        ModuleManager.setVariables(VariablesModule.of(fetchVariablesWithAllTerminalKnobs()));

        ProcessingResult<Boolean> firstResult = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);
        assertTrue(firstResult.getSuccess());

        TerminalConfigurationsModule firstModule = ModuleManager.getModule(TerminalConfigurationsModule.class);
        assertNotNull(firstModule);
        assertAllTerminalKnobs(firstModule, 137, 11, 321, 77, 9, 128, 5, 45000, 33, 17);

        // the reload path: var values change, "$ rb-modules" rebuilds, the
        // latched module must reflect the NEW effective values
        LxVariablesInt changedVariables = ModuleManager.getVariables()
            .with("TERMINAL_HISTORY_MAX_SIZE", "250")
            .with("TERMINAL_APPROVAL_MAX_ATTEMPTS", "7");
        ModuleManager.setVariables(changedVariables);

        ProcessingResult<Boolean> secondResult = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);
        assertTrue(secondResult.getSuccess());

        TerminalConfigurationsModule secondModule = ModuleManager.getModule(TerminalConfigurationsModule.class);
        assertNotNull(secondModule);
        assertAllTerminalKnobs(secondModule, 250, 11, 321, 77, 9, 128, 7, 45000, 33, 17);
    }

    @Test
    public void testRbModulesRebuildKeepsDefaultsForUnsetKnobs() {
        HashMap<String, String> values = new HashMap<>();
        values.put("TERMINAL_HISTORY_MAX_SIZE", "42");

        ModuleManager.setVariables(VariablesModule.of(values));

        ProcessingResult<Boolean> result = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertNotNull(result);
        assertTrue(result.getSuccess());

        TerminalConfigurationsModule module = ModuleManager.getModule(TerminalConfigurationsModule.class);
        assertNotNull(module);
        assertAllTerminalKnobs(module, 42, 8, 64, 100, 16, 64, 3, 300000, 64, 32);
    }

    @Test
    public void testRbModulesRebuildFailsOnInvalidTerminalKnob() {
        ModuleManager.setVariables(VariablesModule.of(fetchVariablesWithAllTerminalKnobs()));

        ProcessingResult<Boolean> firstResult = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);
        assertTrue(firstResult.getSuccess());

        TerminalConfigurationsModule builtModule = ModuleManager.getModule(TerminalConfigurationsModule.class);
        assertNotNull(builtModule);

        HashMap<String, String> invalidValues = fetchVariablesWithAllTerminalKnobs();
        invalidValues.put("TERMINAL_HISTORY_MAX_SIZE", "0");
        ModuleManager.setVariables(VariablesModule.of(invalidValues));

        ProcessingResult<Boolean> result = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertNotNull(result);
        assertFalse(result.getSuccess());
        assertNotEquals(Boolean.TRUE, result.getData());

        // a failed module build is never placed: the previously built
        // module instance stays latched instead of being replaced by
        // partial/invalid values
        assertSame(builtModule, ModuleManager.getModule(TerminalConfigurationsModule.class));
    }

    @Test
    public void testTermStatsReflectsEffectiveValuesAfterRebuild() {
        ModuleManager.setVariables(VariablesModule.of(fetchVariablesWithAllTerminalKnobs()));

        ProcessingResult<Boolean> rebuildResult = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);
        assertTrue(rebuildResult.getSuccess());

        final AtomicReference<ProcessingResult<Boolean>> statsResult = new AtomicReference<>();
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                statsResult.set(new TerminalStatsCommand().processing(TerminalCommandInvocation.EMPTY));
            }
        });

        assertNotNull(statsResult.get());
        assertTrue(statsResult.get().getSuccess());

        assertTrue(output.contains("=== Terminal configuration"));
        assertStatsRowContains(output, "TERMINAL_CONFIGURATIONS_MODULE", "[ACTIVE]");
        assertStatsRowContains(output, "TERMINAL_CONFIGURATIONS_ARE_SET", "true");
        assertStatsRowContains(output, "TERMINAL_HISTORY_MAX_SIZE", "137");
        assertStatsRowContains(output, "TERMINAL_COMPLETION_MAX_ROWS", "11");
        assertStatsRowContains(output, "TERMINAL_COMPLETION_MAX_CANDIDATES", "321");
        assertStatsRowContains(output, "TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS", "77");
        assertStatsRowContains(output, "TERMINAL_MAX_CHAIN_SEGMENTS", "9");
        // NOTE: Output.isSensitiveName redacts this row — the compact key
        // "terminalmaxsegmenttokens" contains "token". The row is printed
        // but its value renders "<redacted>"; flagged for orchestrator
        // adjudication (TerminalStatsCommand/Output concern, outside
        // test-03 touches). The knob's resolved value is still verified
        // directly on the module in the rebuild tests above.
        assertTrue(output.contains("TERMINAL_MAX_SEGMENT_TOKENS"));
        assertStatsRowContains(output, "TERMINAL_APPROVAL_MAX_ATTEMPTS", "5");
        assertStatsRowContains(output, "TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS", "45000");
        assertStatsRowContains(output, "TERMINAL_COMMAND_TRACKER_MAX_ENTRIES", "33");
        // the concurrency cap prints the gate's LIVE var resolution —
        // same var name/default as the module field, so both agree (17)
        assertStatsRowContains(output, "TERMINAL_MAX_CONCURRENT_COMMANDS", "17");
    }

    // TESTS — output-style knobs (layer-colored-output s02): the three
    // TERMINAL_OUTPUT_* vars ride the same "$ rb-modules" rebuild path
    // and print in "$ term-stats" like every sibling knob
    @Test
    public void testRbModulesRebuildResolvesOutputStyleKnobs() {
        HashMap<String, String> values = new HashMap<>();
        values.put("TERMINAL_OUTPUT_STYLING_ENABLED", "false");
        values.put("TERMINAL_OUTPUT_LAYER_STYLES", "anylayer=GREEN+BOLD,core=red");
        values.put("TERMINAL_OUTPUT_UNCLAIMED_STYLE", "Yellow+Dim");
        ModuleManager.setVariables(VariablesModule.of(values));

        ProcessingResult<Boolean> result = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertNotNull(result);
        assertTrue(result.getSuccess());

        TerminalConfigurationsModule module = ModuleManager.getModule(TerminalConfigurationsModule.class);
        assertNotNull(module);
        assertTrue(module.ARE_SET);
        assertFalse(module.TERMINAL_OUTPUT_STYLING_ENABLED);
        // canonical lowercase storage: case/whitespace normalized, CSV order kept
        assertEquals("anylayer=green+bold,core=red", module.TERMINAL_OUTPUT_LAYER_STYLES);
        assertEquals("yellow+dim", module.TERMINAL_OUTPUT_UNCLAIMED_STYLE);

        final AtomicReference<ProcessingResult<Boolean>> statsResult = new AtomicReference<>();
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                statsResult.set(new TerminalStatsCommand().processing(TerminalCommandInvocation.EMPTY));
            }
        });

        assertNotNull(statsResult.get());
        assertTrue(statsResult.get().getSuccess());
        assertStatsRowContains(output, "TERMINAL_OUTPUT_STYLING_ENABLED", "false");
        assertStatsRowContains(output, "TERMINAL_OUTPUT_LAYER_STYLES", "anylayer=green+bold,core=red");
        assertStatsRowContains(output, "TERMINAL_OUTPUT_UNCLAIMED_STYLE", "yellow+dim");
    }

    @Test
    public void testRbModulesRebuildFailsOnMalformedLayerStyles() {
        ModuleManager.setVariables(VariablesModule.of(new HashMap<String, String>()));

        ProcessingResult<Boolean> firstResult = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);
        assertTrue(firstResult.getSuccess());

        TerminalConfigurationsModule builtModule = ModuleManager.getModule(TerminalConfigurationsModule.class);
        assertNotNull(builtModule);

        HashMap<String, String> invalidValues = new HashMap<>();
        invalidValues.put("TERMINAL_OUTPUT_LAYER_STYLES", "core=red+blue");
        ModuleManager.setVariables(VariablesModule.of(invalidValues));

        ProcessingResult<Boolean> result = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertNotNull(result);
        assertFalse(result.getSuccess());
        assertSame(builtModule, ModuleManager.getModule(TerminalConfigurationsModule.class));
    }

    @Test
    public void testTermStatsFallsBackToDefaultsWhenModuleAbsent() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        assertNull(ModuleManager.getModule(TerminalConfigurationsModule.class));

        final AtomicReference<ProcessingResult<Boolean>> statsResult = new AtomicReference<>();
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                statsResult.set(new TerminalStatsCommand().processing(TerminalCommandInvocation.EMPTY));
            }
        });

        assertNotNull(statsResult.get());
        assertTrue(statsResult.get().getSuccess());

        assertTrue(output.contains("=== Terminal configuration"));
        assertStatsRowContains(output, "TERMINAL_CONFIGURATIONS_MODULE", "[INACTIVE]");
        assertStatsRowContains(output, "TERMINAL_CONFIGURATIONS_ARE_SET", "false");
        // absent-module defaults: the no-arg module reproduces the spec §5
        // defaults exactly (100/8/64/100/16/64/3/300000/64)
        assertStatsRowContains(output, "TERMINAL_HISTORY_MAX_SIZE", "100");
        assertStatsRowContains(output, "TERMINAL_COMPLETION_MAX_ROWS", "8");
        assertStatsRowContains(output, "TERMINAL_COMPLETION_MAX_CANDIDATES", "64");
        assertStatsRowContains(output, "TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS", "100");
        assertStatsRowContains(output, "TERMINAL_MAX_CHAIN_SEGMENTS", "16");
        // same Output.isSensitiveName redaction as the ACTIVE case —
        // row presence asserted, value covered by module assertions
        assertTrue(output.contains("TERMINAL_MAX_SEGMENT_TOKENS"));
        assertStatsRowContains(output, "TERMINAL_APPROVAL_MAX_ATTEMPTS", "3");
        assertStatsRowContains(output, "TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS", "300000");
        assertStatsRowContains(output, "TERMINAL_COMMAND_TRACKER_MAX_ENTRIES", "64");
        // module absent -> the gate still resolves the var knob live;
        // with the knob unset the effective value is the default 32
        assertStatsRowContains(output, "TERMINAL_MAX_CONCURRENT_COMMANDS", "32");
    }
}
