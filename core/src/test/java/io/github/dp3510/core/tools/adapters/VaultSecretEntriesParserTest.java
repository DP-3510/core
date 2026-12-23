package io.github.dp3510.core.tools.adapters;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.ObjectMapper;
import io.github.dp3510.core.interfaces.environment.RemoteSecretEntry;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

// secret-zero s1: unit coverage for VaultSecretEntriesParser — the
// streaming [/data/data] extractor. Verifies char[]-only secret
// extraction (no JsonNode/asString on the value path), the absent-vs-
// empty node distinction, container-value skipping, malformed input,
// and the entry/value caps. Written per plan; execution deferred to the
// s7 test sweep.
public class VaultSecretEntriesParserTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static byte[] utf8(
        String json
    ) {
        return json.getBytes(StandardCharsets.UTF_8);
    }

    private static RemoteSecretEntry findEntry(
        List<RemoteSecretEntry> entries,
        String key
    ) {
        for (RemoteSecretEntry entry : entries) {
            if (key.equals(entry.key()))
                return entry;
        }
        return null;
    }

    private static String entryText(
        RemoteSecretEntry entry
    ) {
        return entry == null || entry.secret() == null
            ? null
            : new String(entry.secret());
    }

    private static void wipeAll(
        List<RemoteSecretEntry> entries
    ) {
        for (RemoteSecretEntry entry : entries)
            entry.wipe();
    }

    // HAPPY PATH — both required secrets plus extra fields are returned
    // as wipeable char[] entries
    @Test
    public void testParsesAllScalarEntries() {
        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER,
            utf8("{\"data\":{\"data\":{\"KEY_STORE_PWD\":\"key-secret\",\"TRUST_STORE_PWD\":\"trust-secret\",\"EXTRA_FIELD\":\"extra\"}},\"metadata\":{\"version\":1}}"));

        assertTrue(result.getSuccess(), result.getMessage());
        assertNotNull(result.getData());
        assertEquals(3, result.getData().size());
        assertEquals("key-secret", entryText(findEntry(result.getData(), "KEY_STORE_PWD")));
        assertEquals("trust-secret", entryText(findEntry(result.getData(), "TRUST_STORE_PWD")));
        assertEquals("extra", entryText(findEntry(result.getData(), "EXTRA_FIELD")));
        wipeAll(result.getData());
    }

    // field order inside [/data/data] must not matter
    @Test
    public void testFieldOrderIsIrrelevant() {
        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER,
            utf8("{\"data\":{\"data\":{\"TRUST_STORE_PWD\":\"trust-secret\",\"KEY_STORE_PWD\":\"key-secret\"}}}"));

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals(2, result.getData().size());
        assertEquals("key-secret", entryText(findEntry(result.getData(), "KEY_STORE_PWD")));
        assertEquals("trust-secret", entryText(findEntry(result.getData(), "TRUST_STORE_PWD")));
        wipeAll(result.getData());
    }

    // sibling fields of [/data/data] (metadata etc.) are skipped without
    // producing entries
    @Test
    public void testNonDataFieldsAreSkipped() {
        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER,
            utf8("{\"request_id\":\"req-1\",\"data\":{\"metadata\":{\"created_time\":\"2026-01-01\"},\"data\":{\"KEY_STORE_PWD\":\"key-secret\"}},\"lease_duration\":0}"));

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals(1, result.getData().size());
        assertEquals("key-secret", entryText(findEntry(result.getData(), "KEY_STORE_PWD")));
        wipeAll(result.getData());
    }

    // container values inside the secrets object carry no scalar secret —
    // they are skipped, never stringified
    @Test
    public void testContainerValuesAreSkipped() {
        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER,
            utf8("{\"data\":{\"data\":{\"KEY_STORE_PWD\":\"key-secret\",\"NESTED\":{\"a\":1},\"LIST\":[1,2],\"NULL_VAL\":null}}}"));

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals(1, result.getData().size());
        assertEquals("key-secret", entryText(findEntry(result.getData(), "KEY_STORE_PWD")));
        wipeAll(result.getData());
    }

    // escaped and non-ASCII content must be decoded into the char[]
    // exactly as a String round-trip would produce
    @Test
    public void testEscapedAndUnicodeValuesAreDecoded() {
        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER,
            utf8("{\"data\":{\"data\":{\"KEY_STORE_PWD\":\"line1\\nline2\\u00e4\"}}}"));

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals(1, result.getData().size());
        assertEquals("line1\nline2ä", entryText(findEntry(result.getData(), "KEY_STORE_PWD")));
        wipeAll(result.getData());
    }

    // numeric/boolean scalars are accepted as text (parity with the
    // legacy asString() behavior for non-string JSON scalars)
    @Test
    public void testNumericScalarValuesAreAccepted() {
        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER,
            utf8("{\"data\":{\"data\":{\"PORT\":8200,\"ENABLED\":true}}}"));

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("8200", entryText(findEntry(result.getData(), "PORT")));
        assertEquals("true", entryText(findEntry(result.getData(), "ENABLED")));
        wipeAll(result.getData());
    }

    // ABSENT vs EMPTY — a missing [/data/data] node yields success with
    // NULL data (legacy MissingNode parity); a present-but-empty object
    // yields success with an EMPTY list
    @Test
    public void testAbsentDataNodeYieldsNullData() {
        String[] absentBodies = {
            "{}",
            "{\"data\":{}}",
            "{\"data\":{\"metadata\":{}}}",
            "{\"data\":{\"data\":null}}",
            "{\"data\":{\"data\":[]}}",
            "[]",
            "\"just-a-string\"",
            "123",
            "null"
        };

        for (String body : absentBodies) {
            ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
                MAPPER, utf8(body));

            assertTrue(result.getSuccess(), "body [" + body + "] must parse: " + result.getMessage());
            assertNull(result.getData(), "body [" + body + "] must yield NULL data (absent [/data/data])");
        }
    }

    @Test
    public void testEmptyDataNodeYieldsEmptyList() {
        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER, utf8("{\"data\":{\"data\":{}}}"));

        assertTrue(result.getSuccess(), result.getMessage());
        assertNotNull(result.getData());
        assertTrue(result.getData().isEmpty());
    }

    // MALFORMED input must fail with a static-message error — never
    // parser exception text that could embed document fragments
    @Test
    public void testMalformedJsonFailsWithStaticMessage() {
        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER, utf8("this-is-not-json"));

        assertFalse(result.getSuccess());
        String message = result.getMessage() == null ? "" : result.getMessage();
        assertFalse(message.contains("this-is-not-json"), message);
        assertTrue(message.contains("Exception while parsing the Vault response"), message);
    }

    @Test
    public void testTruncatedJsonFails() {
        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER, utf8("{\"data\":{\"data\":{\"KEY_STORE_PWD\":\"key-secret\""));

        assertFalse(result.getSuccess());
    }

    // CAPS — more than MAX_SECRET_ENTRIES scalar fields fails fast
    @Test
    public void testEntryCountCapFails() {
        StringBuilder json = new StringBuilder("{\"data\":{\"data\":{");
        for (int i = 0; i < VaultSecretEntriesParser.MAX_SECRET_ENTRIES + 1; i++) {
            if (i > 0)
                json.append(',');
            json.append("\"K").append(i).append("\":\"v").append(i).append("\"");
        }
        json.append("}}}");

        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER, json.toString().getBytes(StandardCharsets.UTF_8));

        assertFalse(result.getSuccess());
        String message = result.getMessage() == null ? "" : result.getMessage();
        assertTrue(message.contains("secret entries"), message);
        assertFalse(message.contains("\"K0\""), "cap error must not echo document content: " + message);
    }

    // a single value longer than MAX_SECRET_VALUE_CHARS fails fast
    @Test
    public void testValueLengthCapFails() {
        char[] longValue = new char[VaultSecretEntriesParser.MAX_SECRET_VALUE_CHARS + 1];
        java.util.Arrays.fill(longValue, 'x');
        String json = "{\"data\":{\"data\":{\"KEY_STORE_PWD\":\"" + new String(longValue) + "\"}}}";

        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER, json.getBytes(StandardCharsets.UTF_8));

        assertFalse(result.getSuccess());
        String message = result.getMessage() == null ? "" : result.getMessage();
        assertTrue(message.contains("characters"), message);
    }

    // a value exactly at the cap is accepted
    @Test
    public void testValueAtCapIsAccepted() {
        char[] maxValue = new char[VaultSecretEntriesParser.MAX_SECRET_VALUE_CHARS];
        java.util.Arrays.fill(maxValue, 'y');
        String json = "{\"data\":{\"data\":{\"KEY_STORE_PWD\":\"" + new String(maxValue) + "\"}}}";

        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER, json.getBytes(StandardCharsets.UTF_8));

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals(VaultSecretEntriesParser.MAX_SECRET_VALUE_CHARS,
            findEntry(result.getData(), "KEY_STORE_PWD").secret().length);
        wipeAll(result.getData());
    }

    // ENTRY WIPE CONTRACT — RemoteSecretEntry.wipe() zeroes the char[]
    // and drops the reference; idempotent
    @Test
    public void testEntryWipeZeroesSecret() {
        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER, utf8("{\"data\":{\"data\":{\"KEY_STORE_PWD\":\"key-secret\"}}}"));

        assertTrue(result.getSuccess(), result.getMessage());
        RemoteSecretEntry entry = result.getData().get(0);
        char[] secret = entry.secret();
        assertNotNull(secret);

        entry.wipe();
        assertNull(entry.secret());
        for (int i = 0; i < secret.length; i++)
            assertEquals('\0', secret[i], "entry char[] must be wiped at index [" + i + "]");

        // idempotent — second wipe is a no-op
        entry.wipe();
        assertNull(entry.secret());
    }

    // DOCUMENTED RESIDUAL (s1 review L1): the parser returns success at
    // the secrets object's END_OBJECT without draining the document
    // tail — trailing bytes or unclosed ancestor braces are accepted
    // where the legacy readTree rejected them. This is deliberate at
    // the spec trust level (TLS + token, size-bounded body): the
    // extracted values are exactly what Vault sent. This test PINS the
    // current contract so a future drain-to-EOF hardening is a
    // deliberate, reviewed change — not a silent behavior drift.
    @Test
    public void testTrailingBytesAfterSecretsObjectAreTolerated() {
        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER,
            utf8("{\"data\":{\"data\":{\"KEY_STORE_PWD\":\"key-secret\"}}} trailing-garbage-not-json"));

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals(1, result.getData().size());
        assertEquals("key-secret", entryText(findEntry(result.getData(), "KEY_STORE_PWD")));
        wipeAll(result.getData());
    }

    // duplicate keys: both entries are returned (the loader applies
    // last-wins, mirroring JsonNode semantics)
    @Test
    public void testDuplicateKeysProduceBothEntries() {
        ProcessingResult<List<RemoteSecretEntry>> result = VaultSecretEntriesParser.parseSecretEntries(
            MAPPER, utf8("{\"data\":{\"data\":{\"KEY_STORE_PWD\":\"first\",\"KEY_STORE_PWD\":\"second\"}}}"));

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals(2, result.getData().size());
        wipeAll(result.getData());
    }
}
