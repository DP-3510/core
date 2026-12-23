package io.github.dp3510.core.tools.debugging;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// CORE-3 — the CoreOperationEventEmitter contract: every management
// outcome produces exactly ONE LogEvent with LogEventCategory.CORE whose
// data payload is a CoreOperationEvent, while the returned
// ProcessingResult stays a quiet *WithoutOutput fabric preserving
// message, severity, payload and stack trace byte-for-byte
public class CoreOperationEventTest {

    @AfterEach
    public void tearDown() {
        // interceptors are detached in each test's finally block; the
        // sink/modules are left untouched — this test never installs a
        // file sink and never changes module toggles
    }

    @Test
    public void testEmitProducesSingleCoreCategoryEventWithPayload() {
        EventCapture capture = attachCapture();

        try {
            CoreOperationEvent operationEvent = new CoreOperationEvent(
                CoreOperationKind.MODULE_REGISTERED,
                "core-op-test-module",
                "detail text",
                true,
                LogStatus.INFO
            );

            ProcessingResult<String> result = CoreOperationEventEmitter.emit(
                true,
                LogStatus.INFO,
                "core operation success probe.",
                "payload-data",
                null,
                operationEvent
            );

            // the returned result mirrors the pre-migration
            // ProcessingResult.success fields exactly
            assertTrue(result.getSuccess());
            assertEquals(LogStatus.INFO, result.getLogStatus());
            assertEquals("core operation success probe.", result.getMessage());
            assertEquals("payload-data", result.getData());

            // exactly ONE pipeline event per outcome — the quiet result
            // must not emit a second line
            List<LogEvent<?>> events = fetchEventsByMessage(capture, "core operation success probe.");
            assertEquals(1, events.size(), "Expected exactly one pipeline event for the management outcome.");

            LogEvent<?> event = events.get(0);
            assertEquals(LogEventCategory.CORE, event.getCategory());
            assertEquals(LogStatus.INFO, event.getLogStatus());
            assertEquals(Boolean.TRUE, event.getSuccess());
            assertEquals("core operation success probe.", event.getMessage());
            assertFalse(event.isDataOutput(), "Management events keep dataOutput=false so the routed line is unchanged.");
            assertNull(event.getStackTrace());

            assertTrue(event.getData() instanceof CoreOperationEvent);
            CoreOperationEvent payload = (CoreOperationEvent) event.getData();
            assertEquals(CoreOperationKind.MODULE_REGISTERED, payload.getKind());
            assertEquals("core-op-test-module", payload.getSubject());
            assertEquals("detail text", payload.getDetail());
            assertTrue(payload.isSuccess());
            assertEquals(LogStatus.INFO, payload.getLogStatus());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testEmitErrorWithCauseCarriesStackTraceAndQuietResult() {
        EventCapture capture = attachCapture();

        try {
            RuntimeException cause = new RuntimeException("core op probe failure.");
            CoreOperationEvent operationEvent = new CoreOperationEvent(
                CoreOperationKind.LIFECYCLE_STATE_CHANGED,
                "core-bootstrap",
                "bootstrap-step",
                false,
                LogStatus.EXCEPTION
            );

            ProcessingResult<Boolean> result = CoreOperationEventEmitter.emit(
                false,
                LogStatus.EXCEPTION,
                "core operation exception probe.",
                null,
                cause,
                operationEvent
            );

            assertFalse(result.getSuccess());
            assertEquals(LogStatus.EXCEPTION, result.getLogStatus());
            assertEquals("core operation exception probe.", result.getMessage());

            List<LogEvent<?>> events = fetchEventsByMessage(capture, "core operation exception probe.");
            assertEquals(1, events.size());

            LogEvent<?> event = events.get(0);
            assertEquals(LogEventCategory.CORE, event.getCategory());
            assertEquals(Boolean.FALSE, event.getSuccess());
            assertNotNull(event.getStackTrace());
            assertTrue(event.getStackTrace().contains("core op probe failure."));

            assertTrue(event.getData() instanceof CoreOperationEvent);
            CoreOperationEvent payload = (CoreOperationEvent) event.getData();
            assertEquals(CoreOperationKind.LIFECYCLE_STATE_CHANGED, payload.getKind());
            assertEquals("core-bootstrap", payload.getSubject());
            assertEquals("bootstrap-step", payload.getDetail());
            assertFalse(payload.isSuccess());
            assertEquals(LogStatus.EXCEPTION, payload.getLogStatus());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testEmitRejectionWithoutCauseProducesErrorResult() {
        EventCapture capture = attachCapture();

        try {
            CoreOperationEvent operationEvent = new CoreOperationEvent(
                CoreOperationKind.ROOT_PROTECTION_DENIED,
                "core-root",
                "denial-reason",
                false,
                LogStatus.WARNING
            );

            ProcessingResult<Boolean> result = CoreOperationEventEmitter.emit(
                false,
                LogStatus.WARNING,
                "core operation rejection probe.",
                null,
                null,
                operationEvent
            );

            // a rejection without a cause collapses to the quiet error
            // fabric — same shape as ProcessingResult.error(logStatus,
            // message)
            assertFalse(result.getSuccess());
            assertEquals(LogStatus.WARNING, result.getLogStatus());
            assertEquals("core operation rejection probe.", result.getMessage());

            List<LogEvent<?>> events = fetchEventsByMessage(capture, "core operation rejection probe.");
            assertEquals(1, events.size());
            assertEquals(LogEventCategory.CORE, events.get(0).getCategory());
            assertNull(events.get(0).getStackTrace());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testCoreOperationKindCoversManagementSurface() {
        // the kind vocabulary must cover every migrated management
        // surface named by section 03 D7 — 8 since a-03 added
        // BOOTSTRAP_ROLLBACK for the bootstrap-transaction rollback path
        assertEquals(8, CoreOperationKind.values().length);
        assertNotNull(CoreOperationKind.MODULE_REGISTERED);
        assertNotNull(CoreOperationKind.MODULE_REPLACED);
        assertNotNull(CoreOperationKind.MODULE_REMOVED);
        assertNotNull(CoreOperationKind.FIXED_ROOT_STORED);
        assertNotNull(CoreOperationKind.LIFECYCLE_STATE_CHANGED);
        assertNotNull(CoreOperationKind.SHUTDOWN_STEP);
        assertNotNull(CoreOperationKind.ROOT_PROTECTION_DENIED);
        assertNotNull(CoreOperationKind.BOOTSTRAP_ROLLBACK);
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

    // ambient log traffic may flow through the shared pipeline while the
    // capture is attached, so assertions always filter by the unique
    // probe message of the test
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

    private static final class EventCapture implements LxLogInterceptorInt {

        private final List<LogEvent<?>> EVENTS;

        public EventCapture() {
            this.EVENTS = new ArrayList<>();
        }

        @Override
        public String getInterceptorId() {
            return "core-op-event-capture";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            this.EVENTS.add(event);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }

    }

}
