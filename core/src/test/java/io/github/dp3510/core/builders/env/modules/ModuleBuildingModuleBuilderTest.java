package io.github.dp3510.core.builders.env.modules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.ModuleBuildingModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

// audit B6a — the CORE_DEFAULT_PRESET_FALLBACK knob is parsed once by
// ModuleBuildingModuleBuilder into the ModuleBuildingModule config module;
// these tests pin the builder's env-resolution contract and the module's
// absent-module default.
public class ModuleBuildingModuleBuilderTest {

    @Test
    public void testModuleAbsentModuleDefaultsToFallbackDisabled() {
        ModuleBuildingModule module = new ModuleBuildingModule();

        assertFalse(module.ARE_SET);
        assertFalse(module.CORE_DEFAULT_PRESET_FALLBACK);
    }

    @Test
    public void testModuleExplicitConstructorSetsAreSet() {
        ModuleBuildingModule enabled = new ModuleBuildingModule(true);
        ModuleBuildingModule disabled = new ModuleBuildingModule(false);

        assertTrue(enabled.ARE_SET);
        assertTrue(enabled.CORE_DEFAULT_PRESET_FALLBACK);
        assertTrue(disabled.ARE_SET);
        assertFalse(disabled.CORE_DEFAULT_PRESET_FALLBACK);
    }

    @Test
    public void testBuilderDefaultsToFallbackDisabled() {
        ProcessingResult<ModuleBuildingModule> result =
            new ModuleBuildingModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertFalse(result.getData().CORE_DEFAULT_PRESET_FALLBACK);
    }

    @Test
    public void testBuilderParsesFallbackEnabled() {
        HashMap<String, String> values = new HashMap<>();
        values.put("CORE_DEFAULT_PRESET_FALLBACK", "true");

        ProcessingResult<ModuleBuildingModule> result =
            new ModuleBuildingModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertTrue(result.getData().CORE_DEFAULT_PRESET_FALLBACK);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testBuilderParsesFallbackDisabledExplicitly() {
        HashMap<String, String> values = new HashMap<>();
        values.put("CORE_DEFAULT_PRESET_FALLBACK", "false");

        ProcessingResult<ModuleBuildingModule> result =
            new ModuleBuildingModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertFalse(result.getData().CORE_DEFAULT_PRESET_FALLBACK);
    }

    @Test
    public void testBuilderRejectsInvalidFallbackValue() {
        HashMap<String, String> values = new HashMap<>();
        values.put("CORE_DEFAULT_PRESET_FALLBACK", "maybe");

        ProcessingResult<ModuleBuildingModule> result =
            new ModuleBuildingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
        assertNull(result.getData());
    }

    @Test
    public void testBuilderRejectsInvalidIsCustomValue() {
        HashMap<String, String> values = new HashMap<>();
        values.put("MODULE_BUILDING_IS_CUSTOM", "maybe");

        ProcessingResult<ModuleBuildingModule> result =
            new ModuleBuildingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
        assertNull(result.getData());
    }

    @Test
    public void testBuilderIsCustomFalseResolvesThroughEmptyEnvironment() {
        HashMap<String, String> values = new HashMap<>();
        values.put("MODULE_BUILDING_IS_CUSTOM", "false");
        // a fallback=true in the outer env must NOT leak through the
        // non-custom branch — the recursive empty-env build wins
        values.put("CORE_DEFAULT_PRESET_FALLBACK", "true");

        ProcessingResult<ModuleBuildingModule> result =
            new ModuleBuildingModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertFalse(result.getData().CORE_DEFAULT_PRESET_FALLBACK);
    }

    @Test
    public void testBuildDefaultPresetAlwaysResolvesSafeDefaults() {
        ProcessingResult<ModuleBuildingModule> result =
            new ModuleBuildingModuleBuilder().buildDefaultPreset();

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertFalse(result.getData().CORE_DEFAULT_PRESET_FALLBACK);
    }
}
