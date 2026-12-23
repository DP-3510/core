package io.github.dp3510.core.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening b-03 — teardown adapter for the terminal
// keep-alive. TerminalKeepAliveModule is a STATIC utility (private
// constructor, process-wide engagement latch), so it cannot itself be
// a registry module the teardown walk discovers; this thin seeded
// adapter gives the walk an LxTeardownInt surface whose stop()
// delegates to the shared TerminalKeepAliveModule.stopTeardown()
// seam (the same mechanism bootstrap rollback uses — ONE mechanism,
// two callers).
//
// The seam stops ONLY a keep-alive-engaged terminal session and only
// when no normal operator session owns the terminal
// (NORMAL_TERMINAL_SESSION_ESTABLISHED latch) — a real operator
// session is never killed by the keep-alive disengage. On a
// non-exiting shutdown this releases the non-daemon keep-alive
// terminal deterministically; the subsequent TerminalModule.stop()
// (+20) then sees an already-disabled terminal and no-ops.
//
// teardownOrder +15: runs BEFORE TerminalModule (+20) so the
// keep-alive disengage logic gets first say on a keep-alive session,
// and AFTER the progress controller (+10) whose sessions may still be
// rendering. When the keep-alive was never engaged (the common case)
// stop() is a success no-op via the seam's
// successWithoutOutput(data=false) contract.
public final class TerminalKeepAliveTeardownModule implements LxTeardownInt {

    // CONSTRUCTORS
    public TerminalKeepAliveTeardownModule(

    ) {

    }

    // LxTeardownInt
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public int teardownOrder() {
        return 15;
    }

    // delegates to the shared static seam; never throws — the seam
    // converts every outcome into a ProcessingResult and the walk's
    // per-candidate isolation covers a defensive escape anyway
    @Override
    public ProcessingResult<Boolean> stop() {
        try {
            return TerminalKeepAliveModule.stopTeardown();
        }
        catch (Exception e) {
            return ProcessingResult.error(ProcessingResult.LogStatus.EXCEPTION, "Exception while stopping the terminal keep-alive teardown adapter.", e);
        }
    }
}
