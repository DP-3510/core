package io.github.dp3510.core.modules.perf;
// java
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// PERF-04b policy tests (sections/08 §1.5) — the temp-resource registry
// tracks estimated releasable resources; sweeps release expired entries,
// entries of closed/never-opened owner scopes, or every entry of one
// named scope; releasers run outside the registry lock and their
// failures never abort a sweep
public class TempResourceRegistryTest {

    // VARIABLES
    private MemoryScopeRegistry SCOPE_REGISTRY;
    private TempResourceRegistry REGISTRY;

    // CONSTRUCTORS
    // SUPPORT
    @BeforeEach
    public void setUp() {
        this.SCOPE_REGISTRY = new MemoryScopeRegistry(null);
        this.REGISTRY = new TempResourceRegistry(this.SCOPE_REGISTRY);
    }

    private ProcessingResult<Boolean> registerResource(
        String resourceId,
        String ownerScopeId,
        AtomicInteger releaserCounter
    ) {
        return this.REGISTRY.registerTempResource(resourceId, ownerScopeId, 100L, new Runnable() {
            @Override
            public void run() {
                releaserCounter.incrementAndGet();
            }
        });
    }

    // TESTS
    @Test
    public void testRegisterReleaseAndValidation() {
        AtomicInteger releaserCounter = new AtomicInteger(0);

        assertTrue(registerResource("res-1", "scope-1", releaserCounter).getSuccess());
        assertEquals(1L, this.REGISTRY.fetchRegisteredResourceCount());
        assertEquals(100L, this.REGISTRY.fetchTotalEstimatedBytes());

        // duplicate id is rejected
        assertFalse(registerResource("res-1", "scope-1", releaserCounter).getSuccess());
        assertEquals(1L, this.REGISTRY.fetchRegisteredResourceCount());

        // null/empty ids and a null releaser are rejected
        assertFalse(this.REGISTRY.registerTempResource(null, "scope-1", 1L, new Runnable() {
            @Override
            public void run() { }
        }).getSuccess());
        assertFalse(this.REGISTRY.registerTempResource("res-x", "scope-1", 1L, null).getSuccess());

        // unknown id release is an error; registered release runs the
        // releaser and drops the estimate
        assertFalse(this.REGISTRY.releaseTempResource("missing").getSuccess());
        assertTrue(this.REGISTRY.releaseTempResource("res-1").getSuccess());
        assertEquals(1, releaserCounter.get());
        assertEquals(0L, this.REGISTRY.fetchRegisteredResourceCount());
        assertEquals(0L, this.REGISTRY.fetchTotalEstimatedBytes());
    }

    @Test
    public void testSweepByScopeReleasesOnlyThatScope() {
        AtomicInteger scopeACounter = new AtomicInteger(0);
        AtomicInteger scopeBCounter = new AtomicInteger(0);
        AtomicInteger unownedCounter = new AtomicInteger(0);

        assertTrue(this.SCOPE_REGISTRY.beginScope("scope-a", 1L).getSuccess());
        assertTrue(this.SCOPE_REGISTRY.beginScope("scope-b", 2L).getSuccess());

        registerResource("res-a1", "scope-a", scopeACounter);
        registerResource("res-a2", "scope-a", scopeACounter);
        registerResource("res-b1", "scope-b", scopeBCounter);
        registerResource("res-u", null, unownedCounter);

        ProcessingResult<Integer> sweepResult = this.REGISTRY.sweepTempResources("scope-a");

        assertTrue(sweepResult.getSuccess());
        assertEquals(Integer.valueOf(2), sweepResult.getData());
        assertEquals(2, scopeACounter.get());
        assertEquals(0, scopeBCounter.get());
        assertEquals(0, unownedCounter.get());
        assertEquals(2L, this.REGISTRY.fetchRegisteredResourceCount());
    }

    @Test
    public void testGlobalSweepReleasesClosedScopeExpiredAndKeepsLiveUnowned() {
        AtomicInteger scopeBCounter = new AtomicInteger(0);
        AtomicInteger orphanCounter = new AtomicInteger(0);
        AtomicInteger expiredCounter = new AtomicInteger(0);
        AtomicInteger unownedCounter = new AtomicInteger(0);

        assertTrue(this.SCOPE_REGISTRY.beginScope("scope-b", 2L).getSuccess());
        registerResource("res-b1", "scope-b", scopeBCounter);
        // owner scope was never opened → already unreferenced
        registerResource("res-orphan", "never-opened", orphanCounter);
        // unowned resource with an already-elapsed TTL
        assertTrue(this.REGISTRY.registerTempResource("res-expired", null, 50L, new Runnable() {
            @Override
            public void run() {
                expiredCounter.incrementAndGet();
            }
        }, System.nanoTime()).getSuccess());
        // unowned resource without expiry survives a global sweep
        registerResource("res-unowned", null, unownedCounter);

        assertTrue(this.SCOPE_REGISTRY.endScope("scope-b").getSuccess());

        ProcessingResult<Integer> sweepResult = this.REGISTRY.sweepTempResources(null);

        assertTrue(sweepResult.getSuccess());
        assertEquals(Integer.valueOf(3), sweepResult.getData());
        assertEquals(1, scopeBCounter.get());
        assertEquals(1, orphanCounter.get());
        assertEquals(1, expiredCounter.get());
        assertEquals(0, unownedCounter.get());
        assertEquals(1L, this.REGISTRY.fetchRegisteredResourceCount());
        assertEquals(100L, this.REGISTRY.fetchTotalEstimatedBytes());
    }

    @Test
    public void testReleaserFailureDoesNotAbortSweep() {
        AtomicInteger survivedCounter = new AtomicInteger(0);

        this.SCOPE_REGISTRY.beginScope("scope-x", 1L);
        this.SCOPE_REGISTRY.endScope("scope-x");

        assertTrue(this.REGISTRY.registerTempResource("res-bad", "scope-x", 10L, new Runnable() {
            @Override
            public void run() {
                throw new RuntimeException("releaser failure");
            }
        }).getSuccess());
        registerResource("res-good", "scope-x", survivedCounter);

        ProcessingResult<Integer> sweepResult = this.REGISTRY.sweepTempResources(null);

        assertTrue(sweepResult.getSuccess());
        // both entries were released despite the first releaser throwing
        assertEquals(Integer.valueOf(2), sweepResult.getData());
        assertEquals(1, survivedCounter.get());
        assertEquals(0L, this.REGISTRY.fetchRegisteredResourceCount());
    }
}
