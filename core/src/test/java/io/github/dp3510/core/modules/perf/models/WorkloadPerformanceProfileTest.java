package io.github.dp3510.core.modules.perf.models;
// java
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import java.util.HashMap;
import java.util.Map;
// mvn
// own
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class WorkloadPerformanceProfileTest {

    // fake live-ceiling contract — PERF-02 acceptance requires clamp tests
    // against a fake LxPerformanceConstraintsInt
    private static final class FakePerformanceConstraints implements LxPerformanceConstraintsInt {

        private final int maxWorkerThreads;
        private final int maxRealCores;
        private final int reservedCores;
        private final int defaultWorkerPriority;

        private FakePerformanceConstraints(
            int maxWorkerThreads,
            int maxRealCores,
            int reservedCores,
            int defaultWorkerPriority
        ) {
            this.maxWorkerThreads = maxWorkerThreads;
            this.maxRealCores = maxRealCores;
            this.reservedCores = reservedCores;
            this.defaultWorkerPriority = defaultWorkerPriority;
        }

        public int getMaxWorkerThreads() { return this.maxWorkerThreads; }
        public int getMaxRealCores() { return this.maxRealCores; }
        public int getReservedCores() { return this.reservedCores; }
        public int getDefaultWorkerPriority() { return this.defaultWorkerPriority; }
    }

    @Test
    public void testDefaultsProduceUnspecifiedHints() {
        WorkloadPerformanceProfile profile = WorkloadPerformanceProfile.defaults("wl-a");

        assertEquals("wl-a", profile.getWorkloadId());
        assertNull(profile.getTaskId());
        assertNull(profile.getDisplayName());
        assertEquals(0, profile.getRequestedBatchSize());
        assertEquals(0, profile.getRequestedConcurrency());
        assertEquals(0, profile.getRequestedWorkerPriority());
        assertEquals(0, profile.getMemoryBudgetBytes());
        assertEquals(0, profile.getExpectedElementsPerCycle());
        assertTrue(profile.getMetricLabels().isEmpty());
    }

    @Test
    public void testTaskScopedDefaultsCarryTaskId() {
        WorkloadPerformanceProfile profile = WorkloadPerformanceProfile.defaults("wl-a", "task-1");

        assertEquals("wl-a", profile.getWorkloadId());
        assertEquals("task-1", profile.getTaskId());
        assertEquals(0, profile.getRequestedConcurrency());
    }

    @Test
    public void testConstructorCopiesMetricLabelsDefensively() {
        Map<String, String> labels = new HashMap<>();
        labels.put("env", "prod");

        WorkloadPerformanceProfile profile = new WorkloadPerformanceProfile(
            "wl-a",
            null,
            "Workload A",
            500,
            8,
            5,
            268435456L,
            10000L,
            labels
        );

        assertEquals("Workload A", profile.getDisplayName());
        assertEquals(500, profile.getRequestedBatchSize());
        assertEquals(8, profile.getRequestedConcurrency());
        assertEquals(5, profile.getRequestedWorkerPriority());
        assertEquals(268435456L, profile.getMemoryBudgetBytes());
        assertEquals(10000L, profile.getExpectedElementsPerCycle());
        assertEquals("prod", profile.getMetricLabels().get("env"));

        labels.put("env", "dev");
        assertEquals("prod", profile.getMetricLabels().get("env"));

        assertThrows(UnsupportedOperationException.class, () -> profile.getMetricLabels().put("x", "y"));
    }

    @Test
    public void testNullMetricLabelsBecomeEmptyMap() {
        WorkloadPerformanceProfile profile = new WorkloadPerformanceProfile(
            "wl-a",
            null,
            null,
            0,
            0,
            0,
            0,
            0,
            null
        );

        assertNotNull(profile.getMetricLabels());
        assertTrue(profile.getMetricLabels().isEmpty());
    }

    @Test
    public void testValueEqualityOverAllFields() {
        Map<String, String> labels = new HashMap<>();
        labels.put("k", "v");

        WorkloadPerformanceProfile first = new WorkloadPerformanceProfile(
            "wl-a", "task-1", "A", 1, 2, 3, 4L, 5L, labels
        );
        WorkloadPerformanceProfile second = new WorkloadPerformanceProfile(
            "wl-a", "task-1", "A", 1, 2, 3, 4L, 5L, labels
        );
        WorkloadPerformanceProfile different = new WorkloadPerformanceProfile(
            "wl-a", "task-1", "A", 1, 2, 3, 4L, 6L, labels
        );

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
        assertNotEquals(first, different);
        assertNotEquals(first, null);
        assertNotEquals(first, "not-a-profile");
    }

    @Test
    public void testComposedClampPicksStrictestOfThreePlanes() {
        // request 8, perf ceiling 4, execution ceiling 16 -> 4 wins
        assertEquals(4, WorkloadPerformanceProfile.applyComposedClamp(16, 4, 8));
        // request 8, execution ceiling 2 -> execution wins
        assertEquals(2, WorkloadPerformanceProfile.applyComposedClamp(2, 0, 8));
        // request 3 is the strictest -> request wins
        assertEquals(3, WorkloadPerformanceProfile.applyComposedClamp(16, 8, 3));
    }

    @Test
    public void testComposedClampTreatsNonPositiveAsUnconstrained() {
        // all unconstrained -> MAX_VALUE
        assertEquals(Integer.MAX_VALUE, WorkloadPerformanceProfile.applyComposedClamp(0, 0, 0));
        // unspecified request (0) does not constrain -> perf ceiling wins
        assertEquals(6, WorkloadPerformanceProfile.applyComposedClamp(0, 6, 0));
        // negative inputs normalize the same way
        assertEquals(5, WorkloadPerformanceProfile.applyComposedClamp(-1, 5, -1));
    }

    @Test
    public void testComposedClampLongVariant() {
        assertEquals(1024L, WorkloadPerformanceProfile.applyComposedClamp(4096L, 1024L, 2048L));
        assertEquals(Long.MAX_VALUE, WorkloadPerformanceProfile.applyComposedClamp(0L, 0L, 0L));
        assertEquals(77L, WorkloadPerformanceProfile.applyComposedClamp(0L, 0L, 77L));
    }

    @Test
    public void testAppLevelCeilingAlwaysWinsOverProfileHint() {
        // fake live contract: PERF_MAX_WORKER_THREADS = 4
        LxPerformanceConstraintsInt perf = new FakePerformanceConstraints(4, 0, 0, 0);

        WorkloadPerformanceProfile greedy = new WorkloadPerformanceProfile(
            "wl-a", null, null, 0, 64, 0, 0L, 0L, null
        );

        // min(executionCeiling=16, perfCeiling=getMaxWorkerThreads()=4,
        //     request=profile.getRequestedConcurrency()=64) -> 4
        assertEquals(
            4,
            WorkloadPerformanceProfile.applyComposedClamp(
                16,
                perf.getMaxWorkerThreads(),
                greedy.getRequestedConcurrency()
            )
        );
    }

    @Test
    public void testUnconstrainedPerfContractDegradesToExecutionClamp() {
        // fake live contract with every ceiling at 0 (unlimited) — the
        // built-in UnconstrainedPerformanceConstraintsModule sentinel shape
        LxPerformanceConstraintsInt perf = new FakePerformanceConstraints(0, 0, 0, 0);

        assertEquals(
            8,
            WorkloadPerformanceProfile.applyComposedClamp(
                8,
                perf.getMaxWorkerThreads(),
                0
            )
        );
    }
}
