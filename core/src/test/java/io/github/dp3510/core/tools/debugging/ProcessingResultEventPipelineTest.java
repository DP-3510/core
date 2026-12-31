package io.github.dp3510.core.tools.debugging;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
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
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// ur-11 regression: ProcessingResult emission routed through the log
// event pipeline must stay byte-identical to the pre-pipeline output —
// the routed console line equals ProcessingResult.getLog() plus the
// documented stack-trace/data suffixes, per-status toggles still gate,
// error statuses still derive the error stream, quiet fabrics still emit
// nothing and file-sink failures still bypass through the reporter
public class ProcessingResultEventPipelineTest {

    private final RecordingSink consoleSink;
    private final RecordingSink fileSink;
    private LxLogSinkInt installedFileSink;

    public ProcessingResultEventPipelineTest() {
        this.consoleSink = new RecordingSink();
        this.fileSink = new RecordingSink();
        this.installedFileSink = null;
    }

    @AfterEach
    public void tearDown() {
        LogOutputModule logOutput = LogOutputModule.getInstance();
        logOutput.resetSink();

        if (this.installedFileSink != null)
            logOutput.clearFileSink(this.installedFileSink);

        this.installedFileSink = null;

        ModuleManager.setDebuggingModule(new DebuggingModule());
        ModuleManager.setFileLoggingModule(new FileLoggingModule());
    }

    @Test
    public void testProcessingResultLineIsByteIdenticalToGetLog() {
        enableAllConsoleOutput();
        disableFileLogging();
        installConsoleSink();

        ProcessingResult<Boolean> result = ProcessingResult.success(LogStatus.MESSAGE, "pipeline probe message.");

        assertEquals(1, consoleSink.lines.size());
        assertEquals(result.getLog(), consoleSink.lines.get(0));
        assertFalse(consoleSink.errorStreams.get(0));
        assertNull(consoleSink.statuses.get(0));
    }

    @Test
    public void testErrorExceptionAndSecurityStatusesUseErrorStream() {
        enableAllConsoleOutput();
        disableFileLogging();
        installConsoleSink();

        ProcessingResult<Boolean> errorResult = ProcessingResult.error(LogStatus.ERROR, "error probe.");
        ProcessingResult<Boolean> exceptionResult = ProcessingResult.error(LogStatus.EXCEPTION, "exception probe.", new RuntimeException("probe failure."));
        ProcessingResult<Boolean> securityResult = ProcessingResult.error(LogStatus.SECURITY, "security probe.");
        ProcessingResult<Boolean> warningResult = ProcessingResult.success(LogStatus.WARNING, "warning probe.");

        assertEquals(4, consoleSink.lines.size());
        assertTrue(consoleSink.errorStreams.get(0));
        assertTrue(consoleSink.errorStreams.get(1));
        assertTrue(consoleSink.errorStreams.get(2));
        assertFalse(consoleSink.errorStreams.get(3));

        // the exception line carries the raw stack trace right after the
        // getLog() header, exactly like the pre-pipeline builder
        assertTrue(consoleSink.lines.get(1).startsWith(exceptionResult.getLog()));
        assertTrue(consoleSink.lines.get(1).contains("probe failure."));
        assertEquals(errorResult.getLog(), consoleSink.lines.get(0));
        assertEquals(securityResult.getLog(), consoleSink.lines.get(2));
        assertEquals(warningResult.getLog(), consoleSink.lines.get(3));
    }

    @Test
    public void testDataOutputBlockIsAppendedIdentically() {
        enableAllConsoleOutput();
        disableFileLogging();
        installConsoleSink();

        String payload = "payload-value";
        ProcessingResult<String> result = ProcessingResult.successWithDataOutput(LogStatus.MESSAGE, "data probe.", payload);

        assertEquals(1, consoleSink.lines.size());
        // the routed line expands every tab to 8-cell stops
        // (LogLineLayout.expandTabs) so scrollback/file viewers keep
        // the emulator's columns — the suffix expectation must be
        // expanded the same way; it starts with '\n' so the column
        // resets and standalone expansion matches the in-line one
        String expectedSuffix = LogLineLayout.expandTabs(
            "\n\t" + Output.format("data", payload).replace("\n", "\n\t"));
        assertEquals(result.getLog() + expectedSuffix, consoleSink.lines.get(0));
    }

    @Test
    public void testWarningStatusIsSuppressedWhenAllOutputsDisabled() {
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, false, true, true));
        disableFileLogging();
        installConsoleSink();

        ProcessingResult.success(LogStatus.WARNING, "suppressed warning probe.");
        ProcessingResult.success(LogStatus.MESSAGE, "still enabled probe.");

        assertEquals(1, consoleSink.lines.size());
        assertTrue(consoleSink.lines.get(0).contains("still enabled probe."));
    }

    @Test
    public void testFileRouteReceivesEventWhenConsoleToggleDisabled() {
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, false, true, true));
        ModuleManager.setFileLoggingModule(fetchWarningOnlyFileLoggingModule());

        LogOutputModule logOutput = LogOutputModule.getInstance();
        logOutput.setSink(this.consoleSink);
        installFileSink(this.fileSink);
        clearRecordedLines();

        ProcessingResult<Boolean> result = ProcessingResult.success(LogStatus.WARNING, "file-only warning probe.");

        assertEquals(0, consoleSink.lines.size());
        assertEquals(1, fileSink.lines.size());
        assertEquals(result.getLog(), fileSink.lines.get(0));
        assertFalse(fileSink.errorStreams.get(0));
        assertEquals(LogStatus.WARNING, fileSink.statuses.get(0));
    }

    @Test
    public void testWithoutOutputFabricsEmitNothing() {
        enableAllConsoleOutput();
        installFileLoggingModuleWithWarningEnabled();
        installConsoleSink();
        installFileSink(this.fileSink);
        clearRecordedLines();

        ProcessingResult.successWithoutOutput(LogStatus.INFO, "quiet success probe.", true);
        ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "quiet error probe.");
        ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "quiet exception probe.", new RuntimeException("probe."));

        assertEquals(0, consoleSink.lines.size());
        assertEquals(0, fileSink.lines.size());
    }

    @Test
    public void testFileSinkFailureBypassesThroughStreamFailureReporter() {
        enableAllConsoleOutput();
        disableFileLogging();
        installConsoleSink();
        installFileSink(new ThrowingSink());

        // the throwing file sink must not propagate into the producing
        // thread: the failure is queued for the dedicated reporter thread
        // (printStreamFailure bypass — deadlock rule), the console line is
        // still written and the result constructs normally
        ProcessingResult<Boolean> result = ProcessingResult.success(LogStatus.MESSAGE, "sink failure probe.");

        assertNotNull(result);
        assertEquals(1, consoleSink.lines.size());
        assertTrue(consoleSink.lines.get(0).contains("sink failure probe."));
    }

    @Test
    public void testConsoleSinkFailureIsReportedAndFileSinkStillWrites() throws Exception {
        enableAllConsoleOutput();
        disableFileLogging();

        LogOutputModule logOutput = LogOutputModule.getInstance();
        logOutput.setSink(new ThrowingSink());
        installFileSink(this.fileSink);
        clearRecordedLines();

        // capture the stream-failure channel while the asynchronous
        // reporter drains its queue; the throwing console sink must be
        // reported through printStreamFailure (never silently swallowed)
        // and must NOT abort the fan-out — the file sink still writes
        PrintStream originalErr = System.err;
        ByteArrayOutputStream capturedErr = new ByteArrayOutputStream();
        System.setErr(new PrintStream(capturedErr, true));

        try {
            ProcessingResult<Boolean> result = ProcessingResult.success(LogStatus.MESSAGE, "console sink failure probe.");

            assertNotNull(result);
            assertEquals(1, fileSink.lines.size());
            assertTrue(fileSink.lines.get(0).contains("console sink failure probe."));
            assertEquals(LogStatus.MESSAGE, fileSink.statuses.get(0));

            String failureReport = waitForStreamFailureReport(capturedErr, "Console sink failed");
            assertTrue(failureReport.contains("Console sink failed"),
                "console sink failure was not reported through the stream-failure channel; captured stderr: " + failureReport);
        }
        finally {
            System.setErr(originalErr);
        }
    }

    @Test
    public void testInterceptorReceivesProcessingResultEvents() {
        enableAllConsoleOutput();
        disableFileLogging();
        installConsoleSink();

        RecordingInterceptor interceptor = new RecordingInterceptor();
        LogOutputModule logOutput = LogOutputModule.getInstance();
        assertTrue(logOutput.registerLogInterceptor(interceptor).getSuccess());

        try {
            ProcessingResult<Boolean> result = ProcessingResult.success(LogStatus.MESSAGE, "intercepted probe.");

            assertEquals(1, interceptor.events.size());
            LogEvent<?> event = interceptor.events.get(0);
            assertEquals(LogStatus.MESSAGE, event.getLogStatus());
            assertEquals(Boolean.TRUE, event.getSuccess());
            assertEquals("intercepted probe.", event.getMessage());
            assertEquals(result.getCreatedAt(), event.getCreatedAt());
        }
        finally {
            logOutput.unregisterLogInterceptor(interceptor);
        }
    }

    // SETUP HELPERS
    private void enableAllConsoleOutput() {
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, true, true, true));
    }

    private void disableFileLogging() {
        ModuleManager.setFileLoggingModule(new FileLoggingModule());
    }

    private void installFileLoggingModuleWithWarningEnabled() {
        ModuleManager.setFileLoggingModule(fetchWarningOnlyFileLoggingModule());
    }

    private void installConsoleSink() {
        LogOutputModule.getInstance().setSink(this.consoleSink);
        clearRecordedLines();
    }

    private void installFileSink(
        LxLogSinkInt sink
    ) {
        this.installedFileSink = sink;
        LogOutputModule.getInstance().setFileSink(sink);
    }

    private void clearRecordedLines() {
        consoleSink.lines.clear();
        consoleSink.errorStreams.clear();
        consoleSink.statuses.clear();
        fileSink.lines.clear();
        fileSink.errorStreams.clear();
        fileSink.statuses.clear();
    }

    // the failure reporter drains its queue on a daemon thread, so poll
    // briefly for the asynchronously printed report
    private String waitForStreamFailureReport(
        ByteArrayOutputStream capturedErr,
        String expectedMessage
    ) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            String captured = capturedErr.toString();
            if (captured.contains(expectedMessage))
                return captured;

            Thread.sleep(100);
        }

        return capturedErr.toString();
    }

    private FileLoggingModule fetchWarningOnlyFileLoggingModule() {
        return new FileLoggingModule(
            true,
            "unused",
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            false,
            false,
            false,
            true,
            false,
            false,
            false,
            "terminal-session.log",
            "tasks",
            false
        );
    }

    // INNER CLASSES
    private static class RecordingSink implements LxLogSinkInt {

        private final List<String> lines;
        private final List<Boolean> errorStreams;
        private final List<LogStatus> statuses;

        public RecordingSink() {
            this.lines = new ArrayList<>();
            this.errorStreams = new ArrayList<>();
            this.statuses = new ArrayList<>();
        }

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            lines.add(output);
            errorStreams.add(errorStream);
            statuses.add(null);
        }

        @Override
        public void print(
            String output,
            boolean errorStream,
            LogStatus logStatus
        ) {
            lines.add(output);
            errorStreams.add(errorStream);
            statuses.add(logStatus);
        }
    }

    private static class ThrowingSink implements LxLogSinkInt {

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            throw new RuntimeException("simulated file sink failure.");
        }

        @Override
        public void print(
            String output,
            boolean errorStream,
            LogStatus logStatus
        ) {
            throw new RuntimeException("simulated file sink failure.");
        }
    }

    private static class RecordingInterceptor implements LxLogInterceptorInt {

        private final List<LogEvent<?>> events;

        public RecordingInterceptor() {
            this.events = new ArrayList<>();
        }

        @Override
        public String getInterceptorId() {
            return "recording-interceptor";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            events.add(event);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }
    }
}
