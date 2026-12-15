package io.github.dp3510.core.terminal.tools;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Scanner;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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
}
