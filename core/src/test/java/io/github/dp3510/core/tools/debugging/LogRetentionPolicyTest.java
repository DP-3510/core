package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.FileLoggingModule;
import org.junit.jupiter.api.Test;

// core-log-retention S1: the policy is an immutable value object — the
// constructor is the single validation gate (negatives and
// below-minimum bounds are rejected before a policy can reach the
// housekeeper), disabled() is the canonical delete-nothing state, and
// fromModule() is the only module-reading seam
public class LogRetentionPolicyTest {

    @Test
    public void testDisabledIsCanonicalOffState() {
        LogRetentionPolicy policy = LogRetentionPolicy.disabled();

        assertFalse(policy.enabled);
        assertEquals(0, policy.keepRuns);
        assertEquals(0, policy.keepDays);
        assertEquals(FileLoggingModule.DEFAULT_RETENTION_MAX_DELETE_PER_PASS, policy.maxDeletePerPass);
        assertEquals(FileLoggingModule.DEFAULT_RETENTION_SCAN_LIMIT, policy.scanLimit);
    }

    @Test
    public void testConstructorRejectsNegativeBounds() {
        assertThrows(IllegalArgumentException.class,
            () -> new LogRetentionPolicy(true, -1, 0, 1000, 10000),
            "keepRuns must reject negatives.");
        assertThrows(IllegalArgumentException.class,
            () -> new LogRetentionPolicy(true, 0, -1, 1000, 10000),
            "keepDays must reject negatives.");
        assertThrows(IllegalArgumentException.class,
            () -> new LogRetentionPolicy(true, 0, 0, 0, 10000),
            "maxDeletePerPass must be >= 1.");
        assertThrows(IllegalArgumentException.class,
            () -> new LogRetentionPolicy(true, 0, 0, 1000, 0),
            "scanLimit must be >= 1.");
        assertThrows(IllegalArgumentException.class,
            () -> new LogRetentionPolicy(true, 0, 0, -5, 10000));
        assertThrows(IllegalArgumentException.class,
            () -> new LogRetentionPolicy(true, 0, 0, 1000, -5));
    }

    @Test
    public void testConstructorAcceptsBoundaryValues() {
        LogRetentionPolicy policy = new LogRetentionPolicy(true, 0, 0, 1, 1);

        assertTrue(policy.enabled);
        assertEquals(1, policy.maxDeletePerPass);
        assertEquals(1, policy.scanLimit);
    }

    @Test
    public void testFromModuleNullAndDisabledResolveToDisabled() {
        assertEquals(LogRetentionPolicy.disabled(), LogRetentionPolicy.fromModule(null));
        assertEquals(LogRetentionPolicy.disabled(), LogRetentionPolicy.fromModule(new FileLoggingModule()));
    }

    @Test
    public void testFromModuleReadsRetentionFields() {
        FileLoggingModule module = retentionModule(true, 7, 30, 50, 500);

        LogRetentionPolicy policy = LogRetentionPolicy.fromModule(module);

        assertTrue(policy.enabled);
        assertEquals(7, policy.keepRuns);
        assertEquals(30, policy.keepDays);
        assertEquals(50, policy.maxDeletePerPass);
        assertEquals(500, policy.scanLimit);
    }

    @Test
    public void testFromModuleDisabledFlagWinsOverBounds() {
        // a module carrying bounds but with the master switch off must
        // still resolve to the canonical disabled policy — the switch
        // is the only gate
        FileLoggingModule module = retentionModule(false, 7, 30, 50, 500);

        assertEquals(LogRetentionPolicy.disabled(), LogRetentionPolicy.fromModule(module));
    }

    @Test
    public void testEqualityAndHashCode() {
        LogRetentionPolicy a = new LogRetentionPolicy(true, 1, 2, 3, 4);
        LogRetentionPolicy b = new LogRetentionPolicy(true, 1, 2, 3, 4);
        LogRetentionPolicy c = new LogRetentionPolicy(true, 1, 2, 3, 5);

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
        assertNotEquals(a, null);
        assertEquals(a, a);
    }

    // SUPPORT — widest ctor; retention fields are appended last
    private FileLoggingModule retentionModule(
        boolean enabled,
        int keepRuns,
        long keepDays,
        int maxDeletePerPass,
        int scanLimit
    ) {
        return new FileLoggingModule(
            true,
            "/tmp/core-log-retention-test",
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            "core-events.log",
            true,
            true,
            false,
            true,
            true,
            true,
            true,
            true,
            true,
            "terminal-session.log",
            "tasks",
            true,
            enabled,
            keepRuns,
            keepDays,
            maxDeletePerPass,
            scanLimit
        );
    }
}
