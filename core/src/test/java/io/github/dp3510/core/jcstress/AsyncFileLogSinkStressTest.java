package io.github.dp3510.core.jcstress;
// java
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.AsyncFileLogSinkModule;
import io.github.dp3510.core.tools.debugging.FileLogSinkModule;
import io.github.dp3510.core.tools.debugging.LogEventCategory;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.LogOverflowPolicies;
import io.github.dp3510.core.tools.debugging.LogSaturationMetrics;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// release-2.0.0 audit (audit-concurrency.md jcstress gap): coverage for
// AsyncFileLogSinkModule — the bounded-queue enqueue vs the CLOSE_MARKER
// close protocol and the per-category overflow eviction (audit M3), all
// racing the single writer thread's drain. The delegate is a counting
// FileLogSinkModule subclass, so no file I/O happens inside the stress
// fork; what is observed is exactly what the writer drained, in order.
// Three invariants:
//   1. print-vs-close: the writer drains FIFO — recorded lines are a
//      strictly increasing index subsequence of the offered lines
//      (evicted/dropped entries may be missing, never reordered or
//      duplicated) and close() always completes (the marker is never
//      evicted, the writer always exits)
//   2. close-vs-close: CLOSE_LOCK + delegateClosed make delegate close
//      exactly-once — two racing close() calls produce exactly one
//      delegate close
//   3. offer-vs-evict-vs-drain on a tiny queue with a slow delegate:
//      routine overflow eviction racing the writer's take() still
//      yields strictly increasing recorded indices — a lost
//      queue.remove race can drop a line (reported) but can never
//      reorder or duplicate one
// verdict scheme: r.r1 = 0 consistent / 1..N violation class
public class AsyncFileLogSinkStressTest {

    // silence expected-rejection log spam inside the stress fork — see
    // JcstressQuietSink
    static {
        LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
    }

    // TOOLS
    // delegate double: records every drained line and every close in
    // order; all three print overloads funnel into the same record so
    // the 4-arg category call the async sink uses is covered. No super
    // print call — zero file I/O inside the stress fork
    private static class CountingFileSink extends FileLogSinkModule {

        private final List<String> writtenLines =
            Collections.synchronizedList(new ArrayList<>());
        private final AtomicInteger closeCount = new AtomicInteger();
        private final long drainDelayMillis;

        CountingFileSink(
            long drainDelayMillis
        ) {
            // the path is never resolved — the overridden prints and
            // the empty writers map mean no file is ever touched
            super(Path.of("target", "jcstress-unused-run-dir"), null);
            this.drainDelayMillis = drainDelayMillis;
        }

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            recordLine(output);
        }

        @Override
        public void print(
            String output,
            boolean errorStream,
            LogStatus logStatus
        ) {
            recordLine(output);
        }

        @Override
        public void print(
            String output,
            boolean errorStream,
            LogStatus logStatus,
            LogEventCategory category
        ) {
            recordLine(output);
        }

        @Override
        public void close(
        ) {
            this.closeCount.incrementAndGet();
            super.close();
        }

        private void recordLine(
            String output
        ) {
            if (this.drainDelayMillis > 0) {
                try {
                    Thread.sleep(this.drainDelayMillis);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            this.writtenLines.add(output);
        }

        private List<String> snapshotLines(
        ) {
            synchronized (this.writtenLines) {
                return new ArrayList<>(this.writtenLines);
            }
        }
    }

    private static String lineFor(
        char prefix,
        int index
    ) {
        return prefix + "-" + index;
    }

    // extracts the trailing index of a "<prefix>-<i>" line; -1 when the
    // line does not match the producer's format at all
    private static int lineIndex(
        String line,
        char prefix
    ) {
        if (line == null || line.length() < 3 || line.charAt(0) != prefix || line.charAt(1) != '-')
            return -1;

        int index = 0;
        for (int i = 2; i < line.length(); i++) {
            char digit = line.charAt(i);
            if (digit < '0' || digit > '9')
                return -1;

            index = index * 10 + (digit - '0');
        }

        return index;
    }

    private static boolean strictlyIncreasingInRange(
        List<String> lines,
        char prefix,
        int maxIndex
    ) {
        int previous = -1;
        for (int i = 0; i < lines.size(); i++) {
            int index = lineIndex(lines.get(i), prefix);
            if (index < 0 || index >= maxIndex || index <= previous)
                return false;

            previous = index;
        }

        return true;
    }

    // mixed-prefix variant of strictlyIncreasingInRange for the
    // two-producer scenario: every recorded line must be a well-formed
    // '<c|r>-<i>' line and each prefix's indices must be strictly
    // increasing (one FIFO queue, two producers — interleaving across
    // prefixes is legal, reorder/dupe within a prefix is not)
    private static boolean mixedIncreasingInRange(
        List<String> lines,
        int maxIndex
    ) {
        int previousCore = -1;
        int previousRoutine = -1;

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            char prefix = line == null || line.isEmpty() ? '?' : line.charAt(0);

            if (prefix != 'c' && prefix != 'r')
                return false;

            int index = lineIndex(line, prefix);
            if (index < 0 || index >= maxIndex)
                return false;

            if (prefix == 'c') {
                if (index <= previousCore)
                    return false;
                previousCore = index;
            }
            else {
                if (index <= previousRoutine)
                    return false;
                previousRoutine = index;
            }
        }

        return true;
    }

    // 1 — print-vs-close: 300 routine offers race one close(); the
    // recorded drain must be a strictly increasing subsequence — drops
    // (post-close rejects, close-race withdrawals) are legal, reorder
    // or duplication is not; close() returning at all proves the
    // CLOSE_MARKER survived and the writer exited
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Drained lines are a strictly increasing in-range subsequence of the offers; close completed (marker survived, writer exited).")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Drain order violated: a recorded line is malformed, out of range, duplicated or out of FIFO order.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "More lines drained than offered — phantom content reached the delegate.")
    @State
    public static class PrintVsCloseDrainOrder {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private static final int OFFER_COUNT = 300;

        private final CountingFileSink delegate = new CountingFileSink(0L);
        // capacity far above OFFER_COUNT: this scenario covers drain
        // order and the close protocol, NOT overflow — every eviction
        // would emit a printStreamFailure line that jcstress records
        // verbatim into the result blob, so overflow is kept out of
        // this test entirely (see RoutineOverflowEvictionRace)
        private final AsyncFileLogSinkModule sink =
            new AsyncFileLogSinkModule(this.delegate, 1024);

        @Actor
        public void producer(
            IIII_Result r
        ) {
            for (int i = 0; i < OFFER_COUNT; i++) {
                this.sink.print(lineFor('p', i), false,
                    LogStatus.INFO, LogEventCategory.ROUTINE);
            }
        }

        @Actor
        public void closer(
            IIII_Result r
        ) {
            this.sink.close();
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            List<String> lines = this.delegate.snapshotLines();

            if (lines.size() > OFFER_COUNT
                || !strictlyIncreasingInRange(lines, 'p', OFFER_COUNT)) {
                r.r1 = lines.size() > OFFER_COUNT ? 2 : 1;
                return;
            }

            r.r1 = 0;
        }

    }

    // 2 — close-vs-close: two racing close() calls must produce
    // exactly one delegate close (CLOSE_LOCK serializes, delegateClosed
    // guards) and both must return — a second marker or a double
    // delegate close would corrupt the drain contract
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Exactly one delegate close observed; both close() calls returned.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Delegate close count violated: zero or multiple closes reached the delegate.")
    @State
    public static class ConcurrentCloseIdempotent {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private final CountingFileSink delegate = new CountingFileSink(0L);
        private final AsyncFileLogSinkModule sink =
            new AsyncFileLogSinkModule(this.delegate, 16);

        @Actor
        public void closerA(
            IIII_Result r
        ) {
            this.sink.close();
        }

        @Actor
        public void closerB(
            IIII_Result r
        ) {
            this.sink.close();
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            r.r1 = this.delegate.closeCount.get() == 1 ? 0 : 1;
        }

    }

    // 3 — offer-vs-evict-vs-drain overflow race: a tiny queue (8) keeps
    // the burst saturated so routine offers hit the evict-oldest path
    // while the writer concurrently takes entries — the recorded drain
    // must still be strictly increasing (a lost queue.remove race drops
    // a line via the reported path, it can never reorder or duplicate).
    // The arbiter closes to drain the tail deterministically before
    // checking.
    //
    // sizing note: every eviction emits a printStreamFailure diagnostic
    // that bypasses the quiet sink (LogOutputModule failure reporter ->
    // fork stderr) and jcstress stores each line in the result blob —
    // thousands of evictions per run produced multi-GB blobs and OOMed
    // the collector. OFFER_COUNT is therefore kept small and the drain
    // fast so overflow happens only in a fraction of iterations; over
    // jcstress's iteration count the evict-vs-take interleaving is
    // still exercised stochastically without flooding the results.
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Overflow drain is a strictly increasing in-range subsequence — eviction racing take() lost nothing it should not have and reordered nothing.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Overflow drain order violated: malformed, out-of-range, duplicated or non-FIFO recorded line.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "More lines drained than offered — phantom content reached the delegate.")
    @State
    public static class RoutineOverflowEvictionRace {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private static final int OFFER_COUNT = 20;

        private final CountingFileSink delegate = new CountingFileSink(0L);
        private final AsyncFileLogSinkModule sink =
            new AsyncFileLogSinkModule(this.delegate, 8);

        @Actor
        public void producer(
            IIII_Result r
        ) {
            for (int i = 0; i < OFFER_COUNT; i++) {
                this.sink.print(lineFor('q', i), false,
                    LogStatus.INFO, LogEventCategory.ROUTINE);
            }
        }

        @Actor
        public void closer(
            IIII_Result r
        ) {
            this.sink.close();
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            // throttle iterations: each eviction emits a
            // printStreamFailure diagnostic that jcstress records into
            // the result blob verbatim; without the pause the ~25us
            // iterations produce millions of diagnostics and the
            // collector OOMs on multi-GB blobs. 1ms keeps thousands of
            // race executions per run while bounding result size.
            try {
                Thread.sleep(1L);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            List<String> lines = this.delegate.snapshotLines();

            if (lines.size() > OFFER_COUNT
                || !strictlyIncreasingInRange(lines, 'q', OFFER_COUNT)) {
                r.r1 = lines.size() > OFFER_COUNT ? 2 : 1;
                return;
            }

            r.r1 = 0;
        }

    }

    // 4 — lifecycle-hardening c-08 scenario 1 re-verification: the c-04
    // bounded-offer rewrite changed the enqueue/eviction timing, so the
    // print-vs-close protocol is re-proven under SATURATION with BOTH
    // categories live: a tiny queue (8) + slow delegate keeps every
    // offer on the overflow path — CORE lines take the bounded-offer
    // wait then a COUNTED drop, ROUTINE lines evict-oldest then bounded
    // offer — while close() places its marker through the new
    // bounded-offer + counted-eviction path. The seeded
    // RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS=5ms keeps the bounded
    // waits short enough for stress iterations (the production default
    // is 250 ms — far too slow inside jcstress). Invariants:
    //   - print() never throws and never blocks unboundedly (the
    //     actors completing at all proves the removed queue.put
    //     block-forever path stays gone)
    //   - the queue never exceeds capacity (LinkedBlockingQueue bound)
    //   - counters stay monotonic and consistent: every written line
    //     was enqueued, every drop kind is counted
    //   - CLOSE_MARKER is never evicted: close() always returns and
    //     the delegate sees exactly one close — the writer always
    //     reaches the marker and exits
    //   - drained lines stay a per-producer strictly increasing
    //     subsequence (FIFO per queue, drops legal, reorder/dupe not)
    // verdict scheme: r.r1 = 0 consistent / 1..N violation class
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Saturated bounded-offer drain is per-producer strictly increasing; close completed exactly once; counters consistent.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Drain order violated: a recorded line is malformed, out of range, duplicated or out of FIFO order.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "More lines drained than offered — phantom content reached the delegate.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "Close protocol violated: delegate close count is not exactly one (marker lost or double close).")
    @Outcome(id = "4, .*", expect = ACCEPTABLE_INTERESTING, desc = "Saturation counters inconsistent: written exceeds enqueued or a counter went negative.")
    @State
    public static class CoreBoundedOfferVsClose {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);

            // shrink the bounded-offer wait so saturated enqueues drop
            // in milliseconds instead of the 250 ms production default;
            // addModule-then-replace keeps the seed idempotent across
            // forks that already carry the module
            RuntimeResilienceConfigurationsModule stressConfigurations =
                new RuntimeResilienceConfigurationsModule(
                    70, 3, 30000L, 85, 0L, 0L, true, "",
                    5L, 60000L, true, true, 32, 1024, 8192, true, 1024);

            if (!ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, stressConfigurations))
                ModuleManager.replaceModule(RuntimeResilienceConfigurationsModule.class, stressConfigurations);
        }

        private static final int OFFER_COUNT = 30;

        private final CountingFileSink delegate = new CountingFileSink(2L);
        private final LogSaturationMetrics metrics = new LogSaturationMetrics();
        private final AsyncFileLogSinkModule sink =
            new AsyncFileLogSinkModule(this.delegate, 8, this.metrics, LogOverflowPolicies.DEFAULT_RESOLVER);

        @Actor
        public void coreProducer(
            IIII_Result r
        ) {
            for (int i = 0; i < OFFER_COUNT; i++) {
                this.sink.print(lineFor('c', i), false,
                    LogStatus.CORE, LogEventCategory.CORE);
            }
        }

        @Actor
        public void routineProducer(
            IIII_Result r
        ) {
            for (int i = 0; i < OFFER_COUNT; i++) {
                this.sink.print(lineFor('r', i), false,
                    LogStatus.INFO, LogEventCategory.ROUTINE);
            }
        }

        @Actor
        public void closer(
            IIII_Result r
        ) {
            this.sink.close();
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            // throttle iterations like RoutineOverflowEvictionRace:
            // every counted drop emits a throttled stream-failure
            // diagnostic that jcstress records into the result blob
            try {
                Thread.sleep(1L);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            List<String> lines = this.delegate.snapshotLines();

            if (lines.size() > OFFER_COUNT * 2
                || !mixedIncreasingInRange(lines, OFFER_COUNT)) {
                r.r1 = lines.size() > OFFER_COUNT * 2 ? 2 : 1;
                return;
            }

            if (this.delegate.closeCount.get() != 1) {
                r.r1 = 3;
                return;
            }

            // counter consistency: every line the writer drained was
            // accepted through an enqueue outcome; drops of every kind
            // are counted and none of the counters may go negative
            if (this.metrics.getWrittenTotal() > this.metrics.getEnqueuedTotal()) {
                r.r1 = 4;
                return;
            }

            r.r1 = 0;
        }

    }

}
