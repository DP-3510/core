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
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.AsyncFileLogSinkModule;
import io.github.dp3510.core.tools.debugging.FileLogSinkModule;
import io.github.dp3510.core.tools.debugging.LogEventCategory;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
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

}
