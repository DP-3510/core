package io.github.dp3510.core.tools.debugging;
// java
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.logging.LxLogRouterInt;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// ur-18: deterministic concurrency evidence for the ur-11 log event
// pipeline and the ur-13 registry-operation events — parallel emits
// through the real generator -> interceptor -> processor -> router chain,
// route-table mutation (ROUTES_LOCK) racing route() dispatch
// (OUTPUT_LOCK -> ROUTES_LOCK), interceptor-chain swap racing emits and
// volatile console-sink swap racing active logging. All scenarios use
// CountDownLatch start gates and bounded joins — no sleeps; assertions
// are exact line/event counts filtered by unique message markers so
// unrelated log traffic can never skew them
@Tag("concurrency")
public class LogEventPipelineConcurrencyTest {

    @AfterEach
    public void restoreSharedState() {
        ModuleManager.setDebuggingModule(new DebuggingModule());
        ModuleManager.setFileLoggingModule(new FileLoggingModule());
        LogOutputModule.getInstance().resetSink();
    }

    @Test
    public void testConcurrentEmitAndRouteTableMutation() throws Exception {
        // real router + real OUTPUT_LOCK: emitters flood the pipeline
        // while mutators register/unregister the same route — every event
        // must still reach the console sink exactly once (route() failure
        // would surface as an unsuccessful emit result), the route sink
        // may only see the subset routed while registered, and an
        // unregister must take effect for later events
        DebuggingModule originalDebugging = ModuleManager.getDebuggingModule();
        FileLoggingModule originalFileLogging = ModuleManager.getFileLoggingModule();
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, true, true, true));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        LogOutputModule logOutput = LogOutputModule.getInstance();
        RecordingSink console = new RecordingSink();
        logOutput.setSink(console);

        try {
            LogEventRouterModule router = new LogEventRouterModule(logOutput);
            LogEventPipelineModule pipeline = new LogEventPipelineModule(new LogEventGeneratorModule(), new LogEventProcessorModule(), router);
            RecordingSink routeSink = new RecordingSink();

            final int emitters = 6;
            final int emitsPerThread = 30;
            final int mutators = 2;
            final int mutationsPerThread = 80;

            final CountDownLatch start = new CountDownLatch(1);
            final AtomicInteger emitFailures = new AtomicInteger(0);
            final AtomicInteger routeErrors = new AtomicInteger(0);

            int threadCount = emitters + mutators;
            Thread[] threads = new Thread[threadCount];
            for (int t = 0; t < emitters; t++) {
                final int threadIndex = t;
                threads[t] = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            start.await();

                            for (int i = 0; i < emitsPerThread; i++) {
                                ProcessingResult<Boolean> result = pipeline.emitRaw(LogStatus.INFO, true, "ur18-route-probe-" + threadIndex + "-" + i, null, null, null, false);
                                if (!result.getSuccess())
                                    emitFailures.incrementAndGet();
                            }
                        }
                        catch (Exception ignored) {

                        }
                    }
                });
                threads[t].start();
            }

            for (int t = emitters; t < threadCount; t++) {
                threads[t] = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            start.await();

                            for (int i = 0; i < mutationsPerThread; i++) {
                                ProcessingResult<Boolean> registered = router.registerRoute("ur18-route", routeSink);
                                if (!registered.getSuccess())
                                    routeErrors.incrementAndGet();

                                ProcessingResult<Boolean> unregistered = router.unregisterRoute("ur18-route");
                                if (!unregistered.getSuccess())
                                    routeErrors.incrementAndGet();
                            }
                        }
                        catch (Exception ignored) {

                        }
                    }
                });
                threads[t].start();
            }

            start.countDown();
            for (int t = 0; t < threads.length; t++) {
                threads[t].join(TimeUnit.SECONDS.toMillis(60));
                assertFalse(threads[t].isAlive(), "Thread [" + t + "] did not finish.");
            }

            int expectedEmits = emitters * emitsPerThread;
            assertEquals(0, emitFailures.get(), "Every routed event must produce a successful emit result.");
            assertEquals(0, routeErrors.get(), "Route registration must be idempotent under contention.");
            assertEquals(expectedEmits, console.countMarkerLines("ur18-route-probe-"), "Every event must reach the console sink exactly once.");
            assertTrue(routeSink.LINES.size() <= expectedEmits, "A route sink can never see more lines than were emitted.");

            // after an explicit unregister a later event reaches no route sink
            assertTrue(router.unregisterRoute("ur18-route").getSuccess());
            int routeLinesBefore = routeSink.LINES.size();
            assertTrue(pipeline.emitRaw(LogStatus.INFO, true, "ur18-route-probe-final", null, null, null, false).getSuccess());
            assertEquals(routeLinesBefore, routeSink.LINES.size(), "An unregistered route must not receive later events.");
        }
        finally {
            ModuleManager.setDebuggingModule(originalDebugging);
            ModuleManager.setFileLoggingModule(originalFileLogging);
            logOutput.resetSink();
        }
    }

    @Test
    public void testConcurrentEmitsAndInterceptorSwap() throws Exception {
        // the interceptor chain is a CopyOnWriteArrayList: concurrent
        // emits and register/unregister calls must never lose or
        // duplicate an event — the recording router must see exactly one
        // route() call per emit regardless of the swap interleaving
        DebuggingModule originalDebugging = ModuleManager.getDebuggingModule();
        FileLoggingModule originalFileLogging = ModuleManager.getFileLoggingModule();
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, true, true, true));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        try {
            RecordingRouter router = new RecordingRouter();
            LogEventPipelineModule pipeline = new LogEventPipelineModule(new LogEventGeneratorModule(), new LogEventProcessorModule(), router);
            PassThroughInterceptor passThrough = new PassThroughInterceptor();

            final int emitters = 6;
            final int emitsPerThread = 30;
            final int swappers = 2;
            final int swapsPerThread = 60;

            final CountDownLatch start = new CountDownLatch(1);
            final AtomicInteger emitFailures = new AtomicInteger(0);
            final List<String> failureMessages = new CopyOnWriteArrayList<>();

            int threadCount = emitters + swappers;
            Thread[] threads = new Thread[threadCount];
            for (int t = 0; t < emitters; t++) {
                final int threadIndex = t;
                threads[t] = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            start.await();

                            for (int i = 0; i < emitsPerThread; i++) {
                                ProcessingResult<Boolean> result = pipeline.emitRaw(LogStatus.MESSAGE, true, "ur18-pipeline-probe-" + threadIndex + "-" + i, null, null, null, false);
                                if (!result.getSuccess()) {
                                    emitFailures.incrementAndGet();
                                    failureMessages.add(result.getLogStatus() + ":" + result.getMessage() + " | " + result.getStackTrace());
                                }
                            }
                        }
                        catch (Exception ignored) {

                        }
                    }
                });
                threads[t].start();
            }

            for (int t = emitters; t < threadCount; t++) {
                threads[t] = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            start.await();

                            for (int i = 0; i < swapsPerThread; i++) {
                                pipeline.registerInterceptor(passThrough);
                                pipeline.unregisterInterceptor(passThrough);
                            }
                        }
                        catch (Exception ignored) {

                        }
                    }
                });
                threads[t].start();
            }

            start.countDown();
            for (int t = 0; t < threads.length; t++) {
                threads[t].join(TimeUnit.SECONDS.toMillis(60));
                assertFalse(threads[t].isAlive(), "Thread [" + t + "] did not finish.");
            }

            assertEquals(0, emitFailures.get(), "emit failures: " + failureMessages);
            assertEquals(emitters * emitsPerThread, router.EVENTS.size(), "Every emit must be routed exactly once — the interceptor swap must not drop or duplicate events.");
        }
        finally {
            ModuleManager.setDebuggingModule(originalDebugging);
            ModuleManager.setFileLoggingModule(originalFileLogging);
        }
    }

    @Test
    public void testSinkSwapDuringActiveLoggingLosesNoLine() throws Exception {
        // volatile SINK swap vs in-flight prints (concurrency-model.md
        // section 5 accepted edge): the SINK read and the write happen
        // inside ONE OUTPUT_LOCK hold, so every line lands in exactly one
        // of the two sinks — the accepted race is WHICH sink, never loss
        // or duplication
        DebuggingModule originalDebugging = ModuleManager.getDebuggingModule();
        FileLoggingModule originalFileLogging = ModuleManager.getFileLoggingModule();
        ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, true, true, true, true));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        LogOutputModule logOutput = LogOutputModule.getInstance();
        RecordingSink sinkA = new RecordingSink();
        RecordingSink sinkB = new RecordingSink();
        logOutput.setSink(sinkA);

        try {
            LogEventRouterModule router = new LogEventRouterModule(logOutput);
            LogEventPipelineModule pipeline = new LogEventPipelineModule(new LogEventGeneratorModule(), new LogEventProcessorModule(), router);

            final int emitters = 6;
            final int emitsPerThread = 30;
            final int swaps = 150;

            final CountDownLatch start = new CountDownLatch(1);
            final AtomicInteger emitFailures = new AtomicInteger(0);
            final AtomicInteger stopSwapper = new AtomicInteger(0);

            Thread swapper = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();

                        for (int i = 0; i < swaps && stopSwapper.get() == 0; i++) {
                            logOutput.setSink(sinkA);
                            logOutput.setSink(sinkB);
                        }
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            swapper.start();

            Thread[] emittersThreads = new Thread[emitters];
            for (int t = 0; t < emittersThreads.length; t++) {
                final int threadIndex = t;
                emittersThreads[t] = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            start.await();

                            for (int i = 0; i < emitsPerThread; i++) {
                                ProcessingResult<Boolean> result = pipeline.emitRaw(LogStatus.INFO, true, "ur18-sink-probe-" + threadIndex + "-" + i, null, null, null, false);
                                if (!result.getSuccess())
                                    emitFailures.incrementAndGet();
                            }
                        }
                        catch (Exception ignored) {

                        }
                    }
                });
                emittersThreads[t].start();
            }

            start.countDown();
            for (int t = 0; t < emittersThreads.length; t++) {
                emittersThreads[t].join(TimeUnit.SECONDS.toMillis(60));
                assertFalse(emittersThreads[t].isAlive(), "Emitter [" + t + " did not finish.");
            }

            stopSwapper.set(1);
            swapper.join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(swapper.isAlive(), "Swapper did not finish.");

            assertEquals(0, emitFailures.get());

            int sinkALines = sinkA.countMarkerLines("ur18-sink-probe-");
            int sinkBLines = sinkB.countMarkerLines("ur18-sink-probe-");
            assertEquals(emitters * emitsPerThread, sinkALines + sinkBLines, "Every line must land in exactly one sink — the swap may choose the sink but never lose or duplicate the line.");
        }
        finally {
            ModuleManager.setDebuggingModule(originalDebugging);
            ModuleManager.setFileLoggingModule(originalFileLogging);
            logOutput.resetSink();
        }
    }

    // INNER CLASSES
    private static final class RecordingSink implements LxLogSinkInt {

        private final List<String> LINES;

        public RecordingSink() {
            this.LINES = new CopyOnWriteArrayList<>();
        }

        public int countMarkerLines(
            String marker
        ) {
            int count = 0;
            for (int i = 0; i < this.LINES.size(); i++) {
                if (this.LINES.get(i).contains(marker))
                    count++;
            }

            return count;
        }

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            this.LINES.add(output);
        }

    }

    private static final class RecordingRouter implements LxLogRouterInt {

        private final List<LogEvent<?>> EVENTS;

        public RecordingRouter() {
            this.EVENTS = new CopyOnWriteArrayList<>();
        }

        @Override
        public ProcessingResult<Boolean> registerRoute(
            String routeKey,
            LxLogSinkInt sink
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "route registered.", true);
        }

        @Override
        public ProcessingResult<Boolean> unregisterRoute(
            String routeKey
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "route unregistered.", true);
        }

        @Override
        public ProcessingResult<Boolean> route(
            LogEvent<?> event
        ) {
            this.EVENTS.add(event);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event routed.", true);
        }

    }

    private static final class PassThroughInterceptor implements LxLogInterceptorInt {

        @Override
        public String getInterceptorId() {
            return "ur18-pass-through";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }

    }

}
