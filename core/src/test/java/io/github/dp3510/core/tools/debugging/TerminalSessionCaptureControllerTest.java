package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.progress.TransientProgressFooterController;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class TerminalSessionCaptureControllerTest {

    @TempDir
    Path tempDir;

    private PrintStream realOutStream;
    private PrintStream realErrStream;

    private final List<TerminalSessionCaptureController> startedControllers;
    private final List<TransientProgressFooterController> startedFooterControllers;

    public TerminalSessionCaptureControllerTest() {
        this.startedControllers = new ArrayList<>();
        this.startedFooterControllers = new ArrayList<>();
    }

    @BeforeEach
    public void saveConsoleStreams() {
        this.realOutStream = System.out;
        this.realErrStream = System.err;
    }

    @AfterEach
    public void restoreConsoleStreams() {
        for (int i = 0; i < this.startedControllers.size(); i++) {
            TerminalSessionCaptureController controller = this.startedControllers.get(i);
            if (controller.isCaptureActive())
                controller.stop();
        }

        for (int i = 0; i < this.startedFooterControllers.size(); i++) {
            TransientProgressFooterController footerController = this.startedFooterControllers.get(i);
            if (footerController.fetchSessionCommitted() == false)
                footerController.commit();
        }

        System.setOut(this.realOutStream);
        System.setErr(this.realErrStream);
    }

    @Test
    public void testCapturedConsoleOutputIsSanitizedAndMultibyteSafe() throws Exception {
        ByteArrayOutputStream downstreamOutBytes = new ByteArrayOutputStream();
        ByteArrayOutputStream downstreamErrBytes = new ByteArrayOutputStream();
        PrintStream testOutStream = new PrintStream(downstreamOutBytes, true);
        PrintStream testErrStream = new PrintStream(downstreamErrBytes, true);
        System.setOut(testOutStream);
        System.setErr(testErrStream);

        TerminalSessionCaptureController controller = startCapture("session-mirror.log");

        System.out.print("\u001B[31mred-text\u001B[0m");
        System.out.print("\u001B]8;;https://example.com\u0007link\u001B]8;;\u0007");
        System.out.print("\rprogress-frame-one\r");
        System.out.print("\rprogress-frame-two\r");
        System.out.flush();

        // the euro sign is written byte-by-byte so its UTF-8 sequence is split
        // across single-byte writes and must be reassembled by the decoder
        System.out.write(0xE2);
        System.out.write(0x82);
        System.out.write(0xAC);
        System.out.println(" split-euro-done");
        System.err.println("error-stream-line");

        controller.recordUserInput("$ help", "command");
        controller.recordUserInput("s3cr3t-value", "command-answer");
        controller.recordUserInput("junk input", "invalid");

        assertTrue(controller.stop().getSuccess());

        Path sessionFile = tempDir.resolve("session-mirror.log");
        assertTrue(Files.exists(sessionFile));

        String content = new String(Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);

        assertTrue(content.contains("red-text"));
        assertTrue(content.contains("link"));
        assertTrue(content.contains("progress-frame-one"));
        assertTrue(content.contains("progress-frame-two"));
        assertTrue(content.contains("€"));
        assertTrue(content.contains("split-euro-done"));
        assertTrue(content.contains("error-stream-line"));
        assertTrue(content.contains("[user-input:command] $ help"));
        assertTrue(content.contains("[user-input:command-answer] s3cr3t-value"));
        assertTrue(content.contains("[user-input:invalid] junk input"));

        // no escape or control bytes are persisted; \r frames became line breaks
        assertFalse(content.contains("\u001B"));
        assertTrue(content.contains("\nprogress-frame-one\n"));
        assertTrue(content.contains("\nprogress-frame-two\n"));

        // the console streams still received the raw bytes untouched
        String downstreamOutContent = new String(downstreamOutBytes.toByteArray(), StandardCharsets.UTF_8);
        assertTrue(downstreamOutContent.contains("\u001B[31mred-text"));
        String downstreamErrContent = new String(downstreamErrBytes.toByteArray(), StandardCharsets.UTF_8);
        assertTrue(downstreamErrContent.contains("error-stream-line"));

        // the original streams are restored when the capture wrapper is stopped
        assertSame(testOutStream, System.out);
        assertSame(testErrStream, System.err);
    }

    @Test
    public void testDisabledCaptureLeavesStreamsUntouched() {
        PrintStream beforeOutStream = System.out;
        PrintStream beforeErrStream = System.err;

        FileLoggingConfigurations disabledConfigurations = new FileLoggingConfigurations(
            true,
            tempDir.toString(),
            FileLoggingConfigurations.MODE_ALL_IN_ONE,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true,
            false,
            "terminal-session.log"
        );

        TerminalSessionCaptureController controller = new TerminalSessionCaptureController();
        ProcessingResult<Boolean> startResult = controller.start(disabledConfigurations, tempDir);

        assertTrue(startResult.getSuccess());
        assertFalse(startResult.getData());
        assertSame(beforeOutStream, System.out);
        assertSame(beforeErrStream, System.err);
        assertFalse(controller.isCaptureActive());

        // recording input on an inactive controller is a successful no-op
        ProcessingResult<Boolean> recordResult = controller.recordUserInput("$ help", "command");
        assertTrue(recordResult.getSuccess());
        assertFalse(recordResult.getData());

        assertFalse(controller.start(null, "session.log").getSuccess());
        assertFalse(controller.start(tempDir, null).getSuccess());
        assertFalse(controller.recordUserInput(null, "command").getSuccess());
        assertFalse(controller.recordUserInput("$ help", null).getSuccess());

        assertFalse(Files.exists(tempDir.resolve("terminal-session.log")));
    }

    @Test
    public void testRecordSessionEntryAppendsSanitizedEntry() throws Exception {
        ByteArrayOutputStream downstreamBytes = new ByteArrayOutputStream();
        System.setOut(new PrintStream(downstreamBytes, true));
        System.setErr(new PrintStream(new ByteArrayOutputStream(), true));

        TerminalSessionCaptureController controller = startCapture("session-entry.log");

        ProcessingResult<Boolean> recordResult = controller.recordSessionEntry("[perf-stats] 2026-12-14 10:00:00.000 perf [cpu 12%]");
        assertTrue(recordResult.getSuccess());
        assertTrue(recordResult.getData());

        // ANSI/C0 bytes inside the entry are sanitized before persisting
        ProcessingResult<Boolean> dirtyResult = controller.recordSessionEntry("\u001B[31m[perf-stats] dirty-line\u001B[0m");
        assertTrue(dirtyResult.getSuccess());
        assertTrue(dirtyResult.getData());

        assertTrue(controller.stop().getSuccess());

        String content = new String(Files.readAllBytes(tempDir.resolve("session-entry.log")), StandardCharsets.UTF_8);
        assertTrue(content.contains("[perf-stats] 2026-12-14 10:00:00.000 perf [cpu 12%]"));
        assertTrue(content.contains("[perf-stats] dirty-line"));
        assertFalse(content.contains("\u001B"));
    }

    @Test
    public void testRecordSessionEntryOnInactiveCaptureIsNoOp() {
        TerminalSessionCaptureController controller = new TerminalSessionCaptureController();

        // recording an entry on an inactive controller is a successful no-op
        ProcessingResult<Boolean> inactiveResult = controller.recordSessionEntry("[perf-stats] entry");
        assertTrue(inactiveResult.getSuccess());
        assertFalse(inactiveResult.getData());

        assertFalse(controller.recordSessionEntry(null).getSuccess());
        assertFalse(controller.recordSessionEntry("").getSuccess());
    }

    @Test
    public void testCaptureDirectWriteAppendsOnlyForNonCaptureTargets() throws Exception {
        ByteArrayOutputStream plainTargetBytes = new ByteArrayOutputStream();
        PrintStream plainTargetStream = new PrintStream(plainTargetBytes, true);

        // without an active controller the bypass write is a no-op
        ProcessingResult<Boolean> inactiveResult = TerminalSessionCaptureController.captureDirectWrite(plainTargetStream, "early-bypass-line", false);
        assertTrue(inactiveResult.getSuccess());
        assertFalse(inactiveResult.getData());

        ByteArrayOutputStream downstreamBytes = new ByteArrayOutputStream();
        System.setOut(new PrintStream(downstreamBytes, true));

        TerminalSessionCaptureController controller = startCapture("direct-write.log");

        // a plain pre-capture stream target is appended explicitly
        TerminalSessionCaptureController.captureDirectWrite(plainTargetStream, "bypass-line", false);

        // bytes written through the live capture stream are already captured;
        // the bypass hook must not add a second copy
        System.out.println("via-system-out-line");
        TerminalSessionCaptureController.captureDirectWrite(System.out, "self-target-line", false);

        assertTrue(controller.stop().getSuccess());

        String content = new String(Files.readAllBytes(tempDir.resolve("direct-write.log")), StandardCharsets.UTF_8);
        assertTrue(content.contains("bypass-line"));
        assertTrue(content.contains("via-system-out-line"));
        assertFalse(content.contains("self-target-line"));
        assertEquals(1, countOccurrences(content, "via-system-out-line"));
    }

    @Test
    public void testCaptureDirectWriteWithoutActiveCaptureHasNoSideEffects() {
        ByteArrayOutputStream targetBytes = new ByteArrayOutputStream();
        PrintStream targetStream = new PrintStream(targetBytes, true);

        // no capture controller was ever started: the fast path is a pure no-op
        ProcessingResult<Boolean> inactiveResult = TerminalSessionCaptureController.captureDirectWrite(targetStream, "inactive-fragment", false);
        assertTrue(inactiveResult.getSuccess());
        assertFalse(inactiveResult.getData());

        ProcessingResult<Boolean> repeatedResult = TerminalSessionCaptureController.captureDirectWrite(targetStream, "inactive-fragment", false);
        assertTrue(repeatedResult.getSuccess());
        assertFalse(repeatedResult.getData());

        // nothing reached the target stream and no session file was created
        assertEquals(0, targetBytes.size());
        String[] createdFiles = tempDir.toFile().list();
        assertTrue(createdFiles == null || createdFiles.length == 0);
    }

    @Test
    public void testStopKeepsInertPassThroughWhenOuterWrapperInstalled() throws Exception {
        ByteArrayOutputStream downstreamBytes = new ByteArrayOutputStream();
        PrintStream testOutStream = new PrintStream(downstreamBytes, true);
        System.setOut(testOutStream);

        TerminalSessionCaptureController controller = startCapture("pass-through.log");
        System.out.println("before-stop-line");

        // an outer wrapper installed on top of the capture stream (the console or
        // footer wrapper case) must keep the capture stream in the chain
        PrintStream outerWrapperStream = new PrintStream(System.out, true);
        System.setOut(outerWrapperStream);

        assertTrue(controller.stop().getSuccess());

        // the capture wrapper was not the installed stream, so System.out keeps
        // pointing at the outer wrapper and still forwards every byte downstream
        assertNotSame(testOutStream, System.out);
        System.out.println("after-stop-line");

        String content = new String(Files.readAllBytes(tempDir.resolve("pass-through.log")), StandardCharsets.UTF_8);
        assertTrue(content.contains("before-stop-line"));
        assertFalse(content.contains("after-stop-line"));

        String downstreamContent = new String(downstreamBytes.toByteArray(), StandardCharsets.UTF_8);
        assertTrue(downstreamContent.contains("before-stop-line"));
        assertTrue(downstreamContent.contains("after-stop-line"));

        System.setOut(testOutStream);
    }

    @Test
    public void testFooterInstalledBeforeCaptureDoesNotDoubleCaptureAppBytes() throws Exception {
        ByteArrayOutputStream downstreamBytes = new ByteArrayOutputStream();
        PrintStream testOutStream = new PrintStream(downstreamBytes, true);
        PrintStream testErrStream = new PrintStream(new ByteArrayOutputStream(), true);
        System.setOut(testOutStream);
        System.setErr(testErrStream);

        // footer-first ordering: the footer session wraps System.out BEFORE the
        // capture controller starts, so its ORIGINAL_STREAM is a plain
        // pre-capture stream and its writeRaw bypass hook targets that stream
        TransientProgressFooterController footerController = new TransientProgressFooterController(System.out, System.err);
        this.startedFooterControllers.add(footerController);

        TerminalFooterLine footerLine = new TerminalFooterLine("footer-body", "footer-body", 11, 11);
        assertTrue(footerController.render(footerLine).getSuccess());

        TerminalSessionCaptureController controller = startCapture("footer-first.log");

        System.out.println("alpha-app-line");
        System.out.println("beta-app-line");

        assertTrue(controller.stop().getSuccess());
        assertTrue(footerController.commit().getSuccess());

        String content = new String(Files.readAllBytes(tempDir.resolve("footer-first.log")), StandardCharsets.UTF_8);

        // application bytes pass the capture wrapper exactly once upstream;
        // writeRawBytes is intentionally not hooked, so no second copy appears
        assertEquals(1, countOccurrences(content, "alpha-app-line"));
        assertEquals(1, countOccurrences(content, "beta-app-line"));

        String downstreamContent = new String(downstreamBytes.toByteArray(), StandardCharsets.UTF_8);
        assertTrue(downstreamContent.contains("alpha-app-line"));
        assertTrue(downstreamContent.contains("beta-app-line"));
    }

    @Test
    public void testStopDoesNotDeadlockAgainstConcurrentLoggingProducer() throws Exception {
        ByteArrayOutputStream downstreamOutBytes = new ByteArrayOutputStream();
        ByteArrayOutputStream downstreamErrBytes = new ByteArrayOutputStream();
        System.setOut(new PrintStream(downstreamOutBytes, true));
        System.setErr(new PrintStream(downstreamErrBytes, true));

        // the producer mimics a still-running command thread during shutdown:
        // every LogOutput.print holds OUTPUT_LOCK and then blocks on
        // CAPTURE_LOCK inside appendCapturedBytes while stop() holds it; stop()
        // must release CAPTURE_LOCK before constructing its ProcessingResult,
        // which re-enters OUTPUT_LOCK through LogOutput.print (the verified
        // graceful-stop ABBA deadlock)
        LogOutput.resetSink();

        final AtomicBoolean producerRunning = new AtomicBoolean(true);
        Thread producerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                while (producerRunning.get())
                    LogOutput.print("producer-heartbeat-line", false);
            }
        });
        producerThread.setDaemon(true);
        producerThread.start();

        try {
            for (int i = 0; i < 10; i++) {
                final int cycleIndex = i;
                final AtomicReference<ProcessingResult<Boolean>> startResultReference = new AtomicReference<>();
                final AtomicReference<ProcessingResult<Boolean>> stopResultReference = new AtomicReference<>();

                // the whole start/stop cycle runs on a bounded worker thread so a
                // deadlock in either lock boundary fails the test instead of
                // hanging the suite; the thread is daemon so a regression cannot
                // block JVM shutdown either
                Thread cycleThread = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        TerminalSessionCaptureController captureController = new TerminalSessionCaptureController();
                        ProcessingResult<Boolean> cycleStartResult = captureController.start(tempDir, "deadlock-cycle-" + cycleIndex + ".log");
                        startResultReference.set(cycleStartResult);

                        if (cycleStartResult.getSuccess() && cycleStartResult.getData()) {
                            TerminalSessionCaptureControllerTest.this.startedControllers.add(captureController);
                            stopResultReference.set(captureController.stop());
                        }
                    }
                });
                cycleThread.setDaemon(true);
                cycleThread.start();

                cycleThread.join(10000);

                assertFalse(cycleThread.isAlive(), "Terminal session capture start/stop deadlocked against a concurrent logging producer at cycle [" + cycleIndex + "].");
                assertNotNull(startResultReference.get());
                assertTrue(startResultReference.get().getSuccess());
                assertTrue(startResultReference.get().getData());
                assertNotNull(stopResultReference.get());
                assertTrue(stopResultReference.get().getSuccess());
                assertTrue(stopResultReference.get().getData());
            }
        }
        finally {
            producerRunning.set(false);
            producerThread.join(5000);
            LogOutput.resetSink();
        }
    }

    // TOOLS
    private TerminalSessionCaptureController startCapture(
        String sessionFileName
    ) {
        TerminalSessionCaptureController controller = new TerminalSessionCaptureController();
        ProcessingResult<Boolean> startResult = controller.start(tempDir, sessionFileName);

        assertTrue(startResult.getSuccess());
        assertTrue(startResult.getData());

        this.startedControllers.add(controller);

        return controller;
    }

    private int countOccurrences(
        String text,
        String fragment
    ) {
        int count = 0;
        int index = 0;

        while (true) {
            index = text.indexOf(fragment, index);
            if (index < 0)
                return count;

            count++;
            index += fragment.length();
        }
    }
}
