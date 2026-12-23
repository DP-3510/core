package io.github.dp3510.core.tools.debugging;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;

// lifecycle-hardening b-03 — LogOutputTeardownModule coverage: the
// seeded adapter is the walk-visible surface for the LogOutputModule
// singleton's async channels; stop() delegates to the idempotent
// shutdownAsyncChannels() and is safe to invoke repeatedly (the
// singleton may already be stopped by an earlier walk or explicit
// step).
public class LogOutputTeardownModuleTest {

    @Test
    public void testStopDelegatesAndIsIdempotent() {
        LogOutputTeardownModule adapter = new LogOutputTeardownModule();

        assertTrue(adapter.stop().getSuccess());
        assertTrue(adapter.stop().getSuccess());
        assertTrue(adapter.stop().getSuccess());
    }

    @Test
    public void testTeardownContractSurface() {
        LogOutputTeardownModule adapter = new LogOutputTeardownModule();

        assertTrue(adapter instanceof LxTeardownInt);
        assertEquals(TeardownOwnership.CORE_INFRA, adapter.teardownOwnership());
        // +40: LAST candidate — the log pipeline outlives every
        // producer; post-stop console dispatch falls back to the
        // synchronous sink so remaining shutdown diagnostics still
        // reach the operator
        assertEquals(40, adapter.teardownOrder());
    }
}
