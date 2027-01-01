package io.github.dp3510.core.builders.variables.modules;
// java
import java.util.HashMap;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.modules.VariablesConfigurationsModule;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// hermetic coverage of VariablesConfigurationsModuleBuilder (the
// variables/.conf machinery's own knob module): all-or-nothing var
// parsing of the 3 VARIABLES_* residency bounds, >= 1 validation per
// knob, safe defaults when vars are absent, and the
// buildDefaultPreset path. The "$ rb-modules" reload-path
// verification lives in VariablesConfigurationsReloadTest.
public class VariablesConfigurationsModuleBuilderTest {

    // CONSTANTS — the 3 knobs in ctor order with their defaults
    // (the previously hardcoded registry/scanner bounds)
    private static final String[] KNOB_NAMES = {
        "VARIABLES_MAX_FILE_PARSERS",
        "VARIABLES_MAX_DOTCONF_SPECS",
        "VARIABLES_MAX_SCAN_DEPTH"
    };

    private static final int[] KNOB_DEFAULTS = {
        32, 8, 2
    };

    // CONSTRUCTORS
    public VariablesConfigurationsModuleBuilderTest() {

    }

    // SUPPORT
    private static Map<String, String> var(
        String... keyValuePairs
    ) {
        Map<String, String> values = new HashMap<>();

        for (int i = 0; i + 1 < keyValuePairs.length; i += 2)
            values.put(keyValuePairs[i], keyValuePairs[i + 1]);

        return values;
    }

    private static ProcessingResult<VariablesConfigurationsModule> build(
        Map<String, String> values
    ) {
        return new VariablesConfigurationsModuleBuilder(
            VariablesModule.of(values)).build();
    }

    private static void assertKnob(
        VariablesConfigurationsModule module,
        int index,
        int expected
    ) {
        switch (index) {
            case 0: assertEquals(expected, module.VARIABLES_MAX_FILE_PARSERS); break;
            case 1: assertEquals(expected, module.VARIABLES_MAX_DOTCONF_SPECS); break;
            case 2: assertEquals(expected, module.VARIABLES_MAX_SCAN_DEPTH); break;
            default: fail("Unknown knob index [" + index + "].");
        }
    }

    // TESTS — defaults and explicit values
    @Test
    public void testAbsentVarYieldsAllDefaults() {
        ProcessingResult<VariablesConfigurationsModule> result =
            build(new HashMap<String, String>());

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().ARE_SET);

        for (int i = 0; i < KNOB_NAMES.length; i++)
            assertKnob(result.getData(), i, KNOB_DEFAULTS[i]);
    }

    @Test
    public void testExplicitValuesOverrideDefaults() {
        Map<String, String> values = var(
            "VARIABLES_MAX_FILE_PARSERS", "64",
            "VARIABLES_MAX_DOTCONF_SPECS", "16",
            "VARIABLES_MAX_SCAN_DEPTH", "4");

        ProcessingResult<VariablesConfigurationsModule> result = build(values);

        assertTrue(result.getSuccess());
        int[] expected = { 64, 16, 4 };

        for (int i = 0; i < KNOB_NAMES.length; i++)
            assertKnob(result.getData(), i, expected[i]);
    }

    @Test
    public void testPartialVarKeepsRemainingDefaults() {
        ProcessingResult<VariablesConfigurationsModule> result =
            build(var("VARIABLES_MAX_SCAN_DEPTH", "3"));

        assertTrue(result.getSuccess());
        assertEquals(3, result.getData().VARIABLES_MAX_SCAN_DEPTH);
        assertEquals(32, result.getData().VARIABLES_MAX_FILE_PARSERS);
        assertEquals(8, result.getData().VARIABLES_MAX_DOTCONF_SPECS);
    }

    @Test
    public void testBoundaryValueOneIsAccepted() {
        ProcessingResult<VariablesConfigurationsModule> result =
            build(var(
                "VARIABLES_MAX_FILE_PARSERS", "1",
                "VARIABLES_MAX_DOTCONF_SPECS", "1",
                "VARIABLES_MAX_SCAN_DEPTH", "1"));

        assertTrue(result.getSuccess());
        for (int i = 0; i < KNOB_NAMES.length; i++)
            assertKnob(result.getData(), i, 1);
    }

    // TESTS — validation failures (all-or-nothing)
    @Test
    public void testZeroValuesAreRejectedForEveryKnob() {
        for (String knobName : KNOB_NAMES) {
            ProcessingResult<VariablesConfigurationsModule> result =
                build(var(knobName, "0"));

            assertFalse(result.getSuccess(),
                "Knob [" + knobName + "] must reject 0.");
        }
    }

    @Test
    public void testNegativeValuesAreRejected() {
        for (String knobName : KNOB_NAMES) {
            ProcessingResult<VariablesConfigurationsModule> result =
                build(var(knobName, "-5"));

            assertFalse(result.getSuccess(),
                "Knob [" + knobName + "] must reject negative values.");
        }
    }

    @Test
    public void testUnparsableValuesAreRejected() {
        for (String knobName : KNOB_NAMES) {
            ProcessingResult<VariablesConfigurationsModule> result =
                build(var(knobName, "not-a-number"));

            assertFalse(result.getSuccess(),
                "Knob [" + knobName + "] must reject unparsable values.");
        }
    }

    @Test
    public void testOneBadKnobFailsTheWholeBuild() {
        Map<String, String> values = var(
            "VARIABLES_MAX_FILE_PARSERS", "64",
            "VARIABLES_MAX_DOTCONF_SPECS", "0");

        ProcessingResult<VariablesConfigurationsModule> result = build(values);

        assertFalse(result.getSuccess());
        assertNull(result.getData());
    }

    // TESTS — VARIABLES_PRECEDENCE_ORDER (the default source chain)
    @Test
    public void testAbsentPrecedenceOrderYieldsCanonicalDefault() {
        ProcessingResult<VariablesConfigurationsModule> result =
            build(new HashMap<String, String>());

        assertTrue(result.getSuccess());
        assertEquals("args,file,env",
            result.getData().VARIABLES_PRECEDENCE_ORDER);
    }

    @Test
    public void testPrecedenceOrderIsNormalized() {
        ProcessingResult<VariablesConfigurationsModule> result = build(
            var("VARIABLES_PRECEDENCE_ORDER", " File , ENV ,args "));

        assertTrue(result.getSuccess());
        assertEquals("file,env,args",
            result.getData().VARIABLES_PRECEDENCE_ORDER);
    }

    @Test
    public void testPrecedenceOrderSubsetIsAccepted() {
        // any non-empty subset of known sources is legal —
        // CoreVarBootstrap filters the chain to the ACTIVE sources
        ProcessingResult<VariablesConfigurationsModule> result = build(
            var("VARIABLES_PRECEDENCE_ORDER", "file,env"));

        assertTrue(result.getSuccess());
        assertEquals("file,env",
            result.getData().VARIABLES_PRECEDENCE_ORDER);
    }

    @Test
    public void testInvalidPrecedenceOrderFailsTheBuild() {
        for (String bad : new String[] {
            "bogus,env", "args,args,env", "args,,env", ",",
            "args,file,env,env" }) {
            ProcessingResult<VariablesConfigurationsModule> result =
                build(var("VARIABLES_PRECEDENCE_ORDER", bad));

            assertFalse(result.getSuccess(),
                "Precedence order [" + bad + "] must be rejected.");
        }
    }

    // TESTS — default preset
    @Test
    public void testBuildDefaultPresetYieldsDefaults() {
        ProcessingResult<VariablesConfigurationsModule> result =
            new VariablesConfigurationsModuleBuilder(
                VariablesModule.of(new HashMap<String, String>()))
                .buildDefaultPreset();

        assertTrue(result.getSuccess());

        for (int i = 0; i < KNOB_NAMES.length; i++)
            assertKnob(result.getData(), i, KNOB_DEFAULTS[i]);
    }

    // TESTS — absent-module defaults reproduce the hardcoded bounds
    @Test
    public void testNoArgModuleReproducesLegacyConstants() {
        VariablesConfigurationsModule module = new VariablesConfigurationsModule();

        // the values the registries/scanner hardcoded before the
        // knob module existed
        assertEquals(32, module.VARIABLES_MAX_FILE_PARSERS);
        assertEquals(8, module.VARIABLES_MAX_DOTCONF_SPECS);
        assertEquals(2, module.VARIABLES_MAX_SCAN_DEPTH);
        assertEquals("args,file,env", module.VARIABLES_PRECEDENCE_ORDER);
        assertFalse(module.ARE_SET);
    }
}
