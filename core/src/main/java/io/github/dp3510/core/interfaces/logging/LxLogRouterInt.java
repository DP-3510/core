package io.github.dp3510.core.interfaces.logging;
// java
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Log event routing contract: the ROUTING stage of the universal
 * logging pipeline — the terminal stage. The router owns everything
 * the flattened-string design used to do inside
 * {@code LogOutputModule.print}: formatting the structured
 * {@link LogEvent} into output lines (timestamps, colors,
 * {@code Output.format} data expansion) and dispatching them to the
 * resolved route targets.
 *
 * <p>Routes are named {@code routeKey} → {@link LxLogSinkInt} bindings
 * (console, file, task log, custom destinations). The routing table
 * itself MAY be backed by the universal registry
 * ({@code interfaces.registry}) once populated — the contract only
 * fixes the bind/unbind/dispatch shape, not the storage. An event
 * with no explicit route hint is dispatched to the router's default
 * route set; route selection policy is an implementation concern.
 *
 * <p>Stream selection ({@code System.out} vs {@code System.err}) is
 * derived by the router from {@link LogEvent#getLogStatus()} —
 * ERROR/EXCEPTION/SECURITY route to the error stream — mirroring the
 * current {@code LogOutputModule} behavior. Serialization of sink
 * writes (the {@code OUTPUT_LOCK} discipline) is likewise an
 * implementation concern of the router.
 *
 * <p>Routing must never fail the producing operation: sink failures
 * are reported through the stream-failure reporter path
 * ({@code LxLoggerInt#printStreamFailure}), not thrown back through
 * the returned {@link ProcessingResult}.
 *
 * @since 2.0.0-beta
 */
public interface LxLogRouterInt {

    /**
     * Binds a sink to a route key, replacing any previous binding.
     *
     * @param routeKey the route identifier (kebab-case by convention,
     *        for example {@code "console"} or {@code "file"})
     * @param sink the sink receiving formatted lines of this route
     * @return success when the binding was stored; an error
     *         {@link ProcessingResult} on invalid arguments or when
     *         the routing table rejects the write
     */
    public ProcessingResult<Boolean> registerRoute(
        String routeKey,
        LxLogSinkInt sink
    );

    /**
     * Removes the binding of a route key.
     *
     * @param routeKey the route identifier to unbind
     * @return success when the binding was removed (or none existed);
     *         an error {@link ProcessingResult} on invalid arguments
     *         or when the routing table rejects the write
     */
    public ProcessingResult<Boolean> unregisterRoute(
        String routeKey
    );

    /**
     * Routes one processed log event: formats it and writes the
     * resulting lines to the resolved route targets under the
     * router's serialization discipline.
     *
     * <p>Note: {@link LogEvent} carries no route hint — per-event route
     * targeting (for example task-log sessions) is router-internal
     * policy (such as a thread-local task context); if a future step
     * needs event-driven route selection, extend this contract rather
     * than overloading {@code routeKey} semantics.
     *
     * @param event the event produced by the processing stage;
     *        never {@code null}
     * @return success when the event was dispatched (or deliberately
     *         dropped by routing policy); an error
     *         {@link ProcessingResult} when routing itself failed —
     *         sink-level write failures still go through the
     *         stream-failure reporter instead
     */
    public ProcessingResult<Boolean> route(
        LogEvent<?> event
    );
}
