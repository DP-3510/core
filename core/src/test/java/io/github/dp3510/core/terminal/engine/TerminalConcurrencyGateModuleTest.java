package io.github.dp3510.core.terminal.engine;
// java
import java.util.HashMap;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;

// release-2.0.0 S1 / conc-M5: the terminal command concurrency gate —
// TERMINAL_MAX_CONCURRENT_COMMANDS resolution (live env, default 32,
// invalid values fall back), fail-fast acquire at the cap, and
// release/floor semantics. Hermetic: EnvironmentModule.of(map) +
// ModuleManager.setEnvironment; the static IN_FLIGHT counter is fully
// drained in @AfterEach so tests cannot leak permits into each other.
public class TerminalConcurrencyGateModuleTest {

    private final LxEnvironmentInt originalEnvironment =
        ModuleManager.getEnvironment();

    @AfterEach
    public void restoreEnvironmentAndDrainPermits() {
        ModuleManager.setEnvironment(this.originalEnvironment);
        while (TerminalConcurrencyGateModule.fetchInFlightCommandCount() > 0)
            TerminalConcurrencyGateModule.releaseCommandPermit();
    }

    @Test
    public void testDefaultCapWhenEnvironmentAbsent() {
        ModuleManager.setEnvironment(EnvironmentModule.of(new HashMap<>()));

        assertEquals(TerminalConcurrencyGateModule.DEFAULT_MAX_CONCURRENT_COMMANDS,
            TerminalConcurrencyGateModule.resolveMaxConcurrentCommands());
    }

    @Test
    public void testEnvOverrideResolvesLive() {
        Map<String, String> values = new HashMap<>();
        values.put(TerminalConcurrencyGateModule.MAX_CONCURRENT_COMMANDS_ENV, "3");
        ModuleManager.setEnvironment(EnvironmentModule.of(values));

        assertEquals(3, TerminalConcurrencyGateModule.resolveMaxConcurrentCommands());
    }

    @Test
    public void testInvalidAndNonPositiveValuesFallBackToDefault() {
        for (String bad : new String[] {"not-a-number", "0", "-4"}) {
            Map<String, String> values = new HashMap<>();
            values.put(TerminalConcurrencyGateModule.MAX_CONCURRENT_COMMANDS_ENV, bad);
            ModuleManager.setEnvironment(EnvironmentModule.of(values));

            assertEquals(TerminalConcurrencyGateModule.DEFAULT_MAX_CONCURRENT_COMMANDS,
                TerminalConcurrencyGateModule.resolveMaxConcurrentCommands(),
                "value [" + bad + "] must fall back to the default");
        }
    }

    @Test
    public void testAcquireFailsFastAtCapAndSucceedsAfterRelease() {
        Map<String, String> values = new HashMap<>();
        values.put(TerminalConcurrencyGateModule.MAX_CONCURRENT_COMMANDS_ENV, "2");
        ModuleManager.setEnvironment(EnvironmentModule.of(values));

        int baseline = TerminalConcurrencyGateModule.fetchInFlightCommandCount();

        assertTrue(TerminalConcurrencyGateModule.tryAcquireCommandPermit());
        assertTrue(TerminalConcurrencyGateModule.tryAcquireCommandPermit());
        assertEquals(baseline + 2,
            TerminalConcurrencyGateModule.fetchInFlightCommandCount());

        // cap saturated — fail-fast, nothing consumed
        assertFalse(TerminalConcurrencyGateModule.tryAcquireCommandPermit());
        assertEquals(baseline + 2,
            TerminalConcurrencyGateModule.fetchInFlightCommandCount());

        TerminalConcurrencyGateModule.releaseCommandPermit();
        assertTrue(TerminalConcurrencyGateModule.tryAcquireCommandPermit());
        assertFalse(TerminalConcurrencyGateModule.tryAcquireCommandPermit());
    }

    @Test
    public void testUnbalancedReleaseFloorsAtZero() {
        // drain first so the floor assertion is exact
        while (TerminalConcurrencyGateModule.fetchInFlightCommandCount() > 0)
            TerminalConcurrencyGateModule.releaseCommandPermit();

        TerminalConcurrencyGateModule.releaseCommandPermit();
        TerminalConcurrencyGateModule.releaseCommandPermit();

        // an unbalanced release (a bug) degrades to a no-op instead of
        // driving the counter negative
        assertEquals(0, TerminalConcurrencyGateModule.fetchInFlightCommandCount());
    }
}
