package io.github.dp3510.core.execution;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

// adaptive-policy-targets s3 tests — PriorityAwareWorkerQueue: 10 FIFO
// lanes + shared capacity + time-based aging. Fully deterministic: the
// aging clock is an injected LongSupplier advanced explicitly; the only
// real-time waits are bounded latch/timeout proofs (never bare sleeps).
public class PriorityAwareWorkerQueueTest {

    // SUPPORT
    private static final long STEP_NANOS = 1_000_000L; // 1 ms aging step

    private static final class TestClock implements LongSupplier {

        private final AtomicLong NANOS = new AtomicLong(1_000_000_000L);

        @Override
        public long getAsLong() {
            return this.NANOS.get();
        }

        void advance(
            long deltaNanos
        ) {
            this.NANOS.addAndGet(deltaNanos);
        }
    }

    private static PriorityAwareWorkerQueue newQueue(
        int capacity,
        TestClock clock
    ) {
        return new PriorityAwareWorkerQueue(capacity, STEP_NANOS, clock);
    }

    private static PriorityAwareWorkerQueue.PriorityEntry entry(
        Runnable runnable,
        int level
    ) {
        return new PriorityAwareWorkerQueue.PriorityEntry(runnable, level);
    }

    private static Runnable runnable(
    ) {
        return new Runnable() {
            @Override
            public void run() {
            }
        };
    }

    // TESTS — selection ordering
    @Test
    public void testMixedLevelsPickedUpInPriorityOrder() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(8, clock);

        PriorityAwareWorkerQueue.PriorityEntry low = entry(runnable(), 1);
        PriorityAwareWorkerQueue.PriorityEntry mid = entry(runnable(), 5);
        PriorityAwareWorkerQueue.PriorityEntry high = entry(runnable(), 10);

        // deliberately scrambled offer order — selection is by level,
        // not arrival
        assertTrue(queue.offer(low));
        assertTrue(queue.offer(high));
        assertTrue(queue.offer(mid));

        assertSame(high, queue.take());
        assertSame(mid, queue.take());
        assertSame(low, queue.take());
        assertTrue(queue.isEmpty());
    }

    @Test
    public void testSameLevelIsPureFifoBySequence() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(8, clock);

        PriorityAwareWorkerQueue.PriorityEntry first = entry(runnable(), 5);
        PriorityAwareWorkerQueue.PriorityEntry second = entry(runnable(), 5);
        PriorityAwareWorkerQueue.PriorityEntry third = entry(runnable(), 5);

        assertTrue(queue.offer(first));
        assertTrue(queue.offer(second));
        assertTrue(queue.offer(third));

        assertSame(first, queue.take());
        assertSame(second, queue.take());
        assertSame(third, queue.take());
    }

    @Test
    public void testSelectionScansAllLaneHeadsAgedEntryCanWin() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(8, clock);

        // aged level-3 head: waited 5 steps -> effective 8
        PriorityAwareWorkerQueue.PriorityEntry aged = entry(runnable(), 3);
        assertTrue(queue.offer(aged));
        clock.advance(5L * STEP_NANOS);

        // fresh level-7 head: effective 7 — must NOT beat the aged lane-3
        PriorityAwareWorkerQueue.PriorityEntry fresh = entry(runnable(), 7);
        assertTrue(queue.offer(fresh));

        assertSame(aged, queue.take());
        assertSame(fresh, queue.take());
    }

    @Test
    public void testAgingPromotionExactBoundary() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(8, clock);

        // level-9 offered FIRST (lower sequence), level-1 second
        PriorityAwareWorkerQueue.PriorityEntry nine = entry(runnable(), 9);
        PriorityAwareWorkerQueue.PriorityEntry one = entry(runnable(), 1);
        assertTrue(queue.offer(nine));
        assertTrue(queue.offer(one));

        // at 8 steps: level-1 effective = 1 + 8 = 9, ties level-9's 9 —
        // sequence tiebreak keeps the earlier level-9 ahead
        clock.advance(8L * STEP_NANOS);
        assertSame(nine, queue.take());

        // `one` is still queued with its original stamp (waited = 8
        // steps); add a fresh level-9 competitor
        PriorityAwareWorkerQueue.PriorityEntry nine2 = entry(runnable(), 9);
        assertTrue(queue.offer(nine2));

        // advance exactly 1 more step -> `one` waited = 9 steps ->
        // effective = min(10, 1 + 9) = 10 > 9 -> promotion boundary
        clock.advance(STEP_NANOS);
        assertSame(one, queue.take());
        assertSame(nine2, queue.take());
    }

    @Test
    public void testStarvationBoundLevelOnePromotedAfterNineSteps() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(16, clock);

        PriorityAwareWorkerQueue.PriorityEntry lowest = entry(runnable(), 1);
        assertTrue(queue.offer(lowest));

        // a stream of fresh level-10 entries — each new offer resets
        // nothing for `lowest`; after 9 aging steps its effective
        // reaches 10 and it wins on sequence (oldest)
        List<PriorityAwareWorkerQueue.PriorityEntry> tens = new ArrayList<>();

        for (int i = 0; i < 5; i++) {
            PriorityAwareWorkerQueue.PriorityEntry ten = entry(runnable(), 10);
            tens.add(ten);
            assertTrue(queue.offer(ten));
            clock.advance(STEP_NANOS);
        }

        // waited = 5 steps -> effective 6; level-10 heads still win
        assertSame(tens.get(0), queue.take());

        // advance to 9 steps total of queue wait for `lowest`
        clock.advance(4L * STEP_NANOS);

        // effective(lowest) = 10 == effective(tens heads) = 10, but
        // lowest.sequence < every level-10 sequence -> it is next
        assertSame(lowest, queue.take());

        // remaining level-10 entries drain in FIFO order
        for (int i = 1; i < tens.size(); i++)
            assertSame(tens.get(i), queue.take());
    }

    // TESTS — bounded capacity / accept-or-reject
    @Test
    public void testCapacityIsSharedAcrossLanes() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(2, clock);

        assertTrue(queue.offer(entry(runnable(), 1)));
        assertTrue(queue.offer(entry(runnable(), 10)));
        assertFalse(queue.offer(entry(runnable(), 5)));

        assertEquals(2, queue.size());
        assertEquals(0, queue.remainingCapacity());

        queue.take();
        assertEquals(1, queue.remainingCapacity());
        assertTrue(queue.offer(entry(runnable(), 7)));
        assertEquals(2, queue.size());
    }

    @Test
    public void testOfferWithTimeoutBlocksUntilSpaceThenAccepts() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(1, clock);

        assertTrue(queue.offer(entry(runnable(), 5)));

        final CountDownLatch offered = new CountDownLatch(1);
        final CountDownLatch done = new CountDownLatch(1);
        final boolean[] accepted = new boolean[1];

        Thread producer = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    accepted[0] = queue.offer(entry(runnable(), 9), 10L, TimeUnit.SECONDS);
                    offered.countDown();
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                finally {
                    done.countDown();
                }
            }
        });

        producer.start();

        // still full — the timed offer must not have completed
        assertFalse(offered.await(150L, TimeUnit.MILLISECONDS));

        queue.take();

        assertTrue(offered.await(5L, TimeUnit.SECONDS));
        assertTrue(done.await(5L, TimeUnit.SECONDS));
        assertTrue(accepted[0]);
        assertEquals(1, queue.size());
        producer.join(5_000L);
    }

    @Test
    public void testOfferWithTimeoutReturnsFalseWhenFull() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(1, clock);

        assertTrue(queue.offer(entry(runnable(), 5)));
        assertFalse(queue.offer(entry(runnable(), 9), 50L, TimeUnit.MILLISECONDS));
        assertEquals(1, queue.size());
    }

    @Test
    public void testPutBlocksUntilSpaceAndHonorsInterrupt() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(1, clock);

        assertTrue(queue.offer(entry(runnable(), 5)));

        final CountDownLatch putReturned = new CountDownLatch(1);
        final boolean[] putDone = new boolean[1];

        Thread producer = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    queue.put(entry(runnable(), 3));
                    putDone[0] = true;
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                finally {
                    putReturned.countDown();
                }
            }
        });

        producer.start();
        assertFalse(putReturned.await(150L, TimeUnit.MILLISECONDS));

        queue.take();
        assertTrue(putReturned.await(5L, TimeUnit.SECONDS));
        assertTrue(putDone[0]);
        producer.join(5_000L);
    }

    @Test
    public void testPutInterruptedWhileWaiting() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(1, clock);

        assertTrue(queue.offer(entry(runnable(), 5)));

        final CountDownLatch interrupted = new CountDownLatch(1);

        Thread producer = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    queue.put(entry(runnable(), 3));
                }
                catch (InterruptedException e) {
                    interrupted.countDown();
                }
            }
        });

        producer.start();
        producer.interrupt();

        assertTrue(interrupted.await(5L, TimeUnit.SECONDS));
        producer.join(5_000L);
    }

    // TESTS — retrieval blocking semantics
    @Test
    public void testTakeOnEmptyBlocksUntilOffer() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(4, clock);

        final CountDownLatch taken = new CountDownLatch(1);
        final Runnable[] result = new Runnable[1];

        Thread consumer = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    result[0] = queue.take();
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                finally {
                    taken.countDown();
                }
            }
        });

        consumer.start();
        assertFalse(taken.await(150L, TimeUnit.MILLISECONDS));

        PriorityAwareWorkerQueue.PriorityEntry expected = entry(runnable(), 6);
        assertTrue(queue.offer(expected));

        assertTrue(taken.await(5L, TimeUnit.SECONDS));
        assertSame(expected, result[0]);
        consumer.join(5_000L);
    }

    @Test
    public void testTakeInterruptedPropagates() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(4, clock);

        final CountDownLatch interrupted = new CountDownLatch(1);

        Thread consumer = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    queue.take();
                }
                catch (InterruptedException e) {
                    interrupted.countDown();
                }
            }
        });

        consumer.start();
        consumer.interrupt();

        assertTrue(interrupted.await(5L, TimeUnit.SECONDS));
        consumer.join(5_000L);
    }

    @Test
    public void testPollTimeoutReturnsNullOnEmpty() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(4, clock);

        assertNull(queue.poll(50L, TimeUnit.MILLISECONDS));
        assertNull(queue.poll());
        assertNull(queue.peek());
    }

    @Test
    public void testPeekReturnsSelectionHeadWithoutRemoving() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(4, clock);

        assertTrue(queue.offer(entry(runnable(), 2)));
        PriorityAwareWorkerQueue.PriorityEntry high = entry(runnable(), 8);
        assertTrue(queue.offer(high));

        assertSame(high, queue.peek());
        assertEquals(2, queue.size());
        assertSame(high, queue.take());
    }

    // TESTS — bulk / inspection surface
    @Test
    public void testDrainToUsesSelectionOrder() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(8, clock);

        PriorityAwareWorkerQueue.PriorityEntry low = entry(runnable(), 1);
        PriorityAwareWorkerQueue.PriorityEntry high = entry(runnable(), 10);
        PriorityAwareWorkerQueue.PriorityEntry mid = entry(runnable(), 5);

        assertTrue(queue.offer(low));
        assertTrue(queue.offer(high));
        assertTrue(queue.offer(mid));

        List<Runnable> drained = new ArrayList<>();
        assertEquals(3, queue.drainTo(drained));

        assertSame(high, drained.get(0));
        assertSame(mid, drained.get(1));
        assertSame(low, drained.get(2));
        assertTrue(queue.isEmpty());
    }

    @Test
    public void testDrainToHonorsMaxElements() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(4, clock);

        assertTrue(queue.offer(entry(runnable(), 1)));
        assertTrue(queue.offer(entry(runnable(), 10)));

        List<Runnable> drained = new ArrayList<>();
        assertEquals(1, queue.drainTo(drained, 1));
        assertEquals(1, queue.size());
    }

    @Test
    public void testIteratorAndToArraySnapshotInSelectionOrder() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(8, clock);

        assertTrue(queue.offer(entry(runnable(), 1)));
        PriorityAwareWorkerQueue.PriorityEntry high = entry(runnable(), 10);
        assertTrue(queue.offer(high));
        assertTrue(queue.offer(entry(runnable(), 5)));

        List<Runnable> iterated = new ArrayList<>();
        for (Runnable r : queue)
            iterated.add(r);

        assertSame(high, iterated.get(0));
        assertEquals(3, iterated.size());

        Object[] array = queue.toArray();
        assertEquals(3, array.length);
        assertSame(high, array[0]);

        Runnable[] typed = queue.toArray(new Runnable[0]);
        assertEquals(3, typed.length);
        assertSame(high, typed[0]);
    }

    @Test
    public void testContainsAndRemoveMatchByDelegate() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(4, clock);

        Runnable delegate = runnable();
        PriorityAwareWorkerQueue.PriorityEntry wrapped = entry(delegate, 6);

        assertTrue(queue.offer(wrapped));
        assertTrue(queue.contains(delegate));
        assertTrue(queue.contains(wrapped));
        assertFalse(queue.contains(runnable()));

        assertTrue(queue.remove(delegate));
        assertTrue(queue.isEmpty());
        assertFalse(queue.remove(delegate));
    }

    @Test
    public void testRemoveNoArgPollsSelectionHead() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(4, clock);

        assertTrue(queue.offer(entry(runnable(), 1)));
        PriorityAwareWorkerQueue.PriorityEntry high = entry(runnable(), 9);
        assertTrue(queue.offer(high));

        assertSame(high, queue.remove());
        assertEquals(1, queue.size());
    }

    @Test
    public void testQueueContractThrowsNoSuchElementExceptionOnEmpty() {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(4, clock);

        // Queue contract: remove()/element() throw NSEE on empty — a
        // null return would violate it (AbstractQueue supplies both)
        assertThrows(NoSuchElementException.class, () -> queue.remove());
        assertThrows(NoSuchElementException.class, () -> queue.element());

        assertTrue(queue.offer(entry(runnable(), 4)));
        assertNotNull(queue.element());
        assertNotNull(queue.remove());
        assertTrue(queue.isEmpty());
    }

    @Test
    public void testAddAllUsesPerElementOfferAndHonorsCapacity() {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(2, clock);

        List<Runnable> commands = new ArrayList<>();
        commands.add(entry(runnable(), 3));
        commands.add(entry(runnable(), 8));
        commands.add(entry(runnable(), 1));

        // capacity 2 < 3 elements -> addAll aborts mid-collection with
        // partial adds; the bound is never exceeded
        assertThrows(IllegalStateException.class, () -> queue.addAll(commands));
        assertEquals(2, queue.size());

        // selection order still applies to whatever was accepted
        assertEquals(8, ((PriorityAwareWorkerQueue.PriorityEntry) queue.peek()).getPriorityLevel());
    }

    @Test
    public void testRemoveAllAndRetainAllMutateLanes() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(8, clock);

        Runnable keepA = runnable();
        Runnable dropB = runnable();
        Runnable keepC = runnable();

        assertTrue(queue.offer(entry(keepA, 2)));
        assertTrue(queue.offer(entry(dropB, 7)));
        assertTrue(queue.offer(entry(keepC, 9)));

        List<Object> drop = new ArrayList<>();
        drop.add(dropB);

        assertTrue(queue.removeAll(drop));
        assertEquals(2, queue.size());
        assertFalse(queue.contains(dropB));
        assertTrue(queue.contains(keepA));
        assertTrue(queue.contains(keepC));

        List<Object> keep = new ArrayList<>();
        keep.add(keepC);

        assertTrue(queue.retainAll(keep));
        assertEquals(1, queue.size());
        assertTrue(queue.contains(keepC));
        assertFalse(queue.contains(keepA));

        // the surviving entry still dequeues normally
        List<Runnable> drained = new ArrayList<>();
        assertEquals(1, queue.drainTo(drained));
        assertSame(keepC, ((PriorityAwareWorkerQueue.PriorityEntry) drained.get(0)).getDelegate());
    }

    @Test
    public void testContainsAllViaInheritedCollectionContract() {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(4, clock);

        Runnable a = runnable();
        Runnable b = runnable();
        assertTrue(queue.offer(entry(a, 1)));
        assertTrue(queue.offer(entry(b, 10)));

        List<Object> both = new ArrayList<>();
        both.add(a);
        both.add(b);
        assertTrue(queue.containsAll(both));

        both.add(runnable());
        assertFalse(queue.containsAll(both));
    }

    @Test
    public void testClearEmptiesAllLanes() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(16, clock);

        for (int level = 1; level <= 10; level++)
            assertTrue(queue.offer(entry(runnable(), level)));

        assertEquals(10, queue.size());
        queue.clear();

        assertTrue(queue.isEmpty());
        assertEquals(0, queue.size());
        assertNull(queue.poll());
    }

    @Test
    public void testPlainRunnableOfferDefaultsToNormLane() throws Exception {
        TestClock clock = new TestClock();
        PriorityAwareWorkerQueue queue = newQueue(8, clock);

        Runnable plainA = runnable();
        Runnable plainB = runnable();
        PriorityAwareWorkerQueue.PriorityEntry high = entry(runnable(), 9);

        // plain Runnables are accepted defensively at the default lane
        assertTrue(queue.offer(plainA));
        assertTrue(queue.offer(plainB));
        assertTrue(queue.offer(high));

        assertSame(high, queue.take());

        // default-lane entries keep FIFO and unwrap to the original
        // runnable for contains/remove parity with the stock queue
        Runnable first = queue.take();
        assertTrue(first instanceof PriorityAwareWorkerQueue.PriorityEntry);
        assertSame(plainA, ((PriorityAwareWorkerQueue.PriorityEntry) first).getDelegate());

        Runnable second = queue.take();
        assertSame(plainB, ((PriorityAwareWorkerQueue.PriorityEntry) second).getDelegate());
    }
}
