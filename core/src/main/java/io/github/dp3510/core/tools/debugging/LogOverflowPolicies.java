package io.github.dp3510.core.tools.debugging;
// java
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
// mvn
// own
import io.github.dp3510.core.interfaces.logging.LogEnqueueOutcome;
import io.github.dp3510.core.interfaces.logging.LogOverflowAction;
import io.github.dp3510.core.interfaces.logging.LogOverflowPolicyResolverInt;
import io.github.dp3510.core.interfaces.logging.LogQueueEntryInt;
import io.github.dp3510.core.interfaces.logging.LxLogOverflowPolicyInt;

// default LxLogOverflowPolicyInt set + resolver for the async logging
// pipeline (lifecycle-hardening c-04, plan/lifecycle-hardening
// sections/c-04-log-lock-discipline.md §2):
//   CORE_POLICY    — bounded offer(entry, timeout): CORE audit lines get
//                    the configured wait, then a COUNTED drop. The former
//                    block-forever queue.put under OUTPUT_LOCK is the
//                    removed defect; audit loss is bounded and counted
//                    and printStreamFailure stays the guaranteed channel
//                    for true emergencies (approved BC/behavior change).
//   ROUTINE_POLICY — offer, on full evict the oldest evictable entry
//                    (never a control marker, never CORE), re-offer,
//                    then a bounded offer(timeout) before a counted drop.
//                    The all-CORE-backlog queue.put fallback is REMOVED.
//   FAIL_FAST      — single non-blocking offer; embedders select it via
//                    a custom LogOverflowPolicyResolverInt.
//
// tryEnqueue never blocks longer than timeoutMillis and never holds an
// application lock while waiting — the bounded-time contract of
// LxLogOverflowPolicyInt
public final class LogOverflowPolicies {

    private LogOverflowPolicies() {
    }

    public static final LxLogOverflowPolicyInt CORE_POLICY = new CoreBoundedOfferPolicy();
    public static final LxLogOverflowPolicyInt ROUTINE_POLICY = new RoutineEvictPolicy();
    public static final LxLogOverflowPolicyInt FAIL_FAST_POLICY = new FailFastPolicy();

    // default resolution: CORE -> bounded offer; everything else
    // (ROUTINE, uncategorized/null) -> evict-oldest-then-bounded-offer
    public static final LogOverflowPolicyResolverInt DEFAULT_RESOLVER = new LogOverflowPolicyResolverInt() {
        @Override
        public LxLogOverflowPolicyInt resolvePolicy(
            LogEventCategory category
        ) {
            return category == LogEventCategory.CORE ? CORE_POLICY : ROUTINE_POLICY;
        }
    };

    private static <T extends LogQueueEntryInt> LogEnqueueOutcome boundedOffer(
        BlockingQueue<T> queue,
        T entry,
        long timeoutMillis
    ) {
        try {
            if (timeoutMillis <= 0L)
                return queue.offer(entry) ? LogEnqueueOutcome.ENQUEUED : LogEnqueueOutcome.DROPPED_POLICY;

            return queue.offer(entry, timeoutMillis, TimeUnit.MILLISECONDS)
                ? LogEnqueueOutcome.ENQUEUED
                : LogEnqueueOutcome.DROPPED_POLICY;
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return LogEnqueueOutcome.FAILED;
        }
    }

    // INNER CLASSES
    private static final class CoreBoundedOfferPolicy implements LxLogOverflowPolicyInt {

        @Override
        public String getPolicyId() {
            return "core-bounded-offer";
        }

        @Override
        public <T extends LogQueueEntryInt> LogEnqueueOutcome tryEnqueue(
            BlockingQueue<T> queue,
            T entry,
            long timeoutMillis
        ) {
            return boundedOffer(queue, entry, timeoutMillis);
        }

        @Override
        public LogOverflowAction onOverflow(
            LogEventCategory category,
            int queueSize
        ) {
            return LogOverflowAction.BOUNDED_OFFER;
        }
    }

    private static final class RoutineEvictPolicy implements LxLogOverflowPolicyInt {

        @Override
        public String getPolicyId() {
            return "routine-evict-oldest";
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T extends LogQueueEntryInt> LogEnqueueOutcome tryEnqueue(
            BlockingQueue<T> queue,
            T entry,
            long timeoutMillis
        ) {
            // fast path: space available, no scan
            if (queue.offer(entry))
                return LogEnqueueOutcome.ENQUEUED;

            // full: evict the OLDEST evictable entry — never a control
            // marker (would strand the writer) and never CORE audit data;
            // the scan is bounded by the queue capacity and runs only on
            // the already-full path
            LogQueueEntryInt dropCandidate = null;
            for (LogQueueEntryInt queuedEntry : queue) {
                if (!queuedEntry.isControlEntry() && queuedEntry.getCategory() != LogEventCategory.CORE) {
                    dropCandidate = queuedEntry;
                    break;
                }
            }

            if (dropCandidate != null && queue.remove(dropCandidate)) {
                // the eviction freed a slot; a racing producer may have
                // taken it, so retry once and fall through to the bounded
                // offer when the slot is gone again
                if (queue.offer(entry))
                    return LogEnqueueOutcome.DROPPED_EVICTED;
            }

            // no evictable entry (all-CORE backlog or control markers) or
            // the freed slot was lost to a race: bounded wait, then a
            // counted drop — the removed all-CORE queue.put fallback
            return boundedOffer(queue, entry, timeoutMillis);
        }

        @Override
        public LogOverflowAction onOverflow(
            LogEventCategory category,
            int queueSize
        ) {
            return LogOverflowAction.EVICT_ROUTINE_ENTRY;
        }
    }

    private static final class FailFastPolicy implements LxLogOverflowPolicyInt {

        @Override
        public String getPolicyId() {
            return "fail-fast";
        }

        @Override
        public <T extends LogQueueEntryInt> LogEnqueueOutcome tryEnqueue(
            BlockingQueue<T> queue,
            T entry,
            long timeoutMillis
        ) {
            return queue.offer(entry) ? LogEnqueueOutcome.ENQUEUED : LogEnqueueOutcome.DROPPED_POLICY;
        }

        @Override
        public LogOverflowAction onOverflow(
            LogEventCategory category,
            int queueSize
        ) {
            return LogOverflowAction.DROP;
        }
    }
}
