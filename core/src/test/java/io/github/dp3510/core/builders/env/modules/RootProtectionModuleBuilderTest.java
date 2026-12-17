package io.github.dp3510.core.builders.env.modules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.RootProtectionModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

public class RootProtectionModuleBuilderTest {

    @Test
    public void testRootProtectionModuleUsesDefaults() {

        ProcessingResult<RootProtectionModule> result = new RootProtectionModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertEquals("STRICT_PROTECTION", result.getData().ROOT_PROTECTION_MODE);
        assertEquals(8, result.getData().ROOT_PROTECTION_MAX_ACTIVE_TOKENS);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testRootProtectionModuleUsesExplicitStrictProtection() {
        HashMap<String, String> values = new HashMap<>();
        values.put("ROOT_PROTECTION_MODE", "STRICT_PROTECTION");
        values.put("ROOT_PROTECTION_MAX_ACTIVE_TOKENS", "16");

        ProcessingResult<RootProtectionModule> result = new RootProtectionModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals("STRICT_PROTECTION", result.getData().ROOT_PROTECTION_MODE);
        assertEquals(16, result.getData().ROOT_PROTECTION_MAX_ACTIVE_TOKENS);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testRootProtectionModuleUsesDynamicAccess() {
        HashMap<String, String> values = new HashMap<>();
        values.put("ROOT_PROTECTION_MODE", "DYNAMIC_ACCESS");
        values.put("ROOT_PROTECTION_MAX_ACTIVE_TOKENS", "4");

        ProcessingResult<RootProtectionModule> result = new RootProtectionModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals("DYNAMIC_ACCESS", result.getData().ROOT_PROTECTION_MODE);
        assertEquals(4, result.getData().ROOT_PROTECTION_MAX_ACTIVE_TOKENS);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testProtectionModeIsCaseInsensitive() {
        HashMap<String, String> values = new HashMap<>();
        values.put("ROOT_PROTECTION_MODE", "dynamic_access");

        ProcessingResult<RootProtectionModule> result = new RootProtectionModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals("DYNAMIC_ACCESS", result.getData().ROOT_PROTECTION_MODE);
    }

    @Test
    public void testUnknownProtectionModeFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("ROOT_PROTECTION_MODE", "OPEN_ACCESS");

        ProcessingResult<RootProtectionModule> result = new RootProtectionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testZeroMaxActiveTokensFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("ROOT_PROTECTION_MAX_ACTIVE_TOKENS", "0");

        ProcessingResult<RootProtectionModule> result = new RootProtectionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNegativeMaxActiveTokensFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("ROOT_PROTECTION_MAX_ACTIVE_TOKENS", "-1");

        ProcessingResult<RootProtectionModule> result = new RootProtectionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testUnparsableValueFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("ROOT_PROTECTION_MAX_ACTIVE_TOKENS", "abc");

        ProcessingResult<RootProtectionModule> result = new RootProtectionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNoArgConstructorExposesSafeDefaults() {

        RootProtectionModule module = new RootProtectionModule();

        assertFalse(module.ARE_SET);
        assertEquals("STRICT_PROTECTION", module.ROOT_PROTECTION_MODE);
        assertEquals(8, module.ROOT_PROTECTION_MAX_ACTIVE_TOKENS);
    }
}
