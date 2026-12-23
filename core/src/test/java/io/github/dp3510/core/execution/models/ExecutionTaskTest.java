package io.github.dp3510.core.execution.models;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

// adaptive-policy-targets s3 — ExecutionTask.priorityHint: additive
// 4-arg ctor + getter; the legacy 3-arg ctor delegates with hint 0
// (= unspecified -> inherit the pool/adaptive level)
public class ExecutionTaskTest {

    @Test
    public void testLegacyConstructorYieldsUnspecifiedHint() {
        Runnable runnable = new Runnable() {
            @Override
            public void run() {
            }
        };

        ExecutionTask task = new ExecutionTask("owner", "desc", runnable);

        assertEquals("owner", task.getOwnerId());
        assertEquals("desc", task.getDescription());
        assertSame(runnable, task.getRunnable());
        assertEquals(0, task.getPriorityHint(), "legacy ctor must yield hint 0 (unspecified)");
    }

    @Test
    public void testPriorityHintConstructorExposesHint() {
        Runnable runnable = new Runnable() {
            @Override
            public void run() {
            }
        };

        ExecutionTask task = new ExecutionTask("owner", "desc", runnable, 9);

        assertEquals(9, task.getPriorityHint());
        assertSame(runnable, task.getRunnable());
    }

    @Test
    public void testRunDelegatesToWrappedRunnable() {
        final boolean[] ran = new boolean[1];

        ExecutionTask task = new ExecutionTask("owner", "desc", new Runnable() {
            @Override
            public void run() {
                ran[0] = true;
            }
        }, 4);

        task.run();
        assertTrue(ran[0]);
    }
}
