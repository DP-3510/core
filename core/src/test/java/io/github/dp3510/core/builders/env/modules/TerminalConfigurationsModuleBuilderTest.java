package io.github.dp3510.core.builders.env.modules;
// java
import java.util.HashMap;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// hermetic coverage of TerminalConfigurationsModuleBuilder (config-01,
// plan/terminal-rework §5): all-or-nothing env parsing of the 10 TERMINAL_*
// knobs, >= 1 validation per knob, safe defaults when vars are absent,
// and the buildDefaultPreset path. The $ rb-modules reload-path
// verification lives in test-03's TerminalConfigurationsReloadTest.
public class TerminalConfigurationsModuleBuilderTest {

    // CONSTANTS — the 10 knobs in ctor order with their defaults
    private static final String[] KNOB_NAMES = {
        "TERMINAL_HISTORY_MAX_SIZE",
        "TERMINAL_COMPLETION_MAX_ROWS",
        "TERMINAL_COMPLETION_MAX_CANDIDATES",
        "TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS",
        "TERMINAL_MAX_CHAIN_SEGMENTS",
        "TERMINAL_MAX_SEGMENT_TOKENS",
        "TERMINAL_APPROVAL_MAX_ATTEMPTS",
        "TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS",
        "TERMINAL_COMMAND_TRACKER_MAX_ENTRIES",
        "TERMINAL_MAX_CONCURRENT_COMMANDS"
    };

    private static final int[] KNOB_DEFAULTS = {
        100, 8, 64, 100, 16, 64, 3, 300000, 64, 32
    };

    // CONSTRUCTORS
    public TerminalConfigurationsModuleBuilderTest() {

    }

    // SUPPORT
    private static Map<String, String> env(
        String... keyValuePairs
    ) {
        Map<String, String> values = new HashMap<>();

        for (int i = 0; i + 1 < keyValuePairs.length; i += 2)
            values.put(keyValuePairs[i], keyValuePairs[i + 1]);

        return values;
    }

    private static ProcessingResult<TerminalConfigurationsModule> build(
        Map<String, String> values
    ) {
        return new TerminalConfigurationsModuleBuilder(
            EnvironmentModule.of(values)).build();
    }

    private static void assertKnob(
        TerminalConfigurationsModule module,
        int index,
        int expected
    ) {
        switch (index) {
            case 0: assertEquals(expected, module.TERMINAL_HISTORY_MAX_SIZE); break;
            case 1: assertEquals(expected, module.TERMINAL_COMPLETION_MAX_ROWS); break;
            case 2: assertEquals(expected, module.TERMINAL_COMPLETION_MAX_CANDIDATES); break;
            case 3: assertEquals(expected, module.TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS); break;
            case 4: assertEquals(expected, module.TERMINAL_MAX_CHAIN_SEGMENTS); break;
            case 5: assertEquals(expected, module.TERMINAL_MAX_SEGMENT_TOKENS); break;
            case 6: assertEquals(expected, module.TERMINAL_APPROVAL_MAX_ATTEMPTS); break;
            case 7: assertEquals(expected, module.TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS); break;
            case 8: assertEquals(expected, module.TERMINAL_COMMAND_TRACKER_MAX_ENTRIES); break;
            case 9: assertEquals(expected, module.TERMINAL_MAX_CONCURRENT_COMMANDS); break;
            default: fail("Unknown knob index [" + index + "].");
        }
    }

    // TESTS — defaults and explicit values
    @Test
    public void testAbsentEnvYieldsAllDefaults() {
        ProcessingResult<TerminalConfigurationsModule> result =
            build(new HashMap<String, String>());

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().ARE_SET);

        for (int i = 0; i < KNOB_NAMES.length; i++)
            assertKnob(result.getData(), i, KNOB_DEFAULTS[i]);
    }

    @Test
    public void testExplicitValuesOverrideDefaults() {
        Map<String, String> values = env(
            "TERMINAL_HISTORY_MAX_SIZE", "42",
            "TERMINAL_COMPLETION_MAX_ROWS", "5",
            "TERMINAL_COMPLETION_MAX_CANDIDATES", "32",
            "TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS", "250",
            "TERMINAL_MAX_CHAIN_SEGMENTS", "8",
            "TERMINAL_MAX_SEGMENT_TOKENS", "128",
            "TERMINAL_APPROVAL_MAX_ATTEMPTS", "5",
            "TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS", "60000",
            "TERMINAL_COMMAND_TRACKER_MAX_ENTRIES", "256",
            "TERMINAL_MAX_CONCURRENT_COMMANDS", "48");

        ProcessingResult<TerminalConfigurationsModule> result = build(values);

        assertTrue(result.getSuccess());
        int[] expected = { 42, 5, 32, 250, 8, 128, 5, 60000, 256, 48 };

        for (int i = 0; i < KNOB_NAMES.length; i++)
            assertKnob(result.getData(), i, expected[i]);
    }

    @Test
    public void testPartialEnvKeepsRemainingDefaults() {
        ProcessingResult<TerminalConfigurationsModule> result =
            build(env("TERMINAL_HISTORY_MAX_SIZE", "7"));

        assertTrue(result.getSuccess());
        assertEquals(7, result.getData().TERMINAL_HISTORY_MAX_SIZE);
        assertEquals(8, result.getData().TERMINAL_COMPLETION_MAX_ROWS);
        assertEquals(100, result.getData().TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS);
        assertEquals(16, result.getData().TERMINAL_MAX_CHAIN_SEGMENTS);
    }

    @Test
    public void testBoundaryValueOneIsAccepted() {
        ProcessingResult<TerminalConfigurationsModule> result =
            build(env(
                "TERMINAL_HISTORY_MAX_SIZE", "1",
                "TERMINAL_COMPLETION_MAX_ROWS", "1",
                "TERMINAL_COMPLETION_MAX_CANDIDATES", "1",
                "TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS", "1",
                "TERMINAL_MAX_CHAIN_SEGMENTS", "1",
                "TERMINAL_MAX_SEGMENT_TOKENS", "1",
                "TERMINAL_APPROVAL_MAX_ATTEMPTS", "1",
                "TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS", "1",
                "TERMINAL_COMMAND_TRACKER_MAX_ENTRIES", "1",
                "TERMINAL_MAX_CONCURRENT_COMMANDS", "1"));

        assertTrue(result.getSuccess());
        for (int i = 0; i < KNOB_NAMES.length; i++)
            assertKnob(result.getData(), i, 1);
    }

    // TESTS — validation failures (all-or-nothing)
    @Test
    public void testZeroValuesAreRejectedForEveryKnob() {
        for (String knobName : KNOB_NAMES) {
            ProcessingResult<TerminalConfigurationsModule> result =
                build(env(knobName, "0"));

            assertFalse(result.getSuccess(),
                "Knob [" + knobName + "] must reject 0.");
        }
    }

    @Test
    public void testNegativeValuesAreRejected() {
        for (String knobName : KNOB_NAMES) {
            ProcessingResult<TerminalConfigurationsModule> result =
                build(env(knobName, "-5"));

            assertFalse(result.getSuccess(),
                "Knob [" + knobName + "] must reject negative values.");
        }
    }

    @Test
    public void testUnparsableValuesAreRejected() {
        for (String knobName : KNOB_NAMES) {
            ProcessingResult<TerminalConfigurationsModule> result =
                build(env(knobName, "not-a-number"));

            assertFalse(result.getSuccess(),
                "Knob [" + knobName + "] must reject unparsable values.");
        }
    }

    @Test
    public void testOneBadKnobFailsTheWholeBuild() {
        Map<String, String> values = env(
            "TERMINAL_HISTORY_MAX_SIZE", "50",
            "TERMINAL_COMPLETION_MAX_ROWS", "0");

        ProcessingResult<TerminalConfigurationsModule> result = build(values);

        assertFalse(result.getSuccess());
        assertNull(result.getData());
    }

    // TESTS — width-watch knobs (known-issues ws-b): the opt-in resize
    // watcher pair. ENABLED is a boolean (default false), the poll
    // interval defaults to 2000 ms and has a stricter >= 100 floor than
    // the >= 1 sibling knobs because every tick spawns an `stty size`
    // probe — a sub-100 ms cadence would be a busy subprocess loop
    @Test
    public void testWidthWatchDefaultsAreDisabledAnd2000ms() {
        ProcessingResult<TerminalConfigurationsModule> result =
            build(new HashMap<String, String>());

        assertTrue(result.getSuccess());
        assertFalse(result.getData().TERMINAL_WIDTH_WATCH_ENABLED);
        assertEquals(2000, result.getData().TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS);
    }

    @Test
    public void testWidthWatchExplicitValuesOverrideDefaults() {
        ProcessingResult<TerminalConfigurationsModule> result =
            build(env(
                "TERMINAL_WIDTH_WATCH_ENABLED", "true",
                "TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS", "5000"));

        assertTrue(result.getSuccess());
        assertTrue(result.getData().TERMINAL_WIDTH_WATCH_ENABLED);
        assertEquals(5000, result.getData().TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS);
    }

    @Test
    public void testWidthWatchPollIntervalBelowFloorIsRejected() {
        for (String invalidValue : new String[] { "0", "50", "99" }) {
            ProcessingResult<TerminalConfigurationsModule> result =
                build(env("TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS", invalidValue));

            assertFalse(result.getSuccess(),
                "TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS [" + invalidValue
                    + "] is below the 100 ms floor and must fail the build.");
        }
    }

    @Test
    public void testWidthWatchPollIntervalFloorIsAccepted() {
        ProcessingResult<TerminalConfigurationsModule> result =
            build(env("TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS", "100"));

        assertTrue(result.getSuccess());
        assertEquals(100, result.getData().TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS);
    }

    @Test
    public void testWidthWatchEnabledRejectsUnparsableBoolean() {
        ProcessingResult<TerminalConfigurationsModule> result =
            build(env("TERMINAL_WIDTH_WATCH_ENABLED", "not-a-boolean"));

        assertFalse(result.getSuccess());
        assertNull(result.getData());
    }

    @Test
    public void testWidthWatchEnabledFalseExplicit() {
        ProcessingResult<TerminalConfigurationsModule> result =
            build(env("TERMINAL_WIDTH_WATCH_ENABLED", "false"));

        assertTrue(result.getSuccess());
        assertFalse(result.getData().TERMINAL_WIDTH_WATCH_ENABLED);
    }

    // TESTS — default preset
    @Test
    public void testBuildDefaultPresetYieldsDefaults() {
        ProcessingResult<TerminalConfigurationsModule> result =
            new TerminalConfigurationsModuleBuilder(
                EnvironmentModule.of(new HashMap<String, String>()))
                .buildDefaultPreset();

        assertTrue(result.getSuccess());

        for (int i = 0; i < KNOB_NAMES.length; i++)
            assertKnob(result.getData(), i, KNOB_DEFAULTS[i]);
    }
}
