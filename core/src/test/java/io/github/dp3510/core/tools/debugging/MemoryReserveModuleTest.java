package io.github.dp3510.core.tools.debugging;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// lifecycle-hardening c-02 — emergency memory reserve contract:
// initialize() commits the configured byte[] once at bootstrap
// (idempotent, never fatal — oversized/unallocatable configs degrade to
// no-reserve), releaseForEmergency() is allocation-free and idempotent
// under concurrency (exactly one effective release), the first
// reportOutOfMemory releases the reserve BEFORE the reporter runs,
// size 0 disables cleanly, and the "already initialized" latch keeps a
// repeated bootstrap from reallocating
public class MemoryReserveModuleTest {

    // SUPPORT
    private RuntimeResilienceConfigurationsModule originalConfigurations;
    private RuntimeDegradedModeModule.EmergencyReporterInt originalReporter;

    @BeforeEach
    public void backupRuntimeState() {
        this.originalConfigurations = ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);
        this.originalReporter = RuntimeDegradedModeModule.emergencyReporter;
        MemoryReserveModule.resetForTests();
        ModuleManager.resetOutOfMemoryDetectedForTests();
    }

    @AfterEach
    public void restoreRuntimeState() {
        MemoryReserveModule.resetForTests();
        ModuleManager.resetOutOfMemoryDetectedForTests();
        RuntimeDegradedModeModule.emergencyReporter = this.originalReporter;

        if (this.originalConfigurations != null)
            ModuleManager.getModuleRegistry().storeModule(RuntimeResilienceConfigurationsModule.class, this.originalConfigurations);
        else
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
    }

    // TESTS
    @Test
    public void testInitializeAllocatesConfiguredReserveAndRegistersMarker() {
        // absent-module defaults resolve 4194304 (4 MiB)
        ProcessingResult<Boolean> result = MemoryReserveModule.initialize();

        assertNotNull(result);
        assertTrue(result.getSuccess(), "initialize must never fail the bootstrap: " + result.getMessage());
        assertTrue(MemoryReserveModule.isReserveHeld(), "the reserve must be held after initialize");
        assertEquals(4194304L, MemoryReserveModule.getReserveBytes());
        assertEquals(4194304L, MemoryReserveModule.getConfiguredReserveBytes());
        assertFalse(MemoryReserveModule.isReserveReleased());
        assertTrue(ModuleManager.existAdditionalModules(MemoryReserveModule.MODULE_KEY),
            "the observability marker must be registered under [" + MemoryReserveModule.MODULE_KEY + "]");
    }

    @Test
    public void testInitializeIsIdempotentAcrossRepeatedBootstrap() {
        assertTrue(MemoryReserveModule.initialize().getSuccess());
        assertTrue(MemoryReserveModule.isReserveHeld());

        byte[] firstReserve = MemoryReserveModule.reserveArrayForTests();
        assertNotNull(firstReserve);

        // a repeated bootstrap in the same JVM must NOT reallocate —
        // the committed reserve is a bootstrap-time commitment
        ProcessingResult<Boolean> second = MemoryReserveModule.initialize();

        assertTrue(second.getSuccess());
        assertSame(firstReserve, MemoryReserveModule.reserveArrayForTests(),
            "a second initialize must keep the already-committed reserve");
        assertEquals(0L, MemoryReserveModule.fetchSuccessfulReleaseCount(), "idempotent initialize must not release the reserve");
    }

    @Test
    public void testZeroConfiguredSizeDisablesReserveCleanly() {
        storeConfigurationsWithReserve(0L);

        ProcessingResult<Boolean> result = MemoryReserveModule.initialize();

        assertTrue(result.getSuccess());
        assertFalse(MemoryReserveModule.isReserveHeld(), "size 0 must leave the reserve unheld");
        assertEquals(0L, MemoryReserveModule.getReserveBytes());
        assertEquals(0L, MemoryReserveModule.getConfiguredReserveBytes());
        assertFalse(MemoryReserveModule.isReserveAllocationFailed());
        // the marker still registers so stats shows initialize ran
        assertTrue(ModuleManager.existAdditionalModules(MemoryReserveModule.MODULE_KEY));
    }

    @Test
    public void testOversizedConfigurationCannotAllocateAndBootstrapContinues() {
        // Integer.MAX_VALUE bytes can never fit a byte[] — the
        // deterministic "allocation impossible" path: ERROR logged,
        // success result returned, runtime continues WITHOUT a reserve
        storeConfigurationsWithReserve((long) Integer.MAX_VALUE);

        ProcessingResult<Boolean> result = MemoryReserveModule.initialize();

        assertTrue(result.getSuccess(), "an unallocatable reserve must never fail bootstrap: " + result.getMessage());
        assertFalse(MemoryReserveModule.isReserveHeld());
        assertTrue(MemoryReserveModule.isReserveAllocationFailed());
        assertEquals((long) Integer.MAX_VALUE, MemoryReserveModule.getConfiguredReserveBytes());
    }

    @Test
    public void testReleaseForEmergencyIsIdempotent() {
        MemoryReserveModule.installReserveForTests(new byte[1024]);
        assertTrue(MemoryReserveModule.isReserveHeld());

        MemoryReserveModule.releaseForEmergency();
        assertFalse(MemoryReserveModule.isReserveHeld());
        assertTrue(MemoryReserveModule.isReserveReleased());
        assertEquals(1L, MemoryReserveModule.fetchSuccessfulReleaseCount());

        // double release: no exception, no second effective release
        MemoryReserveModule.releaseForEmergency();
        MemoryReserveModule.releaseForEmergency();
        assertEquals(1L, MemoryReserveModule.fetchSuccessfulReleaseCount(),
            "only the first release may observe the held array");
    }

    @Test
    public void testConcurrentReleasesProduceExactlyOneEffectiveRelease() throws Exception {
        MemoryReserveModule.installReserveForTests(new byte[64 * 1024]);

        int threadCount = 100;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threadCount);
        AtomicInteger failures = new AtomicInteger(0);
        List<Thread> threads = new ArrayList<>(threadCount);

        for (int i = 0; i < threadCount; i++) {
            Thread thread = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();
                        MemoryReserveModule.releaseForEmergency();
                    }
                    catch (Throwable t) {
                        failures.incrementAndGet();
                    }
                    finally {
                        done.countDown();
                    }
                }
            });
            threads.add(thread);
            thread.start();
        }

        start.countDown();
        assertTrue(done.await(30L, TimeUnit.SECONDS), "all release threads must finish");

        for (int i = 0; i < threads.size(); i++)
            threads.get(i).join(5000L);

        assertEquals(0, failures.get(), "releaseForEmergency must never throw, even concurrently");
        assertFalse(MemoryReserveModule.isReserveHeld());
        assertEquals(1L, MemoryReserveModule.fetchSuccessfulReleaseCount(),
            "exactly one caller may observe the held array — the release must be single-effective under concurrency");
    }

    @Test
    public void testFirstOutOfMemoryReleasesReserveBeforeReporterRuns() {
        MemoryReserveModule.installReserveForTests(new byte[4096]);
        assertTrue(MemoryReserveModule.isReserveHeld());

        final AtomicReference<Boolean> reserveHeldInsideReporter = new AtomicReference<>(null);
        final AtomicInteger reportCalls = new AtomicInteger(0);

        RuntimeDegradedModeModule.emergencyReporter = new RuntimeDegradedModeModule.EmergencyReporterInt() {
            @Override
            public ProcessingResult<Boolean> report(
                String context,
                OutOfMemoryError error
            ) {
                reportCalls.incrementAndGet();
                // the ordering contract: the reserve must ALREADY be
                // released when the reporter runs — the freed bytes are
                // the headroom the report allocations need
                reserveHeldInsideReporter.set(MemoryReserveModule.isReserveHeld());
                return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "counted emergency report.", error);
            }
        };

        ProcessingResult<Boolean> result = RuntimeDegradedModeModule.reportOutOfMemory("reserve-ordering-context", new OutOfMemoryError("injected-oom"));

        assertNotNull(result);
        assertFalse(result.getSuccess());
        assertEquals(1, reportCalls.get());
        assertEquals(Boolean.FALSE, reserveHeldInsideReporter.get(),
            "the reserve must be released BEFORE the emergency reporter is invoked");
        assertFalse(MemoryReserveModule.isReserveHeld());
        assertEquals(1L, MemoryReserveModule.fetchSuccessfulReleaseCount());
    }

    @Test
    public void testConcurrentOutOfMemoryReportsReleaseReserveOnceAndReportOnce() throws Exception {
        MemoryReserveModule.installReserveForTests(new byte[8192]);

        final AtomicInteger reportCalls = new AtomicInteger(0);
        RuntimeDegradedModeModule.emergencyReporter = new RuntimeDegradedModeModule.EmergencyReporterInt() {
            @Override
            public ProcessingResult<Boolean> report(
                String context,
                OutOfMemoryError error
            ) {
                reportCalls.incrementAndGet();
                return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "counted emergency report.", error);
            }
        };

        int threadCount = 16;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threadCount);
        List<Thread> threads = new ArrayList<>(threadCount);

        for (int i = 0; i < threadCount; i++) {
            Thread thread = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();
                        RuntimeDegradedModeModule.reportOutOfMemory("concurrent-oom", new OutOfMemoryError("injected-oom"));
                    }
                    catch (Throwable ignored) {
                    }
                    finally {
                        done.countDown();
                    }
                }
            });
            threads.add(thread);
            thread.start();
        }

        start.countDown();
        assertTrue(done.await(30L, TimeUnit.SECONDS));

        for (int i = 0; i < threads.size(); i++)
            threads.get(i).join(5000L);

        assertFalse(MemoryReserveModule.isReserveHeld());
        assertEquals(1L, MemoryReserveModule.fetchSuccessfulReleaseCount(),
            "the reserve must be released exactly once across concurrent first detections");
        assertEquals(1, reportCalls.get(), "only the first detection may reach the reporter");
        assertEquals(RuntimeDegradedState.EMERGENCY, ModuleManager.getDegradedMode().getState());
    }

    @Test
    public void testReserveSurvivesRecoveryCycleButStaysReleased() {
        // once released the reserve is never re-committed — a recovered
        // runtime that OOMs again reports through the same bounded path
        // but has no reserve left to release (documented one-shot
        // semantics: the reserve exists for the FIRST OOM)
        MemoryReserveModule.installReserveForTests(new byte[2048]);

        RuntimeDegradedModeModule.reportOutOfMemory("first-incident", new OutOfMemoryError("oom-1"));
        assertFalse(MemoryReserveModule.isReserveHeld());
        assertEquals(1L, MemoryReserveModule.fetchSuccessfulReleaseCount());

        // resetOutOfMemoryDetectedForTests restores the seeded
        // controller to NORMAL/epoch 0 — simulating a recovered runtime
        ModuleManager.resetOutOfMemoryDetectedForTests();

        RuntimeDegradedModeModule.reportOutOfMemory("second-incident", new OutOfMemoryError("oom-2"));

        assertFalse(MemoryReserveModule.isReserveHeld(), "the reserve is never re-committed after release");
        assertEquals(1L, MemoryReserveModule.fetchSuccessfulReleaseCount(),
            "a second EMERGENCY entry finds no reserve to release — the release count stays at one");
    }

    // HELPERS
    private static void storeConfigurationsWithReserve(
        long reserveBytes
    ) {
        ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
        ModuleManager.getModuleRegistry().storeModule(
            RuntimeResilienceConfigurationsModule.class,
            new RuntimeResilienceConfigurationsModule(70, 3, 30000L, 85, reserveBytes, 0L, true, "", 250L, 60000L, true, 1024)
        );
    }
}
