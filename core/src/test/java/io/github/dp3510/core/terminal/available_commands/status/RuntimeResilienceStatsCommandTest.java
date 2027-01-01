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
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening c-01 — RuntimeResilienceStatsCommand: prints
// every effective RUNTIME_RESILIENCE_* knob plus the live degraded
// state; absent modules fall back to documented defaults and report
// INACTIVE
public class RuntimeResilienceStatsCommandTest {

    private final RuntimeResilienceConfigurationsModule originalConfigurations =
        ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    private ProcessingResult<Boolean> lastResult;

    @AfterEach
    public void restoreRuntimeState() {
        restoreModule(RuntimeResilienceConfigurationsModule.class, this.originalConfigurations);
        restoreModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);
        ModuleManager.resetOutOfMemoryDetectedForTests();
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

        if (module != null)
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
    public void testCommandContractDeclaresStatusDocs() {
        RuntimeResilienceStatsCommand command = new RuntimeResilienceStatsCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testProcessingPrintsEveryEffectiveKnobAndDegradedState() {
        ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new RuntimeResilienceStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        // both sections print even with the module absent
        assertTrue(output.contains("Runtime resilience"));
        assertTrue(output.contains("Degraded state"));
        assertTrue(output.contains("[INACTIVE]"));

        // all 10 RUNTIME_RESILIENCE_* knobs owned by the module
        assertTrue(output.contains("RUNTIME_RESILIENCE_CONFIGURATIONS_MODULE"));
        assertTrue(output.contains("RUNTIME_RESILIENCE_CONFIGURATIONS_ARE_SET"));
        assertTrue(output.contains("RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT"));
        assertTrue(output.contains("RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT"));
        assertTrue(output.contains("RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS"));
        assertTrue(output.contains("RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT"));
        assertTrue(output.contains("RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES"));
        assertTrue(output.contains("RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS"));
        assertTrue(output.contains("RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS"));
        assertTrue(output.contains("RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS"));
        assertTrue(output.contains("RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED"));
        assertTrue(output.contains("RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH"));

        // absent-module defaults: 70/3/30000/85/4194304/0/250/60000/true/1024
        assertTrue(output.contains("30000"));
        assertTrue(output.contains("4194304"));
        assertTrue(output.contains("60000"));
        // the SECRET-named knobs have their VALUES redacted by
        // Output.isSensitiveName — only the keys and the redaction
        // marker are printable
        assertTrue(output.contains("<redacted>"));

        // live degraded-state rows
        assertTrue(output.contains("DEGRADED_MODE_MODULE"));
        assertTrue(output.contains("OUT_OF_MEMORY_DETECTED"));
        assertTrue(output.contains("DEGRADED_STATE"));
        assertTrue(output.contains(RuntimeDegradedState.NORMAL.name()));

        // lifecycle-hardening c-02: the memory reserve rows always print
        // (uninitialized in this test -> configured -1, held false)
        assertTrue(output.contains("MEMORY_RESERVE_MODULE"));
        assertTrue(output.contains("MEMORY_RESERVE_CONFIGURED_BYTES"));
        assertTrue(output.contains("MEMORY_RESERVE_HELD"));
        assertTrue(output.contains("MEMORY_RESERVE_RELEASED"));
        assertTrue(output.contains("MEMORY_RESERVE_EFFECTIVE"));
    }

    @Test
    public void testProcessingReportsConfiguredValuesAndLiveState() {
        // var-resolved module wins over absent-module defaults — the
        // stats command prints the EFFECTIVE value
        ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
        ModuleManager.getModuleRegistry().storeModule(
            RuntimeResilienceConfigurationsModule.class,
            new RuntimeResilienceConfigurationsModule(55, 7, 12345L, 77, 999L, 42L, true, "", 11L, 2222L, false, 333)
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new RuntimeResilienceStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertTrue(output.contains("[ACTIVE]"));
        assertTrue(output.contains("12345"));
        assertTrue(output.contains("999"));
        assertTrue(output.contains("42"));
        // the SECRET-named knob values stay redacted even when configured
        assertTrue(output.contains("<redacted>"));
        // probe counters appear while the default controller is seeded
        assertTrue(output.contains("PROBE_TICK_COUNT"));
        assertTrue(output.contains("RECOVERY_STREAK"));
    }

    // TESTS — layer-colored-output s10: every section title goes
    // through the layer overload with LayerOutput.resolveCommand
    // ("core" -> cyan under the default style map);
    // TERMINAL_OUTPUT_STYLING_ENABLED=false is the plain fallback
    @Test
    public void testSectionTitlesCarryCoreLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());
        ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new RuntimeResilienceStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());

        // every section title carries the resolved command layer
        // style — the command lives in io.github.dp3510.core.* so the
        // expected layer is "core"; applyStyle computes the effective
        // SGR so the assertion stays honest under any
        // TERMINAL_OUTPUT_* config
        String commandLayer =
            LayerOutput.resolveCommand(new RuntimeResilienceStatsCommand());
        assertEquals("core", commandLayer);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Runtime resilience")), output);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Degraded state")), output);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Admission control")), output);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Log saturation")), output);
    }

    @Test
    public void testSectionTitlesPlainWhenStylingDisabled() {
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));
        ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new RuntimeResilienceStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());

        // plain fallback intact: the titles render without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== Runtime resilience"), output);
        assertTrue(output.contains("=== Degraded state"), output);
        assertTrue(output.contains("=== Admission control"), output);
        assertTrue(output.contains("=== Log saturation"), output);
        assertFalse(output.contains("\u001B[36mRuntime resilience"), output);
    }
}
