package io.github.dp3510.core.execution;
// java
import java.util.AbstractQueue;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;
// mvn
// own

// adaptive-policy-targets s3 — bounded priority-aware worker queue.
// Replaces the pool's LinkedBlockingQueue: 10 FIFO lanes (Thread priority
// scale 1..10, higher = picked up sooner) sharing ONE capacity bound, so
// the AUD-001 atomic accept-or-reject contract and the
// EXECUTION_MODULE_QUEUE_CAPACITY residency bound are preserved exactly.
//
// SEMANTICS (pinned):
// - the priority level is stamped into the queue entry AT ENQUEUE —
//   runtime directive changes affect only subsequently submitted tasks;
//   already-queued entries keep their stamped level (no mid-queue
//   re-prioritization, deterministic boundary);
// - selection scans every lane HEAD only (FIFO preserved within a lane)
//   and picks max effective level, ties broken by lowest offer sequence;
// - effective level = min(10, baseLevel + waitedNanos / agingStepNanos) —
//   time-based aging computed from the BASE level, so an aged low-level
//   head can out-rank a fresh high-level head; a level-1 entry reaches
//   effective 10 after 9 aging steps (~4.5 s at the 500 ms default) and
//   thereafter competes by sequence only — NO unbounded starvation path;
// - with all entries on the same level the queue is pure FIFO — default
//   behavior is observably identical to the previous LinkedBlockingQueue;
// - this is QUEUE ordering only — never JVM Thread.setPriority and never
//   permit-grant ordering (directives affect subsequent scheduling only;
//   issued permits/profiles are never revoked).
//
// Concurrency: single ReentrantLock + NOT_EMPTY/NOT_FULL conditions
// (ArrayBlockingQueue discipline). The lock is a leaf — held only for
// structure mutation/selection; no ProcessingResult, no logging, no
// consumer callbacks inside the monitor (T-0002). Residency bound:
// size <= capacity always => O(queueCapacity) nodes.
//
// Queue/Collection contract: extends AbstractQueue so add/remove/
// element/containsAll/addAll get correct stock semantics (add -> offer
// or IllegalStateException; remove()/element() -> NoSuchElementException
// on empty). addAll uses PER-ELEMENT offer semantics — a full queue
// aborts mid-collection with partial adds (the capacity bound is never
// exceeded); removeAll/retainAll are overridden because the inherited
// iterator-based versions cannot work on the snapshot iterator.
final class PriorityAwareWorkerQueue extends AbstractQueue<Runnable> implements BlockingQueue<Runnable> {

    // CONSTANTS
    static final int PRIORITY_LEVELS = 10;              // lanes 1..10 (index 0 unused)
    static final int DEFAULT_PRIORITY_LEVEL = 5;        // Thread.NORM_PRIORITY lane
    // fallback for direct (non-pool) construction — the worker pool
    // always passes the EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS knob
    // value explicitly (s6); 500 ms default either way
    static final long DEFAULT_AGING_STEP_NANOS = 500L * 1_000_000L;

    // VARIABLES
    private final int capacity;
    private final long agingStepNanos;
    private final LongSupplier nanoTime;                // test seam — monotonic clock
    private final ReentrantLock lock;
    private final Condition notEmpty;
    private final Condition notFull;
    @SuppressWarnings("unchecked")
    private final ArrayDeque<PriorityEntry>[] lanes;    // 11 deques, index = level
    private int size;                                   // SHARED bound across all lanes
    private long offerSequence;                         // FIFO tiebreak

    // CONSTRUCTORS
    PriorityAwareWorkerQueue(
        int capacity
    ) {
        this(capacity, DEFAULT_AGING_STEP_NANOS, System::nanoTime);
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    PriorityAwareWorkerQueue(
        int capacity,
        long agingStepNanos,
        LongSupplier nanoTime
    ) {
        if (capacity <= 0)
            throw new IllegalArgumentException("capacity must be > 0");
        if (agingStepNanos <= 0)
            throw new IllegalArgumentException("agingStepNanos must be > 0");
        if (nanoTime == null)
            throw new NullPointerException("nanoTime");

        this.capacity = capacity;
        this.agingStepNanos = agingStepNanos;
        this.nanoTime = nanoTime;
        this.lock = new ReentrantLock();
        this.notEmpty = this.lock.newCondition();
        this.notFull = this.lock.newCondition();
        this.lanes = new ArrayDeque[PRIORITY_LEVELS + 1];

        for (int level = 1; level <= PRIORITY_LEVELS; level++)
            this.lanes[level] = new ArrayDeque<>();
    }

    // BlockingQueue — insertion (bounded accept-or-reject preserved)
    @Override
    public boolean offer(
        Runnable command
    ) {
        if (command == null)
            throw new NullPointerException();

        this.lock.lock();
        try {
            if (this.size >= this.capacity)
                return false;

            enqueueLocked(command);
            return true;
        }
        finally {
            this.lock.unlock();
        }
    }

    // add(e) is inherited from AbstractQueue: offer(e) or
    // IllegalStateException — per-element semantics documented above

    @Override
    public boolean offer(
        Runnable command,
        long timeout,
        TimeUnit unit
    ) throws InterruptedException {
        if (command == null)
            throw new NullPointerException();
        if (unit == null)
            throw new NullPointerException();

        long nanos = unit.toNanos(timeout);

        // lockInterruptibly — interrupt propagation parity with
        // ArrayBlockingQueue.offer(timeout)
        this.lock.lockInterruptibly();
        try {
            while (this.size >= this.capacity) {
                if (nanos <= 0L)
                    return false;

                nanos = this.notFull.awaitNanos(nanos);
            }

            enqueueLocked(command);
            return true;
        }
        finally {
            this.lock.unlock();
        }
    }

    @Override
    public void put(
        Runnable command
    ) throws InterruptedException {
        if (command == null)
            throw new NullPointerException();

        this.lock.lockInterruptibly();
        try {
            while (this.size >= this.capacity)
                this.notFull.await();

            enqueueLocked(command);
        }
        finally {
            this.lock.unlock();
        }
    }

    // BlockingQueue — retrieval (selection order: max effective level,
    // lowest sequence tiebreak; effective = base + waited/agingStep)
    @Override
    public Runnable take(
    ) throws InterruptedException {
        // lockInterruptibly + await — REQUIRED: ThreadPoolExecutor.
        // shutdown() relies on interruptIdleWorkers() waking take()
        // (stock LinkedBlockingQueue.take semantics preserved exactly)
        this.lock.lockInterruptibly();
        try {
            while (this.size == 0)
                this.notEmpty.await();

            return dequeueLocked();
        }
        finally {
            this.lock.unlock();
        }
    }

    @Override
    public Runnable poll(
    ) {
        this.lock.lock();
        try {
            return this.size == 0 ? null : dequeueLocked();
        }
        finally {
            this.lock.unlock();
        }
    }

    @Override
    public Runnable poll(
        long timeout,
        TimeUnit unit
    ) throws InterruptedException {
        if (unit == null)
            throw new NullPointerException();

        long nanos = unit.toNanos(timeout);

        this.lock.lockInterruptibly();
        try {
            while (this.size == 0) {
                if (nanos <= 0L)
                    return null;

                nanos = this.notEmpty.awaitNanos(nanos);
            }

            return dequeueLocked();
        }
        finally {
            this.lock.unlock();
        }
    }

    @Override
    public Runnable peek(
    ) {
        this.lock.lock();
        try {
            return selectHeadLocked(this.nanoTime.getAsLong());
        }
        finally {
            this.lock.unlock();
        }
    }

    // BlockingQueue — bulk / inspection surface
    @Override
    public int size(
    ) {
        this.lock.lock();
        try {
            return this.size;
        }
        finally {
            this.lock.unlock();
        }
    }

    @Override
    public int remainingCapacity(
    ) {
        this.lock.lock();
        try {
            return this.capacity - this.size;
        }
        finally {
            this.lock.unlock();
        }
    }

    @Override
    public boolean isEmpty(
    ) {
        return this.size() == 0;
    }

    @Override
    public boolean contains(
        Object o
    ) {
        this.lock.lock();
        try {
            for (int level = 1; level <= PRIORITY_LEVELS; level++) {
                for (PriorityEntry entry : this.lanes[level]) {
                    if (entry == o || entry.getDelegate() == o || entry.equals(o))
                        return true;
                }
            }

            return false;
        }
        finally {
            this.lock.unlock();
        }
    }

    @Override
    public boolean remove(
        Object o
    ) {
        this.lock.lock();
        try {
            for (int level = 1; level <= PRIORITY_LEVELS; level++) {
                ArrayDeque<PriorityEntry> lane = this.lanes[level];

                for (PriorityEntry entry : lane) {
                    if (entry == o || entry.getDelegate() == o || entry.equals(o)) {
                        if (lane.remove(entry)) {
                            this.size--;
                            this.notFull.signal();
                            return true;
                        }
                    }
                }
            }

            return false;
        }
        finally {
            this.lock.unlock();
        }
    }

    // remove()/element() are inherited from AbstractQueue: they delegate
    // to poll()/peek() and throw NoSuchElementException on empty — the
    // Queue contract (a null return here would violate it)

    // removeAll/retainAll MUST be overridden: the AbstractCollection
    // defaults iterate this queue's snapshot iterator and call
    // iterator.remove(), which cannot mutate the lanes — matching is
    // done under the lock against the same entryMatches semantics as
    // contains(o)/remove(o) (delegate identity/equality or the entry
    // itself, PriorityEntry arguments unwrapped by equals)
    @Override
    public boolean removeAll(
        Collection<?> c
    ) {
        if (c == null)
            throw new NullPointerException();

        this.lock.lock();
        try {
            boolean removed = false;

            for (int level = 1; level <= PRIORITY_LEVELS; level++) {
                ArrayDeque<PriorityEntry> lane = this.lanes[level];
                Iterator<PriorityEntry> it = lane.iterator();

                while (it.hasNext()) {
                    PriorityEntry entry = it.next();

                    if (c.contains(entry) || c.contains(entry.getDelegate())) {
                        it.remove();
                        this.size--;
                        removed = true;
                    }
                }
            }

            if (removed)
                this.notFull.signalAll();

            return removed;
        }
        finally {
            this.lock.unlock();
        }
    }

    @Override
    public boolean retainAll(
        Collection<?> c
    ) {
        if (c == null)
            throw new NullPointerException();

        this.lock.lock();
        try {
            boolean removed = false;

            for (int level = 1; level <= PRIORITY_LEVELS; level++) {
                ArrayDeque<PriorityEntry> lane = this.lanes[level];
                Iterator<PriorityEntry> it = lane.iterator();

                while (it.hasNext()) {
                    PriorityEntry entry = it.next();

                    if (!c.contains(entry) && !c.contains(entry.getDelegate())) {
                        it.remove();
                        this.size--;
                        removed = true;
                    }
                }
            }

            if (removed)
                this.notFull.signalAll();

            return removed;
        }
        finally {
            this.lock.unlock();
        }
    }

    @Override
    public int drainTo(
        Collection<? super Runnable> c
    ) {
        return drainTo(c, Integer.MAX_VALUE);
    }

    @Override
    public int drainTo(
        Collection<? super Runnable> c,
        int maxElements
    ) {
        if (c == null)
            throw new NullPointerException();
        if (c == this)
            throw new IllegalArgumentException();

        this.lock.lock();
        try {
            int drained = 0;

            while (this.size > 0 && drained < maxElements) {
                c.add(dequeueLocked());
                drained++;
            }

            return drained;
        }
        finally {
            this.lock.unlock();
        }
    }

    @Override
    public void clear(
    ) {
        this.lock.lock();
        try {
            for (int level = 1; level <= PRIORITY_LEVELS; level++)
                this.lanes[level].clear();

            this.size = 0;
            // wake any put/offer(timeout) waiters — space is available now
            this.notFull.signalAll();
        }
        finally {
            this.lock.unlock();
        }
    }

    // snapshot in selection order — equivalent to repeated head
    // selection because each lane is internally ordered by
    // (-effectiveLevel, sequence); weakly consistent like the stock
    // queue. Unmodifiable so iterator.remove() fails fast like the
    // stock LinkedBlockingQueue iterator instead of silently mutating
    // only the snapshot
    @Override
    public Iterator<Runnable> iterator(
    ) {
        return Collections.unmodifiableList(snapshotSelectionOrder()).iterator();
    }

    @Override
    public Object[] toArray(
    ) {
        List<Runnable> snapshot = snapshotSelectionOrder();
        return snapshot.toArray();
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T[] toArray(
        T[] a
    ) {
        List<Runnable> snapshot = snapshotSelectionOrder();
        return snapshot.toArray(a);
    }

    // INTERNALS — all require the lock held
    private void enqueueLocked(
        Runnable command
    ) {
        // entries arrive pre-wrapped by the pool's submit path; plain
        // Runnables are accepted defensively at the default lane
        PriorityEntry entry = command instanceof PriorityEntry
            ? (PriorityEntry) command
            : new PriorityEntry(command, DEFAULT_PRIORITY_LEVEL);

        // defensive clamp — the pool already clamps [1,10]; an
        // out-of-range level here lands on the nearest lane and the
        // stamped base level is normalized so lane index == base level
        int level = entry.priorityLevel;

        if (level <= 0)
            level = DEFAULT_PRIORITY_LEVEL;
        else if (level > PRIORITY_LEVELS)
            level = PRIORITY_LEVELS;

        entry.priorityLevel = level;
        entry.enqueueNanos = this.nanoTime.getAsLong();
        entry.sequence = this.offerSequence++;

        this.lanes[level].addLast(entry);
        this.size++;
        this.notEmpty.signal();
    }

    private PriorityEntry dequeueLocked(
    ) {
        PriorityEntry entry = selectHeadLocked(this.nanoTime.getAsLong());

        if (entry == null)
            return null;

        // the winning entry is always its lane's head; lane index ==
        // stamped base level (invariant maintained by enqueueLocked)
        this.lanes[entry.priorityLevel].pollFirst();
        this.size--;
        this.notFull.signal();
        return entry;
    }

    // selection algorithm (pinned): for EVERY non-empty lane look at its
    // head only, compute effective = min(10, baseLevel + waited/step)
    // from the BASE level (NOT the lane index — an aged entry may
    // out-rank a fresher higher-lane head), pick max effective, tie ->
    // lowest sequence
    private PriorityEntry selectHeadLocked(
        long nowNanos
    ) {
        PriorityEntry best = null;
        int bestEffective = -1;
        long bestSequence = Long.MAX_VALUE;

        for (int level = PRIORITY_LEVELS; level >= 1; level--) {
            PriorityEntry head = this.lanes[level].peekFirst();

            if (head == null)
                continue;

            long waitedNanos = nowNanos - head.enqueueNanos;

            if (waitedNanos < 0L)
                waitedNanos = 0L;

            int effective = Math.min(
                PRIORITY_LEVELS,
                head.priorityLevel + (int) (waitedNanos / this.agingStepNanos)
            );

            if (effective > bestEffective
                || (effective == bestEffective && head.sequence < bestSequence)) {
                best = head;
                bestEffective = effective;
                bestSequence = head.sequence;
            }
        }

        return best;
    }

    private int effectiveLevel(
        PriorityEntry entry,
        long nowNanos
    ) {
        long waitedNanos = nowNanos - entry.enqueueNanos;

        if (waitedNanos < 0L)
            waitedNanos = 0L;

        return Math.min(
            PRIORITY_LEVELS,
            entry.priorityLevel + (int) (waitedNanos / this.agingStepNanos)
        );
    }

    private List<Runnable> snapshotSelectionOrder(
    ) {
        this.lock.lock();
        try {
            long nowNanos = this.nanoTime.getAsLong();
            List<PriorityEntry> entries = new ArrayList<>(this.size);

            for (int level = 1; level <= PRIORITY_LEVELS; level++)
                entries.addAll(this.lanes[level]);

            entries.sort((a, b) -> {
                int effectiveA = effectiveLevel(a, nowNanos);
                int effectiveB = effectiveLevel(b, nowNanos);

                if (effectiveA != effectiveB)
                    return Integer.compare(effectiveB, effectiveA);

                return Long.compare(a.sequence, b.sequence);
            });

            List<Runnable> snapshot = new ArrayList<>(entries.size());

            for (PriorityEntry entry : entries)
                snapshot.add(entry);

            return snapshot;
        }
        finally {
            this.lock.unlock();
        }
    }

    // ENTRY — the queued unit: a Runnable carrying the stamped priority
    // level resolved at submit() time. equals/hashCode delegate to the
    // wrapped runnable so contains/remove behave like the stock queue.
    static final class PriorityEntry implements Runnable {

        // VARIABLES — priorityLevel/enqueueNanos/sequence are stamped by
        // enqueueLocked under the queue lock before the entry becomes
        // visible to consumers; package-private for the pool's submit
        // path and tests
        private final Runnable delegate;
        private int priorityLevel;
        private long enqueueNanos;
        private long sequence;

        // CONSTRUCTORS
        PriorityEntry(
            Runnable delegate,
            int priorityLevel
        ) {
            if (delegate == null)
                throw new NullPointerException("delegate");

            this.delegate = delegate;
            this.priorityLevel = priorityLevel;
        }

        // GETTERS
        Runnable getDelegate() {
            return this.delegate;
        }

        int getPriorityLevel() {
            return this.priorityLevel;
        }

        // RUNNABLE
        @Override
        public void run(
        ) {
            this.delegate.run();
        }

        // equality delegates to the wrapped runnable (stock-queue
        // contains/remove semantics)
        @Override
        public boolean equals(
            Object o
        ) {
            if (this == o)
                return true;

            Object other = o instanceof PriorityEntry
                ? ((PriorityEntry) o).delegate
                : o;

            return this.delegate.equals(other);
        }

        @Override
        public int hashCode(
        ) {
            return this.delegate.hashCode();
        }
    }
}
