package io.github.dp3510.core.terminal.tools;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Scanner;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

public class CommandInputStreamModuleTest {

    @Test
    public void testScannerReadsQueuedLines() {
        CommandInputStreamModule inputStream = new CommandInputStreamModule();
        Scanner scanner = new Scanner(inputStream);

        assertTrue(inputStream.writeLine("first").getSuccess());
        assertTrue(inputStream.writeLine("second").getSuccess());

        assertEquals("first", scanner.nextLine());
        assertEquals("second", scanner.nextLine());
    }

    @Test
    public void testBlockedReadRespondsToInterruption() throws Exception {
        final CommandInputStreamModule inputStream = new CommandInputStreamModule();
        final CountDownLatch readerStarted = new CountDownLatch(1);
        final CountDownLatch readInterrupted = new CountDownLatch(1);

        Thread readerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                readerStarted.countDown();
                try {
                    inputStream.read();
                }
                catch (InterruptedIOException e) {
                    Thread.currentThread().interrupt();
                    readInterrupted.countDown();
                }
                catch (IOException e) {

                }
            }
        });

        readerThread.start();

        assertTrue(readerStarted.await(2, TimeUnit.SECONDS));
        readerThread.interrupt();
        readerThread.join(2000);

        assertFalse(readerThread.isAlive());
        assertTrue(readInterrupted.await(2, TimeUnit.SECONDS));
    }

    @Test
    public void testClearDropsQueuedInput() throws IOException {
        CommandInputStreamModule inputStream = new CommandInputStreamModule();

        assertTrue(inputStream.writeLine("first").getSuccess());
        inputStream.clear();

        assertEquals(0, inputStream.available());
    }

    // =====================================================================
    // c-05 SECRET INPUT LANE
    // =====================================================================

    private static CommandInputStreamModule startedStream() {
        // injected lifecycle supplier keeps the test hermetic — the
        // ModuleManager lifecycle mirror is global state other suites
        // may legitimately move to a terminal state
        return new CommandInputStreamModule(
            () -> CoreLifecycleState.STARTED,
            () -> 1024
        );
    }

    private static boolean isAllZero(
        byte[] bytes
    ) {
        if (bytes == null)
            return false;

        for (int i = 0; i < bytes.length; i++) {
            if (bytes[i] != 0)
                return false;
        }

        return true;
    }

    private static boolean isAllZero(
        char[] chars
    ) {
        if (chars == null)
            return false;

        for (int i = 0; i < chars.length; i++) {
            if (chars[i] != '\0')
                return false;
        }

        return true;
    }

    @Test
    public void testWriteSecretQueuesLineAndWipesInputCharArray() {
        CommandInputStreamModule inputStream = startedStream();
        Scanner scanner = new Scanner(inputStream);

        char[] secret = "s3cr3t".toCharArray();
        assertTrue(inputStream.writeSecret(secret).getSuccess());

        // CONSUME-AND-DESTROY: the caller's array is all-zero after the
        // call returns — REQUIRED assertion of the ownership contract
        assertTrue(isAllZero(secret));

        // the command side sees the same byte stream as an ordinary
        // line: the secret text plus the '\n' terminator
        assertEquals("s3cr3t", scanner.nextLine());
    }

    @Test
    public void testWriteSecretRejectsNull() {
        CommandInputStreamModule inputStream = startedStream();

        assertFalse(inputStream.writeSecret(null).getSuccess());
        assertEquals(0, inputStream.fetchQueuedLineCountForTest(true));
    }

    @Test
    public void testWriteSecretRejectsOverLengthAndWipesInput() {
        CommandInputStreamModule inputStream = new CommandInputStreamModule(
            () -> CoreLifecycleState.STARTED,
            () -> 4
        );

        char[] secret = "12345".toCharArray();
        assertFalse(inputStream.writeSecret(secret).getSuccess());

        // consume-and-destroy holds on the reject path too
        assertTrue(isAllZero(secret));
        assertEquals(0, inputStream.fetchQueuedLineCountForTest(true));
    }

    @Test
    public void testWriteSecretRejectsOnClosedStreamAndWipesInput() {
        CommandInputStreamModule inputStream = startedStream();
        inputStream.close();

        char[] secret = "s3cr3t".toCharArray();
        assertFalse(inputStream.writeSecret(secret).getSuccess());

        assertTrue(isAllZero(secret));
        assertEquals(0, inputStream.fetchQueuedLineCountForTest(true));
    }

    @Test
    public void testWriteSecretLifecycleGating() {
        // TERMINATED and FAILED reject; SHUTTING_DOWN still admits
        // (teardown may need the lane for cleanup prompts)
        CommandInputStreamModule terminated = new CommandInputStreamModule(
            () -> CoreLifecycleState.TERMINATED, () -> 1024);
        char[] terminatedSecret = "s3cr3t".toCharArray();
        assertFalse(terminated.writeSecret(terminatedSecret).getSuccess());
        assertTrue(isAllZero(terminatedSecret));
        assertEquals(0, terminated.fetchQueuedLineCountForTest(true));

        CommandInputStreamModule failed = new CommandInputStreamModule(
            () -> CoreLifecycleState.FAILED, () -> 1024);
        char[] failedSecret = "s3cr3t".toCharArray();
        assertFalse(failed.writeSecret(failedSecret).getSuccess());
        assertTrue(isAllZero(failedSecret));

        CommandInputStreamModule shuttingDown = new CommandInputStreamModule(
            () -> CoreLifecycleState.SHUTTING_DOWN, () -> 1024);
        char[] admittedSecret = "s3cr3t".toCharArray();
        assertTrue(shuttingDown.writeSecret(admittedSecret).getSuccess());
        assertTrue(isAllZero(admittedSecret));
        assertEquals(1, shuttingDown.fetchQueuedLineCountForTest(true));
    }

    @Test
    public void testWriteSecretQueueFullFailsFastAndWipesConvertedBytes() {
        CommandInputStreamModule inputStream = startedStream();

        // fill the secret queue to MAX_PENDING_LINES (1000)
        for (int i = 0; i < 1000; i++) {
            char[] filler = "x".toCharArray();
            assertTrue(inputStream.writeSecret(filler).getSuccess());
        }
        assertEquals(1000, inputStream.fetchQueuedLineCountForTest(true));

        // the 1001st write is rejected fail-fast — NOTHING queued
        char[] overflow = "s3cr3t".toCharArray();
        assertFalse(inputStream.writeSecret(overflow).getSuccess());
        assertTrue(isAllZero(overflow));
        assertEquals(1000, inputStream.fetchQueuedLineCountForTest(true));

        // C-11: the converted byte[] produced for the rejected write
        // was zeroed — the test hook records the last wiped array
        assertTrue(isAllZero(inputStream.fetchLastWipedLineForTest()));
    }

    @Test
    public void testWriteSecretMidEnqueueExceptionWipesEverything() {
        // an enqueue failure between conversion and queue commit must
        // still wipe BOTH the caller's char[] and the converted byte[]
        CommandInputStreamModule inputStream =
            new CommandInputStreamModule(
                () -> CoreLifecycleState.STARTED, () -> 1024) {
                @Override
                void enqueueSecretLine(byte[] secretLineBytes) {
                    throw new IllegalStateException("injected enqueue failure");
                }
            };

        char[] secret = "s3cr3t".toCharArray();
        assertFalse(inputStream.writeSecret(secret).getSuccess());

        assertTrue(isAllZero(secret));
        assertEquals(0, inputStream.fetchQueuedLineCountForTest(true));
        // the unqueued converted byte[] was wiped by the finally path
        assertTrue(isAllZero(inputStream.fetchLastWipedLineForTest()));
    }

    @Test
    public void testConsumedSecretLineIsZeroed() throws IOException {
        CommandInputStreamModule inputStream = startedStream();

        char[] first = "first".toCharArray();
        char[] second = "second".toCharArray();
        assertTrue(inputStream.writeSecret(first).getSuccess());
        assertTrue(inputStream.writeSecret(second).getSuccess());

        // consume the first line fully ("first\n" = 6 bytes); the wipe
        // fires when the reader ADVANCES past the exhausted line, so a
        // second read is required to observe it
        byte[] buffer = new byte[6];
        assertEquals(6, inputStream.read(buffer, 0, 6));
        assertEquals('s', inputStream.read()); // first byte of "second\n"

        byte[] wiped = inputStream.fetchLastWipedLineForTest();
        assertNotNull(wiped);
        assertTrue(isAllZero(wiped));
    }

    @Test
    public void testSecretAndOrdinaryLinesInterleaveByQueueOrder() throws IOException {
        CommandInputStreamModule inputStream = startedStream();
        Scanner scanner = new Scanner(inputStream);

        assertTrue(inputStream.writeLine("ordinary").getSuccess());
        assertTrue(inputStream.writeSecret("s3cr3t".toCharArray()).getSuccess());
        assertTrue(inputStream.writeLine("tail").getSuccess());

        // drain order: ALL ordinary lines first, then the secret
        // queue — declared cross-queue ordering (answers to earlier
        // prompts are delivered first); the secret written between the
        // two ordinary lines drains LAST
        assertEquals("ordinary", scanner.nextLine());
        assertEquals("tail", scanner.nextLine());
        assertEquals("s3cr3t", scanner.nextLine());
    }

    @Test
    public void testClearWipesAllPendingLinesInBothQueues() {
        CommandInputStreamModule inputStream = startedStream();

        assertTrue(inputStream.writeLine("ordinary").getSuccess());
        assertTrue(inputStream.writeSecret("s3cr3t".toCharArray()).getSuccess());
        assertTrue(inputStream.writeSecret("hunter2".toCharArray()).getSuccess());

        byte[] ordinaryRef = inputStream.fetchQueuedLineForTest(false, 0);
        byte[] secretRef0 = inputStream.fetchQueuedLineForTest(true, 0);
        byte[] secretRef1 = inputStream.fetchQueuedLineForTest(true, 1);
        assertNotNull(ordinaryRef);
        assertNotNull(secretRef0);
        assertNotNull(secretRef1);

        inputStream.clear();

        assertTrue(isAllZero(ordinaryRef));
        assertTrue(isAllZero(secretRef0));
        assertTrue(isAllZero(secretRef1));
        assertEquals(0, inputStream.fetchQueuedLineCountForTest(false));
        assertEquals(0, inputStream.fetchQueuedLineCountForTest(true));
    }

    @Test
    public void testCloseWipesAllPendingLinesInBothQueues() {
        CommandInputStreamModule inputStream = startedStream();

        assertTrue(inputStream.writeLine("ordinary").getSuccess());
        assertTrue(inputStream.writeSecret("s3cr3t".toCharArray()).getSuccess());

        byte[] ordinaryRef = inputStream.fetchQueuedLineForTest(false, 0);
        byte[] secretRef = inputStream.fetchQueuedLineForTest(true, 0);

        inputStream.close();

        assertTrue(isAllZero(ordinaryRef));
        assertTrue(isAllZero(secretRef));
        assertEquals(0, inputStream.fetchQueuedLineCountForTest(false));
        assertEquals(0, inputStream.fetchQueuedLineCountForTest(true));
    }

    @Test
    public void testWriteSecretEmptyInputQueuesEmptyLine() {
        CommandInputStreamModule inputStream = startedStream();
        Scanner scanner = new Scanner(inputStream);

        char[] empty = new char[0];
        assertTrue(inputStream.writeSecret(empty).getSuccess());
        assertTrue(isAllZero(empty));

        assertEquals("", scanner.nextLine());
    }

    @Test
    public void testConcurrentWriteSecretAndWriteLine() throws Exception {
        final CommandInputStreamModule inputStream = startedStream();
        final int writers = 4;
        final int linesPerWriter = 25;
        final CountDownLatch writersDone = new CountDownLatch(writers);
        final AtomicInteger failures = new AtomicInteger(0);

        for (int w = 0; w < writers; w++) {
            final int writerIndex = w;
            Thread writer = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        for (int i = 0; i < linesPerWriter; i++) {
                            if ((i & 1) == 0) {
                                char[] secret = ("s3cr3t-" + writerIndex + "-" + i).toCharArray();
                                if (!inputStream.writeSecret(secret).getSuccess())
                                    failures.incrementAndGet();
                            }
                            else {
                                if (!inputStream.writeLine("line-" + writerIndex + "-" + i).getSuccess())
                                    failures.incrementAndGet();
                            }
                        }
                    }
                    finally {
                        writersDone.countDown();
                    }
                }
            });
            writer.start();
        }

        assertTrue(writersDone.await(10, TimeUnit.SECONDS));
        assertEquals(0, failures.get());

        // every queued line is readable exactly once; secret lines
        // carry their content, ordinary lines theirs — total count is
        // the invariant (cross-queue order is the declared drain rule)
        Scanner scanner = new Scanner(inputStream);
        int secretLines = 0;
        int ordinaryLines = 0;
        for (int i = 0; i < writers * linesPerWriter; i++) {
            String line = scanner.nextLine();
            if (line.startsWith("s3cr3t-"))
                secretLines++;
            else if (line.startsWith("line-"))
                ordinaryLines++;
            else
                fail("Unexpected queued line [" + line + "]");
        }

        // per writer: even indices (0,2,...,24) are secrets = 13,
        // odd indices are ordinary lines = 12
        assertEquals(writers * (linesPerWriter + 1) / 2, secretLines);
        assertEquals(writers * (linesPerWriter / 2), ordinaryLines);
    }

    @Test
    public void testProductionLifecycleMirrorPath() {
        // the default ctor resolves the lifecycle mirror through
        // ModuleManager — exercise the real path with the test-scoped
        // lifecycle writer, then restore
        CoreLifecycleState previous = ModuleManager.getCoreLifecycleState();
        try {
            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.TERMINATED, "test");

            CommandInputStreamModule inputStream = new CommandInputStreamModule();
            char[] secret = "s3cr3t".toCharArray();
            assertFalse(inputStream.writeSecret(secret).getSuccess());
            assertTrue(isAllZero(secret));
        }
        finally {
            ModuleManager.setCoreLifecycleStatusForTests(previous, "test restore");
        }
    }

    @Test
    public void testSecretLineBytesAreUtf8Encoded() throws IOException {
        CommandInputStreamModule inputStream = startedStream();

        char[] secret = "pässwörd".toCharArray();
        assertTrue(inputStream.writeSecret(secret).getSuccess());

        // read the raw queued bytes: UTF-8 encoding + '\n'
        byte[] expected = ("pässwörd\n").getBytes(StandardCharsets.UTF_8);
        byte[] actual = new byte[expected.length];
        int read = 0;
        while (read < expected.length) {
            int b = inputStream.read();
            assertTrue(b != -1);
            actual[read++] = (byte) b;
        }

        assertArrayEquals(expected, actual);
    }

    @Test
    public void testWriteLineStillRejectsAtCap() {
        CommandInputStreamModule inputStream = startedStream();

        for (int i = 0; i < 1000; i++)
            assertTrue(inputStream.writeLine("line-" + i).getSuccess());

        assertFalse(inputStream.writeLine("overflow").getSuccess());
        // the secret lane is unaffected by the ordinary queue's cap
        assertTrue(inputStream.writeSecret("s3cr3t".toCharArray()).getSuccess());
    }

    @Test
    public void testSecretQueueCapIsIndependentOfOrdinaryQueue() {
        CommandInputStreamModule inputStream = startedStream();

        for (int i = 0; i < 1000; i++)
            assertTrue(inputStream.writeSecret(("s" + i).toCharArray()).getSuccess());

        // ordinary writeLine still admits — separate bounded queues
        assertTrue(inputStream.writeLine("ordinary").getSuccess());
        assertFalse(inputStream.writeSecret("overflow".toCharArray()).getSuccess());
    }

    // lifecycle-hardening c-08 — clear() racing a BLOCKED read(): the
    // reader parked in INPUT_LOCK.wait() is NOT woken by clear() (clear
    // is not close — the stream stays open for new input), so the
    // deterministic contract is that the reader observes ONLY
    // post-clear input: pre-clear queued bytes AND the partially
    // consumed in-flight line are wiped and can never surface. This
    // pins that behavior — a regression that let stale cleared bytes
    // leak into the reader would fail here
    @Test
    public void testClearDuringBlockedReadDeliversOnlyPostClearInput() throws Exception {
        final CommandInputStreamModule inputStream = startedStream();

        // seed one line and DRAIN it fully so the stream is empty —
        // the next read() will park inside waitForInput
        assertTrue(inputStream.writeLine("pre-clear-line").getSuccess());
        int drained;
        do {
            drained = inputStream.read();
        }
        while (drained != '\n');

        final AtomicInteger firstByte = new AtomicInteger(-2);
        Thread reader = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    firstByte.set(inputStream.read());
                }
                catch (IOException e) {
                    firstByte.set(-3);
                }
            }
        });
        reader.start();

        // give the reader a moment to enter the blocking wait, then
        // clear (wipes every pending byte[] AND the in-flight line)
        // and write fresh input — the reader must return the FIRST
        // byte of the NEW line, never a stale pre-clear byte
        Thread.sleep(100L);
        inputStream.clear();
        assertTrue(inputStream.writeLine("post-clear").getSuccess());

        reader.join(5000);
        assertFalse(reader.isAlive(), "the blocked read must be released by the post-clear write");
        assertEquals('p', firstByte.get(),
            "the reader must observe only post-clear input — 'p' of \"post-clear\", got [" + firstByte.get() + "]");

        inputStream.close();
    }

    // lifecycle-hardening c-08 — secret-queue cap under CONCURRENT
    // writers: the check-and-enqueue runs inside INPUT_LOCK so the
    // pending-secret queue can never exceed MAX_PENDING_LINES even
    // when demand is several times the cap; every accepted secret is
    // drained exactly once
    @Test
    public void testConcurrentWriteSecretNeverExceedsPendingCap() throws Exception {
        final CommandInputStreamModule inputStream = startedStream();
        final int writers = 6;
        final int attemptsPerWriter = 400; // 2400 total demand > 1000 cap
        final CountDownLatch writersDone = new CountDownLatch(writers);
        final AtomicInteger accepted = new AtomicInteger(0);
        final AtomicInteger rejected = new AtomicInteger(0);
        final AtomicInteger failures = new AtomicInteger(0);

        for (int w = 0; w < writers; w++) {
            final int writerIndex = w;
            Thread writer = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        for (int i = 0; i < attemptsPerWriter; i++) {
                            char[] secret = ("SEC" + writerIndex + "-" + i).toCharArray();
                            ProcessingResult<Boolean> result = inputStream.writeSecret(secret);

                            if (result == null || !result.getSuccess()) {
                                if (result != null)
                                    rejected.incrementAndGet();
                                else
                                    failures.incrementAndGet();
                            }
                            else {
                                accepted.incrementAndGet();
                            }
                        }
                    }
                    finally {
                        writersDone.countDown();
                    }
                }
            });
            writer.start();
        }

        assertTrue(writersDone.await(30, TimeUnit.SECONDS));
        assertEquals(0, failures.get());
        assertTrue(rejected.get() > 0, "demand must exceed the cap so rejections occur");
        assertTrue(accepted.get() <= 1000,
            "the pending-secret queue can never exceed MAX_PENDING_LINES; accepted was [" + accepted.get() + "]");

        // the queue itself must agree — no check-then-act overflow
        assertEquals(accepted.get(), inputStream.fetchQueuedLineCountForTest(true),
            "every accepted secret must be queued and none extra");
        assertTrue(inputStream.fetchQueuedLineCountForTest(true) <= 1000);

        inputStream.close();
    }
}
