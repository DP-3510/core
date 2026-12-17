package io.github.dp3510.core.tools.debugging;
// java
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
// core
// sdk
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.registry.RegistryOperationEvent;
import io.github.dp3510.core.registry.RegistryOperationKind;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// CORE-3 — end-to-end output classification (section 03 D7, audit
// 4.5/4.6): a registry mutation emits its LogEvent with
// LogEventCategory.CORE, the routed line lands in the dedicated
// core-events.log file channel, and ROUTINE emissions stay
// byte-identical to the pre-category output
public class CoreOutputClassificationTest {

    @TempDir
    Path tempDir;

    @AfterEach
    public void tearDown() {
        LogOutputModule logOutput = LogOutputModule.getInstance();
        logOutput.resetSink();
        logOutput.setFileSink(null);

        ModuleManager.setDebuggingModule(new DebuggingModule());
        ModuleManager.setFileLoggingModule(new FileLoggingModule());
    }

    @Test
    public void testRegistryMutationEmitsCoreCategoryEvent() {
        EventCapture capture = attachCapture();

        try {
            RegistryModule registry = new RegistryModule("core-out-registry", false);

            assertTrue(registry.register("owner", String.class, "v1").getSuccess());

            // the registry-operation event is the audit marker; its
            // carrying LogEvent must be classified CORE — one event per
            // outcome, never a duplicate ROUTINE line
            List<LogEvent<?>> events = fetchRegistryOperationEvents(capture, RegistryOperationKind.TYPED_REGISTER);
            assertEquals(1, events.size(), "Expected exactly one registry-operation event for the mutation.");

            LogEvent<?> event = events.get(0);
            assertEquals(LogEventCategory.CORE, event.getCategory());
            assertEquals(LogStatus.INFO, event.getLogStatus());
            assertEquals(Boolean.TRUE, event.getSuccess());
            assertFalse(event.isDataOutput());
            assertTrue(event.getData() instanceof RegistryOperationEvent);
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testCoreCategoryEventRoutesToCoreEventsFile() throws Exception {
        // INFO file output is disabled on purpose: the CORE-category
        // event must still reach core-events.log — the dedicated channel
        // is gated only by FILE_LOGGING_CORE_EVENT_OUT_PUT, never by the
        // per-status toggles
        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true,
            this.tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "combined.log",
            false,
            true,
            true,
            true,
            true,
            true,
            false,
            "terminal-session.log",
            "tasks",
            true
        );
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        LogOutputModule logOutput = LogOutputModule.getInstance();
        logOutput.setSink(new DiscardSink());

        FileLogSinkModule fileSink = new FileLogSinkModule(this.tempDir, fileLoggingModule);
        logOutput.setFileSink(fileSink);

        try {
            CoreOperationEventEmitter.emit(
                true,
                LogStatus.INFO,
                "core output classification probe.",
                null,
                null,
                new CoreOperationEvent(CoreOperationKind.MODULE_REGISTERED, "core-out-test", null, true, LogStatus.INFO)
            );

            ProcessingResult<Boolean> routineResult = ProcessingResult.success(LogStatus.MESSAGE, "routine output classification probe.");
            assertTrue(routineResult.getSuccess());
        }
        finally {
            fileSink.close();
            logOutput.setFileSink(null);
        }

        Path coreEventsFile = this.tempDir.resolve("core-events.log");
        assertTrue(Files.exists(coreEventsFile), "The CORE-category event must create the dedicated core-events.log file.");

        String coreEventsContent = new String(Files.readAllBytes(coreEventsFile), StandardCharsets.UTF_8);
        assertTrue(coreEventsContent.contains("core output classification probe."), "The CORE-category line must land in core-events.log.");
        assertFalse(coreEventsContent.contains("routine output classification probe."), "ROUTINE lines must never be mixed into core-events.log.");

        Path combinedFile = this.tempDir.resolve("combined.log");
        assertTrue(Files.exists(combinedFile), "The ROUTINE line must land in the regular file channel.");

        String combinedContent = new String(Files.readAllBytes(combinedFile), StandardCharsets.UTF_8);
        assertTrue(combinedContent.contains("routine output classification probe."), "The ROUTINE line must land in the regular file channel.");
        assertFalse(combinedContent.contains("core output classification probe."), "CORE-category lines must never be mixed into the regular file channel.");
    }

    @Test
    public void testRoutineMessageIsByteIdenticalToPreCategoryOutput() {
        RecordingSink consoleSink = new RecordingSink();
        LogOutputModule logOutput = LogOutputModule.getInstance();
        logOutput.setSink(consoleSink);

        EventCapture capture = attachCapture();

        try {
            ProcessingResult<Boolean> result = ProcessingResult.success(LogStatus.MESSAGE, "routine regression probe.");

            // the routed console line equals ProcessingResult.getLog()
            // byte-for-byte — the category dimension adds no textual
            // prefix and changes no formatting
            String routedLine = null;
            for (int i = 0; i < consoleSink.LINES.size(); i++) {
                if (consoleSink.LINES.get(i).contains("routine regression probe.")) {
                    routedLine = consoleSink.LINES.get(i);
                    break;
                }
            }

            assertNotNull(routedLine, "The ROUTINE line must reach the console sink.");
            assertEquals(result.getLog(), routedLine);

            // the same emission is classified ROUTINE end-to-end
            List<LogEvent<?>> events = fetchEventsByMessage(capture, "routine regression probe.");
            assertEquals(1, events.size());
            assertEquals(LogEventCategory.ROUTINE, events.get(0).getCategory());
        }
        finally {
            detachCapture(capture);
            logOutput.resetSink();
        }
    }

    // INTERNAL TYPES
    private static EventCapture attachCapture() {
        EventCapture capture = new EventCapture();
        LogOutputModule.getInstance().registerLogInterceptor(capture);
        return capture;
    }

    private static void detachCapture(
        EventCapture capture
    ) {
        LogOutputModule.getInstance().unregisterLogInterceptor(capture);
    }

    private static List<LogEvent<?>> fetchEventsByMessage(
        EventCapture capture,
        String message
    ) {
        List<LogEvent<?>> matched = new ArrayList<>();
        for (int i = 0; i < capture.EVENTS.size(); i++) {
            LogEvent<?> event = capture.EVENTS.get(i);
            if (message.equals(event.getMessage()))
                matched.add(event);
        }

        return matched;
    }

    private static List<LogEvent<?>> fetchRegistryOperationEvents(
        EventCapture capture,
        RegistryOperationKind operation
    ) {
        List<LogEvent<?>> matched = new ArrayList<>();
        for (int i = 0; i < capture.EVENTS.size(); i++) {
            LogEvent<?> event = capture.EVENTS.get(i);
            if (event.getData() instanceof RegistryOperationEvent) {
                RegistryOperationEvent payload = (RegistryOperationEvent) event.getData();
                if (payload.getOperation() == operation)
                    matched.add(event);
            }
        }

        return matched;
    }

    private static final class EventCapture implements LxLogInterceptorInt {

        private final List<LogEvent<?>> EVENTS;

        public EventCapture() {
            this.EVENTS = new ArrayList<>();
        }

        @Override
        public String getInterceptorId() {
            return "core-output-classification-capture";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            this.EVENTS.add(event);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }

    }

    // the console sink is shared by the LogOutputModule singleton, so
    // ambient log traffic may be recorded alongside this test's lines —
    // assertions always search for their own message marker (same
    // approach as ProcessingResultEventPipelineTest)
    private static final class RecordingSink implements LxLogSinkInt {

        private final List<String> LINES;

        public RecordingSink() {
            this.LINES = new ArrayList<>();
        }

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            this.LINES.add(output);
        }

    }

    private static final class DiscardSink implements LxLogSinkInt {

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {

        }

    }

}
