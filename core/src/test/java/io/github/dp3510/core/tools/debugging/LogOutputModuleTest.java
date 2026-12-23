package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class LogOutputModuleTest {

    @Test
    public void testStreamFailureQueueStaysBoundedUnderFlood() throws Exception {
        LogOutputModule logOutput = LogOutputModule.getInstance();

        // flood far past the queue capacity: the drop-oldest policy must
        // keep the producer non-blocking and the resident queue bounded
        for (int i = 0; i < 5000; i++)
            logOutput.printStreamFailure("stream failure flood " + i);

        Field queueField = LogOutputModule.class.getDeclaredField("STREAM_FAILURE_QUEUE");
        queueField.setAccessible(true);
        BlockingQueue<?> failureQueue = (BlockingQueue<?>) queueField.get(logOutput);

        assertTrue(failureQueue.size() <= 1024, "The stream failure queue must never exceed its declared capacity; size was [" + failureQueue.size() + "].");
    }

    // c-04 review — console-async OFF parity: with
    // RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED=false the built-in console
    // sink stays synchronous under OUTPUT_LOCK, so a log line printed
    // before printCommandOutput must appear before it in the captured
    // stream (the pre-c-04 ordering contract embedders rely on)
    @Test
    public void testPrintCommandOutputOrderedAfterSynchronousConsoleLine() throws Exception {
        LogOutputModule logOutput = LogOutputModule.getInstance();
        logOutput.resetSink();

        RuntimeResilienceConfigurationsModule original =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);

        ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
        ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, consoleAsyncConfig(false));

        PrintStream originalOut = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));

            String logMarker = "c04-sync-console-log-line";
            String commandMarker = "c04-sync-command-output";

            logOutput.print(logMarker, false, LogStatus.INFO, true);
            logOutput.printCommandOutput(commandMarker);
            System.out.flush();

            String captured = buffer.toString(StandardCharsets.UTF_8);
            int logIndex = captured.indexOf(logMarker);
            int commandIndex = captured.indexOf(commandMarker);

            assertTrue(logIndex >= 0, "The synchronous console line must reach stdout; captured was [" + captured + "].");
            assertTrue(commandIndex > logIndex,
                "printCommandOutput must stay ordered after the preceding log line when console async is disabled; captured was [" + captured + "].");
        }
        finally {
            System.setOut(originalOut);
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
            if (original != null)
                ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, original);
        }
    }

    // c-04 review — console-async ON parity: the default async channel
    // delivers the same log line (best-effort ordering vs command output,
    // documented BC note) while printCommandOutput stays synchronous —
    // both must reach stdout
    @Test
    public void testPrintCommandOutputAndAsyncConsoleBothDeliver() throws Exception {
        LogOutputModule logOutput = LogOutputModule.getInstance();
        logOutput.resetSink();

        RuntimeResilienceConfigurationsModule original =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);

        ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
        ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, consoleAsyncConfig(true));

        PrintStream originalOut = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));

            String logMarker = "c04-async-console-log-line";
            String commandMarker = "c04-async-command-output";

            logOutput.print(logMarker, false, LogStatus.INFO, true);
            logOutput.printCommandOutput(commandMarker);
            System.out.flush();

            // command output is the synchronous interactive contract —
            // present immediately; the log line travels the bounded async
            // console queue, so await its delivery
            assertTrue(buffer.toString(StandardCharsets.UTF_8).contains(commandMarker),
                "printCommandOutput must reach stdout synchronously.");

            awaitStreamContains(buffer, logMarker, 5000L);
        }
        finally {
            System.setOut(originalOut);
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
            if (original != null)
                ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, original);
        }
    }

    // c-04 review — throttled drop reports: a flood of same-kind
    // reportThrottledStreamFailure calls must produce AT MOST ONE
    // printStreamFailure per
    // RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS; a different
    // kind reports independently (kind cardinality stays bounded by the
    // callers' fixed kind strings)
    @Test
    public void testThrottledStreamFailureReportsOncePerInterval() throws Exception {
        LogOutputModule logOutput = LogOutputModule.getInstance();

        PrintStream originalErr = System.err;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        String suffix = Long.toString(System.nanoTime());
        String kind = "c04-throttle-kind-" + suffix;
        String message = "c04-throttle-message-" + suffix;
        String otherMessage = "c04-throttle-other-" + suffix;

        try {
            System.setErr(new PrintStream(buffer, true, StandardCharsets.UTF_8));

            for (int i = 0; i < 100; i++)
                logOutput.reportThrottledStreamFailure(kind, message);

            logOutput.reportThrottledStreamFailure(kind + "-other", otherMessage);

            awaitStreamContains(buffer, message, 5000L);
            awaitStreamContains(buffer, otherMessage, 5000L);

            String captured = buffer.toString(StandardCharsets.UTF_8);
            assertEquals(1, countOccurrences(captured, message),
                "a same-kind flood must produce exactly one stream-failure report per interval; captured was [" + captured + "].");
            assertEquals(1, countOccurrences(captured, otherMessage),
                "a different report kind must still report independently; captured was [" + captured + "].");
        }
        finally {
            System.setErr(originalErr);
        }
    }

    // lifecycle-hardening c-08 — sink-swap-vs-dispatch unit pin
    // (complementing the jcstress scenario): the volatile SINK swap
    // must deliver each line WHOLLY to the sink that was current —
    // never torn across the swap boundary
    @Test
    public void testSinkSwapDeliversEachLineToExactlyOneSink() {
        LogOutputModule logOutput = LogOutputModule.getInstance();
        RecordingSink sinkA = new RecordingSink();
        RecordingSink sinkB = new RecordingSink();

        try {
            logOutput.setSink(sinkA);
            logOutput.print("swap-marker-a", false, LogStatus.INFO, true);

            logOutput.setSink(sinkB);
            logOutput.print("swap-marker-b", false, LogStatus.INFO, true);

            logOutput.print("swap-marker-b2", false, LogStatus.INFO, true);

            assertTrue(sinkA.snapshot().contains("swap-marker-a"),
                "the line printed under sink A must reach sink A");
            assertFalse(sinkA.snapshot().contains("swap-marker-b")
                || sinkA.snapshot().contains("swap-marker-b2"),
                "lines printed under sink B must never reach sink A — torn dispatch");
            assertTrue(sinkB.snapshot().contains("swap-marker-b")
                && sinkB.snapshot().contains("swap-marker-b2"),
                "the lines printed under sink B must reach sink B");
            assertFalse(sinkB.snapshot().contains("swap-marker-a"),
                "the line printed under sink A must never reach sink B — torn dispatch");
        }
        finally {
            logOutput.resetSink();
        }
    }

    // lifecycle-hardening c-08 — clearFileSink ABA pin: the identity
    // (==) check must never let a STALE reference remove a NEWER sink —
    // setFileSink(A) -> setFileSink(B) -> clearFileSink(A) leaves B
    // installed; only clearFileSink(B) removes it
    @Test
    public void testClearFileSinkStaleReferenceCannotRemoveNewerSink() {
        LogOutputModule logOutput = LogOutputModule.getInstance();
        RecordingSink fileA = new RecordingSink();
        RecordingSink fileB = new RecordingSink();

        try {
            // ABA sequence: install A, install B, clear the STALE A —
            // B must survive and keep receiving file-channel lines
            logOutput.setFileSink(fileA);
            logOutput.setFileSink(fileB);
            logOutput.clearFileSink(fileA);
            logOutput.print("aba-marker-one", false, LogStatus.INFO, true);

            assertTrue(fileB.snapshot().contains("aba-marker-one"),
                "the newer file sink B must survive clearFileSink(stale A)");
            assertFalse(fileA.snapshot().contains("aba-marker-one"),
                "the stale file sink A must not receive lines after being replaced");

            // positive control: clearing the CURRENT reference does remove it
            logOutput.clearFileSink(fileB);
            logOutput.print("aba-marker-two", false, LogStatus.INFO, true);

            assertFalse(fileB.snapshot().contains("aba-marker-two"),
                "clearFileSink on the installed reference must remove the file sink");
        }
        finally {
            logOutput.setFileSink(null);
            logOutput.resetSink();
        }
    }

    // c-04 support — configurations module with only the console-async
    // knob overridden; every other field keeps the documented default
    // (17-arg ctor, field order of RuntimeResilienceConfigurationsModule)
    private static RuntimeResilienceConfigurationsModule consoleAsyncConfig(
        boolean consoleAsyncEnabled
    ) {
        return new RuntimeResilienceConfigurationsModule(
            70, 3, 30000L, 85, 4194304L, 0L,
            true, "",
            250L, 60000L,
            consoleAsyncEnabled, true,
            32, 1024, 8192,
            true, 1024
        );
    }

    private static void awaitStreamContains(
        ByteArrayOutputStream buffer,
        String marker,
        long timeoutMillis
    ) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (System.currentTimeMillis() < deadline) {
            if (buffer.toString(StandardCharsets.UTF_8).contains(marker))
                return;

            Thread.sleep(25L);
        }

        fail("Timed out waiting for [" + marker + "] in the captured stream; captured was [" + buffer.toString(StandardCharsets.UTF_8) + "].");
    }

    private static int countOccurrences(
        String text,
        String needle
    ) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(needle, index)) >= 0) {
            count++;
            index += needle.length();
        }

        return count;
    }

    // recording sink for the c-08 swap/ABA pins — every print overload
    // funnels into the 2-arg record via the interface defaults
    private static class RecordingSink implements LxLogSinkInt {

        private final List<String> lines = new CopyOnWriteArrayList<>();

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            this.lines.add(String.valueOf(output));
        }

        public List<String> snapshot(
        ) {
            return this.lines;
        }
    }
}
