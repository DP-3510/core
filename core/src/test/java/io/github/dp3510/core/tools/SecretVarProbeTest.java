package io.github.dp3510.core.tools;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

// secret-zero s4: byte-level coverage for the /proc/self/environ probe —
// NUL-separated KEY=value parsing into char[], trailing-NUL tolerance,
// duplicate-key first-wins, readable-proc-miss -> error WITHOUT getenv
// fallback, proc-unreadable -> getenv fallback, and buffer wipe discipline
public class SecretVarProbeTest {

    private static final String SECRET_KEY = "TEST_SECRET_PROBE_KEY";
    private static final String SECRET_VALUE = "pr0be-s3cret-value";

    private static byte[] environ(
        String... entries
    ) {
        String joined = String.join("\0", entries);
        return joined.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] environWithTrailingNul(
        String... entries
    ) {
        String joined = String.join("\0", entries) + "\0";
        return joined.getBytes(StandardCharsets.UTF_8);
    }

    // PARSING — primary /proc path via the fixture-byte seam
    @Test
    public void testParsesKeyValueEntryIntoCharArray() {
        byte[] fixture = environWithTrailingNul("OTHER=1", SECRET_KEY + "=" + SECRET_VALUE, "TAIL=x");

        ProcessingResult<char[]> result = SecretVarProbe.parseEnvironBytes(fixture, SECRET_KEY);

        assertTrue(result.getSuccess(), result.getMessage());
        assertArrayEquals(SECRET_VALUE.toCharArray(), result.getData());
    }

    @Test
    public void testParsesLastEntryWithoutTrailingNul() {
        // r1 edge case: the final /proc entry may lack the terminating NUL
        byte[] fixture = environ("OTHER=1", SECRET_KEY + "=" + SECRET_VALUE);

        ProcessingResult<char[]> result = SecretVarProbe.parseEnvironBytes(fixture, SECRET_KEY);

        assertTrue(result.getSuccess(), result.getMessage());
        assertArrayEquals(SECRET_VALUE.toCharArray(), result.getData());
    }

    @Test
    public void testParsesSingleUnterminatedEntry() {
        byte[] fixture = (SECRET_KEY + "=" + SECRET_VALUE).getBytes(StandardCharsets.UTF_8);

        ProcessingResult<char[]> result = SecretVarProbe.parseEnvironBytes(fixture, SECRET_KEY);

        assertTrue(result.getSuccess(), result.getMessage());
        assertArrayEquals(SECRET_VALUE.toCharArray(), result.getData());
    }

    @Test
    public void testDuplicateKeyFirstOccurrenceWins() {
        // r1 edge case: exec'd var merges can repeat a key — FIRST wins
        byte[] fixture = environWithTrailingNul(
            SECRET_KEY + "=first-value",
            "OTHER=1",
            SECRET_KEY + "=second-value");

        ProcessingResult<char[]> result = SecretVarProbe.parseEnvironBytes(fixture, SECRET_KEY);

        assertTrue(result.getSuccess(), result.getMessage());
        assertArrayEquals("first-value".toCharArray(), result.getData());
    }

    @Test
    public void testValueMayContainEqualsSigns() {
        // the separator is the FIRST '=' after the key — additional '='
        // bytes are part of the value (base64/padding-style secrets)
        byte[] fixture = environWithTrailingNul("OTHER=1", SECRET_KEY + "=abc=def=ghi");

        ProcessingResult<char[]> result = SecretVarProbe.parseEnvironBytes(fixture, SECRET_KEY);

        assertTrue(result.getSuccess(), result.getMessage());
        assertArrayEquals("abc=def=ghi".toCharArray(), result.getData());
    }

    @Test
    public void testUtf8ValueDecodesIntoCharArray() {
        // non-ASCII secret bytes decode UTF-8 into the caller-owned
        // char[] — the proc path never routes the value through String
        String utf8Value = "päss-wörd-€";
        byte[] fixture = environWithTrailingNul(SECRET_KEY + "=" + utf8Value);

        ProcessingResult<char[]> result = SecretVarProbe.parseEnvironBytes(fixture, SECRET_KEY);

        assertTrue(result.getSuccess(), result.getMessage());
        assertArrayEquals(utf8Value.toCharArray(), result.getData());
    }

    @Test
    public void testMissingKeyReturnsErrorWithoutGetvarFallback() {
        // r1 edge case: a READABLE proc environ is authoritative — PATH is
        // present in the real process variables, yet a fixture that lacks it
        // must produce the missing-key error with NO getenv fallback
        assumeTrue(System.getenv("PATH") != null, "PATH must exist in the real process variables for this leg");

        byte[] fixture = environWithTrailingNul("UNRELATED=value");

        ProcessingResult<char[]> result = SecretVarProbe.parseEnvironBytes(fixture, "PATH");

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("PATH"), result.getMessage());
    }

    @Test
    public void testMissingKeyOnEmptyAndNullFixtures() {
        assertFalse(SecretVarProbe.parseEnvironBytes(new byte[0], SECRET_KEY).getSuccess());
        assertFalse(SecretVarProbe.parseEnvironBytes(null, SECRET_KEY).getSuccess());
    }

    @Test
    public void testEmptyValueReturnsError() {
        byte[] fixture = environWithTrailingNul(SECRET_KEY + "=");

        ProcessingResult<char[]> result = SecretVarProbe.parseEnvironBytes(fixture, SECRET_KEY);

        assertFalse(result.getSuccess());
    }

    @Test
    public void testMalformedEntriesAreSkipped() {
        // entries without '=', empty names and bare separators must not
        // break the scan or produce false matches
        byte[] fixture = environWithTrailingNul("=empty-name", "NOEQUALS", SECRET_KEY + "=" + SECRET_VALUE);

        ProcessingResult<char[]> result = SecretVarProbe.parseEnvironBytes(fixture, SECRET_KEY);

        assertTrue(result.getSuccess(), result.getMessage());
        assertArrayEquals(SECRET_VALUE.toCharArray(), result.getData());
    }

    @Test
    public void testKeyMatchIsExactNotPrefix() {
        byte[] fixture = environWithTrailingNul(SECRET_KEY + "_SUFFIX=" + SECRET_VALUE, "OTHER=1");

        ProcessingResult<char[]> result = SecretVarProbe.parseEnvironBytes(fixture, SECRET_KEY);

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNullAndEmptyKeyRejected() {
        byte[] fixture = environWithTrailingNul(SECRET_KEY + "=" + SECRET_VALUE);

        assertFalse(SecretVarProbe.parseEnvironBytes(fixture, null).getSuccess());
        assertFalse(SecretVarProbe.parseEnvironBytes(fixture, "").getSuccess());
        assertFalse(SecretVarProbe.fetchCharArray(null).getSuccess());
        assertFalse(SecretVarProbe.fetchCharArray("").getSuccess());
    }

    // WIPE DISCIPLINE — the fixture-byte seam wipes the environ block on
    // ALL paths, mirroring the real fetchCharArray finally-wipe
    @Test
    public void testFixtureBytesAreWipedOnSuccess() {
        byte[] fixture = environWithTrailingNul(SECRET_KEY + "=" + SECRET_VALUE);

        ProcessingResult<char[]> result = SecretVarProbe.fetchCharArray(SECRET_KEY, fixture);

        assertTrue(result.getSuccess(), result.getMessage());
        for (byte b : fixture)
            assertEquals((byte) 0, b, "The environ byte[] must be fully wiped after the probe.");
    }

    @Test
    public void testFixtureBytesAreWipedOnMiss() {
        byte[] fixture = environWithTrailingNul("OTHER=1");

        ProcessingResult<char[]> result = SecretVarProbe.fetchCharArray("MISSING_KEY_XYZ", fixture);

        assertFalse(result.getSuccess());
        for (byte b : fixture)
            assertEquals((byte) 0, b, "The environ byte[] must be wiped even on a miss.");
    }

    // RESULT OWNERSHIP — the returned char[] is caller-owned and must
    // NOT be wiped by the probe
    @Test
    public void testReturnedCharArraySurvivesProbe() {
        byte[] fixture = environWithTrailingNul(SECRET_KEY + "=" + SECRET_VALUE);

        ProcessingResult<char[]> result = SecretVarProbe.fetchCharArray(SECRET_KEY, fixture);

        assertTrue(result.getSuccess(), result.getMessage());
        assertArrayEquals(SECRET_VALUE.toCharArray(), result.getData());
    }

    // GETENV FALLBACK — the non-/proc path converts the transient String
    // to char[]; exercised directly because /proc readability cannot be
    // forced off in a unit test
    @Test
    public void testGetvarFallbackReturnsCharArray() {
        assumeTrue(System.getenv("PATH") != null, "PATH must exist in the real process variables for this leg");

        ProcessingResult<char[]> result = SecretVarProbe.fetchFromGetenv("PATH");

        assertTrue(result.getSuccess(), result.getMessage());
        assertTrue(result.getData().length > 0);
        // caller-owned array — wipe it like production consumers do
        Arrays.fill(result.getData(), '\0');
    }

    @Test
    public void testGetvarFallbackMissingKeyReturnsError() {
        ProcessingResult<char[]> result = SecretVarProbe.fetchFromGetenv("DEFINITELY_MISSING_SECRET_VAR_KEY_XYZ");

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("DEFINITELY_MISSING_SECRET_VAR_KEY_XYZ"), result.getMessage());
    }

    // REAL-PATH SMOKE — on Linux hosts the real /proc read must resolve a
    // guaranteed-present non-secret key; skipped elsewhere
    @Test
    public void testRealProcPathResolvesPath() {
        assumeTrue(Files_isReadableProcEnviron(), "/proc/self/environ is not readable on this host");
        assumeTrue(System.getenv("PATH") != null, "PATH must exist in the real process variables for this leg");

        ProcessingResult<char[]> result = SecretVarProbe.fetchCharArray("PATH");

        assertTrue(result.getSuccess(), result.getMessage());
        assertTrue(result.getData().length > 0);
        Arrays.fill(result.getData(), '\0');
    }

    private static boolean Files_isReadableProcEnviron() {
        try {
            return java.nio.file.Files.isReadable(java.nio.file.Path.of("/proc/self/environ"));
        }
        catch (Exception e) {
            return false;
        }
    }

    // EXISTS — byte-level existence checks mirror the same parser
    @Test
    public void testExistsInBytes() {
        byte[] fixture = environWithTrailingNul("OTHER=1", SECRET_KEY + "=" + SECRET_VALUE);

        assertTrue(SecretVarProbe.existsInBytes(fixture, SECRET_KEY));
        assertFalse(SecretVarProbe.existsInBytes(fixture, "MISSING_KEY_XYZ"));
        assertFalse(SecretVarProbe.existsInBytes(null, SECRET_KEY));
        assertFalse(SecretVarProbe.existsInBytes(fixture, null));
    }

    @Test
    public void testExistsInBytesWithoutTrailingNul() {
        byte[] fixture = environ("OTHER=1", SECRET_KEY + "=" + SECRET_VALUE);

        assertTrue(SecretVarProbe.existsInBytes(fixture, SECRET_KEY));
    }
}
