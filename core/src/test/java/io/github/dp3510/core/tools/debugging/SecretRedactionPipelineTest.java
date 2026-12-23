package io.github.dp3510.core.tools.debugging;
// java
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// lifecycle-hardening c-06 — pipeline-level coverage: the
// SecretRedactionInterceptor is the FIRST stage of the LogOutputModule
// pipeline (registered in the constructor), so every emitted
// LogEvent — ProcessingResult emissions and emitEvent calls alike —
// reaches sinks scrubbed, while flattened print() lines get the same
// scrub at the flattened entry and printCommandOutput stays
// byte-faithful by contract
public class SecretRedactionPipelineTest {

    @AfterEach
    public void tearDown() {
        LogOutputModule logOutput = LogOutputModule.getInstance();
        logOutput.resetSink();
        logOutput.setFileSink(null);
        ModuleManager.setDebuggingModule(new DebuggingModule());
        ModuleManager.setFileLoggingModule(new FileLoggingModule());
    }

    @Test
    public void testPipelineEventIsScrubbedBeforeSinks() {
        LogOutputModule logOutput = LogOutputModule.getInstance();
        enableAllOutputs();
        RecordingSink sink = installRecordingSinks(logOutput);

        LogEvent<String> event = new LogEvent<>(LogStatus.ERROR, false,
            "sink probe password=hunter2", null, null, null, false);

        ProcessingResult<Boolean> emitResult = logOutput.emitEvent(event);
        assertTrue(emitResult.getSuccess());

        assertTrue(sink.countMarkerLines("sink probe") > 0,
            "the event line must reach the sinks");
        for (int i = 0; i < sink.LINES.size(); i++) {
            String line = sink.LINES.get(i);
            if (line.contains("sink probe")) {
                assertTrue(line.contains("<redacted>"),
                    "the routed line must carry the scrubbed message; was [" + line + "]");
                assertFalse(line.contains("hunter2"),
                    "the raw secret must never reach a sink; was [" + line + "]");
            }
        }
    }

    @Test
    public void testInterceptorRegisteredAfterRedactionObservesScrubbedEvent() {
        LogOutputModule logOutput = LogOutputModule.getInstance();

        // suppress all console/file output so the probe event is dropped
        // by the processor AFTER interception — the recording interceptor
        // still observes exactly what the redaction stage produced
        ModuleManager.setDebuggingModule(new DebuggingModule(0, false, false, false, false, false, false, false));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        RecordingInterceptor observer = new RecordingInterceptor("c06-observer");
        ProcessingResult<Boolean> registerResult = logOutput.registerLogInterceptor(observer);
        assertTrue(registerResult.getSuccess());

        try {
            LogEvent<String> event = new LogEvent<>(LogStatus.INFO, true,
                "observer probe token=abc123", null, null, null, false);
            logOutput.emitEvent(event);

            // ambient log traffic may also be observed — assert on the
            // probe marker specifically, never on total counts
            String observed = null;
            for (int i = 0; i < observer.MESSAGES.size(); i++) {
                if (observer.MESSAGES.get(i).contains("observer probe")) {
                    observed = observer.MESSAGES.get(i);
                    break;
                }
            }

            assertNotNull(observed,
                "the post-redaction interceptor must observe the probe event");
            assertTrue(observed.contains("<redacted>"),
                "a later-registered interceptor must see the SCRUBBED event; was [" + observed + "]");
            assertFalse(observed.contains("abc123"));
        }
        finally {
            logOutput.unregisterLogInterceptor(observer);
        }
    }

    @Test
    public void testFlattenedPrintIsScrubbedBeforeSinks() {
        LogOutputModule logOutput = LogOutputModule.getInstance();
        enableAllOutputs();
        RecordingSink sink = installRecordingSinks(logOutput);

        // flattened pre-formatted line — bypasses the event pipeline,
        // scrubbed at the flattened print() entry (c-06)
        logOutput.print("flat probe api_key=zz99 tail", false, LogStatus.INFO, false);

        assertTrue(sink.countMarkerLines("flat probe") > 0,
            "the flattened line must reach the sinks");
        for (int i = 0; i < sink.LINES.size(); i++) {
            String line = sink.LINES.get(i);
            if (line.contains("flat probe")) {
                assertTrue(line.contains("<redacted>"));
                assertFalse(line.contains("zz99"));
            }
        }
    }

    @Test
    public void testFlattenedPrintCleanLinePassesThrough() {
        LogOutputModule logOutput = LogOutputModule.getInstance();
        enableAllOutputs();
        RecordingSink sink = installRecordingSinks(logOutput);

        logOutput.print("flat clean probe no secrets here", false, LogStatus.INFO, false);

        assertTrue(sink.countMarkerLines("flat clean probe") > 0);
        for (int i = 0; i < sink.LINES.size(); i++) {
            String line = sink.LINES.get(i);
            if (line.contains("flat clean probe"))
                assertTrue(line.contains("flat clean probe no secrets here"));
        }
    }

    @Test
    public void testPrintCommandOutputStaysByteFaithful() {
        // the interactive command-output channel is UNSCRUBBED by
        // contract — masking there is a producer duty (documented
        // residual, docs/operations/known-issues.md)
        LogOutputModule logOutput = LogOutputModule.getInstance();

        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        java.io.PrintStream originalOut = System.out;
        try {
            System.setOut(new java.io.PrintStream(buffer, true, java.nio.charset.StandardCharsets.UTF_8));

            logOutput.printCommandOutput("c06-command-output-probe token=abc123\n");
            System.out.flush();

            String captured = buffer.toString(java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(captured.contains("token=abc123"),
                "printCommandOutput must stay byte-faithful; captured was [" + captured + "]");
            assertFalse(captured.contains("<redacted>"));
        }
        catch (Exception e) {
            fail("capture failed: " + e.getMessage());
        }
        finally {
            System.setOut(originalOut);
        }
    }

    @Test
    public void testRedactionDisabledKnobPassesVerbatim() {
        LogOutputModule logOutput = LogOutputModule.getInstance();
        enableAllOutputs();
        RecordingSink sink = installRecordingSinks(logOutput);

        RuntimeResilienceConfigurationsModule original =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);

        ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
        ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, redactionConfig(false));

        try {
            LogEvent<String> event = new LogEvent<>(LogStatus.ERROR, false,
                "knob-off probe password=hunter2", null, null, null, false);
            logOutput.emitEvent(event);

            logOutput.print("knob-off flat password=hunter2", false, LogStatus.INFO, false);

            boolean sawVerbatimEvent = false;
            boolean sawVerbatimFlat = false;
            for (int i = 0; i < sink.LINES.size(); i++) {
                String line = sink.LINES.get(i);
                if (line.contains("knob-off probe") && line.contains("hunter2"))
                    sawVerbatimEvent = true;
                if (line.contains("knob-off flat") && line.contains("hunter2"))
                    sawVerbatimFlat = true;
            }

            assertTrue(sawVerbatimEvent, "with the knob off the pipeline event must pass verbatim");
            assertTrue(sawVerbatimFlat, "with the knob off the flattened print must pass verbatim");
        }
        finally {
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
            if (original != null)
                ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, original);
        }
    }

    // c-06 review D1/D2 — the shared scrub gate used by EVERY
    // non-pipeline channel (flattened print, stream-failure reports,
    // direct console writes): knob on scrubs, knob off passes verbatim,
    // clean text returns the same instance
    @Test
    public void testScrubIfRedactionEnabledGate() {
        LogOutputModule logOutput = LogOutputModule.getInstance();

        String clean = "gate clean probe";
        assertSame(clean, logOutput.scrubIfRedactionEnabled(clean));

        String scrubbed = logOutput.scrubIfRedactionEnabled("gate probe token=abc123");
        assertTrue(scrubbed.contains("<redacted>"));
        assertFalse(scrubbed.contains("abc123"));

        RuntimeResilienceConfigurationsModule original =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);

        ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
        ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, redactionConfig(false));

        try {
            String verbatim = logOutput.scrubIfRedactionEnabled("gate probe token=abc123");
            assertTrue(verbatim.contains("token=abc123"),
                "with the knob off the shared gate must pass text verbatim");
            assertFalse(verbatim.contains("<redacted>"));
        }
        finally {
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
            if (original != null)
                ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, original);
        }
    }

    // c-06 support — enable every console/file output toggle so the
    // processor never suppresses the probe events before routing
    private static void enableAllOutputs() {
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, true, true, true, true));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());
    }

    // installs the recording sink as BOTH the console sink (custom sinks
    // dispatch synchronously, keeping assertions deterministic) and the
    // file sink, then returns it
    private static RecordingSink installRecordingSinks(
        LogOutputModule logOutput
    ) {
        RecordingSink sink = new RecordingSink();
        logOutput.setSink(sink);
        logOutput.setFileSink(sink);
        return sink;
    }

    // c-06 support — configurations module with only the redaction knob
    // overridden; every other field keeps the documented default
    // (17-arg ctor, field order of RuntimeResilienceConfigurationsModule)
    private static RuntimeResilienceConfigurationsModule redactionConfig(
        boolean redactionEnabled
    ) {
        return new RuntimeResilienceConfigurationsModule(
            70, 3, 30000L, 85, 4194304L, 0L,
            true, "",
            250L, 60000L,
            true, true,
            32, 1024, 8192,
            redactionEnabled, 1024
        );
    }

    // INNER CLASSES
    private static final class RecordingSink implements LxLogSinkInt {

        private final List<String> LINES;

        public RecordingSink() {
            this.LINES = new CopyOnWriteArrayList<>();
        }

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            this.LINES.add(output);
        }

        public int countMarkerLines(
            String marker
        ) {
            int count = 0;
            for (int i = 0; i < this.LINES.size(); i++) {
                if (this.LINES.get(i) != null && this.LINES.get(i).contains(marker))
                    count++;
            }

            return count;
        }

    }

    private static final class RecordingInterceptor implements LxLogInterceptorInt {

        private final String interceptorId;
        private final List<String> MESSAGES;

        public RecordingInterceptor(
            String interceptorId
        ) {
            this.interceptorId = interceptorId;
            this.MESSAGES = new CopyOnWriteArrayList<>();
        }

        @Override
        public String getInterceptorId() {
            return this.interceptorId;
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            this.MESSAGES.add(event.getMessage());
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "recorded.", event);
        }

    }
}
