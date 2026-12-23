package io.github.dp3510.core.tools.debugging;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening b-03 — teardown adapter for the LogOutputModule
// singleton's async logging channels. LogOutputModule is a static
// singleton (getInstance(), never registry-registered), so the
// TeardownWalkModule cannot discover it; the bounded async console
// sink (BoundedConsoleLogSinkModule) and the per-route async dispatcher
// (AsyncLogRouteDispatcher inside LogEventRouterModule) own daemon
// writer threads that would otherwise survive a non-exiting shutdown.
// Their own LxTeardownInt stop()s are unreachable without a registry
// surface — this thin seeded adapter gives the walk one and delegates
// to LogOutputModule.shutdownAsyncChannels(), which stops console
// first, then route dispatch, each under its own bounded join.
//
// teardownOrder +40: LAST among core candidates — logging must
// outlive every producer so the walk's own audit events and the
// explicit shutdown steps that follow it (performance monitor, perf
// module, file-logging controller, shutdown handler) still reach the
// console. Post-stop dispatchLocked falls back to the synchronous
// console write so those diagnostics are never silently dropped.
// The synchronous ConsoleLogSinkModule and the transient
// stream-failure reporter own no persistent resource and need no
// stop; the file sink is released by FileLoggingControllerModule's
// explicit shutdown step, not by this adapter.
public final class LogOutputTeardownModule implements LxTeardownInt {

    // CONSTRUCTORS
    public LogOutputTeardownModule(

    ) {

    }

    // LxTeardownInt
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public int teardownOrder() {
        return 40;
    }

    // delegates to the singleton's idempotent shutdown; never throws —
    // the walk's per-candidate isolation covers a defensive escape
    @Override
    public ProcessingResult<Boolean> stop() {
        try {
            return LogOutputModule.getInstance().shutdownAsyncChannels();
        }
        catch (Exception e) {
            return ProcessingResult.error(ProcessingResult.LogStatus.EXCEPTION, "Exception while stopping the log output async channels.", e);
        }
    }
}
