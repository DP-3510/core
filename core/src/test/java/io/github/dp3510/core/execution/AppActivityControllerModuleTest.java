package io.github.dp3510.core.execution;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.lifecycle.LxAppActivityInt;
import io.github.dp3510.core.interfaces.lifecycle.LxAppActivityListenerInt;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

public class AppActivityControllerModuleTest {

    private AppActivityControllerModule controller;

    @AfterEach
    public void cleanUp() {
        if (this.controller != null)
            this.controller.stop();

        ModuleManager.removeModule(LxAppActivityInt.class);

        MainModule mainModule = ModuleManager.getMainModule();
        if (mainModule != null)
            mainModule.IS_APP_ACTIVE = false;
    }

    private MainModule mainModule() {
        MainModule mainModule = ModuleManager.getMainModule();
        assertNotNull(mainModule);
        return mainModule;
    }

    private LxAppActivityListenerInt latchListener(
        CountDownLatch latch,
        AtomicInteger receivedActive,
        AtomicInteger receivedCalls
    ) {
        return new LxAppActivityListenerInt() {
            @Override
            public void onAppActivityChanged(
                boolean active,
                String reason
            ) {
                receivedActive.set(active ? 1 : 0);
                receivedCalls.incrementAndGet();
                latch.countDown();
            }
        };
    }

    @Test
    public void testIsAppActiveDelegatesToMainModuleFlag() {
        this.controller = new AppActivityControllerModule();
        MainModule mainModule = mainModule();

        mainModule.IS_APP_ACTIVE = true;
        assertTrue(this.controller.isAppActive());

        mainModule.IS_APP_ACTIVE = false;
        assertFalse(this.controller.isAppActive());
    }

    @Test
    public void testSubscribeReturnsUniqueIdsAndUnsubscribeRemoves() {
        this.controller = new AppActivityControllerModule();

        ProcessingResult<String> firstResult = this.controller.subscribe(new LxAppActivityListenerInt() {
            @Override
            public void onAppActivityChanged(boolean active, String reason) {
            }
        });
        ProcessingResult<String> secondResult = this.controller.subscribe(new LxAppActivityListenerInt() {
            @Override
            public void onAppActivityChanged(boolean active, String reason) {
            }
        });

        assertTrue(firstResult.getSuccess());
        assertTrue(secondResult.getSuccess());
        assertNotNull(firstResult.getData());
        assertNotNull(secondResult.getData());
        assertNotEquals(firstResult.getData(), secondResult.getData());

        assertTrue(this.controller.unsubscribe(firstResult.getData()).getSuccess());

        // an unknown subscription is a refused operation: error(WARNING)
        // with a false payload, not a degraded success (D16 convention)
        ProcessingResult<Boolean> repeatUnsubscribeResult = this.controller.unsubscribe(firstResult.getData());
        assertFalse(repeatUnsubscribeResult.getSuccess());
        assertFalse(repeatUnsubscribeResult.getData());
        assertEquals(LogStatus.WARNING, repeatUnsubscribeResult.getLogStatus());

        ProcessingResult<Boolean> unknownUnsubscribeResult = this.controller.unsubscribe("unknown-subscription");
        assertFalse(unknownUnsubscribeResult.getSuccess());
        assertFalse(unknownUnsubscribeResult.getData());
        assertEquals(LogStatus.WARNING, unknownUnsubscribeResult.getLogStatus());
        assertFalse(this.controller.unsubscribe(null).getSuccess());
        assertFalse(this.controller.subscribe(null).getSuccess());
    }

    @Test
    public void testRequestDeactivationFlipsFlagAndNotifiesSynchronously() {
        this.controller = new AppActivityControllerModule();
        CountDownLatch latch = new CountDownLatch(1);
        AtomicInteger receivedActive = new AtomicInteger(-1);
        AtomicInteger receivedCalls = new AtomicInteger(0);

        assertTrue(this.controller.subscribe(latchListener(latch, receivedActive, receivedCalls)).getSuccess());

        mainModule().IS_APP_ACTIVE = true;

        ProcessingResult<Boolean> result = this.controller.requestDeactivation("test-reason");

        assertTrue(result.getSuccess());
        assertFalse(mainModule().IS_APP_ACTIVE);
        assertTrue(latch.getCount() == 0, "listener was not notified synchronously");
        assertEquals(0, receivedActive.get());
        assertEquals(1, receivedCalls.get());
    }

    @Test
    public void testRequestActivationNotifiesListeners() {
        this.controller = new AppActivityControllerModule();
        CountDownLatch latch = new CountDownLatch(1);
        AtomicInteger receivedActive = new AtomicInteger(-1);
        AtomicInteger receivedCalls = new AtomicInteger(0);

        assertTrue(this.controller.subscribe(latchListener(latch, receivedActive, receivedCalls)).getSuccess());

        mainModule().IS_APP_ACTIVE = false;

        ProcessingResult<Boolean> result = this.controller.requestActivation();

        assertTrue(result.getSuccess());
        assertTrue(mainModule().IS_APP_ACTIVE);
        assertTrue(latch.getCount() == 0);
        assertEquals(1, receivedActive.get());
        assertEquals(1, receivedCalls.get());
    }

    @Test
    public void testNoStateChangeDoesNotNotify() {
        this.controller = new AppActivityControllerModule();
        AtomicInteger receivedCalls = new AtomicInteger(0);

        assertTrue(this.controller.subscribe(new LxAppActivityListenerInt() {
            @Override
            public void onAppActivityChanged(boolean active, String reason) {
                receivedCalls.incrementAndGet();
            }
        }).getSuccess());

        mainModule().IS_APP_ACTIVE = false;

        assertTrue(this.controller.requestDeactivation("already-inactive").getSuccess());
        assertEquals(0, receivedCalls.get());

        assertTrue(this.controller.requestActivation().getSuccess());
        assertEquals(1, receivedCalls.get());

        assertTrue(this.controller.requestActivation().getSuccess());
        assertEquals(1, receivedCalls.get());
    }

    @Test
    public void testThrowingListenerDoesNotAffectOthersOrFlag() {
        this.controller = new AppActivityControllerModule();
        CountDownLatch latch = new CountDownLatch(1);
        AtomicInteger receivedCalls = new AtomicInteger(0);

        assertTrue(this.controller.subscribe(new LxAppActivityListenerInt() {
            @Override
            public void onAppActivityChanged(boolean active, String reason) {
                throw new RuntimeException("listener failure");
            }
        }).getSuccess());

        assertTrue(this.controller.subscribe(latchListener(latch, new AtomicInteger(-1), receivedCalls)).getSuccess());

        mainModule().IS_APP_ACTIVE = true;

        ProcessingResult<Boolean> result = this.controller.requestDeactivation("fan-out");

        assertTrue(result.getSuccess());
        assertFalse(mainModule().IS_APP_ACTIVE);
        assertTrue(latch.getCount() == 0, "the healthy listener was not notified");
        assertEquals(1, receivedCalls.get());
    }

    @Test
    public void testUnsubscribedListenerIsNotNotified() {
        this.controller = new AppActivityControllerModule();
        AtomicInteger receivedCalls = new AtomicInteger(0);

        ProcessingResult<String> subscriptionResult = this.controller.subscribe(new LxAppActivityListenerInt() {
            @Override
            public void onAppActivityChanged(boolean active, String reason) {
                receivedCalls.incrementAndGet();
            }
        });

        assertTrue(subscriptionResult.getSuccess());
        assertTrue(this.controller.unsubscribe(subscriptionResult.getData()).getSuccess());

        mainModule().IS_APP_ACTIVE = true;
        assertTrue(this.controller.requestDeactivation("after-unsubscribe").getSuccess());

        assertEquals(0, receivedCalls.get());
    }

    @Test
    public void testWatchdogDetectsDirectFlagWrite() throws Exception {
        this.controller = new AppActivityControllerModule(20);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicInteger receivedActive = new AtomicInteger(-1);
        AtomicInteger receivedCalls = new AtomicInteger(0);

        mainModule().IS_APP_ACTIVE = false;
        assertTrue(this.controller.start().getSuccess());
        assertTrue(this.controller.isWatchdogRunning());

        assertTrue(this.controller.subscribe(latchListener(latch, receivedActive, receivedCalls)).getSuccess());

        // direct flag write — no request* call; the watchdog must propagate it
        mainModule().IS_APP_ACTIVE = true;

        assertTrue(latch.await(2, TimeUnit.SECONDS), "watchdog did not propagate the direct flag write");
        assertEquals(1, receivedActive.get());
    }

    @Test
    public void testWatchdogThreadIsDaemonAndNamed() {
        this.controller = new AppActivityControllerModule(50);

        assertTrue(this.controller.start().getSuccess());

        boolean found = false;
        Set<Thread> threads = Thread.getAllStackTraces().keySet();
        for (Thread thread : threads) {
            if (AppActivityControllerModule.WATCHDOG_THREAD_NAME.equals(thread.getName())) {
                found = true;
                assertTrue(thread.isDaemon(), "watchdog thread must be a daemon");
            }
        }

        assertTrue(found, "watchdog thread was not found");

        assertTrue(this.controller.stop().getSuccess());
        assertFalse(this.controller.isWatchdogRunning());
        // lifecycle-hardening b-03: re-entrant stop() is a clean
        // success no-op under the LxTeardownInt contract — the walk
        // may invoke stop() after an explicit step already ran it
        assertTrue(this.controller.stop().getSuccess());
    }

    @Test
    public void testCommandAndWatchdogDoNotDoubleNotify() throws Exception {
        this.controller = new AppActivityControllerModule(20);
        AtomicInteger receivedCalls = new AtomicInteger(0);

        mainModule().IS_APP_ACTIVE = false;
        assertTrue(this.controller.start().getSuccess());
        assertTrue(this.controller.subscribe(new LxAppActivityListenerInt() {
            @Override
            public void onAppActivityChanged(boolean active, String reason) {
                receivedCalls.incrementAndGet();
            }
        }).getSuccess());

        // command path notifies synchronously; the watchdog must not repeat it
        mainModule().IS_APP_ACTIVE = false;
        assertTrue(this.controller.requestActivation().getSuccess());
        assertEquals(1, receivedCalls.get());

        Thread.sleep(3 * this.controller.getWatchIntervalMillis());
        assertEquals(1, receivedCalls.get(), "watchdog re-notified an already-notified state");

        // a real direct write still propagates exactly once
        mainModule().IS_APP_ACTIVE = false;
        Thread.sleep(3 * this.controller.getWatchIntervalMillis());
        assertEquals(2, receivedCalls.get());

        Thread.sleep(3 * this.controller.getWatchIntervalMillis());
        assertEquals(2, receivedCalls.get());
    }

    @Test
    public void testModuleManagerFacadeRegistersAndStartsController() {
        LxAppActivityInt appActivity = ModuleManager.getAppActivity();

        assertNotNull(appActivity);
        assertTrue(appActivity instanceof AppActivityControllerModule);

        AppActivityControllerModule controllerModule = (AppActivityControllerModule) appActivity;
        assertTrue(controllerModule.isWatchdogRunning());

        // idempotent: a second init keeps the same instance
        ModuleManager.initAppActivity();
        assertSame(appActivity, ModuleManager.getAppActivity());

        controllerModule.stop();
        ModuleManager.removeModule(LxAppActivityInt.class);
    }
}
