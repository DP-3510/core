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
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening c-01 — RuntimeResilienceStatsCommand: prints
// every effective RUNTIME_RESILIENCE_* knob plus the live degraded
// state; absent modules fall back to documented defaults and report
// INACTIVE
public class RuntimeResilienceStatsCommandTest {

    private final RuntimeResilienceConfigurationsModule originalConfigurations =
        ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);

    private ProcessingResult<Boolean> lastResult;

    @AfterEach
    public void restoreRuntimeState() {
        restoreModule(RuntimeResilienceConfigurationsModule.class, this.originalConfigurations);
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
        // env-resolved module wins over absent-module defaults — the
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
}
