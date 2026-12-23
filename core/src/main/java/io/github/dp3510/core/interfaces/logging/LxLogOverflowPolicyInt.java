package io.github.dp3510.core.interfaces.logging;
// java
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
// mvn
// own
import io.github.dp3510.core.tools.debugging.LogEventCategory;

/**
 * Per-category queue overflow policy for async log sinks and route
 * dispatchers (lifecycle-hardening c-04): the polymorphic contract that
 * replaces the former binary block-forever/evict policy of
 * {@code AsyncFileLogSinkModule}.
 *
 * <p><b>Bounded-time contract:</b> {@link #tryEnqueue} MUST return
 * within {@code timeoutMillis} (plus negligible scheduling slack) — it
 * replaces the audit-M3 {@code queue.put} block-forever path that could
 * stall {@code OUTPUT_LOCK} behind a dead disk. {@code timeoutMillis
 * <= 0} means fail-fast (a single non-blocking {@code offer}).
 * Implementations MUST NOT call back into {@code LogOutputModule}
 * print paths and MUST NOT hold application locks while waiting.
 *
 * <p>Policies are resolved per {@link LogEventCategory} through a
 * {@link LogOverflowPolicyResolverInt}; the default mapping is
 * {@code CORE -> bounded-offer} (audit lines get the configured wait,
 * then a COUNTED drop — block-forever is the removed defect) and
 * everything else {@code -> evict-oldest-then-bounded-offer}.
 *
 * @since 2.0.0
 */
public interface LxLogOverflowPolicyInt {

    /**
     * Stable identifier of this policy (diagnostics/audit).
     *
     * @return the policy id, never {@code null}
     */
    public String getPolicyId();

    /**
     * Attempts to accept {@code entry} into {@code queue} within a
     * bounded time, applying this policy's overflow behavior.
     *
     * @param <T> the queue entry type; must implement
     *        {@link LogQueueEntryInt} so the eviction scan can honor
     *        category protection and control markers
     * @param queue the bounded destination queue; never {@code null}
     * @param entry the entry to enqueue; never {@code null}
     * @param timeoutMillis maximum wait for queue space; {@code <= 0}
     *        means fail-fast (single non-blocking offer)
     * @return the {@link LogEnqueueOutcome}; never {@code null}
     */
    public <T extends LogQueueEntryInt> LogEnqueueOutcome tryEnqueue(
        BlockingQueue<T> queue,
        T entry,
        long timeoutMillis
    );

    /**
     * The overflow action this policy applies when the queue is full
     * for an entry of {@code category}.
     *
     * @param category the producing event's category (may be
     *        {@code null} = uncategorized)
     * @param queueSize current queue size (diagnostic)
     * @return the {@link LogOverflowAction}; never {@code null}
     */
    public LogOverflowAction onOverflow(
        LogEventCategory category,
        int queueSize
    );
}
