package io.github.dp3510.core.terminal.tools;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalOutputObserverInt;
import io.github.dp3510.core.interfaces.terminal.TerminalOutputEvent;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.TerminalSessionCaptureControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.io.InputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

public class TerminalSessionTapModuleTest {

    // =====================================================================
    // BOUNDED-INSTANCE UNIT TESTS (no System stream wrapping)
    // =====================================================================

    @Test
    public void testEnqueueDeliversEventsInSequenceOrder() throws Exception {
        TerminalSessionTapModule tap = new TerminalSessionTapModule(16, 64, 8);
        RecordingObserver observer = new RecordingObserver("seq-observer");

        assertTrue(tap.registerObserver(observer).getSuccess());

        tap.enqueueTapBytes("hello ".getBytes(StandardCharsets.UTF_8), 0, 6, false);
        tap.enqueueTapBytes("world".getBytes(StandardCharsets.UTF_8), 0, 5, true);

        TerminalOutputEvent first = observer.events.poll(3, TimeUnit.SECONDS);
        TerminalOutputEvent second = observer.events.poll(3, TimeUnit.SECONDS);

        assertNotNull(first);
        assertNotNull(second);
        assertEquals(0, first.fetchSequence());
        assertEquals(1, second.fetchSequence());
        assertFalse(first.fetchErrorStream());
        assertTrue(second.fetchErrorStream());
        assertEquals("hello ", new String(first.fetchBytes(), StandardCharsets.UTF_8));
        assertEquals("world", new String(second.fetchBytes(), StandardCharsets.UTF_8));
        assertEquals(0, first.fetchDroppedBeforeThis());
        assertEquals(0, tap.fetchDroppedOutputChunks());
    }

    @Test
    public void testOversizedWriteIsSplitIntoBoundedChunks() throws Exception {
        TerminalSessionTapModule tap = new TerminalSessionTapModule(16, 4, 8);
        RecordingObserver observer = new RecordingObserver("chunk-observer");

        assertTrue(tap.registerObserver(observer).getSuccess());

        byte[] payload = new byte[10];
        for (int i = 0; i < payload.length; i++)
            payload[i] = (byte) ('a' + i);

        tap.enqueueTapBytes(payload, 0, payload.length, false);

        int totalBytes = 0;
        int eventCount = 0;
        TerminalOutputEvent event;
        while ((event = observer.events.poll(500, TimeUnit.MILLISECONDS)) != null) {
            totalBytes += event.fetchBytes().length;
            assertTrue(event.fetchBytes().length <= 4);
            eventCount++;
        }

        assertEquals(10, totalBytes);
        assertEquals(3, eventCount);
    }

    @Test
    public void testQueueOverflowDropsOldestAndCounts() throws Exception {
        // capacity 3: the dispatcher blocks on the first event inside the
        // observer, so the producer deterministically overflows the queue
        TerminalSessionTapModule tap = new TerminalSessionTapModule(3, 64, 8);
        BlockingObserver observer = new BlockingObserver("overflow-observer");

        assertTrue(tap.registerObserver(observer).getSuccess());

        byte[] chunk = "x".getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < 12; i++)
            tap.enqueueTapBytes(chunk, 0, chunk.length, false);

        // the queue held at most 3 chunks while the dispatcher was parked;
        // at least 12 - 1 (in-flight) - 3 = 8 chunks must have been dropped
        long deadline = System.currentTimeMillis() + 5000;
        while (tap.fetchDroppedOutputChunks() < 1 && System.currentTimeMillis() < deadline)
            Thread.sleep(20);

        assertTrue(tap.fetchDroppedOutputChunks() >= 1,
            "expected counted drops, got " + tap.fetchDroppedOutputChunks());

        observer.release.countDown();

        // overflow notifications ride the dispatcher thread now — wait for
        // the asynchronous callback before asserting on it, and verify it
        // did NOT run on the producer thread
        long overflowDeadline = System.currentTimeMillis() + 5000;
        while (observer.overflowNotifications.get() < 1 && System.currentTimeMillis() < overflowDeadline)
            Thread.sleep(20);

        assertTrue(observer.overflowNotifications.get() >= 1,
            "expected onTerminalOutputOverflow notification");
        assertEquals("terminal-session-tap", observer.overflowThreadName,
            "overflow callback must run on the tap dispatcher thread");
        assertNotEquals(Thread.currentThread().getName(), observer.overflowThreadName,
            "overflow callback must not run on the producer thread");

        // after release the surviving events carry the gap marker
        boolean sawGapMarker = false;
        TerminalOutputEvent event;
        long drainDeadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < drainDeadline) {
            event = observer.events.poll(500, TimeUnit.MILLISECONDS);
            if (event == null)
                break;
            if (event.fetchDroppedBeforeThis() > 0)
                sawGapMarker = true;
        }

        assertTrue(sawGapMarker, "expected droppedBeforeThis > 0 on post-overflow events");
    }

    @Test
    public void testObserverExceptionIsSwallowedAndDoesNotBreakOthers() throws Exception {
        TerminalSessionTapModule tap = new TerminalSessionTapModule(16, 64, 8);
        ThrowingObserver throwing = new ThrowingObserver("throwing-observer");
        RecordingObserver healthy = new RecordingObserver("healthy-observer");

        assertTrue(tap.registerObserver(throwing).getSuccess());
        assertTrue(tap.registerObserver(healthy).getSuccess());

        tap.enqueueTapBytes("still-delivered".getBytes(StandardCharsets.UTF_8), 0, 15, false);

        TerminalOutputEvent event = healthy.events.poll(3, TimeUnit.SECONDS);
        assertNotNull(event, "healthy observer must still receive events after a sibling observer threw");
        assertEquals("still-delivered", new String(event.fetchBytes(), StandardCharsets.UTF_8));
    }

    @Test
    public void testUnregisterStopsDelivery() throws Exception {
        TerminalSessionTapModule tap = new TerminalSessionTapModule(16, 64, 8);
        RecordingObserver observer = new RecordingObserver("unregister-observer");

        assertTrue(tap.registerObserver(observer).getSuccess());
        assertTrue(tap.unregisterObserver("unregister-observer").getSuccess());

        tap.enqueueTapBytes("after-unregister".getBytes(StandardCharsets.UTF_8), 0, 16, false);

        assertNull(observer.events.poll(500, TimeUnit.MILLISECONDS),
            "unregistered observer must not receive events");
    }

    @Test
    public void testObserverRegistrationValidation() {
        TerminalSessionTapModule tap = new TerminalSessionTapModule(16, 64, 2);

        assertFalse(tap.registerObserver(null).getSuccess());
        assertFalse(tap.registerObserver(new RecordingObserver("  ")).getSuccess());
        assertFalse(tap.registerObserver(new RecordingObserver(null)).getSuccess());

        assertTrue(tap.registerObserver(new RecordingObserver("dup-id")).getSuccess());
        // duplicate id rejected
        assertFalse(tap.registerObserver(new RecordingObserver("dup-id")).getSuccess());

        // bounded registry: capacity 2, one slot left
        assertTrue(tap.registerObserver(new RecordingObserver("second-id")).getSuccess());
        assertFalse(tap.registerObserver(new RecordingObserver("third-id")).getSuccess());
    }

    @Test
    public void testIsObserverRegisteredReadsWithoutMutating() {
        TerminalSessionTapModule tap = new TerminalSessionTapModule(16, 64, 4);

        // empty registry — every probe reads false, including the
        // degenerate ids
        assertFalse(tap.isObserverRegistered("probe-id"));
        assertFalse(tap.isObserverRegistered(null));
        assertFalse(tap.isObserverRegistered("  "));
        assertFalse(tap.isObserverRegistered(""));

        assertTrue(tap.registerObserver(new RecordingObserver("probe-id")).getSuccess());
        assertTrue(tap.isObserverRegistered("probe-id"));
        assertFalse(tap.isObserverRegistered("other-id"));

        // the read is non-mutating: a duplicate register is still
        // rejected afterwards exactly as before
        assertFalse(tap.registerObserver(new RecordingObserver("probe-id")).getSuccess());
        assertTrue(tap.isObserverRegistered("probe-id"));

        // unregister flips the read honestly
        assertTrue(tap.unregisterObserver("probe-id").getSuccess());
        assertFalse(tap.isObserverRegistered("probe-id"));
    }

    // =====================================================================
    // SINGLETON / STREAM-WRAP TESTS
    // =====================================================================

    @Test
    public void testInstallWrapsSystemStreamsAndUninstallRestores() throws Exception {
        TerminalSessionTapModule tap = TerminalSessionTapModule.getInstance();
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        RecordingObserver observer = new RecordingObserver("wrap-observer");

        try {
            tap.unregisterObserver("wrap-observer");
            assertTrue(tap.registerObserver(observer).getSuccess());
            assertTrue(tap.install().getSuccess());
            assertTrue(tap.isTapInstalled());
            assertNotSame(originalOut, System.out);
            assertNotSame(originalErr, System.err);

            // idempotent re-install keeps the same wrappers
            assertTrue(tap.install().getSuccess());
            PrintStream installedOut = System.out;
            assertTrue(tap.install().getSuccess());
            assertSame(installedOut, System.out);

            System.out.print("tap-wrap-marker-out");
            System.out.flush();
            System.err.print("tap-wrap-marker-err");
            System.err.flush();

            String collected = collectFor(observer, 3000);
            assertTrue(collected.contains("tap-wrap-marker-out"),
                "stdout bytes must reach the observer, got: " + collected);
            assertTrue(collected.contains("tap-wrap-marker-err"),
                "stderr bytes must reach the observer, got: " + collected);

            assertTrue(tap.uninstall().getSuccess());
            assertFalse(tap.isTapInstalled());
            assertSame(originalOut, System.out);
            assertSame(originalErr, System.err);

            // deactivated wrapper is a pass-through: writes still reach the
            // console but produce no events — drain any still-queued
            // pre-uninstall events first, then assert the marker never shows
            collectFor(observer, 400);
            observer.events.clear();
            System.out.print("post-uninstall-marker");
            System.out.flush();
            String postUninstall = collectFor(observer, 600);
            assertFalse(postUninstall.contains("post-uninstall-marker"),
                "no events may be delivered after uninstall, got: " + postUninstall);
        }
        finally {
            tap.unregisterObserver("wrap-observer");
            tap.uninstall();
            if (System.out != originalOut)
                System.setOut(originalOut);
            if (System.err != originalErr)
                System.setErr(originalErr);
        }
    }

    @Test
    public void testEmitDirectWriteQuietlyCoverage() throws Exception {
        TerminalSessionTapModule tap = TerminalSessionTapModule.getInstance();
        PrintStream sink = new PrintStream(new java.io.ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
        RecordingObserver observer = new RecordingObserver("direct-write-observer");

        try {
            tap.unregisterObserver("direct-write-observer");
            assertTrue(tap.registerObserver(observer).getSuccess());

            // not installed: the hook is a no-op
            tap.uninstall();
            assertFalse(TerminalSessionTapModule.emitDirectWriteQuietly(sink, "early-direct", false));

            assertTrue(tap.install().getSuccess());

            // a raw stream that is NOT the tap: emitted as a synthetic event
            // (unrelated tapped log lines may interleave — scan for it)
            assertTrue(TerminalSessionTapModule.emitDirectWriteQuietly(sink, "direct-write-marker", false));
            TerminalOutputEvent directEvent = null;
            long directDeadline = System.currentTimeMillis() + 5000;
            while (System.currentTimeMillis() < directDeadline) {
                TerminalOutputEvent candidate = observer.events.poll(500, TimeUnit.MILLISECONDS);
                if (candidate == null)
                    continue;
                if ("direct-write-marker".equals(new String(candidate.fetchBytes(), StandardCharsets.UTF_8))) {
                    directEvent = candidate;
                    break;
                }
            }
            assertNotNull(directEvent, "string direct write must arrive as its own event");
            assertFalse(directEvent.fetchErrorStream());

            // byte[] overload is exact — other tapped output (log lines)
            // may interleave, so scan until the marker chunk arrives
            byte[] raw = { 0x01, 0x02, (byte) 0xFF };
            assertTrue(TerminalSessionTapModule.emitDirectWriteQuietly(sink, raw, 0, raw.length, true));
            TerminalOutputEvent byteEvent = null;
            long byteDeadline = System.currentTimeMillis() + 5000;
            while (System.currentTimeMillis() < byteDeadline) {
                TerminalOutputEvent candidate = observer.events.poll(500, TimeUnit.MILLISECONDS);
                if (candidate == null)
                    continue;
                if (java.util.Arrays.equals(raw, candidate.fetchBytes())) {
                    byteEvent = candidate;
                    break;
                }
            }
            assertNotNull(byteEvent, "byte[] direct write must arrive intact");
            assertTrue(byteEvent.fetchErrorStream());

            // target IS the active tap stream: the write already flowed
            // through the wrapper — the hook must skip to avoid doubles
            // (unrelated log lines may still arrive asynchronously, so the
            // assertion is marker-based, not count-based)
            collectFor(observer, 300);
            assertFalse(TerminalSessionTapModule.emitDirectWriteQuietly(System.out, "self-target-marker", false));
            assertFalse(TerminalSessionTapModule.emitDirectWriteQuietly(System.err, "self-target-marker-err", true));
            String selfTarget = collectFor(observer, 500);
            assertFalse(selfTarget.contains("self-target-marker"),
                "hook must not emit when the target is the tap stream itself, got: " + selfTarget);

            // null/empty/invalid inputs are honest no-ops
            assertFalse(TerminalSessionTapModule.emitDirectWriteQuietly(sink, (String) null, false));
            assertFalse(TerminalSessionTapModule.emitDirectWriteQuietly(sink, "", false));
            assertFalse(TerminalSessionTapModule.emitDirectWriteQuietly(sink, (byte[]) null, 0, 1, false));
            assertFalse(TerminalSessionTapModule.emitDirectWriteQuietly(sink, raw, 0, raw.length + 1, false));
        }
        finally {
            tap.unregisterObserver("direct-write-observer");
            tap.uninstall();
        }
    }

    @Test
    public void testTerminalSessionDeliversBootOutputCommandOutputAndStderr() throws Exception {
        InputStream originalInput = System.in;
        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        TerminalModule terminal = new TerminalModule(true);
        TerminalSessionTapModule tap = TerminalSessionTapModule.getInstance();
        RecordingObserver observer = new RecordingObserver("session-observer");

        try {
            tap.unregisterObserver("session-observer");
            assertTrue(tap.registerObserver(observer).getSuccess());

            terminal.placeCommand("tap-marker-command", nonInteractiveCommand(new CommandBody() {
                @Override
                public void run(TerminalCommandInvocation invocation) {
                    LogOutputModule.getInstance().printCommandOutput("tap-command-output-marker\n");
                    System.err.print("tap-stderr-marker\n");
                    System.err.flush();
                }
            }));

            System.setIn(terminalInput);
            assertTrue(terminal.start().getSuccess());
            assertTrue(tap.isTapInstalled(), "terminal start must install the session output tap");

            // boot output: "Terminal enabled." plus the input prompt
            String boot = collectUntil(observer, "Terminal enabled.", 8000);
            assertTrue(boot.contains("Terminal enabled."),
                "observer must see the terminal boot line, got: " + boot);
            assertTrue(collectUntil(observer, "> ", 3000).contains("> "),
                "observer must see the input prompt bytes");

            // command output through printCommandOutput and System.err
            terminalOutput.write("tap-marker-command\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            String commandOutput = collectUntil(observer, "tap-command-output-marker", 8000);
            assertTrue(commandOutput.contains("tap-command-output-marker"),
                "observer must see printCommandOutput bytes, got: " + commandOutput);

            boolean sawErrMarker = false;
            boolean sawErrFlag = false;
            long deadline = System.currentTimeMillis() + 8000;
            while (System.currentTimeMillis() < deadline && !(sawErrMarker && sawErrFlag)) {
                TerminalOutputEvent event = observer.events.poll(500, TimeUnit.MILLISECONDS);
                if (event == null)
                    continue;
                String text = new String(event.fetchBytes(), StandardCharsets.UTF_8);
                if (text.contains("tap-stderr-marker")) {
                    sawErrMarker = true;
                    sawErrFlag = event.fetchErrorStream();
                }
            }
            assertTrue(sawErrMarker, "observer must see the System.err marker bytes");
            assertTrue(sawErrFlag, "System.err bytes must be flagged errorStream=true");

            terminal.stop();
            assertTrue(terminal.stopAndWait(3000));
            assertFalse(tap.isTapInstalled(), "terminal stop must uninstall the session output tap");
        }
        finally {
            tap.unregisterObserver("session-observer");
            tap.uninstall();
            terminal.stopAndWait(3000);
            terminalOutput.close();
            System.setIn(originalInput);
            ModuleManager.setScanner(new Scanner(originalInput));
        }
    }

    @Test
    public void testCaptureTapConsoleCompositionRecordsRawWriteOnce() throws Exception {
        // M1 regression — real boot order: the file-logging session capture
        // wraps System.out/err FIRST, the tap wraps that at terminal start,
        // and the console controller then captures the TAP stream as its
        // ORIGINAL_OUT. A raw write through ORIGINAL_OUT flows tap -> capture
        // -> console, so captureDirectWriteQuietly must recognize the tap
        // coverage and skip — otherwise the session file records it twice
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        java.nio.file.Path runDirectory = java.nio.file.Files.createTempDirectory("tap-capture-compose");
        TerminalSessionCaptureControllerModule capture = new TerminalSessionCaptureControllerModule();
        TerminalSessionTapModule tap = TerminalSessionTapModule.getInstance();

        try {
            assertTrue(capture.start(runDirectory, "session-capture-compose.txt").getSuccess());
            assertTrue(tap.install().getSuccess());

            // in this order System.out IS the tap stream — exactly what the
            // console controller stores as ORIGINAL_OUT
            PrintStream consoleOriginalOut = System.out;
            assertTrue(consoleOriginalOut instanceof TerminalSessionTapModule.TerminalTapPrintStream,
                "expected the tap stream on top of the capture wrapper");

            // mirror ConsoleControllerModule.writeRawString: write to
            // ORIGINAL_OUT, then invoke the capture direct-write hook
            consoleOriginalOut.print("capture-tap-raw-marker\n");
            consoleOriginalOut.flush();
            TerminalSessionCaptureControllerModule.captureDirectWriteQuietly(
                consoleOriginalOut, "capture-tap-raw-marker\n", false);

            // stream-routed writes are still captured exactly once
            System.out.print("capture-tap-stream-marker\n");
            System.out.flush();

            tap.uninstall();
            capture.stop();

            String sessionText = java.nio.file.Files.readString(
                runDirectory.resolve("session-capture-compose.txt"), StandardCharsets.UTF_8);

            assertEquals(1, countOccurrences(sessionText, "capture-tap-raw-marker"),
                "raw write must be recorded exactly once, session file:\n" + sessionText);
            assertEquals(1, countOccurrences(sessionText, "capture-tap-stream-marker"),
                "stream write must be recorded exactly once, session file:\n" + sessionText);
        }
        finally {
            tap.uninstall();
            capture.stop();
            if (System.out != originalOut)
                System.setOut(originalOut);
            if (System.err != originalErr)
                System.setErr(originalErr);
        }
    }

    @Test
    public void testDeactivatedTapInChainRecordsRawWriteOnce() throws Exception {
        // M1 shutdown path: an outer wrapper keeps the uninstalled tap in
        // the chain, where it still forwards into the capture wrapper
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        java.nio.file.Path runDirectory = java.nio.file.Files.createTempDirectory("tap-capture-deactivated");
        TerminalSessionCaptureControllerModule capture = new TerminalSessionCaptureControllerModule();
        TerminalSessionTapModule tap = new TerminalSessionTapModule(16, 64, 8);

        try {
            assertTrue(capture.start(runDirectory, "session-capture-deactivated.txt").getSuccess());
            assertTrue(tap.install().getSuccess());

            PrintStream consoleOriginalOut = System.out;
            System.setOut(new PrintStream(consoleOriginalOut, true, StandardCharsets.UTF_8));
            assertTrue(tap.uninstall().getSuccess());

            consoleOriginalOut.print("deactivated-tap-raw-marker\n");
            consoleOriginalOut.flush();
            TerminalSessionCaptureControllerModule.captureDirectWriteQuietly(
                consoleOriginalOut, "deactivated-tap-raw-marker\n", false);

            capture.stop();

            String sessionText = java.nio.file.Files.readString(
                runDirectory.resolve("session-capture-deactivated.txt"), StandardCharsets.UTF_8);

            assertEquals(1, countOccurrences(sessionText, "deactivated-tap-raw-marker"),
                "raw write must be recorded exactly once, session file:\n" + sessionText);
        }
        finally {
            tap.uninstall();
            capture.stop();
            System.setOut(originalOut);
            System.setErr(originalErr);
        }
    }

    @Test
    public void testPartialInstallFailureRollsBack() throws Exception {
        // L1: System.out is already wrapped when the System.err step fails
        TerminalSessionTapModule tap = new TerminalSessionTapModule(64, 1024, 8);
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        RecordingObserver observer = new RecordingObserver("rollback-observer");

        try {
            assertTrue(tap.registerObserver(observer).getSuccess());
            tap.errInstallProbe = () -> {
                throw new IllegalStateException("deliberate install failure");
            };

            assertFalse(tap.install().getSuccess());
            assertFalse(tap.isTapInstalled());
            assertSame(originalOut, System.out);
            assertSame(originalErr, System.err);

            tap.errInstallProbe = null;
            assertTrue(tap.install().getSuccess());
            System.out.print("rollback-retry-marker\n");
            System.out.flush();

            String collected = collectFor(observer, 1000);
            assertEquals(1, countOccurrences(collected, "rollback-retry-marker"),
                "retry after rollback must deliver exactly once, got: " + collected);
        }
        finally {
            tap.uninstall();
            System.setOut(originalOut);
            System.setErr(originalErr);
        }
    }

    @Test
    public void testReinstallAfterUninstallDeliversExactlyOnce() throws Exception {
        // L1-adjacent: install -> uninstall -> install must not leave a
        // stale active wrapper in the chain (double delivery) nor lose
        // coverage
        TerminalSessionTapModule tap = TerminalSessionTapModule.getInstance();
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        RecordingObserver observer = new RecordingObserver("reinstall-observer");

        try {
            tap.unregisterObserver("reinstall-observer");
            assertTrue(tap.registerObserver(observer).getSuccess());

            assertTrue(tap.install().getSuccess());
            System.out.print("reinstall-marker-one\n");
            System.out.flush();
            assertTrue(tap.uninstall().getSuccess());

            assertTrue(tap.install().getSuccess());
            System.out.print("reinstall-marker-two\n");
            System.out.flush();

            String collected = collectFor(observer, 3000);
            assertEquals(1, countOccurrences(collected, "reinstall-marker-one"),
                "first-install bytes must arrive exactly once, got: " + collected);
            assertEquals(1, countOccurrences(collected, "reinstall-marker-two"),
                "second-install bytes must arrive exactly once, got: " + collected);

            assertTrue(tap.uninstall().getSuccess());
        }
        finally {
            tap.unregisterObserver("reinstall-observer");
            tap.uninstall();
            if (System.out != originalOut)
                System.setOut(originalOut);
            if (System.err != originalErr)
                System.setErr(originalErr);
        }
    }

    private static int countOccurrences(
        String text,
        String marker
    ) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(marker, index)) >= 0) {
            count++;
            index += marker.length();
        }
        return count;
    }

    // =====================================================================
    // HELPERS
    // =====================================================================

    private interface CommandBody {
        void run(TerminalCommandInvocation invocation) throws Exception;
    }

    private static LxCommandInt nonInteractiveCommand(
        final CommandBody body
    ) {
        return new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                try {
                    body.run(invocation);
                }
                catch (Exception e) {
                    return ProcessingResult.error(LogStatus.EXCEPTION,
                        "Exception while running test command.", e);
                }

                return ProcessingResult.success(LogStatus.INFO,
                    "Test command finished.", true);
            }

            @Override
            public boolean fetchInteractiveInput() {
                return false;
            }
        };
    }

    private static String collectFor(
        RecordingObserver observer,
        long timeoutMillis
    ) throws Exception {
        StringBuilder collected = new StringBuilder();
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            TerminalOutputEvent event = observer.events.poll(200, TimeUnit.MILLISECONDS);
            if (event != null)
                collected.append(new String(event.fetchBytes(), StandardCharsets.UTF_8));
        }

        return collected.toString();
    }

    // drains events until the decoded stream contains the marker or the
    // deadline passes; returns everything seen so far for diagnostics
    private static String collectUntil(
        RecordingObserver observer,
        String marker,
        long timeoutMillis
    ) throws Exception {
        StringBuilder collected = new StringBuilder();
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            TerminalOutputEvent event = observer.events.poll(200, TimeUnit.MILLISECONDS);
            if (event == null)
                continue;

            collected.append(new String(event.fetchBytes(), StandardCharsets.UTF_8));
            if (collected.toString().contains(marker))
                break;
        }

        return collected.toString();
    }

    private static final class RecordingObserver implements LxTerminalOutputObserverInt {

        private final String OBSERVER_ID;
        private final BlockingQueue<TerminalOutputEvent> events = new LinkedBlockingQueue<>();

        private RecordingObserver(
            String observerId
        ) {
            this.OBSERVER_ID = observerId;
        }

        @Override
        public String getObserverId() { return this.OBSERVER_ID; }

        @Override
        public void onTerminalOutput(
            TerminalOutputEvent event
        ) {
            this.events.add(event);
        }
    }

    private static final class BlockingObserver implements LxTerminalOutputObserverInt {

        private final String OBSERVER_ID;
        private final BlockingQueue<TerminalOutputEvent> events = new LinkedBlockingQueue<>();
        private final CountDownLatch release = new CountDownLatch(1);
        private final AtomicInteger overflowNotifications = new AtomicInteger(0);
        private final AtomicInteger delivered = new AtomicInteger(0);
        private volatile String overflowThreadName;

        private BlockingObserver(
            String observerId
        ) {
            this.OBSERVER_ID = observerId;
        }

        @Override
        public String getObserverId() { return this.OBSERVER_ID; }

        @Override
        public void onTerminalOutput(
            TerminalOutputEvent event
        ) {
            if (this.delivered.getAndIncrement() == 0) {
                try {
                    // park the single dispatcher thread so the producer
                    // deterministically overflows the bounded queue
                    this.release.await(10, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            this.events.add(event);
        }

        @Override
        public void onTerminalOutputOverflow(
            long droppedChunks
        ) {
            this.overflowThreadName = Thread.currentThread().getName();
            this.overflowNotifications.incrementAndGet();
        }
    }

    private static final class ThrowingObserver implements LxTerminalOutputObserverInt {

        private final String OBSERVER_ID;

        private ThrowingObserver(
            String observerId
        ) {
            this.OBSERVER_ID = observerId;
        }

        @Override
        public String getObserverId() { return this.OBSERVER_ID; }

        @Override
        public void onTerminalOutput(
            TerminalOutputEvent event
        ) {
            throw new RuntimeException("deliberate observer failure");
        }
    }
}
