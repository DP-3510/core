package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class TerminalSessionCaptureDeadlockTest {

    @TempDir
    Path tempDir;

    private PrintStream realOutStream;
    private PrintStream realErrStream;

    @BeforeEach
    public void saveConsoleStreams() {
        this.realOutStream = System.out;
        this.realErrStream = System.err;
    }

    @AfterEach
    public void restoreConsoleStreams() {
        FileLoggingController controller = ModuleManager.getFileLoggingController();
        if (controller != null)
            controller.close();

        ModuleManager.setFileLoggingConfigurations(new FileLoggingConfigurations());
        ModuleManager.setFileLoggingController(null);

        System.setOut(this.realOutStream);
        System.setErr(this.realErrStream);
    }

    @Test
    public void testFileLoggingShutdownDoesNotDeadlockAgainstConcurrentLoggingProducer() throws Exception {
        // the console streams are redirected into byte sinks so the whole
        // capture/write path stays inside the test; the producer mimics a
        // still-running command thread during shutdown: every LogOutput.print
        // holds OUTPUT_LOCK and then blocks on CAPTURE_LOCK inside
        // appendCapturedBytes and on the FileLogSink monitor, while the
        // shutdown path holds LIFECYCLE_LOCK, CAPTURE_LOCK and the sink
        // monitor; no ProcessingResult may be constructed while any of those
        // locks is held (the verified CAPTURE_LOCK/OUTPUT_LOCK ABBA deadlock)
        System.setOut(new PrintStream(new ByteArrayOutputStream(), true));
        System.setErr(new PrintStream(new ByteArrayOutputStream(), true));

        FileLoggingConfigurations configurations = new FileLoggingConfigurations(
            true,
            tempDir.toString(),
            FileLoggingConfigurations.MODE_ALL_IN_ONE,
            "core.log",
            true,
            true,
            true,
            true,
            true,
            true,
            true,
            "terminal-session.log"
        );
        ModuleManager.setFileLoggingConfigurations(configurations);

        for (int cycle = 0; cycle < 5; cycle++) {
            FileLoggingController controller = new FileLoggingController(configurations);
            ProcessingResult<Boolean> startResult = controller.startWithResult();
            assertTrue(startResult.getSuccess());
            ModuleManager.setFileLoggingController(controller);

            final AtomicBoolean producerRunning = new AtomicBoolean(true);
            Thread producerThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (producerRunning.get()) {
                        LogOutput.print("producer-heartbeat-line", false);
                        ProcessingResult.success(LogStatus.MESSAGE, "producer-result-line");
                        System.out.println("producer-console-line");
                    }
                }
            });
            producerThread.setDaemon(true);
            producerThread.start();

            final AtomicReference<ProcessingResult<Boolean>> stopResultReference = new AtomicReference<>();
            Thread stopThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    stopResultReference.set(controller.stopWithResult());
                }
            });
            stopThread.setDaemon(true);
            stopThread.start();

            stopThread.join(15000);
            producerRunning.set(false);
            producerThread.join(5000);

            assertFalse(stopThread.isAlive(), "File logging shutdown deadlocked against a concurrent logging producer at cycle [" + cycle + "].");
            assertNotNull(stopResultReference.get());
            assertTrue(stopResultReference.get().getSuccess());
            assertTrue(stopResultReference.get().getData());
        }
    }
}
