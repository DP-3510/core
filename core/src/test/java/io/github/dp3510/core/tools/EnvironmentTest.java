package io.github.dp3510.core.tools;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

public class EnvironmentTest {

    @Test
    public void testTypedEnvironmentParsing() {
        Map<String, String> values = new HashMap<>();
        values.put("TEST_STRING", "value");
        values.put("TEST_BOOLEAN", "true");
        values.put("TEST_INT", "42");
        values.put("TEST_PORT", "8080");
        values.put("TEST_LONG", "30000");
        values.put("TEST_SECRET", "secret");

        Environment environment = Environment.of(values);

        assertEquals("value", environment.parseString("TEST_STRING").getData());
        assertTrue(environment.parseBoolean("TEST_BOOLEAN").getData());
        assertEquals(42, environment.parseInt("TEST_INT").getData());
        assertEquals(8080, environment.parsePort("TEST_PORT").getData());
        assertEquals(30000L, environment.parseLong("TEST_LONG").getData());
        assertArrayEquals("secret".toCharArray(), environment.parseCharArray("TEST_SECRET").getData());
    }

    @Test
    public void testTypedEnvironmentDefaults() {
        Environment environment = Environment.of(new HashMap<String, String>());

        assertEquals("default", environment.parseString("MISSING_STRING", "default").getData());
        assertTrue(environment.parseBoolean("MISSING_BOOLEAN", true).getData());
        assertEquals(10, environment.parseInt("MISSING_INT", 10).getData());
        assertEquals(8080, environment.parsePort("MISSING_PORT", 8080).getData());
        assertEquals(30000L, environment.parseLong("MISSING_LONG", 30000L).getData());
    }

    @Test
    public void testTypedEnvironmentValidationFailure() {
        Map<String, String> values = new HashMap<>();
        values.put("TEST_BOOLEAN", "yes");

        ProcessingResult<Boolean> result = Environment.of(values).parseBoolean("TEST_BOOLEAN");

        assertFalse(result.getSuccess());
    }

    @Test
    public void testEnvironmentIsSet() {
        Map<String, String> values = new HashMap<>();
        values.put("SET_VALUE", "value");
        values.put("EMPTY_VALUE", "");

        Environment environment = Environment.of(values);

        assertTrue(environment.isSet("SET_VALUE"));
        assertFalse(environment.isSet("EMPTY_VALUE"));
        assertFalse(environment.isSet("MISSING_VALUE"));
        assertFalse(environment.isSet(null));
    }
}
