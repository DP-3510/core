package io.github.dp3510.core.tools.debugging;
// java
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.*;

// ur-17 gap G-1 — the named-route API of the built-in LogEventRouterModule
// (registerRoute/unregisterRoute + per-route fan-out under OUTPUT_LOCK)
// had zero production callers and zero functional tests; ur-18 covered
// only the route-table mutation DURING active routing. These tests pin
// the single-thread contract: formatted-line delivery, per-status
// error-stream derivation, key validation, replacement semantics,
// unregister taking effect and failing-sink isolation
public class LogEventRouterModuleTest {

    private LogOutputModule logOutput;
    private RecordingSink console;
    private LogEventRouterModule router;

    @BeforeEach
    public void setUp() {
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, true, true, true));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        this.logOutput = LogOutputModule.getInstance();
        this.console = new RecordingSink();
        this.logOutput.setSink(this.console);
        this.logOutput.setFileSink(null);

        this.router = new LogEventRouterModule(this.logOutput);
    }

    @AfterEach
    public void tearDown() {
        ModuleManager.setDebuggingModule(new DebuggingModule());
        ModuleManager.setFileLoggingModule(new FileLoggingModule());
        this.logOutput.resetSink();
        this.logOutput.setFileSink(null);
    }

    @Test
    public void testRegisteredRouteReceivesFormattedLineWithErrorStreamDerivation() {
        RecordingSink routeSink = new RecordingSink();

        assertTrue(this.router.registerRoute("mat07-audit", routeSink).getSuccess());

        LogStatus[] statuses = { LogStatus.INFO, LogStatus.MESSAGE, LogStatus.WARNING, LogStatus.ERROR, LogStatus.EXCEPTION, LogStatus.SECURITY };
        boolean[] expectedErrorStream = { false, false, false, true, true, true };

        for (int i = 0; i < statuses.length; i++) {
            LogEvent<Object> event = new LogEvent<>(statuses[i], true, "mat07-route-line-" + i, null, null, null, false);
            assertTrue(this.router.route(event).getSuccess(), "route() must succeed for status [" + statuses[i] + "]");
        }

        // c-04: route sinks dispatch through the async route dispatcher —
        // await bounded delivery before asserting
        awaitRouteLines(routeSink, statuses.length);
        assertEquals(statuses.length, routeSink.LINES.size(), "Every routed event must reach the named sink exactly once.");
        // the console sink is the shared LogOutputModule singleton's sink:
        // unrelated ambient log traffic from other threads can land in it,
        // so the assertion counts only this test's marker lines
        assertEquals(statuses.length, this.console.countMarkerLines("mat07-route-line-"), "Every routed event must still reach the console sink exactly once.");

        for (int i = 0; i < statuses.length; i++) {
            RecordedLine line = routeSink.LINES.get(i);
            assertTrue(line.text.contains("mat07-route-line-" + i), "The sink must receive the formatted line containing the message, got [" + line.text + "]");
            assertEquals(expectedErrorStream[i], line.errorStream, "Status [" + statuses[i] + "] must derive errorStream [" + expectedErrorStream[i] + "]");
            assertEquals(statuses[i], line.logStatus);
        }
    }

    @Test
    public void testUnregisterRouteStopsDeliveryAndIsIdempotent() {
        RecordingSink routeSink = new RecordingSink();

        assertTrue(this.router.registerRoute("mat07-ephemeral", routeSink).getSuccess());
        assertTrue(this.router.route(new LogEvent<>(LogStatus.INFO, true, "mat07-before-unregister", null, null, null, false)).getSuccess());
        awaitRouteLines(routeSink, 1);
        assertEquals(1, routeSink.LINES.size());

        assertTrue(this.router.unregisterRoute("mat07-ephemeral").getSuccess());
        // unregistering an absent key is an idempotent success
        assertTrue(this.router.unregisterRoute("mat07-ephemeral").getSuccess());
        assertTrue(this.router.unregisterRoute("mat07-never-registered").getSuccess());

        assertTrue(this.router.route(new LogEvent<>(LogStatus.INFO, true, "mat07-after-unregister", null, null, null, false)).getSuccess());
        assertEquals(1, routeSink.LINES.size(), "An unregistered route must not receive later events.");
        assertEquals(2, this.console.countMarkerLines("mat07-"), "The console route must keep receiving every event.");
    }

    @Test
    public void testDuplicateRouteKeyReplacesPreviousSink() {
        RecordingSink firstSink = new RecordingSink();
        RecordingSink secondSink = new RecordingSink();

        assertTrue(this.router.registerRoute("mat07-dup", firstSink).getSuccess());
        assertTrue(this.router.registerRoute("mat07-dup", secondSink).getSuccess());

        assertTrue(this.router.route(new LogEvent<>(LogStatus.INFO, true, "mat07-dup-line", null, null, null, false)).getSuccess());
        awaitRouteLines(secondSink, 1);

        assertEquals(0, firstSink.LINES.size(), "Re-registering a route key must replace the previous sink.");
        assertEquals(1, secondSink.LINES.size());
        assertTrue(secondSink.LINES.get(0).text.contains("mat07-dup-line"));
    }

    @Test
    public void testFailingRouteSinkDoesNotBreakDispatch() {
        RecordingSink goodSink = new RecordingSink();
        LxLogSinkInt badSink = new LxLogSinkInt() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                throw new RuntimeException("sink exploded on purpose");
            }
        };

        assertTrue(this.router.registerRoute("mat07-good", goodSink).getSuccess());
        assertTrue(this.router.registerRoute("mat07-bad", badSink).getSuccess());

        // LinkedHashMap route order: the bad sink is registered second, so
        // the good sink already received the line before the failure —
        // route() must still report success and the console line must be
        // intact (the failure is reported through the printStreamFailure
        // bypass, never back through ProcessingResult)
        ProcessingResult<Boolean> result = this.router.route(new LogEvent<>(LogStatus.ERROR, false, "mat07-failure-isolation", null, null, null, false));

        assertTrue(result.getSuccess(), "A failing route sink must not fail the route() result.");
        awaitRouteLines(goodSink, 1);
        assertEquals(1, goodSink.LINES.size(), "The remaining route sinks must still receive the line.");
        assertTrue(goodSink.LINES.get(0).text.contains("mat07-failure-isolation"));
        assertEquals(1, this.console.countMarkerLines("mat07-failure-isolation"), "The console dispatch must be unaffected by the route failure.");
        RecordedLine consoleLine = this.console.findMarkerLine("mat07-failure-isolation");
        assertNotNull(consoleLine, "The routed line must reach the console sink.");
        assertTrue(consoleLine.errorStream, "An ERROR event must reach the console on the error stream.");
    }

    @Test
    public void testRouteKeyAndSinkValidation() {
        RecordingSink sink = new RecordingSink();

        assertFalse(this.router.registerRoute(null, sink).getSuccess());
        assertFalse(this.router.registerRoute("", sink).getSuccess());
        assertFalse(this.router.registerRoute("mat07-null-sink", null).getSuccess());

        assertFalse(this.router.unregisterRoute(null).getSuccess());
        assertFalse(this.router.unregisterRoute("").getSuccess());

        assertFalse(this.router.route(null).getSuccess());

        // no route was registered by the rejected calls — a route() still
        // succeeds and reaches only the console sink
        assertTrue(this.router.route(new LogEvent<>(LogStatus.INFO, true, "mat07-validation", null, null, null, false)).getSuccess());
        assertEquals(1, this.console.countMarkerLines("mat07-validation"));
    }

    @Test
    public void testCoreCategoryEventHonorsPerStatusConsoleToggle() {
        // 9-arg DebuggingModule: (hours, CORE_OUT_PUT, CORE_EVENT_OUT_PUT,
        // INFO, MESSAGE, SECURITY, WARNING, ERROR, EXCEPTION)
        // INFO_OUT_PUT=false + CORE_EVENT_OUT_PUT=true: a CORE-category INFO
        // event must NOT reach the console — it looks like [INFO] and the
        // INFO toggle governs it; only the dedicated core-events file
        // channel may carry it
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, false, true, true, true, true, true));

        assertTrue(this.router.route(new LogEvent<>(null, LogStatus.INFO, true, "mat07-core-info-hidden", null, null, null, false, LogEventCategory.CORE)).getSuccess());
        assertEquals(0, this.console.countMarkerLines("mat07-core-info-hidden"), "CORE-category INFO must honor INFO_OUT_PUT=false on the console.");

        // flipping only INFO_OUT_PUT must reveal the same event — the
        // CORE-event channel toggle stays enabled
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, true, true, true, true, true));

        assertTrue(this.router.route(new LogEvent<>(null, LogStatus.INFO, true, "mat07-core-info-shown", null, null, null, false, LogEventCategory.CORE)).getSuccess());
        assertEquals(1, this.console.countMarkerLines("mat07-core-info-shown"), "CORE-category INFO must print when INFO_OUT_PUT=true and CORE_EVENT_OUT_PUT=true.");
    }

    @Test
    public void testCoreCategoryEventHonorsWarningToggleAndCoreEventToggle() {
        // WARNING_OUT_PUT=false hides a CORE-category WARNING even though
        // the dedicated CORE-event channel is on
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, true, true, false, true, true));

        assertTrue(this.router.route(new LogEvent<>(null, LogStatus.WARNING, true, "mat07-core-warning-hidden", null, null, null, false, LogEventCategory.CORE)).getSuccess());
        assertEquals(0, this.console.countMarkerLines("mat07-core-warning-hidden"), "CORE-category WARNING must honor WARNING_OUT_PUT=false on the console.");

        // CORE_EVENT_OUT_PUT=false hides even an INFO-allowed event — the
        // dedicated channel toggle remains mandatory for CORE events
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, false, true, true, true, true, true, true));

        assertTrue(this.router.route(new LogEvent<>(null, LogStatus.INFO, true, "mat07-core-event-off", null, null, null, false, LogEventCategory.CORE)).getSuccess());
        assertEquals(0, this.console.countMarkerLines("mat07-core-event-off"), "CORE_EVENT_OUT_PUT=false must still suppress CORE-category events.");

        // ROUTINE events are unaffected by the CORE-event toggle
        assertTrue(this.router.route(new LogEvent<>(LogStatus.INFO, true, "mat07-routine-info", null, null, null, false)).getSuccess());
        assertEquals(1, this.console.countMarkerLines("mat07-routine-info"), "ROUTINE INFO must print with INFO_OUT_PUT=true regardless of CORE_EVENT_OUT_PUT.");
    }

    // c-04 — async route dispatch: a route sink that blocks must never
    // stall route() (bounded-time enqueue off OUTPUT_LOCK) nor the
    // console/file fan-out under OUTPUT_LOCK
    @Test
    public void testBlockingRouteSinkDoesNotStallRouteCall() {
        CountDownLatch sinkEntered = new CountDownLatch(1);
        CountDownLatch releaseSink = new CountDownLatch(1);
        AtomicBoolean sinkReceived = new AtomicBoolean(false);

        LxLogSinkInt blockingSink = new LxLogSinkInt() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
            }

            @Override
            public void print(
                String output,
                boolean errorStream,
                LogStatus logStatus,
                LogEventCategory category
            ) {
                sinkReceived.set(true);
                sinkEntered.countDown();
                try {
                    releaseSink.await(30, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };

        assertTrue(this.router.registerRoute("mat07-blocking", blockingSink).getSuccess());

        long startNanos = System.nanoTime();
        ProcessingResult<Boolean> result = this.router.route(new LogEvent<>(LogStatus.INFO, true, "mat07-blocking-line", null, null, null, false));
        long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L;

        try {
            assertTrue(result.getSuccess());
            assertTrue(elapsedMillis < 5000L,
                "route() must return promptly while a route sink is blocked; took [" + elapsedMillis + "]ms");
            assertTrue(sinkEntered.await(10, TimeUnit.SECONDS), "the shared route writer never reached the blocking sink");
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("interrupted while waiting for the route writer");
        }
        finally {
            releaseSink.countDown();
        }

        assertTrue(sinkReceived.get());
    }

    // c-04 — the hard route-count cap (RUNTIME_RESILIENCE_LOG_MAX_ROUTES)
    // bounds per-route queue residency: excess registrations are
    // rejected, counted and reported — never silently queued
    @Test
    public void testMaxRoutesCapRejectsExcessRegistrations() {
        RuntimeResilienceConfigurationsModule original =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);

        ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
        ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, routeAsyncConfig(3, true));

        try {
            for (int i = 0; i < 3; i++)
                assertTrue(this.router.registerRoute("mat07-capped-" + i, new RecordingSink()).getSuccess(),
                    "route " + i + " within the cap must register");

            ProcessingResult<Boolean> rejected = this.router.registerRoute("mat07-capped-overflow", new RecordingSink());
            assertFalse(rejected.getSuccess(), "registration beyond RUNTIME_RESILIENCE_LOG_MAX_ROUTES must be rejected");

            // re-registering an EXISTING key replaces, it does not count
            // against the cap
            assertTrue(this.router.registerRoute("mat07-capped-0", new RecordingSink()).getSuccess(),
                "re-registration of an existing route key must succeed at the cap");
        }
        finally {
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
            if (original != null)
                ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, original);
        }
    }

    // c-04 — the async escape hatch: with
    // RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED=false route sinks are
    // invoked synchronously (off OUTPUT_LOCK) — the documented BC/debug
    // path
    @Test
    public void testRouteAsyncDisabledDeliversSynchronously() {
        RuntimeResilienceConfigurationsModule original =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);

        ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
        ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, routeAsyncConfig(32, false));

        try {
            RecordingSink routeSink = new RecordingSink();
            assertTrue(this.router.registerRoute("mat07-sync", routeSink).getSuccess());

            assertTrue(this.router.route(new LogEvent<>(LogStatus.INFO, true, "mat07-sync-line", null, null, null, false)).getSuccess());

            // no await: the disabled toggle delivers inside route()
            assertEquals(1, routeSink.LINES.size(), "sync route dispatch must deliver before route() returns");
            assertTrue(routeSink.LINES.get(0).text.contains("mat07-sync-line"));
        }
        finally {
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
            if (original != null)
                ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, original);
        }
    }

    // c-04 regression (jcstress LogRouteTableStressTest outcome-3): the
    // shared writer dequeues an entry and blocks inside sink.print; a
    // concurrent unregisterRoute bounded drain must NOT overtake the
    // in-flight write — the per-record writeLock serializes
    // poll+writeEntry so per-sink FIFO is preserved
    @Test
    public void testUnregisterDrainPreservesFifoBehindBlockedWriter() {
        CountDownLatch writerEntered = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        List<String> writtenOrder = new CopyOnWriteArrayList<>();

        LxLogSinkInt gatedSink = new LxLogSinkInt() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                writerEntered.countDown();
                try {
                    // every print funnels here; only the FIRST call
                    // (the writer's in-flight entry) actually waits —
                    // the latch is already open for the drain's calls
                    releaseWriter.await(30, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                writtenOrder.add(output);
            }
        };

        assertTrue(this.router.registerRoute("mat07-fifo", gatedSink).getSuccess());

        for (int i = 0; i < 3; i++)
            assertTrue(this.router.route(new LogEvent<>(LogStatus.INFO, true, "mat07-fifo-" + i, null, null, null, false)).getSuccess());

        try {
            assertTrue(writerEntered.await(10, TimeUnit.SECONDS), "the shared route writer never reached the gated sink");

            final AtomicBoolean unregisterDone = new AtomicBoolean(false);
            Thread unregisterThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    router.unregisterRoute("mat07-fifo");
                    unregisterDone.set(true);
                }
            });
            unregisterThread.start();

            // give the bounded drain time to reach its writeLock
            // tryLock behind the writer's in-flight print, then let
            // the writer finish — the drain must write the tail AFTER
            // the writer's entry, in queue order
            Thread.sleep(300);
            releaseWriter.countDown();

            unregisterThread.join(15000);
            assertFalse(unregisterThread.isAlive(), "unregisterRoute did not return after the bounded drain.");
            assertTrue(unregisterDone.get());

            awaitWrittenLines(writtenOrder, 3);
            assertEquals(3, writtenOrder.size(), "the blocked writer entry plus the two drained tail entries must all be delivered.");
            assertTrue(writtenOrder.get(0).contains("mat07-fifo-0"), "FIFO violated: expected the writer's entry first, got [" + writtenOrder.get(0) + "]");
            assertTrue(writtenOrder.get(1).contains("mat07-fifo-1"), "FIFO violated at position 1: [" + writtenOrder.get(1) + "]");
            assertTrue(writtenOrder.get(2).contains("mat07-fifo-2"), "FIFO violated at position 2: [" + writtenOrder.get(2) + "]");
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("interrupted during the FIFO drain test");
        }
        finally {
            releaseWriter.countDown();
        }
    }

    // c-04 regression — the stranded-entry residual: an entry enqueued
    // onto a route retired BETWEEN the dispatch snapshot and the
    // bounded offer must be counted as a timeboxed drop, never
    // stranded silently. capacity=1 keeps the CORE bounded offer
    // blocked while unregisterRoute retires the record
    @Test
    public void testEnqueueOntoRetiredRouteIsCountedNotStranded() {
        RuntimeResilienceConfigurationsModule original =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);

        ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
        ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, routeQueueConfig(8000L, 1));

        CountDownLatch writerEntered = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        List<String> written = new CopyOnWriteArrayList<>();

        LxLogSinkInt gatedSink = new LxLogSinkInt() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                writerEntered.countDown();
                try {
                    releaseWriter.await(30, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                written.add(output);
            }
        };

        try {
            assertTrue(this.router.registerRoute("mat07-strand", gatedSink).getSuccess());

            long dropsBefore = this.logOutput.getLogSaturationMetrics().getRouteSinkTimeboxedDrops();

            // line 0: dequeued by the writer, which blocks inside print
            assertTrue(this.router.route(new LogEvent<>(null, LogStatus.INFO, true, "mat07-strand-0", null, null, null, false, LogEventCategory.CORE)).getSuccess());
            assertTrue(writerEntered.await(10, TimeUnit.SECONDS), "the shared route writer never reached the gated sink");

            // line 1: fills the single queue slot (route() returns only
            // after the bounded offer completes, so it is queued)
            assertTrue(this.router.route(new LogEvent<>(null, LogStatus.INFO, true, "mat07-strand-1", null, null, null, false, LogEventCategory.CORE)).getSuccess());

            // line 2 on a producer thread: the CORE bounded offer stays
            // blocked on the full queue while the route is retired
            final AtomicBoolean routeDone = new AtomicBoolean(false);
            Thread producer = new Thread(new Runnable() {
                @Override
                public void run() {
                    router.route(new LogEvent<>(null, LogStatus.INFO, true, "mat07-strand-2", null, null, null, false, LogEventCategory.CORE));
                    routeDone.set(true);
                }
            });
            producer.start();

            // let the offer block, then retire the route: the bounded
            // drain cannot take the writer's writeLock (stuck print),
            // counts the queued tail, and the in-flight offer lands on
            // the retired queue — it must be counted, not stranded
            Thread.sleep(300);
            assertTrue(this.router.unregisterRoute("mat07-strand").getSuccess());

            producer.join(15000);
            assertFalse(producer.isAlive(), "route() did not return after the retired-route drop.");
            assertTrue(routeDone.get());

            releaseWriter.countDown();
            awaitWrittenLines(written, 1);

            long dropsAfter = this.logOutput.getLogSaturationMetrics().getRouteSinkTimeboxedDrops();
            assertTrue(dropsAfter - dropsBefore >= 2,
                "the queued tail and the in-flight retired-route enqueue must both be counted as timeboxed drops; delta was [" + (dropsAfter - dropsBefore) + "]");

            assertEquals(1, written.size(), "only the writer's in-flight line may reach the sink; the retired tail must be dropped, not written.");
            assertTrue(written.get(0).contains("mat07-strand-0"), "the sink must contain only the first line, got [" + written.get(0) + "]");
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("interrupted during the stranded-entry test");
        }
        finally {
            releaseWriter.countDown();
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
            if (original != null)
                ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, original);
        }
    }

    // c-04 support — bounded await for async route-sink deliveries
    private static void awaitWrittenLines(
        List<String> lines,
        int expected
    ) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        try {
            while (lines.size() < expected && System.nanoTime() < deadline)
                Thread.sleep(10);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // c-04 support — builds a configurations module overriding the
    // route-queue capacity and enqueue timeout; every other field
    // keeps the documented default (17-arg ctor, field order of
    // RuntimeResilienceConfigurationsModule)
    private static RuntimeResilienceConfigurationsModule routeQueueConfig(
        long enqueueTimeoutMillis,
        int routeQueueCapacity
    ) {
        return new RuntimeResilienceConfigurationsModule(
            70, 3, 30000L, 85, 4194304L, 0L,
            true, "",
            enqueueTimeoutMillis, 60000L,
            true, true,
            32, routeQueueCapacity, 8192,
            true, 1024
        );
    }

    // c-04 support — builds a configurations module with only the two
    // route knobs overridden; every other field keeps the documented
    // default (17-arg ctor, field order of
    // RuntimeResilienceConfigurationsModule)
    private static RuntimeResilienceConfigurationsModule routeAsyncConfig(
        int maxRoutes,
        boolean routeAsyncEnabled
    ) {
        return new RuntimeResilienceConfigurationsModule(
            70, 3, 30000L, 85, 4194304L, 0L,
            true, "",
            250L, 60000L,
            true, routeAsyncEnabled,
            maxRoutes, 1024, 8192,
            true, 1024
        );
    }

    // INNER CLASSES
    // c-04: route sinks are dispatched by the async route dispatcher —
    // assertions poll the recording sink with a bounded deadline instead
    // of expecting synchronous delivery inside route()
    private static void awaitRouteLines(
        RecordingSink sink,
        int expected
    ) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        try {
            while (sink.LINES.size() < expected && System.nanoTime() < deadline)
                Thread.sleep(10);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class RecordedLine {

        private final String text;
        private final boolean errorStream;
        private final LogStatus logStatus;

        private RecordedLine(
            String text,
            boolean errorStream,
            LogStatus logStatus
        ) {
            this.text = text;
            this.errorStream = errorStream;
            this.logStatus = logStatus;
        }

    }

    private static final class RecordingSink implements LxLogSinkInt {

        private final List<RecordedLine> LINES;

        public RecordingSink() {
            this.LINES = new CopyOnWriteArrayList<>();
        }

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            this.LINES.add(new RecordedLine(output, errorStream, null));
        }

        @Override
        public void print(
            String output,
            boolean errorStream,
            LogStatus logStatus
        ) {
            this.LINES.add(new RecordedLine(output, errorStream, logStatus));
        }

        // the console sink observes the shared LogOutputModule singleton,
        // so ambient log traffic from unrelated producers/threads may be
        // recorded alongside this test's lines — assertions must count
        // only their own message markers (same approach as
        // LogEventPipelineConcurrencyTest.countMarkerLines)
        public int countMarkerLines(
            String marker
        ) {
            int count = 0;
            for (int i = 0; i < this.LINES.size(); i++) {
                RecordedLine line = this.LINES.get(i);
                if (line.text != null && line.text.contains(marker))
                    count++;
            }

            return count;
        }

        public RecordedLine findMarkerLine(
            String marker
        ) {
            for (int i = 0; i < this.LINES.size(); i++) {
                RecordedLine line = this.LINES.get(i);
                if (line.text != null && line.text.contains(marker))
                    return line;
            }

            return null;
        }

    }

}
