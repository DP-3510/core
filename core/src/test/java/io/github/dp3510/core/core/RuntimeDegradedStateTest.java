package io.github.dp3510.core.core;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

// lifecycle-hardening c-01 — RuntimeDegradedState enum helpers:
// isDegraded/rank/worseThan ordering contract used by the shed guards
// and the transition monotonicity checks
public class RuntimeDegradedStateTest {

    @Test
    public void testIsDegradedOnlyForNonNormalStates() {
        assertFalse(RuntimeDegradedState.NORMAL.isDegraded());
        assertTrue(RuntimeDegradedState.PRESSURE.isDegraded());
        assertTrue(RuntimeDegradedState.EMERGENCY.isDegraded());
    }

    @Test
    public void testRankOrderingIsMonotonic() {
        assertTrue(RuntimeDegradedState.NORMAL.rank() < RuntimeDegradedState.PRESSURE.rank());
        assertTrue(RuntimeDegradedState.PRESSURE.rank() < RuntimeDegradedState.EMERGENCY.rank());
        assertEquals(0, RuntimeDegradedState.NORMAL.rank());
        assertEquals(1, RuntimeDegradedState.PRESSURE.rank());
        assertEquals(2, RuntimeDegradedState.EMERGENCY.rank());
    }

    @Test
    public void testWorseThanFollowsRankOrdering() {
        assertFalse(RuntimeDegradedState.NORMAL.worseThan(RuntimeDegradedState.NORMAL));
        assertFalse(RuntimeDegradedState.PRESSURE.worseThan(RuntimeDegradedState.EMERGENCY));
        assertFalse(RuntimeDegradedState.EMERGENCY.worseThan(RuntimeDegradedState.EMERGENCY));

        assertTrue(RuntimeDegradedState.PRESSURE.worseThan(RuntimeDegradedState.NORMAL));
        assertTrue(RuntimeDegradedState.EMERGENCY.worseThan(RuntimeDegradedState.NORMAL));
        assertTrue(RuntimeDegradedState.EMERGENCY.worseThan(RuntimeDegradedState.PRESSURE));
    }

    @Test
    public void testWorseThanNullTreatsNullAsNormal() {
        assertFalse(RuntimeDegradedState.NORMAL.worseThan(null));
        assertTrue(RuntimeDegradedState.PRESSURE.worseThan(null));
        assertTrue(RuntimeDegradedState.EMERGENCY.worseThan(null));
    }
}
