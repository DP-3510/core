package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("concurrency")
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
        FileLoggingControllerModule controller = ModuleManager.getFileLoggingControllerModule();
        if (controller != null)
            controller.close();

        ModuleManager.setFileLoggingModule(new FileLoggingModule());
        ModuleManager.setFileLoggingControllerModule(null);

        System.setOut(this.realOutStream);
        System.setErr(this.realErrStream);
    }

    @Test
    public void testFileLoggingShutdownDoesNotDeadlockAgainstConcurrentLoggingProducer() throws Exception {
        // the console streams are redirected into byte sinks so the whole
        // capture/write path stays inside the test; the producer mimics a
        // still-running command thread during shutdown: every LogOutputModule.getInstance().print
        // holds OUTPUT_LOCK and then blocks on CAPTURE_LOCK inside
        // appendCapturedBytes and on the FileLogSinkModule monitor, while the
        // shutdown path holds LIFECYCLE_LOCK, CAPTURE_LOCK and the sink
        // monitor; no ProcessingResult may be constructed while any of those
        // locks is held (the verified CAPTURE_LOCK/OUTPUT_LOCK ABBA deadlock)
        System.setOut(new PrintStream(new ByteArrayOutputStream(), true));
        System.setErr(new PrintStream(new ByteArrayOutputStream(), true));

        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            true,
            true,
            true,
            true,
            true,
            true,
            true,
            "terminal-session.log",
            "tasks",
            true
        );
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        for (int cycle = 0; cycle < 5; cycle++) {
            FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
            ProcessingResult<Boolean> startResult = controller.start();
            assertTrue(startResult.getSuccess());
            ModuleManager.setFileLoggingControllerModule(controller);

            final AtomicBoolean producerRunning = new AtomicBoolean(true);
            Thread producerThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (producerRunning.get()) {
                        LogOutputModule.getInstance().print("producer-heartbeat-line", false);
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
                    stopResultReference.set(controller.stop());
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
