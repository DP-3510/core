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
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.logging.LxLogRouterInt;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class LogEventPipelineModuleTest {

    @AfterEach
    public void tearDown() {
        ModuleManager.setDebuggingModule(new DebuggingModule());
        ModuleManager.setFileLoggingModule(new FileLoggingModule());
    }

    @Test
    public void testGeneratedEventReachesRouterWithMetadataIntact() {
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, true, true, true));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        RecordingRouter router = new RecordingRouter();
        LogEventPipelineModule pipeline = new LogEventPipelineModule(new LogEventGeneratorModule(), new LogEventProcessorModule(), router);

        Object payload = new Object();
        ProcessingResult<Boolean> emitResult = pipeline.emitRaw(LogStatus.MESSAGE, true, "metadata probe.", "caller.context", payload, "stack trace text", true);

        assertTrue(emitResult.getSuccess());
        assertEquals(1, router.events.size());

        LogEvent<?> event = router.events.get(0);
        assertEquals(LogStatus.MESSAGE, event.getLogStatus());
        assertEquals(Boolean.TRUE, event.getSuccess());
        assertEquals("metadata probe.", event.getMessage());
        assertEquals("caller.context", event.getCallerContext());
        assertSame(payload, event.getData());
        assertEquals("stack trace text", event.getStackTrace());
        assertTrue(event.isDataOutput());
        assertNotNull(event.getCreatedAt());
    }

    @Test
    public void testInterceptorsRunInRegistrationOrder() {
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, true, true, true));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        List<String> invocationOrder = new ArrayList<>();
        RecordingInterceptor first = new RecordingInterceptor("first-interceptor", invocationOrder, null);
        RecordingInterceptor second = new RecordingInterceptor("second-interceptor", invocationOrder, null);

        LogEventPipelineModule pipeline = new LogEventPipelineModule(new LogEventGeneratorModule(), new LogEventProcessorModule(), new RecordingRouter());
        assertTrue(pipeline.registerInterceptor(first).getSuccess());
        assertTrue(pipeline.registerInterceptor(second).getSuccess());

        pipeline.emitRaw(LogStatus.INFO, true, "order probe.", null, null, null, false);

        assertEquals(2, invocationOrder.size());
        assertEquals("first-interceptor", invocationOrder.get(0));
        assertEquals("second-interceptor", invocationOrder.get(1));
    }

    @Test
    public void testInterceptorErrorResultDropsEventBeforeRouting() {
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, true, true, true));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        RecordingRouter router = new RecordingRouter();
        RecordingInterceptor dropping = new RecordingInterceptor("dropping-interceptor", new ArrayList<>(), ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "dropped by test interceptor."));

        LogEventPipelineModule pipeline = new LogEventPipelineModule(new LogEventGeneratorModule(), new LogEventProcessorModule(), router);
        pipeline.registerInterceptor(dropping);

        ProcessingResult<Boolean> emitResult = pipeline.emitRaw(LogStatus.MESSAGE, true, "dropped probe.", null, null, null, false);

        assertFalse(emitResult.getSuccess());
        assertEquals(0, router.events.size());
    }

    @Test
    public void testInterceptorReplacementEventReachesRouter() {
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, true, true, true));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        RecordingRouter router = new RecordingRouter();
        LogEventPipelineModule pipeline = new LogEventPipelineModule(new LogEventGeneratorModule(), new LogEventProcessorModule(), router);
        pipeline.registerInterceptor(new ReplacementInterceptor());

        pipeline.emitRaw(LogStatus.MESSAGE, true, "original message.", null, null, null, false);

        assertEquals(1, router.events.size());
        assertEquals("replaced message.", router.events.get(0).getMessage());
    }

    @Test
    public void testProcessorSuppressesEventWhenAllOutputsDisabled() {
        ModuleManager.setDebuggingModule(new DebuggingModule(0, false, false, false, false, false, false));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        RecordingRouter router = new RecordingRouter();
        LogEventPipelineModule pipeline = new LogEventPipelineModule(new LogEventGeneratorModule(), new LogEventProcessorModule(), router);

        ProcessingResult<Boolean> emitResult = pipeline.emitRaw(LogStatus.ERROR, false, "suppressed probe.", null, null, null, false);

        assertFalse(emitResult.getSuccess());
        assertEquals(0, router.events.size());
    }

    @Test
    public void testProcessorPassesEventWhenOnlyFileOutputEnabled() {
        ModuleManager.setDebuggingModule(new DebuggingModule(0, false, false, false, false, false, false));
        ModuleManager.setFileLoggingModule(new FileLoggingModule(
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
        ));

        RecordingRouter router = new RecordingRouter();
        LogEventPipelineModule pipeline = new LogEventPipelineModule(new LogEventGeneratorModule(), new LogEventProcessorModule(), router);

        ProcessingResult<Boolean> emitResult = pipeline.emitRaw(LogStatus.WARNING, true, "file-only probe.", null, null, null, false);

        assertTrue(emitResult.getSuccess());
        assertEquals(1, router.events.size());
        assertEquals(LogStatus.WARNING, router.events.get(0).getLogStatus());
    }

    @Test
    public void testCoreEventRoutesOnlyWhenCoreOutputEnabled() {
        // CORE_OUT_PUT is the first toggle of the 8-arg DebuggingModule ctor;
        // with it the only enabled channel the CORE event must pass the
        // output policy and reach the router
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, false, false, false, false, false, false));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        RecordingRouter router = new RecordingRouter();
        LogEventPipelineModule pipeline = new LogEventPipelineModule(new LogEventGeneratorModule(), new LogEventProcessorModule(), router);

        ProcessingResult<Boolean> emitResult = pipeline.emitRaw(LogStatus.CORE, true, "core milestone probe.", null, null, null, false);

        assertTrue(emitResult.getSuccess());
        assertEquals(1, router.events.size());
        assertEquals(LogStatus.CORE, router.events.get(0).getLogStatus());
        assertEquals("core milestone probe.", router.events.get(0).getMessage());

        // same event with the CORE toggle off is suppressed before routing
        ModuleManager.setDebuggingModule(new DebuggingModule(0, false, true, true, true, true, true, true));

        ProcessingResult<Boolean> suppressedResult = pipeline.emitRaw(LogStatus.CORE, true, "muted core probe.", null, null, null, false);

        assertFalse(suppressedResult.getSuccess());
        assertEquals(1, router.events.size());
    }

    // INNER CLASSES
    private static class RecordingRouter implements LxLogRouterInt {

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
            events.add(event);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event routed.", true);
        }
    }

    private static class RecordingInterceptor implements LxLogInterceptorInt {

        private final String interceptorId;
        private final List<String> invocationOrder;
        private final ProcessingResult<LogEvent<?>> forcedResult;

        public RecordingInterceptor(
            String interceptorId,
            List<String> invocationOrder,
            ProcessingResult<LogEvent<?>> forcedResult
        ) {
            this.interceptorId = interceptorId;
            this.invocationOrder = invocationOrder;
            this.forcedResult = forcedResult;
        }

        @Override
        public String getInterceptorId() {
            return this.interceptorId;
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            invocationOrder.add(this.interceptorId);

            if (this.forcedResult != null)
                return this.forcedResult;

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }
    }

    private static class ReplacementInterceptor implements LxLogInterceptorInt {

        @Override
        public String getInterceptorId() {
            return "replacement-interceptor";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            LogEvent<?> replacement = new LogEvent<>(event.getCreatedAt(), event.getLogStatus(), event.getSuccess(), "replaced message.", event.getCallerContext(), event.getData(), event.getStackTrace(), event.isDataOutput());

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event replaced.", replacement);
        }
    }
}
