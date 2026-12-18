package io.github.dp3510.core.tools;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

public class EnvironmentModuleTest {

    @Test
    public void testTypedEnvironmentParsing() {
        Map<String, String> values = new HashMap<>();
        values.put("TEST_STRING", "value");
        values.put("TEST_BOOLEAN", "true");
        values.put("TEST_INT", "42");
        values.put("TEST_PORT", "8080");
        values.put("TEST_LONG", "30000");
        values.put("TEST_BYTES", "1.5GB");
        values.put("TEST_SECRET", "secret");

        LxEnvironmentInt environment = EnvironmentModule.of(values);

        assertEquals("value", environment.parseString("TEST_STRING").getData());
        assertTrue(environment.parseBoolean("TEST_BOOLEAN").getData());
        assertEquals(42, environment.parseInt("TEST_INT").getData());
        assertEquals(8080, environment.parsePort("TEST_PORT").getData());
        assertEquals(30000L, environment.parseLong("TEST_LONG").getData());
        assertEquals(1500000000L, environment.parseBytes("TEST_BYTES").getData());
        assertArrayEquals("secret".toCharArray(), environment.parseCharArray("TEST_SECRET").getData());
    }

    @Test
    public void testTypedEnvironmentDefaults() {
        LxEnvironmentInt environment = EnvironmentModule.of(new HashMap<String, String>());

        assertEquals("default", environment.parseString("MISSING_STRING", "default").getData());
        assertTrue(environment.parseBoolean("MISSING_BOOLEAN", true).getData());
        assertEquals(10, environment.parseInt("MISSING_INT", 10).getData());
        assertEquals(8080, environment.parsePort("MISSING_PORT", 8080).getData());
        assertEquals(30000L, environment.parseLong("MISSING_LONG", 30000L).getData());
        assertEquals(64000000L, environment.parseBytes("MISSING_BYTES", 64000000L).getData());
    }

    @Test
    public void testTypedEnvironmentBytesValidationFailure() {
        Map<String, String> values = new HashMap<>();
        values.put("TEST_BYTES", "10XB");

        ProcessingResult<Long> result = EnvironmentModule.of(values).parseBytes("TEST_BYTES");

        assertFalse(result.getSuccess());
    }

    @Test
    public void testTypedEnvironmentValidationFailure() {
        Map<String, String> values = new HashMap<>();
        values.put("TEST_BOOLEAN", "yes");

        ProcessingResult<Boolean> result = EnvironmentModule.of(values).parseBoolean("TEST_BOOLEAN");

        assertFalse(result.getSuccess());
    }

    @Test
    public void testEnvironmentIsSet() {
        Map<String, String> values = new HashMap<>();
        values.put("SET_VALUE", "value");
        values.put("EMPTY_VALUE", "");

        LxEnvironmentInt environment = EnvironmentModule.of(values);

        assertTrue(environment.isSet("SET_VALUE"));
        assertFalse(environment.isSet("EMPTY_VALUE"));
        assertFalse(environment.isSet("MISSING_VALUE"));
        assertFalse(environment.isSet(null));
    }

    @Test
    public void testSystemEnvironmentHasNoOverriddenKeys() {
        LxEnvironmentInt environment = EnvironmentModule.system();

        assertFalse(environment.isOverridden("PATH"));
        assertFalse(environment.isOverridden("DEFINITELY_MISSING_ENV_KEY"));
        assertFalse(environment.isOverridden(null));
        assertTrue(environment.fetchOverriddenKeys().isEmpty());
    }

    @Test
    public void testOfEnvironmentHasNoOverriddenKeys() {
        Map<String, String> values = new HashMap<>();
        values.put("TEST_VALUE", "value");

        LxEnvironmentInt environment = EnvironmentModule.of(values);

        assertFalse(environment.isOverridden("TEST_VALUE"));
        assertTrue(environment.fetchOverriddenKeys().isEmpty());
    }

    @Test
    public void testWithMarksOnlyItsKeyAsOverridden() {
        LxEnvironmentInt environment = EnvironmentModule.of(new HashMap<String, String>())
            .with("FIRST_KEY", "first")
            .with("SECOND_KEY", "second");

        assertTrue(environment.isOverridden("FIRST_KEY"));
        assertTrue(environment.isOverridden("SECOND_KEY"));
        assertFalse(environment.isOverridden("THIRD_KEY"));
        assertFalse(environment.isOverridden(null));

        Set<String> overriddenKeys = environment.fetchOverriddenKeys();
        assertEquals(2, overriddenKeys.size());
        assertTrue(overriddenKeys.contains("FIRST_KEY"));
        assertTrue(overriddenKeys.contains("SECOND_KEY"));
    }

    @Test
    public void testWithAllUnionsOverriddenKeys() {
        Map<String, String> firstOverrides = new HashMap<>();
        firstOverrides.put("FIRST_KEY", "first");

        Map<String, String> secondOverrides = new HashMap<>();
        secondOverrides.put("SECOND_KEY", "second");
        secondOverrides.put("FIRST_KEY", "first-updated");

        LxEnvironmentInt environment = EnvironmentModule.of(new HashMap<String, String>())
            .withAll(firstOverrides)
            .withAll(secondOverrides);

        assertEquals("first-updated", environment.get("FIRST_KEY"));
        assertEquals("second", environment.get("SECOND_KEY"));
        assertTrue(environment.isOverridden("FIRST_KEY"));
        assertTrue(environment.isOverridden("SECOND_KEY"));

        Set<String> overriddenKeys = environment.fetchOverriddenKeys();
        assertEquals(2, overriddenKeys.size());
    }

    @Test
    public void testFetchOverriddenKeysReturnsImmutableCopy() {
        LxEnvironmentInt environment = EnvironmentModule.of(new HashMap<String, String>())
            .with("TEST_KEY", "value");

        Set<String> overriddenKeys = environment.fetchOverriddenKeys();

        assertThrows(UnsupportedOperationException.class, () -> overriddenKeys.add("NEW_KEY"));

        Set<String> mutatedCopy = new HashSet<>(overriddenKeys);
        mutatedCopy.add("NEW_KEY");
        assertFalse(environment.isOverridden("NEW_KEY"));
        assertEquals(1, environment.fetchOverriddenKeys().size());
    }

    @Test
    public void testWithNullKeyDoesNotMarkOverride() {
        LxEnvironmentInt environment = EnvironmentModule.of(new HashMap<String, String>())
            .with(null, "value");

        assertTrue(environment.fetchOverriddenKeys().isEmpty());
    }

    @Test
    public void testWithNullValueStillMarksOverride() {
        Map<String, String> values = new HashMap<>();
        values.put("REMOVED_KEY", "value");

        LxEnvironmentInt environment = EnvironmentModule.of(values)
            .with("REMOVED_KEY", null);

        assertNull(environment.get("REMOVED_KEY"));
        assertFalse(environment.asMap().containsKey("REMOVED_KEY"));
        assertTrue(environment.isOverridden("REMOVED_KEY"));
    }
}
