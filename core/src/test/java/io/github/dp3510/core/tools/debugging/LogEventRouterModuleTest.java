package io.github.dp3510.core.tools.debugging;
// java
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// ur-17 gap G-1 — the named-route API of the built-in LogEventRouterModule
// (registerRoute/unregisterRoute + per-route fan-out under OUTPUT_LOCK)
// had zero production callers and zero functional tests; ur-18 covered
// only the route-table mutation DURING active routing. These tests pin
// the single-thread contract: formatted-line delivery, per-status
// error-stream derivation, key validation, replacement semantics,
// unregister taking effect and failing-sink isolation
public class LogEventRouterModuleTest {

    private LogOutputModule logOutput;
    private RecordingSink console;
    private LogEventRouterModule router;

    @BeforeEach
    public void setUp() {
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, true, true, true));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        this.logOutput = LogOutputModule.getInstance();
        this.console = new RecordingSink();
        this.logOutput.setSink(this.console);
        this.logOutput.setFileSink(null);

        this.router = new LogEventRouterModule(this.logOutput);
    }

    @AfterEach
    public void tearDown() {
        ModuleManager.setDebuggingModule(new DebuggingModule());
        ModuleManager.setFileLoggingModule(new FileLoggingModule());
        this.logOutput.resetSink();
        this.logOutput.setFileSink(null);
    }

    @Test
    public void testRegisteredRouteReceivesFormattedLineWithErrorStreamDerivation() {
        RecordingSink routeSink = new RecordingSink();

        assertTrue(this.router.registerRoute("mat07-audit", routeSink).getSuccess());

        LogStatus[] statuses = { LogStatus.INFO, LogStatus.MESSAGE, LogStatus.WARNING, LogStatus.ERROR, LogStatus.EXCEPTION, LogStatus.SECURITY };
        boolean[] expectedErrorStream = { false, false, false, true, true, true };

        for (int i = 0; i < statuses.length; i++) {
            LogEvent<Object> event = new LogEvent<>(statuses[i], true, "mat07-route-line-" + i, null, null, null, false);
            assertTrue(this.router.route(event).getSuccess(), "route() must succeed for status [" + statuses[i] + "]");
        }

        assertEquals(statuses.length, routeSink.LINES.size(), "Every routed event must reach the named sink exactly once.");
        assertEquals(statuses.length, this.console.LINES.size(), "Every routed event must still reach the console sink exactly once.");

        for (int i = 0; i < statuses.length; i++) {
            RecordedLine line = routeSink.LINES.get(i);
            assertTrue(line.text.contains("mat07-route-line-" + i), "The sink must receive the formatted line containing the message, got [" + line.text + "]");
            assertEquals(expectedErrorStream[i], line.errorStream, "Status [" + statuses[i] + "] must derive errorStream [" + expectedErrorStream[i] + "]");
            assertEquals(statuses[i], line.logStatus);
        }
    }

    @Test
    public void testUnregisterRouteStopsDeliveryAndIsIdempotent() {
        RecordingSink routeSink = new RecordingSink();

        assertTrue(this.router.registerRoute("mat07-ephemeral", routeSink).getSuccess());
        assertTrue(this.router.route(new LogEvent<>(LogStatus.INFO, true, "mat07-before-unregister", null, null, null, false)).getSuccess());
        assertEquals(1, routeSink.LINES.size());

        assertTrue(this.router.unregisterRoute("mat07-ephemeral").getSuccess());
        // unregistering an absent key is an idempotent success
        assertTrue(this.router.unregisterRoute("mat07-ephemeral").getSuccess());
        assertTrue(this.router.unregisterRoute("mat07-never-registered").getSuccess());

        assertTrue(this.router.route(new LogEvent<>(LogStatus.INFO, true, "mat07-after-unregister", null, null, null, false)).getSuccess());
        assertEquals(1, routeSink.LINES.size(), "An unregistered route must not receive later events.");
        assertEquals(2, this.console.LINES.size(), "The console route must keep receiving every event.");
    }

    @Test
    public void testDuplicateRouteKeyReplacesPreviousSink() {
        RecordingSink firstSink = new RecordingSink();
        RecordingSink secondSink = new RecordingSink();

        assertTrue(this.router.registerRoute("mat07-dup", firstSink).getSuccess());
        assertTrue(this.router.registerRoute("mat07-dup", secondSink).getSuccess());

        assertTrue(this.router.route(new LogEvent<>(LogStatus.INFO, true, "mat07-dup-line", null, null, null, false)).getSuccess());

        assertEquals(0, firstSink.LINES.size(), "Re-registering a route key must replace the previous sink.");
        assertEquals(1, secondSink.LINES.size());
        assertTrue(secondSink.LINES.get(0).text.contains("mat07-dup-line"));
    }

    @Test
    public void testFailingRouteSinkDoesNotBreakDispatch() {
        RecordingSink goodSink = new RecordingSink();
        LxLogSinkInt badSink = new LxLogSinkInt() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                throw new RuntimeException("sink exploded on purpose");
            }
        };

        assertTrue(this.router.registerRoute("mat07-good", goodSink).getSuccess());
        assertTrue(this.router.registerRoute("mat07-bad", badSink).getSuccess());

        // LinkedHashMap route order: the bad sink is registered second, so
        // the good sink already received the line before the failure —
        // route() must still report success and the console line must be
        // intact (the failure is reported through the printStreamFailure
        // bypass, never back through ProcessingResult)
        ProcessingResult<Boolean> result = this.router.route(new LogEvent<>(LogStatus.ERROR, false, "mat07-failure-isolation", null, null, null, false));

        assertTrue(result.getSuccess(), "A failing route sink must not fail the route() result.");
        assertEquals(1, goodSink.LINES.size(), "The remaining route sinks must still receive the line.");
        assertTrue(goodSink.LINES.get(0).text.contains("mat07-failure-isolation"));
        assertEquals(1, this.console.LINES.size(), "The console dispatch must be unaffected by the route failure.");
        assertTrue(this.console.LINES.get(0).errorStream, "An ERROR event must reach the console on the error stream.");
    }

    @Test
    public void testRouteKeyAndSinkValidation() {
        RecordingSink sink = new RecordingSink();

        assertFalse(this.router.registerRoute(null, sink).getSuccess());
        assertFalse(this.router.registerRoute("", sink).getSuccess());
        assertFalse(this.router.registerRoute("mat07-null-sink", null).getSuccess());

        assertFalse(this.router.unregisterRoute(null).getSuccess());
        assertFalse(this.router.unregisterRoute("").getSuccess());

        assertFalse(this.router.route(null).getSuccess());

        // no route was registered by the rejected calls — a route() still
        // succeeds and reaches only the console sink
        assertTrue(this.router.route(new LogEvent<>(LogStatus.INFO, true, "mat07-validation", null, null, null, false)).getSuccess());
        assertEquals(1, this.console.LINES.size());
    }

    // INNER CLASSES
    private static final class RecordedLine {

        private final String text;
        private final boolean errorStream;
        private final LogStatus logStatus;

        private RecordedLine(
            String text,
            boolean errorStream,
            LogStatus logStatus
        ) {
            this.text = text;
            this.errorStream = errorStream;
            this.logStatus = logStatus;
        }

    }

    private static final class RecordingSink implements LxLogSinkInt {

        private final List<RecordedLine> LINES;

        public RecordingSink() {
            this.LINES = new CopyOnWriteArrayList<>();
        }

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            this.LINES.add(new RecordedLine(output, errorStream, null));
        }

        @Override
        public void print(
            String output,
            boolean errorStream,
            LogStatus logStatus
        ) {
            this.LINES.add(new RecordedLine(output, errorStream, logStatus));
        }

    }

}
