package io.github.dp3510.core.interfaces.lifecycle;
// java
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.core.ModuleRegistryEntry;
import io.github.dp3510.core.lifecycle.models.TeardownCandidate;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Contract tests for the b-01 teardown vocabulary: {@link TeardownCandidate}
 * classification and {@link ModuleManagerModule#snapshotModules()}.
 */
public class LxTeardownIntContractTest {

    // SUPPORT — fake teardown participants
    private static class AppTeardownModule implements LxTeardownInt {
        @Override
        public TeardownOwnership teardownOwnership() { return TeardownOwnership.APP; }
        @Override
        public int teardownOrder() { return -5; }
        @Override
        public ProcessingResult<Boolean> stop() { return ProcessingResult.success(true); }
    }

    private static class CoreInfraTeardownModule implements LxTeardownInt {
        @Override
        public TeardownOwnership teardownOwnership() { return TeardownOwnership.CORE_INFRA; }
        @Override
        public ProcessingResult<Boolean> stop() { return ProcessingResult.success(true); }
    }

    private static class ExternalTeardownModule implements LxTeardownInt {
        @Override
        public TeardownOwnership teardownOwnership() { return TeardownOwnership.EXTERNAL; }
        @Override
        public ProcessingResult<Boolean> stop() { return ProcessingResult.success(true); }
    }

    private static class PlainStoppableModule implements LxStoppableInt {
        @Override
        public ProcessingResult<Boolean> stop() { return ProcessingResult.success(true); }
    }

    private static class NonStoppableModule {
    }

    // CLASSIFICATION
    @Test
    public void teardownIntModuleClassifiesWithDeclaredOwnershipAndOrder() {
        AppTeardownModule module = new AppTeardownModule();

        TeardownCandidate candidate = TeardownCandidate.of(module, "app-key", AppTeardownModule.class, 7L);

        assertNotNull(candidate);
        assertSame(module, candidate.getModule());
        assertEquals("app-key", candidate.getRegistryKey());
        assertEquals(AppTeardownModule.class, candidate.getRegistryType());
        assertEquals(TeardownOwnership.APP, candidate.getOwnership());
        assertEquals(-5, candidate.getTeardownOrder());
        assertEquals(7L, candidate.getRegistrationSeq());
    }

    @Test
    public void coreInfraTeardownModuleDefaultsOrderToZero() {
        TeardownCandidate candidate = TeardownCandidate.of(new CoreInfraTeardownModule(), "core-key", null, 3L);

        assertNotNull(candidate);
        assertEquals(TeardownOwnership.CORE_INFRA, candidate.getOwnership());
        assertEquals(0, candidate.getTeardownOrder());
        assertNull(candidate.getRegistryType());
    }

    @Test
    public void externalModuleProducesExternalCandidate() {
        TeardownCandidate candidate = TeardownCandidate.of(new ExternalTeardownModule(), "vendor-key", ExternalTeardownModule.class, 1L);

        assertNotNull(candidate);
        assertEquals(TeardownOwnership.EXTERNAL, candidate.getOwnership());
    }

    @Test
    public void stoppableOnlyModuleDefaultsToCoreInfra() {
        TeardownCandidate candidate = TeardownCandidate.of(new PlainStoppableModule(), "plain-key", PlainStoppableModule.class, 2L);

        assertNotNull(candidate);
        assertEquals(TeardownOwnership.CORE_INFRA, candidate.getOwnership());
        assertEquals(0, candidate.getTeardownOrder());
    }

    @Test
    public void nonStoppableModuleProducesNoCandidate() {
        assertNull(TeardownCandidate.of(new NonStoppableModule(), "plain", NonStoppableModule.class, 0L));
        assertNull(TeardownCandidate.of(null, "null", null, 0L));
    }

    // SNAPSHOT
    @Test
    public void snapshotModulesReturnsActiveEntriesInRegistrationOrder() {
        ModuleManagerModule registry = new ModuleManagerModule();

        registry.addModule("snapshot-key-a", new NonStoppableModule());
        registry.addModule("snapshot-key-b", new AppTeardownModule());

        List<ModuleRegistryEntry> snapshot = registry.snapshotModules();

        assertNotNull(snapshot);
        assertFalse(snapshot.isEmpty());

        // every row is internally consistent: seq is the contiguous
        // snapshot position and at least one payload is present
        for (int i = 0; i < snapshot.size(); i++) {
            ModuleRegistryEntry row = snapshot.get(i);
            assertEquals(i, row.getRegistrationSeq());
            assertNotNull(row.getModule());
            assertNotNull(row.getRegistryKey());
        }

        boolean foundKeyed = false;
        for (ModuleRegistryEntry row : snapshot) {
            if ("snapshot-key-b".equals(row.getKey()) && row.getModule() instanceof AppTeardownModule) {
                foundKeyed = true;
                assertNull(row.getType());
                assertEquals("snapshot-key-b", row.getRegistryKey());
            }
        }
        assertTrue(foundKeyed, "keyed module must appear in the snapshot");
    }

    @Test
    public void snapshotModulesIsImmutableAndIsolatedFromLaterMutation() {
        ModuleManagerModule registry = new ModuleManagerModule();

        registry.addModule("snapshot-fixed", new NonStoppableModule());
        List<ModuleRegistryEntry> snapshot = registry.snapshotModules();
        int sizeAtSnapshot = snapshot.size();

        assertThrows(UnsupportedOperationException.class, () -> snapshot.add(new ModuleRegistryEntry("x", null, new Object(), "test", 99L)));

        // later registry mutations must not alter the captured snapshot
        registry.addModule("snapshot-later", new NonStoppableModule());
        registry.removeModule("snapshot-fixed");

        assertEquals(sizeAtSnapshot, snapshot.size());
        boolean stillPresent = false;
        for (ModuleRegistryEntry row : snapshot) {
            if ("snapshot-fixed".equals(row.getKey()))
                stillPresent = true;
        }
        assertTrue(stillPresent, "removed module must remain in the earlier snapshot");
    }

    @Test
    public void snapshotModulesConcurrentWithRegistrationHasNoTornEntries() throws Exception {
        ModuleManagerModule registry = new ModuleManagerModule();

        int writers = 4;
        int registrationsPerWriter = 50;
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger failures = new AtomicInteger();
        Set<Throwable> unexpected = ConcurrentHashMap.newKeySet();

        Thread[] threads = new Thread[writers];
        for (int w = 0; w < writers; w++) {
            final int writer = w;
            threads[w] = new Thread(() -> {
                try {
                    start.await();

                    for (int i = 0; i < registrationsPerWriter; i++) {
                        registry.addModule("conc-" + writer + "-" + i, new NonStoppableModule());
                        List<ModuleRegistryEntry> snapshot = registry.snapshotModules();

                        for (int s = 0; s < snapshot.size(); s++) {
                            ModuleRegistryEntry row = snapshot.get(s);
                            if (row.getModule() == null || row.getRegistrationSeq() != s) {
                                failures.incrementAndGet();
                                return;
                            }
                        }
                    }
                }
                catch (Throwable t) {
                    unexpected.add(t);
                }
            });
            threads[w].start();
        }

        start.countDown();
        for (Thread thread : threads)
            thread.join(TimeUnit.SECONDS.toMillis(30));

        assertTrue(unexpected.isEmpty(), "snapshot/register concurrency threw: " + unexpected);
        assertEquals(0, failures.get(), "snapshot contained torn or inconsistent entries");

        // every registration landed exactly once in a final snapshot
        List<ModuleRegistryEntry> finalSnapshot = registry.snapshotModules();
        Set<String> keys = ConcurrentHashMap.newKeySet();
        for (ModuleRegistryEntry row : finalSnapshot) {
            if (row.getKey() != null && row.getKey().startsWith("conc-"))
                keys.add(row.getKey());
        }
        assertEquals(writers * registrationsPerWriter, keys.size());
    }
}
