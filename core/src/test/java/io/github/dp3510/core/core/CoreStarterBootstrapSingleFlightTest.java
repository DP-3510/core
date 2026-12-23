package io.github.dp3510.core.core;
// java
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// lifecycle-hardening a-03 review F-4 — single-flight integration
// coverage: a second CoreStarterModule.processing() while the first is
// genuinely in-flight must be rejected with a WARNING result and must
// NOT mark the lifecycle FAILED (the in-flight bootstrap owns the
// lifecycle trajectory). The first bootstrap is parked mid-flight by a
// latch injected into the environment read of
// NETWORK_MODULE_TLS_VERSION — the same deep additional-modules step
// mat-07 uses — so the rejection is exercised against a REAL claimed
// transaction, not a simulated flag
@Tag("integration")
public class CoreStarterBootstrapSingleFlightTest {

    @BeforeEach
    public void resetRegistryBefore() {
        ModuleManager.resetForTests();
        BootstrapTransactionModule.resetForTests();
    }

    @AfterEach
    public void resetRegistryAfter() {
        ModuleManager.resetForTests();
        BootstrapTransactionModule.resetForTests();
    }

    @Test
    public void testConcurrentProcessingIsRejectedWithoutMarkingFailed() throws Exception {
        Map<String, String> values = baseValues();
        values.put("NETWORK_MODULE_TLS_VERSION", "TLSv1.3");

        CountDownLatch blockedReadEntered = new CountDownLatch(1);
        CountDownLatch releaseBlockedRead = new CountDownLatch(1);
        LxEnvironmentInt blockingEnvironment = blockingEnvironment(EnvironmentModule.of(values), "NETWORK_MODULE_TLS_VERSION", blockedReadEntered, releaseBlockedRead);

        AtomicReference<ProcessingResult<Boolean>> firstResult = new AtomicReference<>();
        Thread bootstrapThread = new Thread(() ->
            firstResult.set(new CoreStarterModule("a03-single-flight-test", blockingEnvironment).processingWithResult()),
            "a03-bootstrap-under-test");
        bootstrapThread.setDaemon(true);
        bootstrapThread.start();

        try {
            // wait until the first bootstrap is genuinely parked inside a
            // step — the transaction claim is held for the whole window
            assertTrue(blockedReadEntered.await(30, TimeUnit.SECONDS),
                "the first bootstrap never reached the blocked environment read");

            // the concurrent processing() call must lose the single-flight
            // claim: WARNING rejection, honest failure result, and —
            // critically — NO FAILED mark on the lifecycle the winner owns
            ProcessingResult<Boolean> secondResult = new CoreStarterModule(
                "a03-single-flight-test-second",
                EnvironmentModule.of(values)
            ).processingWithResult();

            assertNotNull(secondResult);
            assertFalse(secondResult.getSuccess(), "the concurrent bootstrap must not report success");
            assertEquals(LogStatus.WARNING, secondResult.getLogStatus(), "the rejection must be a WARNING, got [" + secondResult.getLogStatus() + "]");
            assertNotNull(secondResult.getMessage());
            assertTrue(secondResult.getMessage().contains("already in progress"),
                "the rejection must name the single-flight contention, got [" + secondResult.getMessage() + "]");

            CoreLifecycleStatus lifecycleDuringFlight = ModuleManager.getCoreLifecycleStatus();
            assertNotNull(lifecycleDuringFlight, "the in-flight bootstrap must own a lifecycle state");
            assertNotEquals(CoreLifecycleState.FAILED, lifecycleDuringFlight.getState(),
                "the rejected concurrent bootstrap must NOT mark the lifecycle FAILED");
            assertNotEquals(CoreLifecycleState.SHUTTING_DOWN, lifecycleDuringFlight.getState());
            assertNotEquals(CoreLifecycleState.TERMINATED, lifecycleDuringFlight.getState());
        }
        finally {
            // always release the parked read so the winner can finish —
            // a failed assertion must not wedge the bootstrap thread
            releaseBlockedRead.countDown();
        }

        bootstrapThread.join(60000);
        assertFalse(bootstrapThread.isAlive(), "the first bootstrap did not finish after the blocked read was released");

        ProcessingResult<Boolean> firstOutcome = firstResult.get();
        assertNotNull(firstOutcome);
        assertTrue(firstOutcome.getSuccess(), "the in-flight bootstrap must complete successfully once released, got [" + firstOutcome.getMessage() + "]");
        assertEquals(CoreLifecycleState.STARTED, ModuleManager.getCoreLifecycleStatus().getState());
    }

    // HELPERS
    private static Map<String, String> baseValues() {
        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", "true");
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "a03-single-flight-test");
        values.put("NETWORK_MODULE_SSL_ENABLED", "false");
        values.put("VAULT_MODULE_USE", "false");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");
        return values;
    }

    // a delegating LxEnvironmentInt that parks the FIRST read of the
    // blocked key until the release latch fires — every accessor
    // (get/isSet/parseX) is intercepted by key name so the stall lands
    // regardless of which parse path the module builder uses
    private static LxEnvironmentInt blockingEnvironment(
        LxEnvironmentInt delegate,
        String blockedKey,
        CountDownLatch entered,
        CountDownLatch release
    ) {
        return (LxEnvironmentInt) Proxy.newProxyInstance(
            LxEnvironmentInt.class.getClassLoader(),
            new Class<?>[] { LxEnvironmentInt.class },
            (proxy, method, args) -> {
                if (args != null && args.length > 0 && blockedKey.equals(args[0])) {
                    entered.countDown();

                    try {
                        release.await(30, TimeUnit.SECONDS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }

                try {
                    return method.invoke(delegate, args);
                }
                catch (InvocationTargetException e) {
                    throw e.getCause();
                }
            }
        );
    }

}
