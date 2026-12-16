package io.github.dp3510.core.interfaces.terminal;
// java
// mvn
// own

/**
 * Terminal lease owner contract: a liveness probe implemented by footer/
 * metrics owners (e.g. {@code InteractiveTerminalProgressRendererModule},
 * {@code PerformanceMonitorModule}) so the console controller can detect
 * and clear STALE footer/metrics leases — an owner that stops being alive
 * while still holding the lease is evicted.
 *
 * @since 2.0.0-beta
 */
public interface LxTerminalLeaseOwnerInt {

    /**
     * @return {@code true} while the lease owner is alive and holds the
     *         terminal
     */
    public boolean isLeaseOwnerAlive();
}
