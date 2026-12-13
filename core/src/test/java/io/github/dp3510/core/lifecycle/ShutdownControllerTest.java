package io.github.dp3510.core.lifecycle;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.LxPerformanceMonitorInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.debugging.FileLoggingController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ShutdownControllerTest {

    private final LxPerformanceMonitorInt originalPerformanceMonitor = ModuleManager.getPerformanceMonitor();
    private final FileLoggingController originalFileLoggingController = ModuleManager.getFileLoggingController();

    @AfterEach
    public void restoreRuntimeState() {
        ShutdownController.resetToDefault();
        ModuleManager.setPerformanceMonitor(this.originalPerformanceMonitor);
        ModuleManager.setFileLoggingController(this.originalFileLoggingController);
    }

    // SUPPORT
    private static class RecordingShutdownHandler implements ShutdownHandler {

        public final List<String> events;
        public int receivedStatus = -1;

        public RecordingShutdownHandler(
            List<String> events
        ) {
            this.events = events;
        }

        @Override
        public void shutdown(
            int status
        ) {
            this.events.add("handler-exit");
            this.receivedStatus = status;
        }
    }

    private static class RecordingPerformanceMonitor implements LxPerformanceMonitorInt {

        public final List<String> events;
        public boolean active = true;

        public RecordingPerformanceMonitor(
            List<String> events
        ) {
            this.events = events;
        }

        @Override
        public ProcessingResult<LxPerformanceMonitorInt> processing() {
            this.active = true;
            return ProcessingResult.success(LogStatus.INFO, "The test performance monitor was started.", this);
        }

        @Override
        public ProcessingResult<Boolean> stop() {
            this.events.add("monitor-stop");
            if (!this.active)
                return ProcessingResult.error(LogStatus.WARNING, "Cannot stop the test performance monitor because it is not active.");

            this.active = false;
            return ProcessingResult.success(LogStatus.INFO, "The test performance monitor was stopped.", true);
        }

        @Override
        public boolean isActive() { return this.active; }
    }

    // TESTS
    @Test
    public void testShutdownStopsPerformanceMonitorBeforeHandlerExit() {
        ModuleManager.setFileLoggingController(null);

        List<String> events = new ArrayList<String>();
        RecordingPerformanceMonitor monitor = new RecordingPerformanceMonitor(events);
        ModuleManager.setPerformanceMonitor(monitor);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownController.setShutdownHandler(handler);

        ShutdownController.shutdown(0);

        assertEquals(2, events.size());
        assertEquals("monitor-stop", events.get(0));
        assertEquals("handler-exit", events.get(1));
        assertEquals(0, handler.receivedStatus);
    }

    @Test
    public void testShutdownWithoutPerformanceMonitorStillRunsHandler() {
        ModuleManager.setFileLoggingController(null);
        ModuleManager.setPerformanceMonitor(null);

        List<String> events = new ArrayList<String>();
        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownController.setShutdownHandler(handler);

        ShutdownController.shutdown(3);

        assertEquals(1, events.size());
        assertEquals("handler-exit", events.get(0));
        assertEquals(3, handler.receivedStatus);
    }

    @Test
    public void testShutdownProceedsWhenMonitorStopReportsNotActive() {
        ModuleManager.setFileLoggingController(null);

        List<String> events = new ArrayList<String>();
        RecordingPerformanceMonitor monitor = new RecordingPerformanceMonitor(events);
        monitor.active = false;
        ModuleManager.setPerformanceMonitor(monitor);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownController.setShutdownHandler(handler);

        ShutdownController.shutdown(0);

        // the inactive-monitor WARNING result is not escalated; shutdown continues
        assertEquals(2, events.size());
        assertEquals("monitor-stop", events.get(0));
        assertEquals("handler-exit", events.get(1));
        assertEquals(0, handler.receivedStatus);
    }
}
