package io.github.dp3510.core.tools.debugging;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.logging.LxLogRouterInt;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// CORE-1 — the LogEventCategory dimension: CORE-category events are
// created regardless of display config (never suppressed by the
// all-channels-off processor gate), are gated on the console only by
// DebuggingModule.CORE_EVENT_OUT_PUT (never by per-status toggles), and
// reach sinks through the 4-arg LxLogSinkInt.print overload; ROUTINE
// events keep the pre-category behavior byte-identical
public class LogEventCategoryTest {

    private LogOutputModule logOutput;
    private RecordingSink console;
    private LogEventRouterModule router;

    @BeforeEach
    public void setUp() {
        ModuleManager.setDebuggingModule(new DebuggingModule());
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
    public void testLogEventCategoryDefaultsToRoutine() {
        LogEvent<Object> routineEvent = new LogEvent<>(
            LogStatus.INFO,
            true,
            "routine probe.",
            null,
            null,
            null,
            false
        );
        assertEquals(LogEventCategory.ROUTINE, routineEvent.getCategory());

        // a null category on the full constructor falls back to ROUTINE
        LogEvent<Object> nullCategoryEvent = new LogEvent<>(
            null,
            LogStatus.INFO,
            true,
            "null category probe.",
            null,
            null,
            null,
            false,
            null
        );
        assertEquals(LogEventCategory.ROUTINE, nullCategoryEvent.getCategory());

        LogEvent<Object> coreEvent = new LogEvent<>(
            null,
            LogStatus.WARNING,
            false,
            "core probe.",
            null,
            null,
            null,
            false,
            LogEventCategory.CORE
        );
        assertEquals(LogEventCategory.CORE, coreEvent.getCategory());
        assertEquals(LogStatus.WARNING, coreEvent.getLogStatus());
    }

    @Test
    public void testCoreCategoryEventBypassesAllChannelsOffSuppression() {
        // every per-status console toggle off and file logging disabled:
        // a ROUTINE event is suppressed before routing, a CORE-category
        // event still reaches the router
        ModuleManager.setDebuggingModule(new DebuggingModule(0, false, false, false, false, false, false, false));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        RecordingRouter router = new RecordingRouter();
        LogEventPipelineModule pipeline = new LogEventPipelineModule(new LogEventGeneratorModule(), new LogEventProcessorModule(), router);

        LogEvent<Object> coreEvent = new LogEvent<>(
            null,
            LogStatus.WARNING,
            false,
            "core-category suppression probe.",
            null,
            null,
            null,
            false,
            LogEventCategory.CORE
        );

        ProcessingResult<Boolean> coreResult = pipeline.emit(coreEvent);
        assertTrue(coreResult.getSuccess(), "A CORE-category event must bypass the all-channels-off suppression.");
        assertEquals(1, router.events.size());
        assertEquals(LogEventCategory.CORE, router.events.get(0).getCategory());

        ProcessingResult<Boolean> routineResult = pipeline.emitRaw(LogStatus.WARNING, false, "routine suppression probe.", null, null, null, false);
        assertFalse(routineResult.getSuccess(), "ROUTINE suppression must be unchanged.");
        assertEquals(1, router.events.size(), "The suppressed ROUTINE event must not reach the router.");
    }

    @Test
    public void testInterceptorSeesCoreCategoryEventBeforeProcessor() {
        ModuleManager.setDebuggingModule(new DebuggingModule(0, false, false, false, false, false, false, false));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        List<LogEventCategory> interceptedCategories = new ArrayList<>();
        RecordingInterceptor interceptor = new RecordingInterceptor("category-probe-interceptor", interceptedCategories);

        RecordingRouter router = new RecordingRouter();
        LogEventPipelineModule pipeline = new LogEventPipelineModule(new LogEventGeneratorModule(), new LogEventProcessorModule(), router);
        assertTrue(pipeline.registerInterceptor(interceptor).getSuccess());

        LogEvent<Object> coreEvent = new LogEvent<>(
            null,
            LogStatus.ERROR,
            false,
            "interceptor core probe.",
            null,
            null,
            null,
            false,
            LogEventCategory.CORE
        );

        assertTrue(pipeline.emit(coreEvent).getSuccess());
        assertEquals(1, interceptedCategories.size());
        assertEquals(LogEventCategory.CORE, interceptedCategories.get(0), "The interceptor chain runs before the processor and must see the CORE category.");
        assertEquals(1, router.events.size());

        // a suppressed ROUTINE event still passes the interceptor first —
        // proving the interceptor stage precedes the processor stage
        interceptedCategories.clear();
        pipeline.emitRaw(LogStatus.ERROR, false, "interceptor routine probe.", null, null, null, false);
        assertEquals(1, interceptedCategories.size());
        assertEquals(LogEventCategory.ROUTINE, interceptedCategories.get(0));
        assertEquals(1, router.events.size(), "The suppressed ROUTINE event must not reach the router.");
    }

    @Test
    public void testCoreCategoryConsoleOutputGatedByCoreEventAndStatusToggles() {
        // all per-status toggles off and the dedicated CORE-event console
        // toggle off: the CORE event produces no console line but still
        // reaches the named route sink with its category
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, false, false, false, false, false, false, false));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        CategoryRecordingSink routeSink = new CategoryRecordingSink();
        assertTrue(this.router.registerRoute("core-1-category-probe", routeSink).getSuccess());

        LogEvent<Object> coreEvent = new LogEvent<>(
            null,
            LogStatus.WARNING,
            false,
            "mat07-core-console-muted",
            null,
            null,
            null,
            false,
            LogEventCategory.CORE
        );

        assertTrue(this.router.route(coreEvent).getSuccess());
        assertEquals(0, this.console.countMarkerLines("mat07-core-console-muted"), "CORE_EVENT_OUT_PUT=false must mute the console route for CORE-category events.");
        // c-04: named route sinks dispatch through the async route
        // dispatcher — await bounded delivery before asserting
        awaitRouteLines(routeSink, 1);
        assertEquals(1, routeSink.LINES.size(), "Named route sinks still receive the routed line.");
        assertEquals(LogEventCategory.CORE, routeSink.LINES.get(0).category);

        // with the dedicated toggle on AND the per-status WARNING toggle on,
        // the same event reaches the console — CORE events need both
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, false, false, false, true, false, false));

        LogEvent<Object> secondCoreEvent = new LogEvent<>(
            null,
            LogStatus.WARNING,
            false,
            "mat07-core-console-live",
            null,
            null,
            null,
            false,
            LogEventCategory.CORE
        );

        assertTrue(this.router.route(secondCoreEvent).getSuccess());
        assertEquals(1, this.console.countMarkerLines("mat07-core-console-live"), "CORE_EVENT_OUT_PUT=true must enable the console route for CORE-category events.");

        // a ROUTINE WARNING with every per-status toggle off stays muted —
        // the dedicated CORE-event toggle never leaks into ROUTINE policy
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, false, false, false, false, false, false));

        LogEvent<Object> routineEvent = new LogEvent<>(
            null,
            LogStatus.WARNING,
            false,
            "mat07-routine-console-muted",
            null,
            null,
            null,
            false,
            LogEventCategory.ROUTINE
        );

        assertTrue(this.router.route(routineEvent).getSuccess());
        assertEquals(0, this.console.countMarkerLines("mat07-routine-console-muted"), "ROUTINE console gating must stay per-status.");
        awaitRouteLines(routeSink, 3);
        assertEquals(3, routeSink.LINES.size());
        assertEquals(LogEventCategory.ROUTINE, routeSink.LINES.get(2).category);
    }

    @Test
    public void testSinkReceivesCategoryThroughFourArgOverload() {
        CategoryRecordingSink routeSink = new CategoryRecordingSink();
        CategoryRecordingSink fileSink = new CategoryRecordingSink();
        this.logOutput.setFileSink(fileSink);

        assertTrue(this.router.registerRoute("core-1-sink-category", routeSink).getSuccess());

        LogEvent<Object> coreEvent = new LogEvent<>(
            null,
            LogStatus.SECURITY,
            false,
            "mat07-sink-category-core",
            null,
            null,
            null,
            false,
            LogEventCategory.CORE
        );
        assertTrue(this.router.route(coreEvent).getSuccess());

        LogEvent<Object> routineEvent = new LogEvent<>(
            null,
            LogStatus.INFO,
            true,
            "mat07-sink-category-routine",
            null,
            null,
            null,
            false,
            LogEventCategory.ROUTINE
        );
        assertTrue(this.router.route(routineEvent).getSuccess());

        awaitRouteLines(routeSink, 2);
        assertEquals(2, routeSink.LINES.size());
        assertEquals(LogEventCategory.CORE, routeSink.LINES.get(0).category);
        assertEquals(LogStatus.SECURITY, routeSink.LINES.get(0).logStatus);
        assertEquals(LogEventCategory.ROUTINE, routeSink.LINES.get(1).category);
        assertEquals(LogStatus.INFO, routeSink.LINES.get(1).logStatus);

        assertEquals(2, fileSink.LINES.size(), "The file sink must receive the same events through the 4-arg overload.");
        assertEquals(LogEventCategory.CORE, fileSink.LINES.get(0).category);
        assertEquals(LogEventCategory.ROUTINE, fileSink.LINES.get(1).category);
    }

    // c-04 support — route sinks are delivered by the async route
    // dispatcher; poll with a bounded deadline (CategoryRecordingSink
    // uses CopyOnWriteArrayList so cross-thread visibility is safe)
    private static void awaitRouteLines(
        CategoryRecordingSink sink,
        int expected
    ) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        try {
            while (sink.LINES.size() < expected && System.nanoTime() < deadline)
                Thread.sleep(10);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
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

    private static final class RecordedCategoryLine {

        private final String text;
        private final boolean errorStream;
        private final LogStatus logStatus;
        private final LogEventCategory category;

        private RecordedCategoryLine(
            String text,
            boolean errorStream,
            LogStatus logStatus,
            LogEventCategory category
        ) {
            this.text = text;
            this.errorStream = errorStream;
            this.logStatus = logStatus;
            this.category = category;
        }

    }

    private static final class RecordingSink implements LxLogSinkInt {

        private final List<RecordedLine> LINES;

        public RecordingSink() {
            this.LINES = new ArrayList<>();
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

        // the console sink observes the shared LogOutputModule singleton,
        // so ambient log traffic from unrelated producers/threads may be
        // recorded alongside this test's lines — assertions must count
        // only their own message markers (same approach as
        // LogEventRouterModuleTest.countMarkerLines)
        public int countMarkerLines(
            String marker
        ) {
            int count = 0;
            for (int i = 0; i < this.LINES.size(); i++) {
                RecordedLine line = this.LINES.get(i);
                if (line.text != null && line.text.contains(marker))
                    count++;
            }

            return count;
        }

    }

    private static final class CategoryRecordingSink implements LxLogSinkInt {

        private final List<RecordedCategoryLine> LINES;

        public CategoryRecordingSink() {
            // CopyOnWriteArrayList: route sinks are written by the async
            // route dispatcher thread while tests read on the caller
            // thread (c-04)
            this.LINES = new CopyOnWriteArrayList<>();
        }

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            this.LINES.add(new RecordedCategoryLine(output, errorStream, null, null));
        }

        @Override
        public void print(
            String output,
            boolean errorStream,
            LogStatus logStatus,
            LogEventCategory category
        ) {
            this.LINES.add(new RecordedCategoryLine(output, errorStream, logStatus, category));
        }

    }

    private static final class RecordingRouter implements LxLogRouterInt {

        private final List<LogEvent<?>> events;

        public RecordingRouter() {
            this.events = new ArrayList<>();
        }

        @Override
        public ProcessingResult<Boolean> registerRoute(
            String routeKey,
            LxLogSinkInt sink
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "route registered.", true);
        }

        @Override
        public ProcessingResult<Boolean> unregisterRoute(
            String routeKey
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "route unregistered.", true);
        }

        @Override
        public ProcessingResult<Boolean> route(
            LogEvent<?> event
        ) {
            this.events.add(event);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event routed.", true);
        }

    }

    private static final class RecordingInterceptor implements LxLogInterceptorInt {

        private final String interceptorId;
        private final List<LogEventCategory> interceptedCategories;

        public RecordingInterceptor(
            String interceptorId,
            List<LogEventCategory> interceptedCategories
        ) {
            this.interceptorId = interceptorId;
            this.interceptedCategories = interceptedCategories;
        }

        @Override
        public String getInterceptorId() {
            return this.interceptorId;
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            this.interceptedCategories.add(event.getCategory());
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }

    }

}
