package io.github.dp3510.core.builders.env.modules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.SecurityModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

public class SecurityModuleBuilderTest {

    @Test
    public void testSecurityModuleUsesDefaults() {

        ProcessingResult<SecurityModule> result = new SecurityModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertEquals(32, result.getData().SECURITY_TOKEN_SECRET_LENGTH_CHARS);
        assertEquals(16, result.getData().SECURITY_TOKEN_ID_GENERATION_ATTEMPTS);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testSecurityModuleUsesExplicitValues() {
        HashMap<String, String> values = new HashMap<>();
        values.put("SECURITY_TOKEN_SECRET_LENGTH_CHARS", "48");
        values.put("SECURITY_TOKEN_ID_GENERATION_ATTEMPTS", "32");

        ProcessingResult<SecurityModule> result = new SecurityModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(48, result.getData().SECURITY_TOKEN_SECRET_LENGTH_CHARS);
        assertEquals(32, result.getData().SECURITY_TOKEN_ID_GENERATION_ATTEMPTS);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testSecretLengthBelowMinimumFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("SECURITY_TOKEN_SECRET_LENGTH_CHARS", "15");

        ProcessingResult<SecurityModule> result = new SecurityModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testZeroSecretLengthFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("SECURITY_TOKEN_SECRET_LENGTH_CHARS", "0");

        ProcessingResult<SecurityModule> result = new SecurityModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testMinimumSecretLengthIsAccepted() {
        HashMap<String, String> values = new HashMap<>();
        values.put("SECURITY_TOKEN_SECRET_LENGTH_CHARS", "16");

        ProcessingResult<SecurityModule> result = new SecurityModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(16, result.getData().SECURITY_TOKEN_SECRET_LENGTH_CHARS);
    }

    @Test
    public void testZeroIdGenerationAttemptsFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("SECURITY_TOKEN_ID_GENERATION_ATTEMPTS", "0");

        ProcessingResult<SecurityModule> result = new SecurityModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNegativeIdGenerationAttemptsFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("SECURITY_TOKEN_ID_GENERATION_ATTEMPTS", "-1");

        ProcessingResult<SecurityModule> result = new SecurityModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testUnparsableValueFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("SECURITY_TOKEN_SECRET_LENGTH_CHARS", "abc");

        ProcessingResult<SecurityModule> result = new SecurityModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNoArgConstructorExposesSafeDefaults() {

        SecurityModule module = new SecurityModule();

        assertFalse(module.ARE_SET);
        assertEquals(32, module.SECURITY_TOKEN_SECRET_LENGTH_CHARS);
        assertEquals(16, module.SECURITY_TOKEN_ID_GENERATION_ATTEMPTS);
    }
}
