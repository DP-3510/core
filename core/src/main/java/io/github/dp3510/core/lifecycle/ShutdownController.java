package io.github.dp3510.core.lifecycle;
// java
// mvn
// own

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
        SHUTDOWN_HANDLER.shutdown(status);
    }
}
