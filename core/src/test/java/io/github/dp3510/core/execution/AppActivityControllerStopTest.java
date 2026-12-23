package io.github.dp3510.core.execution;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.lifecycle.LxAppActivityListenerInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening b-03 — AppActivityControllerModule.stop()
// coverage: bounded watchdog join, listener-map release, re-entrant
// idempotence (the b-03 contract fix — second stop is a success
// no-op, never the old WARNING-error), never-started no-op, and the
// teardown contract surface.
public class AppActivityControllerStopTest {

    @Test
    public void testStopNeverStartedIsSuccessNoOp() {
        AppActivityControllerModule controller = new AppActivityControllerModule(50L);

        assertTrue(controller.stop().getSuccess());
        assertTrue(controller.stop().getSuccess());
    }

    @Test
    public void testStopAfterStartJoinsWatchdogAndIsIdempotent() throws Exception {
        AppActivityControllerModule controller = new AppActivityControllerModule(50L);
        assertTrue(controller.start().getSuccess());
        assertTrue(controller.isWatchdogRunning());

        assertTrue(controller.stop().getSuccess());
        assertFalse(controller.isWatchdogRunning());

        // second call: clean success no-op — NOT the pre-b-03
        // WARNING-error "not running" path
        ProcessingResult<Boolean> second = controller.stop();
        assertTrue(second.getSuccess(), "Re-entrant stop() must succeed, got [" + second.getLogStatus() + "].");
    }

    @Test
    public void testStopClearsListenerRegistrations() {
        AppActivityControllerModule controller = new AppActivityControllerModule(50L);

        LxAppActivityListenerInt listener = new LxAppActivityListenerInt() {
            @Override
            public void onAppActivityChanged(boolean active, String reason) { }
        };

        ProcessingResult<String> subscribeResult = controller.subscribe(listener);
        assertTrue(subscribeResult.getSuccess());
        String subscriptionId = subscribeResult.getData();
        assertTrue(controller.unsubscribe(subscriptionId).getSuccess());

        // re-subscribe then stop: the listener map is released
        // deterministically on every stop() call
        ProcessingResult<String> secondSubscribe = controller.subscribe(listener);
        assertTrue(secondSubscribe.getSuccess());
        String liveSubscriptionId = secondSubscribe.getData();
        assertTrue(controller.stop().getSuccess());

        // a post-stop unsubscribe of the still-registered id reports
        // the unknown-id WARNING path — proof stop() cleared the map
        ProcessingResult<Boolean> lateUnsubscribe = controller.unsubscribe(liveSubscriptionId);
        assertFalse(lateUnsubscribe.getSuccess());
    }

    @Test
    public void testTeardownContractSurface() {
        AppActivityControllerModule controller = new AppActivityControllerModule();

        assertTrue(controller instanceof LxTeardownInt);
        assertEquals(TeardownOwnership.CORE_INFRA, ((LxTeardownInt) controller).teardownOwnership());
        // +5: after ExecutionManagerModule (-1, whose unsubscribe must
        // land on the live subscription map) and before the progress/
        // terminal surfaces
        assertEquals(5, ((LxTeardownInt) controller).teardownOrder());
    }
}
