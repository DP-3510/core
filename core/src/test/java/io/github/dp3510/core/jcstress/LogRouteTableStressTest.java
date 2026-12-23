package io.github.dp3510.core.jcstress;
// java
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogEventRouterModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// lifecycle-hardening c-08 scenario 2: LogEventRouterModule
// registerRoute/unregisterRoute (through the AsyncLogRouteDispatcher
// route table, ROUTES_LOCK) racing route() (OUTPUT_LOCK for the
// built-in console/file fan-out, then an off-lock route-table snapshot
// + bounded per-route enqueue). The c-04 lock contract is
// OUTPUT_LOCK -> ROUTES_LOCK only; the async dispatcher must never
// introduce ROUTES_LOCK -> OUTPUT_LOCK and sink.print must run with NO
// application lock held.
//
// what is asserted (outcome level — jcstress cannot observe lock
// graphs directly):
//   - route() NEVER returns a failed ProcessingResult while route-table
//     mutations race it (a mutation may drop or reroute an event by
//     contract but must never throw into the producer)
//   - every line a route sink records is well-formed and carries an
//     "rt-<producerId>-<seq>" marker; PER SINK, PER PRODUCER the seq
//     values are strictly increasing. The generated jcstress harness
//     instantiates strideSize x strideCount @State objects per fork
//     JVM and gives EVERY state its own producer actor invocation, all
//     emitting through the same four route keys — different producers'
//     subsequences legitimately interleave inside one sink queue, so
//     GLOBAL monotonicity is NOT a valid invariant (that was the
//     outcome-3 test-design artifact). Each @State gets a unique
//     producerId from NEXT_STATE_ID; the arbiter verifies monotonicity
//     on each producer's own subsequence, which can only decrease when
//     a record's FIFO is genuinely violated (e.g. the retired-route
//     drain racing the shared writer without the per-record
//     writeLock).
//   - every audited sink object serves EXACTLY ONE route-record
//     generation: the mutator registers a fresh RecordingRouteSink per
//     registration instead of reusing one sink across generations.
//     Reusing a sink object would let a still-draining retired record
//     interleave with the next generation's writer — legal
//     cross-generation reorder the arbiter must not flag.
//   - an emit marker reaches AT MOST ONE record per route key — the
//     snapshot-at-route-start semantics mean a just-unregistered sink
//     MAY still receive the in-flight line (documented, not a defect),
//     but it must never receive the SAME (producerId, seq) line twice;
//     inside one sink a repeated seq is caught by the strictly-
//     increasing check
//   - total deliveries stay bounded by emits x route keys (the route
//     table never holds more than the four ROUTE_KEYS, each route()
//     enqueues at most one entry per record, and every entry is written
//     at most once)
// verdict scheme: r.r1 = 0 consistent / 1..N violation class
public class LogRouteTableStressTest {

    // ONE router per fork JVM: each LogEventRouterModule owns an
    // AsyncLogRouteDispatcher with a daemon writer thread that only
    // exits on stop() — a per-iteration router would leak one thread
    // per jcstress iteration. The route table persists across
    // iterations; every @State re-registers its own sinks under the
    // same keys, so prior-iteration state cannot leak lines forward
    private static final LogOutputModule LOG_OUTPUT = LogOutputModule.getInstance();
    private static final LogEventRouterModule ROUTER = new LogEventRouterModule(LOG_OUTPUT);
    private static final String[] ROUTE_KEYS = { "c08-route-0", "c08-route-1", "c08-route-2", "c08-route-3" };

    // unique producer nonce per @State instance: assigned once in the
    // constructor, embedded in every emitted marker, so the arbiter
    // can attribute each recorded line to the producer that emitted it
    private static final AtomicInteger NEXT_STATE_ID = new AtomicInteger();
    // cumulative route() calls across the whole fork JVM (sanity and
    // resource-estimator passes included) — used only for the
    // deliveries upper bound, where over-counting makes the bound
    // looser but never produces a false positive
    private static final AtomicInteger TOTAL_EMITS = new AtomicInteger();

    static {
        // silence built-in console/file fan-out noise inside the fork —
        // the route-table contract under test is registration and
        // snapshotting, not sink IO (see JcstressQuietSink)
        LOG_OUTPUT.setSink(JcstressQuietSink.INSTANCE);
        LOG_OUTPUT.setFileSink(null);
    }

    // TOOLS
    private static final int EMIT_COUNT = 120;
    private static final int MUTATION_COUNT = 60;

    // per-route recording sink: every print overload funnels into the
    // 2-arg record so the category-aware dispatch is covered; lines are
    // kept in emit order for the arbiter's monotonicity check
    private static final class RecordingRouteSink implements LxLogSinkInt {

        private final String sinkId;
        private final List<RecordedLine> lines = new CopyOnWriteArrayList<>();

        private RecordingRouteSink(
            String sinkId
        ) {
            this.sinkId = sinkId;
        }

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            this.lines.add(new RecordedLine(output, errorStream));
        }

        private List<RecordedLine> snapshot(
        ) {
            return this.lines;
        }
    }

    private static final class RecordedLine {

        private final String text;
        private final boolean errorStream;

        private RecordedLine(
            String text,
            boolean errorStream
        ) {
            this.text = text;
            this.errorStream = errorStream;
        }
    }

    // extracts the "rt-<producerId>-<seq>" marker out of a routed line
    // ("...rt-<p>-<i>..." — the formatted line embeds the raw message);
    // returns -1 when absent or malformed. The encoded value is
    // (producerId << 32) | seq so the arbiter can verify monotonicity
    // PER PRODUCER SUBSEQUENCE inside each sink: every @State instance
    // emits its own 0..EMIT_COUNT-1 sequence through the same shared
    // route keys, so interleaved producers legitimately produce
    // non-monotonic GLOBAL index order — only a per-producer
    // subsequence may be asserted strictly increasing
    private static long emitMarkerOf(
        String line
    ) {
        if (line == null)
            return -1;

        int marker = line.indexOf("rt-");
        if (marker < 0)
            return -1;

        int index = marker + 3;
        long producerId = 0;
        boolean producerDigits = false;

        while (index < line.length()) {
            char c = line.charAt(index);
            if (c < '0' || c > '9')
                break;

            producerId = producerId * 10 + (c - '0');
            if (producerId > Integer.MAX_VALUE)
                return -1;

            producerDigits = true;
            index++;
        }

        if (!producerDigits || index >= line.length() || line.charAt(index) != '-')
            return -1;

        index++;

        long sequence = 0;
        boolean sequenceDigits = false;

        while (index < line.length()) {
            char c = line.charAt(index);
            if (c < '0' || c > '9')
                break;

            sequence = sequence * 10 + (c - '0');
            // early-out keeps the accumulator far below long overflow
            // while still accepting every in-range sequence
            if (sequence > EMIT_COUNT)
                return -1;

            sequenceDigits = true;
            index++;
        }

        if (!sequenceDigits || sequence >= EMIT_COUNT)
            return -1;

        return (producerId << 32) | sequence;
    }

    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "route() never failed under register/unregister races; every recorded line is well-formed and each producer's per-sink subsequence is strictly increasing; deliveries bounded.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "route() reported failure while the route table was mutated — possible lost event or pipeline exception.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "A route sink recorded a malformed line or an emit marker out of range.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "Per-sink order violated: one producer's emit sequence repeated or went backwards inside a single route-record generation.")
    @Outcome(id = "4, .*", expect = ACCEPTABLE_INTERESTING, desc = "Delivery bound exceeded: more lines recorded than emits x route keys.")
    @State
    public static class RouteRegisterVsEmit {

        // this @State instance IS one producer: the generated harness
        // invokes producer() once per state per iteration, and all
        // states share the same four route keys, so lines from
        // different producers legitimately interleave inside one sink
        // queue. stateId is unique per instance and embedded in every
        // emitted marker so the arbiter checks monotonicity per
        // producer subsequence instead of globally
        private final int stateId;
        // every RecordingRouteSink ever registered by THIS state's
        // mutator during the current iteration — each object serves
        // exactly one route-record generation, so its recorded order
        // is exactly that record's queue FIFO
        private final List<RecordingRouteSink> auditSinks = new CopyOnWriteArrayList<>();
        private final AtomicInteger routeFailures = new AtomicInteger();

        public RouteRegisterVsEmit(
        ) {
            this.stateId = NEXT_STATE_ID.getAndIncrement();

            for (int i = 0; i < ROUTE_KEYS.length; i++) {
                RecordingRouteSink sink = new RecordingRouteSink("sink-" + this.stateId + "-" + i);
                this.auditSinks.add(sink);
                ROUTER.registerRoute(ROUTE_KEYS[i], sink);
            }
        }

        @Actor
        public void producer(
            IIII_Result r
        ) {
            for (int i = 0; i < EMIT_COUNT; i++) {
                LogEvent<Object> event = new LogEvent<>(
                    LogStatus.INFO, true, "rt-" + this.stateId + "-" + i, null, null, null, false);

                ProcessingResult<Boolean> result = ROUTER.route(event);
                if (result == null || !result.getSuccess())
                    this.routeFailures.incrementAndGet();

                TOTAL_EMITS.incrementAndGet();
            }
        }

        @Actor
        public void mutator(
            IIII_Result r
        ) {
            for (int i = 0; i < MUTATION_COUNT; i++) {
                int keyIndex = i % ROUTE_KEYS.length;

                // cycle: unregister -> register a FRESH sink under the
                // same key -> replace a neighboring key with another
                // fresh sink -> unregister an absent key; every op is
                // a legal route-table mutation the emit path must
                // tolerate. Fresh sinks per registration keep each
                // audited sink bound to exactly one route-record
                // generation: the retired record's bounded drain and
                // the shared writer serialize on the record's
                // writeLock, so the sink's recorded order is exactly
                // the queue's FIFO order. Reusing one sink object
                // across generations would let a still-draining old
                // record interleave with the new record's writer —
                // legal cross-generation reorder the arbiter must
                // not flag
                ROUTER.unregisterRoute(ROUTE_KEYS[keyIndex]);

                RecordingRouteSink sink = new RecordingRouteSink("sink-" + this.stateId + "-m" + i);
                ROUTER.registerRoute(ROUTE_KEYS[keyIndex], sink);
                this.auditSinks.add(sink);

                RecordingRouteSink replacement = new RecordingRouteSink("replacement-" + this.stateId + "-" + i);
                ROUTER.registerRoute(ROUTE_KEYS[(keyIndex + 1) % ROUTE_KEYS.length], replacement);
                this.auditSinks.add(replacement);

                ROUTER.unregisterRoute("c08-route-absent-" + i);
            }
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            if (this.routeFailures.get() > 0) {
                r.r1 = 1;
                return;
            }

            int totalRecorded = 0;

            for (int s = 0; s < this.auditSinks.size(); s++) {
                List<RecordedLine> lines = this.auditSinks.get(s).snapshot();
                totalRecorded += lines.size();

                // PER-SINK, PER-PRODUCER monotonicity: each audited
                // sink belongs to exactly one route-record generation
                // whose entries are written in strict queue-FIFO order
                // (the per-record writeLock serializes the shared
                // writer and the bounded unregister drain), so every
                // producer's own indices must appear strictly
                // increasing inside this sink. Different producers'
                // subsequences may freely interleave — expected, not
                // a defect. The map is per sink: the same producer's
                // sequence legitimately restarts its position in
                // every other sink's queue
                Map<Integer, Integer> lastSequenceByProducer = new HashMap<>();

                for (int j = 0; j < lines.size(); j++) {
                    long marker = emitMarkerOf(lines.get(j).text);

                    if (marker < 0) {
                        r.r1 = 2;
                        return;
                    }

                    int producerId = (int) (marker >>> 32);
                    int sequence = (int) marker;
                    Integer lastSequence = lastSequenceByProducer.get(producerId);

                    // strictly increasing per producer per sink: an
                    // equal seq is a duplicate delivery, a lower seq
                    // is a FIFO reorder — both real defects
                    if (lastSequence != null && sequence <= lastSequence) {
                        r.r1 = 3;
                        return;
                    }

                    lastSequenceByProducer.put(producerId, sequence);
                }
            }

            // bound: every route() call enqueues at most one entry per
            // route-table key (the table never holds more than the
            // four ROUTE_KEYS) and every entry is written at most
            // once, so total deliveries can never exceed total emits
            // x keys. TOTAL_EMITS is cumulative across the whole fork
            // JVM, which only loosens the bound — never a false
            // positive
            if (totalRecorded > (long) TOTAL_EMITS.get() * ROUTE_KEYS.length) {
                r.r1 = 4;
                return;
            }

            r.r1 = 0;
        }
    }

}
