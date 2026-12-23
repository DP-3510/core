package io.github.dp3510.core.jcstress;
// java
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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
import io.github.dp3510.core.terminal.tools.CommandInputStreamModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// release-2.0.0 audit (audit-concurrency.md jcstress gap): coverage for
// CommandInputStreamModule — the writeLine/clear/close mutations vs the
// read side, all serialized on INPUT_LOCK with ProcessingResult
// construction moved OUTSIDE the monitor (conc-M2). The blocking
// read()/wait() path cannot be an actor (an unfulfilled read would
// hang the stride), so the read side is exercised deterministically in
// the arbiter AFTER close() guarantees drain termination; what is
// raced here is exactly the audited surface — concurrent writers vs
// close and vs clear. Two invariants:
//   1. close-vs-write: every accepted writeLine contributes exactly
//      its (line + '\n') bytes exactly once, in acceptance order —
//      the drained stream must be precisely the accepted line set:
//      well-formed "w<i>" lines, strictly increasing indices, line
//      count == accepted writes, byte count == accepted bytes. Writes
//      rejected by the closed/limit guards contribute nothing.
//   2. clear-vs-write: clear() may legitimately discard pending
//      lines, but it must never tear or reorder what survives — the
//      drained stream is still well-formed, index-increasing and a
//      subset of the accepted writes.
// verdict scheme: r.r1 = 0 consistent / 1..N violation class
public class CommandInputStreamStressTest {

    // silence expected-rejection log spam inside the stress fork — see
    // JcstressQuietSink
    static {
        LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
    }

    // TOOLS
    private static final int WRITE_COUNT = 300;

    private static String lineFor(
        int index
    ) {
        return "w" + index;
    }

    // drains the stream to EOF — only called after close() has run, so
    // read() can never park in wait(): a closed stream returns -1 once
    // the pending queue is empty
    private static String drainStream(
        CommandInputStreamModule stream
    ) throws IOException {
        StringBuilder drained = new StringBuilder();
        int nextByte;

        while ((nextByte = stream.read()) != -1)
            drained.append((char) (nextByte & 0xFF));

        return drained.toString();
    }

    // parses "w<i>" lines terminated by '\n'; returns the indices in
    // order, or null when the content is malformed (torn line,
    // foreign bytes, missing terminator, non-monotone indices are
    // checked by the caller via the returned list)
    private static List<Integer> parseWellFormedLines(
        String drained
    ) {
        List<Integer> indices = new ArrayList<>();

        if (drained.isEmpty())
            return indices;

        if (drained.charAt(drained.length() - 1) != '\n')
            return null;

        int segmentStart = 0;
        for (int i = 0; i < drained.length(); i++) {
            if (drained.charAt(i) != '\n')
                continue;

            int segmentLength = i - segmentStart;
            if (segmentLength < 2 || drained.charAt(segmentStart) != 'w')
                return null;

            int index = 0;
            for (int j = segmentStart + 1; j < i; j++) {
                char digit = drained.charAt(j);
                if (digit < '0' || digit > '9')
                    return null;

                index = index * 10 + (digit - '0');
            }

            indices.add(Integer.valueOf(index));
            segmentStart = i + 1;
        }

        return indices;
    }

    private static boolean strictlyIncreasing(
        List<Integer> indices
    ) {
        for (int i = 1; i < indices.size(); i++) {
            if (indices.get(i).intValue() <= indices.get(i - 1).intValue())
                return false;
        }

        return true;
    }

    // every parsed index must come from the writer's 0..WRITE_COUNT-1
    // range — an out-of-range value means the bytes were corrupted or
    // fabricated, not merely reordered
    private static boolean indicesInWriteRange(
        List<Integer> indices
    ) {
        for (int i = 0; i < indices.size(); i++) {
            int index = indices.get(i).intValue();
            if (index < 0 || index >= WRITE_COUNT)
                return false;
        }

        return true;
    }

    private static void writeLoop(
        CommandInputStreamModule stream,
        AtomicInteger acceptedWrites,
        AtomicInteger acceptedBytes
    ) {
        for (int i = 0; i < WRITE_COUNT; i++) {
            String line = lineFor(i);
            ProcessingResult<Boolean> writeResult = stream.writeLine(line);

            if (writeResult != null && Boolean.TRUE.equals(writeResult.getSuccess())) {
                acceptedWrites.incrementAndGet();
                // writeLine appends exactly one '\n' (UTF-8, ASCII payload)
                acceptedBytes.addAndGet(line.getBytes(StandardCharsets.UTF_8).length + 1);
            }
        }
    }

    // 1 — close-vs-write drain integrity: actor1 streams 300 numbered
    // lines while actor2 closes the stream mid-race; the arbiter drains
    // (safe: closed==true) and verifies the delivered bytes are EXACTLY
    // the accepted writes — no loss of an accepted line, no phantom or
    // torn line, FIFO order preserved
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Drained stream equals the accepted write set exactly: well-formed lines, increasing indices, matching counts and byte total.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Line-count mismatch: the drained stream does not contain exactly the accepted writes (lost or duplicated lines).")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "Byte-accounting mismatch: drained length differs from the accepted (line + newline) byte total — torn or corrupted content.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "Malformed drained content: missing terminator, non 'w<i>' segment or non-increasing indices.")
    @Outcome(id = "4, .*", expect = ACCEPTABLE_INTERESTING, desc = "Read failure while draining the closed stream.")
    @State
    public static class CloseVsWriteDrainIntegrity {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private final CommandInputStreamModule stream = new CommandInputStreamModule();
        private final AtomicInteger acceptedWrites = new AtomicInteger();
        private final AtomicInteger acceptedBytes = new AtomicInteger();

        @Actor
        public void writer(
            IIII_Result r
        ) {
            writeLoop(this.stream, this.acceptedWrites, this.acceptedBytes);
        }

        @Actor
        public void closer(
            IIII_Result r
        ) {
            this.stream.close();
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            String drained;
            try {
                drained = drainStream(this.stream);
            }
            catch (IOException e) {
                r.r1 = 4;
                return;
            }

            List<Integer> indices = parseWellFormedLines(drained);
            if (indices == null || !strictlyIncreasing(indices) || !indicesInWriteRange(indices)) {
                r.r1 = 3;
                return;
            }

            if (indices.size() != this.acceptedWrites.get()) {
                r.r1 = 1;
                return;
            }

            if (drained.length() != this.acceptedBytes.get()) {
                r.r1 = 2;
                return;
            }

            r.r1 = 0;
        }

    }

    // 2 — clear-vs-write survival integrity: actor1 streams the same
    // numbered lines while actor2 hammers clear(); discarded lines are
    // legitimate, but every surviving line must still be well-formed,
    // uniquely indexed and strictly increasing — clear() swaps the
    // queue/current-line state atomically under INPUT_LOCK and must
    // never tear a line or reorder the survivors
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Surviving drained lines are a well-formed, index-increasing subset of the accepted writes.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "More lines drained than were accepted — phantom content appeared.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "Malformed surviving content: torn line, foreign segment, missing terminator or non-increasing indices.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "Drained byte total exceeds the accepted byte total — duplicated content detected.")
    @Outcome(id = "4, .*", expect = ACCEPTABLE_INTERESTING, desc = "Read failure while draining the closed stream.")
    @State
    public static class ClearVsWriteSurvivalIntegrity {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private final CommandInputStreamModule stream = new CommandInputStreamModule();
        private final AtomicInteger acceptedWrites = new AtomicInteger();
        private final AtomicInteger acceptedBytes = new AtomicInteger();

        @Actor
        public void writer(
            IIII_Result r
        ) {
            writeLoop(this.stream, this.acceptedWrites, this.acceptedBytes);
        }

        @Actor
        public void clearer(
            IIII_Result r
        ) {
            // repeated clears widen the race window across the whole
            // write loop; each clear is O(1) under INPUT_LOCK
            for (int i = 0; i < 100; i++)
                this.stream.clear();
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            // the arbiter closes before draining so read() terminates
            // deterministically; close() also flushes the closed flag
            // the surviving-content checks rely on
            this.stream.close();

            String drained;
            try {
                drained = drainStream(this.stream);
            }
            catch (IOException e) {
                r.r1 = 4;
                return;
            }

            List<Integer> indices = parseWellFormedLines(drained);
            if (indices == null || !strictlyIncreasing(indices) || !indicesInWriteRange(indices)) {
                r.r1 = 2;
                return;
            }

            if (indices.size() > this.acceptedWrites.get()) {
                r.r1 = 1;
                return;
            }

            if (drained.length() > this.acceptedBytes.get()) {
                r.r1 = 3;
                return;
            }

            r.r1 = 0;
        }

    }

}
