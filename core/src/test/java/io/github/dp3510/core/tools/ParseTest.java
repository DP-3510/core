package io.github.dp3510.core.tools;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.tools.debugging.ProcessingResult;
import org.junit.jupiter.api.Test;

public class ParseTest {

    @Test
    public void testBooleanDefaultIsUsedWhenMissing() {
        ProcessingResult<Boolean> result = Parse.toBoolean("TEST_BOOLEAN", null, true);

        assertTrue(result.getSuccess());
        assertTrue(result.getData());
    }

    @Test
    public void testBooleanRejectsInvalidValue() {
        ProcessingResult<Boolean> result = Parse.toBoolean("TEST_BOOLEAN", "yes");

        assertFalse(result.getSuccess());
    }

    @Test
    public void testPortDefaultIsUsedWhenMissing() {
        ProcessingResult<Integer> result = Parse.toPort("TEST_PORT", null, 8080);

        assertTrue(result.getSuccess());
        assertEquals(8080, result.getData());
    }

    @Test
    public void testPortRejectsOutOfRangeValue() {
        ProcessingResult<Integer> result = Parse.toPort("TEST_PORT", "65536");

        assertFalse(result.getSuccess());
    }

    @Test
    public void testLongDefaultIsUsedWhenMissing() {
        ProcessingResult<Long> result = Parse.toLong("TEST_LONG", "", 30000);

        assertTrue(result.getSuccess());
        assertEquals(30000L, result.getData());
    }

    @Test
    public void testStringDefaultIsUsedWhenMissing() {
        ProcessingResult<String> result = Parse.toString("TEST_STRING", null, "default");

        assertTrue(result.getSuccess());
        assertEquals("default", result.getData());
    }
}
