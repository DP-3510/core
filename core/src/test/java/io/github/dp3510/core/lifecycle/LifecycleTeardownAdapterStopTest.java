package io.github.dp3510.core.lifecycle;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening b-03 — teardown adapter coverage for the STATIC
// sentinel/keep-alive seams: the adapters are thin LxTeardownInt
// wrappers the registry walk can discover; stop() delegates to the
// shared stopTeardown() mechanism and is a success no-op when the
// seam was never engaged (the common case in hermetic tests).
public class LifecycleTeardownAdapterStopTest {

    @Test
    public void testJvmLivenessSentinelAdapterStopNeverEngaged() {
        JvmLivenessSentinelTeardownModule adapter = new JvmLivenessSentinelTeardownModule();

        // never engaged — the seam's successWithoutOutput(data=false)
        // contract: success result carrying false, never an error
        ProcessingResult<Boolean> first = adapter.stop();
        assertTrue(first.getSuccess());

        // idempotent: a second call through the walk-safe surface is
        // still a clean success
        assertTrue(adapter.stop().getSuccess());
    }

    @Test
    public void testTerminalKeepAliveAdapterStopNeverEngaged() {
        TerminalKeepAliveTeardownModule adapter = new TerminalKeepAliveTeardownModule();

        ProcessingResult<Boolean> first = adapter.stop();
        assertTrue(first.getSuccess());
        assertTrue(adapter.stop().getSuccess());
    }

    @Test
    public void testAdapterContractSurfaces() {
        JvmLivenessSentinelTeardownModule sentinel = new JvmLivenessSentinelTeardownModule();
        TerminalKeepAliveTeardownModule keepAlive = new TerminalKeepAliveTeardownModule();

        assertTrue(sentinel instanceof LxTeardownInt);
        assertEquals(TeardownOwnership.CORE_INFRA, sentinel.teardownOwnership());
        // +25: after the terminal surface (+20), before metrics (+30)
        // and the log pipeline (+40)
        assertEquals(25, sentinel.teardownOrder());

        assertTrue(keepAlive instanceof LxTeardownInt);
        assertEquals(TeardownOwnership.CORE_INFRA, keepAlive.teardownOwnership());
        // +15: between the progress controller (+10) and the terminal
        // surface (+20)
        assertEquals(15, keepAlive.teardownOrder());
    }
}
