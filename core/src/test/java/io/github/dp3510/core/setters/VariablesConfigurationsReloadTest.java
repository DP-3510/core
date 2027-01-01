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
import io.github.dp3510.core.modules.VariablesConfigurationsModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.BuildModulesCommand;
import io.github.dp3510.core.terminal.available_commands.status.VariablesStatsCommand;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// "$ rb-modules" runtime reload-path verification for
// VariablesConfigurationsModule (the variables/.conf machinery's own
// knob module): every test drives the real BuildModulesCommand (the
// command "$ rb-modules" is registered to) so var change -> rebuild
// -> ModuleManager resolution -> "$ var-stats" effective values is
// exercised end to end. The rebuild places EVERY basic+additional
// module, so all of them are snapshotted and restored around each
// test (same convention as TerminalConfigurationsReloadTest).
public class VariablesConfigurationsReloadTest {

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
    private final VariablesConfigurationsModule originalVariablesConfigurationsModule = ModuleManager.getModule(VariablesConfigurationsModule.class);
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
        restoreTyped(VariablesConfigurationsModule.class, this.originalVariablesConfigurationsModule);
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

    private HashMap<String, String> fetchVariablesWithAllKnobs() {
        HashMap<String, String> values = new HashMap<>();
        values.put("VARIABLES_MAX_FILE_PARSERS", "64");
        values.put("VARIABLES_MAX_DOTCONF_SPECS", "16");
        values.put("VARIABLES_MAX_SCAN_DEPTH", "4");

        return values;
    }

    private void assertAllKnobs(
        VariablesConfigurationsModule module,
        int maxFileParsers,
        int maxDotConfSpecs,
        int maxScanDepth
    ) {
        assertEquals(maxFileParsers, module.VARIABLES_MAX_FILE_PARSERS);
        assertEquals(maxDotConfSpecs, module.VARIABLES_MAX_DOTCONF_SPECS);
        assertEquals(maxScanDepth, module.VARIABLES_MAX_SCAN_DEPTH);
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
    public void testRbModulesRebuildResolvesAllKnobsFromVariables() {
        ModuleManager.setVariables(VariablesModule.of(fetchVariablesWithAllKnobs()));

        ProcessingResult<Boolean> result = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        VariablesConfigurationsModule module = ModuleManager.getModule(VariablesConfigurationsModule.class);
        assertNotNull(module);
        assertTrue(module.ARE_SET);
        assertAllKnobs(module, 64, 16, 4);
    }

    @Test
    public void testRbModulesRebuildAppliesSpecDefaultsWhenVarKnobsAbsent() {
        ModuleManager.setVariables(VariablesModule.of(new HashMap<String, String>()));

        ProcessingResult<Boolean> result = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertNotNull(result);
        assertTrue(result.getSuccess());

        VariablesConfigurationsModule module = ModuleManager.getModule(VariablesConfigurationsModule.class);
        assertNotNull(module);
        assertAllKnobs(module, 32, 8, 2);
    }

    @Test
    public void testRbModulesRebuildPicksUpChangedVariablesValues() {
        ModuleManager.setVariables(VariablesModule.of(fetchVariablesWithAllKnobs()));

        ProcessingResult<Boolean> firstResult = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);
        assertTrue(firstResult.getSuccess());

        VariablesConfigurationsModule firstModule = ModuleManager.getModule(VariablesConfigurationsModule.class);
        assertNotNull(firstModule);
        assertAllKnobs(firstModule, 64, 16, 4);

        // the reload path: var values change, "$ rb-modules" rebuilds, the
        // latched module must reflect the NEW effective values
        LxVariablesInt changedVariables = ModuleManager.getVariables()
            .with("VARIABLES_MAX_FILE_PARSERS", "128")
            .with("VARIABLES_MAX_SCAN_DEPTH", "6");
        ModuleManager.setVariables(changedVariables);

        ProcessingResult<Boolean> secondResult = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);
        assertTrue(secondResult.getSuccess());

        VariablesConfigurationsModule secondModule = ModuleManager.getModule(VariablesConfigurationsModule.class);
        assertNotNull(secondModule);
        assertAllKnobs(secondModule, 128, 16, 6);
    }

    @Test
    public void testRbModulesRebuildKeepsDefaultsForUnsetKnobs() {
        HashMap<String, String> values = new HashMap<>();
        values.put("VARIABLES_MAX_DOTCONF_SPECS", "12");

        ModuleManager.setVariables(VariablesModule.of(values));

        ProcessingResult<Boolean> result = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertNotNull(result);
        assertTrue(result.getSuccess());

        VariablesConfigurationsModule module = ModuleManager.getModule(VariablesConfigurationsModule.class);
        assertNotNull(module);
        assertAllKnobs(module, 32, 12, 2);
    }

    @Test
    public void testRbModulesRebuildFailsOnInvalidKnobAndKeepsPreviousModule() {
        ModuleManager.setVariables(VariablesModule.of(fetchVariablesWithAllKnobs()));

        ProcessingResult<Boolean> firstResult = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);
        assertTrue(firstResult.getSuccess());

        VariablesConfigurationsModule builtModule = ModuleManager.getModule(VariablesConfigurationsModule.class);
        assertNotNull(builtModule);

        HashMap<String, String> invalidValues = fetchVariablesWithAllKnobs();
        invalidValues.put("VARIABLES_MAX_SCAN_DEPTH", "0");
        ModuleManager.setVariables(VariablesModule.of(invalidValues));

        ProcessingResult<Boolean> result = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertNotNull(result);
        assertFalse(result.getSuccess());
        assertNotEquals(Boolean.TRUE, result.getData());

        // a failed module build is never placed: the previously built
        // module instance stays latched instead of being replaced by
        // partial/invalid values — the keep-previous-snapshot contract
        assertSame(builtModule, ModuleManager.getModule(VariablesConfigurationsModule.class));
    }

    @Test
    public void testVarStatsReflectsEffectiveValuesAfterRebuild() {
        ModuleManager.setVariables(VariablesModule.of(fetchVariablesWithAllKnobs()));

        ProcessingResult<Boolean> rebuildResult = new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);
        assertTrue(rebuildResult.getSuccess());

        final AtomicReference<ProcessingResult<Boolean>> statsResult = new AtomicReference<>();
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                statsResult.set(new VariablesStatsCommand().processing(TerminalCommandInvocation.EMPTY));
            }
        });

        assertNotNull(statsResult.get());
        assertTrue(statsResult.get().getSuccess());

        assertTrue(output.contains("=== Variables configuration"));
        assertStatsRowContains(output, "VARIABLES_CONFIGURATIONS_MODULE", "[ACTIVE]");
        assertStatsRowContains(output, "VARIABLES_CONFIGURATIONS_ARE_SET", "true");
        assertStatsRowContains(output, "VARIABLES_MAX_FILE_PARSERS", "64");
        assertStatsRowContains(output, "VARIABLES_MAX_DOTCONF_SPECS", "16");
        assertStatsRowContains(output, "VARIABLES_MAX_SCAN_DEPTH", "4");
    }

    @Test
    public void testVarStatsFallsBackToDefaultsWhenModuleAbsent() {
        ModuleManager.removeModule(VariablesConfigurationsModule.class);
        assertNull(ModuleManager.getModule(VariablesConfigurationsModule.class));

        final AtomicReference<ProcessingResult<Boolean>> statsResult = new AtomicReference<>();
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                statsResult.set(new VariablesStatsCommand().processing(TerminalCommandInvocation.EMPTY));
            }
        });

        assertNotNull(statsResult.get());
        assertTrue(statsResult.get().getSuccess());

        assertTrue(output.contains("=== Variables configuration"));
        assertStatsRowContains(output, "VARIABLES_CONFIGURATIONS_MODULE", "[INACTIVE]");
        assertStatsRowContains(output, "VARIABLES_CONFIGURATIONS_ARE_SET", "false");
        // absent-module defaults: the no-arg module reproduces the
        // previously hardcoded bounds exactly (32/8/2)
        assertStatsRowContains(output, "VARIABLES_MAX_FILE_PARSERS", "32");
        assertStatsRowContains(output, "VARIABLES_MAX_DOTCONF_SPECS", "8");
        assertStatsRowContains(output, "VARIABLES_MAX_SCAN_DEPTH", "2");
    }
}
