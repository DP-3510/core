package io.github.dp3510.core;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.builders.env.modules.MainModuleBuilder;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.security.Sensitive;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

public class FlexibilityAndSecurityTest {

    @Test
    public void testEnvironmentCanBeInjectedIntoModuleBuilder() {
        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", "true");
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "injected-app");

        ProcessingResult<MainModule> result = new MainModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().CORE_AUTO_START);
        assertTrue(result.getData().IS_APP_ACTIVE);
        assertEquals("injected-app", result.getData().APP_NAME);
    }

    @Test
    public void testTypedModuleRegistry() {
        assertTrue(ModuleManager.addModule(FlexibilityAndSecurityTest.class, this));
        assertFalse(ModuleManager.addModule(FlexibilityAndSecurityTest.class, this));
        assertSame(this, ModuleManager.getModule(FlexibilityAndSecurityTest.class));
        assertTrue(ModuleManager.existModule(FlexibilityAndSecurityTest.class));
        assertTrue(ModuleManager.removeModule(FlexibilityAndSecurityTest.class));
        assertNull(ModuleManager.getModule(FlexibilityAndSecurityTest.class));
    }

    @Test
    public void testOutputRedactsSensitiveFields() {
        SecretCarrier carrier = new SecretCarrier();

        String output = Output.format("carrier", carrier);

        assertTrue(output.contains("password"));
        assertTrue(output.contains("<redacted>"));
        assertFalse(output.contains("super-secret"));
    }


    @Test
    public void testOutputRedactsSensitiveMapEntries() {
        Map<String, String> values = new HashMap<>();
        values.put("vaultToken", "super-secret");
        values.put("visible", "value");

        String output = Output.format("values", values);

        assertTrue(output.contains("vaultToken"));
        assertTrue(output.contains("<redacted>"));
        assertTrue(output.contains("visible"));
        assertFalse(output.contains("super-secret"));
    }


    @Test
    public void testOutputRedactsSensitiveRootVariable() {
        String output = Output.format("apiToken", "super-secret");

        assertTrue(output.contains("apiToken"));
        assertTrue(output.contains("<redacted>"));
        assertFalse(output.contains("super-secret"));
    }


    @Test
    public void testOutputRedactsSensitiveSectionContent() {
        Map<String, String> values = new HashMap<>();
        values.put("visible", "super-secret");

        String output = Output.formatSection("vaultSecrets", values);

        assertTrue(output.contains("vaultSecrets"));
        assertTrue(output.contains("<redacted>"));
        assertFalse(output.contains("super-secret"));
    }

    private static class SecretCarrier {
        @Sensitive
        private final String password = "super-secret";
    }
}
