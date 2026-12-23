package io.github.dp3510.core.interfaces.logging;
// java
import io.github.dp3510.core.tools.debugging.LogEventCategory;

/**
 * Minimal contract of one entry queued inside an async log sink or
 * route dispatcher (lifecycle-hardening c-04): exposes exactly what the
 * {@link LxLogOverflowPolicyInt} eviction scan needs — the producing
 * {@link LogEventCategory} and whether the entry is a control marker
 * (close/shutdown sentinel) that must never be evicted to make room.
 *
 * <p>Implementations live next to their queues
 * ({@code AsyncFileLogSinkModule.PendingLogEntry},
 * {@code AsyncLogRouteDispatcher.RouteLogEntry}); the contract keeps
 * queue internals out of the public policy surface.
 *
 * @since 2.0.0
 */
public interface LogQueueEntryInt {

    /**
     * The category of the producing event; {@code null} for
     * uncategorized/flattened lines (treated as routine by policies).
     *
     * @return the {@link LogEventCategory} or {@code null}
     */
    public LogEventCategory getCategory();

    /**
     * Whether this entry is a queue control marker (for example the
     * close sentinel). Control entries are never eviction candidates —
     * evicting one would strand the draining writer.
     *
     * @return {@code true} when the entry must be preserved
     */
    public default boolean isControlEntry() {
        return false;
    }
}
