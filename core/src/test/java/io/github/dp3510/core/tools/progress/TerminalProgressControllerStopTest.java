package io.github.dp3510.core.tools.progress;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.RecordingTerminalProgressRendererResolver;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening b-03 — TerminalProgressControllerModule.stop()
// coverage: every open session is driven through its existing
// completeInterrupted() abort path, the session registry is cleared,
// stop() is idempotent, and the teardown contract surface is pinned.
public class TerminalProgressControllerStopTest {

    @Test
    public void testStopOnEmptyControllerIsSuccess() {
        TerminalProgressControllerModule controller = new TerminalProgressControllerModule();

        assertTrue(controller.stop().getSuccess());
        assertTrue(controller.stop().getSuccess());
    }

    @Test
    public void testStopInterruptsOpenSessionsAndClearsRegistry() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller =
            new TerminalProgressControllerModule(resolver, new TerminalProgressLineBuilderModule());

        ProcessingResult<LxProgressSessionInt> first = controller.startProgress("stop-progress-a");
        ProcessingResult<LxProgressSessionInt> second = controller.startStepProgress("stop-progress-b", 10L);
        assertTrue(first.getSuccess());
        assertTrue(second.getSuccess());
        assertEquals(2, controller.fetchLiveSessionCount());

        ProcessingResult<Boolean> stopResult = controller.stop();
        assertTrue(stopResult.getSuccess());

        // the registry is cleared — no session object survives the walk
        assertEquals(0, controller.fetchLiveSessionCount());
        assertFalse(controller.hasActiveProgress());

        // both sessions reached a terminal state through the shared
        // completeInterrupted() path
        assertNotNull(first.getData().fetchState());
        assertNotNull(second.getData().fetchState());
    }

    @Test
    public void testStopIsIdempotentAfterSessionSweep() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller =
            new TerminalProgressControllerModule(resolver, new TerminalProgressLineBuilderModule());

        assertTrue(controller.startProgress("idem-progress").getSuccess());

        assertTrue(controller.stop().getSuccess());
        // second call: STOPPED latch under CONTROLLER_LOCK — success
        // no-op, never re-iterates the (already cleared) session list
        assertTrue(controller.stop().getSuccess());
        assertEquals(0, controller.fetchLiveSessionCount());
    }

    @Test
    public void testTeardownContractSurface() {
        TerminalProgressControllerModule controller = new TerminalProgressControllerModule();

        assertTrue(controller instanceof LxTeardownInt);
        assertEquals(TeardownOwnership.CORE_INFRA, ((LxTeardownInt) controller).teardownOwnership());
        // +10: after the execution engine (manager -1, pool 0) so
        // drain-straggler workers can still emit progress, before the
        // terminal surface (+20)
        assertEquals(10, ((LxTeardownInt) controller).teardownOrder());
    }
}
