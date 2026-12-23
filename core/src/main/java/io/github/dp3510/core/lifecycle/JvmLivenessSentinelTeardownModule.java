package io.github.dp3510.core.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening b-03 — teardown adapter for the JVM liveness
// sentinel. JvmLivenessSentinelModule is a STATIC utility (private
// constructor, process-wide thread), so it cannot itself be a
// registry module the teardown walk discovers; this thin seeded
// adapter gives the walk an LxTeardownInt surface whose stop()
// delegates to the shared JvmLivenessSentinelModule.stopTeardown()
// seam (the same mechanism bootstrap rollback uses — ONE mechanism,
// two callers).
//
// The sentinel is a NON-daemon park thread that pins the JVM for the
// app lifetime; its loop self-exits on SHUTTING_DOWN/TERMINATED but
// only after the current poll sleep (up to the configured interval),
// so on a NON-exiting shutdown the walk's bounded interrupt+join
// releases the pin deterministically instead of leaving it alive for
// the remainder of the poll interval.
//
// teardownOrder +25: runs AFTER the terminal surface (+20) — the
// sentinel's only shutdown relevance is JVM liveness, unrelated to
// terminal state — and BEFORE the metrics registry (+30, last data
// producer) and the log pipeline adapter (+40, last overall). When
// the sentinel was never
// engaged (the common case) stop() is a success no-op via the seam's
// successWithoutOutput(data=false) contract.
public final class JvmLivenessSentinelTeardownModule implements LxTeardownInt {

    // CONSTRUCTORS
    public JvmLivenessSentinelTeardownModule(

    ) {

    }

    // LxTeardownInt
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public int teardownOrder() {
        return 25;
    }

    // delegates to the shared static seam; never throws — the seam
    // converts every outcome into a ProcessingResult and the walk's
    // per-candidate isolation covers a defensive escape anyway
    @Override
    public ProcessingResult<Boolean> stop() {
        try {
            return JvmLivenessSentinelModule.stopTeardown();
        }
        catch (Exception e) {
            return ProcessingResult.error(ProcessingResult.LogStatus.EXCEPTION, "Exception while stopping the JVM liveness sentinel teardown adapter.", e);
        }
    }
}
