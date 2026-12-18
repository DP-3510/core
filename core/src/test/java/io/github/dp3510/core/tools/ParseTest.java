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

    @Test
    public void testBytesParsesPlainIntegerAsBytes() {
        ProcessingResult<Long> result = Parse.toBytes("TEST_BYTES", "1073741824");

        assertTrue(result.getSuccess());
        assertEquals(1073741824L, result.getData());
    }

    @Test
    public void testBytesParsesDecimalSuffixes() {
        assertEquals(512000L, Parse.toBytes("TEST_BYTES", "512KB").getData());
        assertEquals(1500000000L, Parse.toBytes("TEST_BYTES", "1.5GB").getData());
        assertEquals(500000000L, Parse.toBytes("TEST_BYTES", "0.5Gb").getData());
        assertEquals(2000000000L, Parse.toBytes("TEST_BYTES", "2GB").getData());
        assertEquals(1000000L, Parse.toBytes("TEST_BYTES", "1MB").getData());
    }

    @Test
    public void testBytesToleratesWhitespace() {
        assertEquals(2000000000L, Parse.toBytes("TEST_BYTES", " 2 GB ").getData());
        assertEquals(512000L, Parse.toBytes("TEST_BYTES", "512 kb").getData());
    }

    @Test
    public void testBytesRoundsFractionalBytesHalfUp() {
        // 0.0000001 KB = 0.0001 bytes -> rounds to 0
        assertEquals(0L, Parse.toBytes("TEST_BYTES", "0.0000001KB").getData());
        // 0.0015 KB = 1.5 bytes -> rounds half-up to 2
        assertEquals(2L, Parse.toBytes("TEST_BYTES", "0.0015KB").getData());
    }

    @Test
    public void testBytesRejectsInvalidValues() {
        assertFalse(Parse.toBytes("TEST_BYTES", "10XB").getSuccess());
        assertFalse(Parse.toBytes("TEST_BYTES", "10MBPS").getSuccess());
        assertFalse(Parse.toBytes("TEST_BYTES", "abc").getSuccess());
        assertFalse(Parse.toBytes("TEST_BYTES", "1.5").getSuccess());
        assertFalse(Parse.toBytes("TEST_BYTES", "-5").getSuccess());
        assertFalse(Parse.toBytes("TEST_BYTES", "-1GB").getSuccess());
        assertFalse(Parse.toBytes("TEST_BYTES", "").getSuccess());
        assertFalse(Parse.toBytes("TEST_BYTES", "   ").getSuccess());
        assertFalse(Parse.toBytes("TEST_BYTES", null).getSuccess());
        assertFalse(Parse.toBytes(null, "10MB").getSuccess());
        assertFalse(Parse.toBytes("TEST_BYTES", "99999999999999999999GB").getSuccess());
    }

    @Test
    public void testBytesDefaultIsUsedWhenMissing() {
        ProcessingResult<Long> result = Parse.toBytes("TEST_BYTES", null, 64000000L);

        assertTrue(result.getSuccess());
        assertEquals(64000000L, result.getData());
    }

    @Test
    public void testBytesParsesSuffixedValueWhenSet() {
        ProcessingResult<Long> result = Parse.toBytes("TEST_BYTES", "64MB", 0L);

        assertTrue(result.getSuccess());
        assertEquals(64000000L, result.getData());
    }
}
