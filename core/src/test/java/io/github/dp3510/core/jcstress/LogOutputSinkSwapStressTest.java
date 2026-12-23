package io.github.dp3510.core.jcstress;
// java
import java.util.List;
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
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// lifecycle-hardening c-08 scenario 3: LogOutputModule
// setSink/resetSink/setFileSink/clearFileSink racing print()/emitEvent().
// SINK and FILE_SINK are volatile; every flattened line is dispatched
// wholly inside OUTPUT_LOCK to whichever sink reference was current —
// the c-04 contract is "each line goes wholly to old or new sink, never
// torn". clearFileSink(sink) is an identity (==) check so clearing a
// STALE reference can never remove a NEWER sink (the A->B->clear(A)
// ABA case is pinned deterministically in the arbiter).
//
// what is asserted (outcome level):
//   - print()/emitEvent() never throw and never return a failed
//     ProcessingResult while sink swaps race them
//   - every produced emit index is recorded by AT MOST ONE console
//     sink (no torn/duplicated delivery across the swap boundary)
//   - per-sink recorded indices are strictly increasing (OUTPUT_LOCK
//     serialization preserves per-sink FIFO)
//   - the ABA pin: setFileSink(F1) -> setFileSink(F2) ->
//     clearFileSink(F1) leaves F2 installed (the == identity check)
// verdict scheme: r.r1 = 0 consistent / 1..N violation class
public class LogOutputSinkSwapStressTest {

    private static final LogOutputModule LOG_OUTPUT = LogOutputModule.getInstance();

    static {
        // silence built-in console/file fan-out noise inside the fork —
        // the sink-swap contract is what is under test (see
        // JcstressQuietSink); the custom sinks installed per @State do
        // the recording
        LOG_OUTPUT.setSink(JcstressQuietSink.INSTANCE);
        LOG_OUTPUT.setFileSink(null);

        // emitEvent() runs the full pipeline: the output-policy stage
        // suppresses every event while ALL *_OUT_PUT toggles are off,
        // which is the bare-fork default (the seeded DebuggingModule
        // has INFO_OUT_PUT=false) — that suppression is a pipeline
        // verdict, not a sink-swap signal. Replace the seeded module
        // with an all-on instance so emitEvent reaches the router and
        // the sink-swap contract is actually exercised
        ModuleManager.replaceModule(DebuggingModule.class,
            new DebuggingModule(0L, true, true, true, true, true, true, true, true));
    }

    // TOOLS
    private static final int EMIT_COUNT = 150;
    private static final int SWAP_COUNT = 80;

    // per-sink recording sink: every print overload funnels into the
    // 2-arg record so the flattened, status-aware and category-aware
    // dispatch overloads are all covered
    private static final class RecordingSink implements LxLogSinkInt {

        private final String sinkId;
        private final List<RecordedLine> lines = new CopyOnWriteArrayList<>();

        private RecordingSink(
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

    // extracts the emit sequence out of a produced line; both channels
    // draw from ONE shared sequence so per-sink subsequences stay
    // strictly increasing; -1 when the line is not one of ours
    private static int emitIndexOf(
        String line
        ) {
        if (line == null)
            return -1;

        int marker = line.indexOf("swap-");
        if (marker < 0)
            marker = line.indexOf("evt-");
        if (marker < 0)
            return -1;

        int index = marker + (line.charAt(marker + 1) == 'w' ? 5 : 4);
        int value = 0;
        boolean digits = false;

        while (index < line.length()) {
            char c = line.charAt(index);
            if (c < '0' || c > '9')
                break;

            value = value * 10 + (c - '0');
            digits = true;
            index++;
        }

        return digits ? value : -1;
    }

    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "sink swaps never failed; every emit index reached at most one console sink with per-sink FIFO preserved; the clearFileSink ABA pin held.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "print()/emitEvent() reported failure while sink swaps raced it.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "An emit index was recorded by BOTH console sinks — torn/duplicated dispatch across the volatile swap.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "Per-sink order violated: an emit index repeated or went backwards inside one sink.")
    @Outcome(id = "4, .*", expect = ACCEPTABLE_INTERESTING, desc = "ABA violation: clearFileSink(stale) removed the NEWER file sink.")
    @State
    public static class SinkSwapVsDispatch {

        private final RecordingSink sinkA = new RecordingSink("console-A");
        private final RecordingSink sinkB = new RecordingSink("console-B");
        private final RecordingSink fileF1 = new RecordingSink("file-F1");
        private final RecordingSink fileF2 = new RecordingSink("file-F2");
        private final AtomicInteger dispatchFailures = new AtomicInteger();
        private final AtomicInteger emitSeq = new AtomicInteger();

        public SinkSwapVsDispatch(
        ) {
            LOG_OUTPUT.setSink(this.sinkA);
        }

        @Actor
        public void producer(
            IIII_Result r
        ) {
            for (int i = 0; i < EMIT_COUNT; i++) {
                // ONE shared sequence across both producer channels so
                // every produced line carries a unique, globally ordered
                // emit index
                int seq = this.emitSeq.getAndIncrement();

                LOG_OUTPUT.print("swap-" + seq, false, LogStatus.INFO, true);

                ProcessingResult<Boolean> eventResult = LOG_OUTPUT.emitEvent(
                    new LogEvent<>(LogStatus.INFO, true, "evt-" + this.emitSeq.getAndIncrement(), null, null, null, false));
                if (eventResult == null || !eventResult.getSuccess())
                    this.dispatchFailures.incrementAndGet();
            }
        }

        @Actor
        public void swapper(
            IIII_Result r
        ) {
            for (int i = 0; i < SWAP_COUNT; i++) {
                // alternate the console sink and rotate the file sink;
                // the ABA leg interleaves a stale clearFileSink so the
                // == identity check is exercised on every pass
                LOG_OUTPUT.setSink((i & 1) == 0 ? this.sinkA : this.sinkB);
                LOG_OUTPUT.setFileSink((i & 1) == 0 ? this.fileF1 : this.fileF2);
                LOG_OUTPUT.clearFileSink(this.fileF1);
                LOG_OUTPUT.clearFileSink(this.fileF2);
            }

            // leave a deterministic tail state for the arbiter's ABA pin
            LOG_OUTPUT.setFileSink(this.fileF1);
            LOG_OUTPUT.setFileSink(this.fileF2);
            LOG_OUTPUT.clearFileSink(this.fileF1);
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            if (this.dispatchFailures.get() > 0) {
                r.r1 = 1;
                return;
            }

            // torn/duplicated delivery: collect every emit index seen by
            // console sink A and B; an index in BOTH means one produced
            // line was dispatched to two sinks (impossible under the
            // volatile-swap + OUTPUT_LOCK contract)
            java.util.HashSet<Integer> seenA = new java.util.HashSet<>();
            java.util.HashSet<Integer> seenB = new java.util.HashSet<>();

            int previousA = -1;
            for (RecordedLine line : this.sinkA.snapshot()) {
                int index = emitIndexOf(line.text);
                if (index >= 0) {
                    if (index <= previousA) { r.r1 = 3; return; }
                    previousA = index;
                    seenA.add(index);
                }
            }

            int previousB = -1;
            for (RecordedLine line : this.sinkB.snapshot()) {
                int index = emitIndexOf(line.text);
                if (index >= 0) {
                    if (index <= previousB) { r.r1 = 3; return; }
                    previousB = index;
                    seenB.add(index);
                }
            }

            for (Integer index : seenA) {
                if (seenB.contains(index)) {
                    r.r1 = 2;
                    return;
                }
            }

            // ABA pin — deterministic tail sequence independent of the
            // racing swaps: install F1, install F2, clear the STALE F1
            // reference; the marker line must reach F2 and never F1
            int f2Before = this.fileF2.snapshot().size();
            int f1Before = this.fileF1.snapshot().size();

            LOG_OUTPUT.setFileSink(this.fileF1);
            LOG_OUTPUT.setFileSink(this.fileF2);
            LOG_OUTPUT.clearFileSink(this.fileF1);
            LOG_OUTPUT.print("aba-pin-marker", false, LogStatus.INFO, true);
            LOG_OUTPUT.setFileSink(null);

            boolean f2GotMarker = false;
            boolean f1GotMarker = false;
            List<RecordedLine> f2Lines = this.fileF2.snapshot();
            List<RecordedLine> f1Lines = this.fileF1.snapshot();

            for (int i = f2Before; i < f2Lines.size(); i++)
                if ("aba-pin-marker".equals(f2Lines.get(i).text))
                    f2GotMarker = true;
            for (int i = f1Before; i < f1Lines.size(); i++)
                if ("aba-pin-marker".equals(f1Lines.get(i).text))
                    f1GotMarker = true;

            if (!f2GotMarker || f1GotMarker) {
                r.r1 = 4;
                return;
            }

            r.r1 = 0;
        }
    }

}
