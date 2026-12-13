package io.github.dp3510.core.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.LxPerformanceMonitorInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.debugging.FileLoggingController;

public class ShutdownController {

    private volatile static ShutdownHandler SHUTDOWN_HANDLER = new ShutdownHandler() {
        @Override
        public void shutdown(
            int status
        ) {
            System.exit(status);
        }
    };

    public static void setShutdownHandler(
        ShutdownHandler shutdownHandler
    ) {
        if (shutdownHandler == null)
            return;

        SHUTDOWN_HANDLER = shutdownHandler;
    }

    public static void resetToDefault() {
        SHUTDOWN_HANDLER = new ShutdownHandler() {
            @Override
            public void shutdown(
                int status
            ) {
                System.exit(status);
            }
        };
    }

    public static void shutdown(
        int status
    ) {
        LxPerformanceMonitorInt performanceMonitor = ModuleManager.getPerformanceMonitor();
        if (performanceMonitor != null)
            performanceMonitor.stop();

        FileLoggingController fileLoggingController = ModuleManager.getFileLoggingController();
        if (fileLoggingController != null)
            fileLoggingController.stopWithResult();

        SHUTDOWN_HANDLER.shutdown(status);
    }
}
