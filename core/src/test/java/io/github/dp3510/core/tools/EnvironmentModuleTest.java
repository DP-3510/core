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

    // lifecycle-hardening c-07 — LxEnvironmentInt.getSecretCharArray: the
    // secret-safe char[] seam; the backing String stays in the env
    // snapshot (documented JVM residual), the returned array is owned by
    // the caller
    @Test
    public void testGetSecretCharArrayReturnsValueChars() {
        Map<String, String> values = new HashMap<>();
        values.put("TEST_SECRET", "s3cr3t");

        LxEnvironmentInt environment = EnvironmentModule.of(values);

        ProcessingResult<char[]> result = environment.getSecretCharArray("TEST_SECRET");

        assertTrue(result.getSuccess());
        assertArrayEquals("s3cr3t".toCharArray(), result.getData());

        // the caller owns the array — mutating it must not corrupt the
        // environment snapshot
        result.getData()[0] = 'X';
        assertEquals("s3cr3t", environment.get("TEST_SECRET"));
    }

    @Test
    public void testGetSecretCharArrayFailsForMissingAndEmptyKeys() {
        Map<String, String> values = new HashMap<>();
        values.put("EMPTY_SECRET", "");

        LxEnvironmentInt environment = EnvironmentModule.of(values);

        assertFalse(environment.getSecretCharArray("MISSING_SECRET").getSuccess());
        assertFalse(environment.getSecretCharArray("EMPTY_SECRET").getSuccess());
        assertFalse(environment.getSecretCharArray(null).getSuccess());
    }

    // secret-zero s4 — EnvironmentModule.system() excludes declared
    // secret keys from the snapshot; reads route through
    // readSecretCharArray (live probe for excluded keys, snapshot
    // otherwise). The package-private system(Map, Set) seam injects the
    // source map so tests never depend on the real process env.
    @Test
    public void testSystemSnapshotExcludesDeclaredSecretKeys() {
        Map<String, String> source = new HashMap<>();
        source.put("PLAIN_KEY", "plain-value");
        source.put("VAULT_MODULE_SECRET_PATH", "secret/data/test");
        source.put("VAULT_MODULE_SECRET_TOKEN", "vault-token");
        source.put("NETWORK_MODULE_KEY_STORE_PWD", "key-pwd");
        source.put("NETWORK_MODULE_TRUST_STORE_PWD", "trust-pwd");

        LxEnvironmentInt environment = EnvironmentModule.system(source, SecretEnvKeys.DECLARED_SECRET_ENV_KEYS);

        // excluded keys behave as ABSENT across every snapshot read
        for (String secretKey : SecretEnvKeys.DECLARED_SECRET_ENV_KEYS) {
            assertNull(environment.get(secretKey), secretKey);
            assertFalse(environment.isSet(secretKey), secretKey);
            assertFalse(environment.asMap().containsKey(secretKey), secretKey);
            assertFalse(environment.parseString(secretKey).getSuccess(), secretKey);
            assertFalse(environment.parseCharArray(secretKey).getSuccess(), secretKey);
            assertFalse(environment.getSecretCharArray(secretKey).getSuccess(), secretKey);
        }

        // non-secret keys are untouched
        assertEquals("plain-value", environment.get("PLAIN_KEY"));
        assertTrue(environment.isSet("PLAIN_KEY"));
        assertEquals("plain-value", environment.parseString("PLAIN_KEY").getData());
    }

    @Test
    public void testSystemSnapshotWithEmptyExclusionSetKeepsAllKeys() {
        Map<String, String> source = new HashMap<>();
        source.put("VAULT_MODULE_SECRET_PATH", "secret/data/test");

        LxEnvironmentInt environment = EnvironmentModule.system(source, new HashSet<>());

        assertEquals("secret/data/test", environment.get("VAULT_MODULE_SECRET_PATH"));
    }

    @Test
    public void testOfEnvironmentIsTrustedVerbatim() {
        // of() maps carry no exclusion set: injected secret keys stay in
        // the snapshot and resolve through the snapshot branch — this is
        // what keeps every existing loader/builder test working
        Map<String, String> values = new HashMap<>();
        values.put("NETWORK_MODULE_KEY_STORE_PWD", "injected-pwd");

        LxEnvironmentInt environment = EnvironmentModule.of(values);

        assertEquals("injected-pwd", environment.get("NETWORK_MODULE_KEY_STORE_PWD"));
        assertTrue(environment.readSecretCharArray("NETWORK_MODULE_KEY_STORE_PWD").getSuccess());
        assertArrayEquals("injected-pwd".toCharArray(),
            environment.readSecretCharArray("NETWORK_MODULE_KEY_STORE_PWD").getData());
    }

    @Test
    public void testWithPreservesExclusionSet() {
        Map<String, String> source = new HashMap<>();
        source.put("PLAIN_KEY", "plain-value");
        source.put("VAULT_MODULE_SECRET_TOKEN", "vault-token");

        Map<String, String> extra = new HashMap<>();
        extra.put("OTHER_KEY", "other");

        LxEnvironmentInt environment = EnvironmentModule.system(source, SecretEnvKeys.DECLARED_SECRET_ENV_KEYS)
            .with("NEW_KEY", "new-value")
            .withAll(extra);

        // the derived snapshot still excludes the declared secret key
        assertFalse(environment.asMap().containsKey("VAULT_MODULE_SECRET_TOKEN"));
        assertNull(environment.get("VAULT_MODULE_SECRET_TOKEN"));
        assertEquals("new-value", environment.get("NEW_KEY"));
        assertEquals("other", environment.get("OTHER_KEY"));
    }

    @Test
    public void testWithSecretKeyOverrideWinsOverLiveProbe() {
        // runtime override of a declared secret key: String-typed by
        // LxEnvironmentInt.with (BC-forced) — documented residual; the
        // override branch of readSecretCharArray must serve it
        Map<String, String> source = new HashMap<>();
        source.put("VAULT_MODULE_SECRET_TOKEN", "live-token");

        LxEnvironmentInt environment = EnvironmentModule.system(source, SecretEnvKeys.DECLARED_SECRET_ENV_KEYS)
            .with("VAULT_MODULE_SECRET_TOKEN", "override-token");

        // the override IS visible through the snapshot reads (explicit
        // operator-provided value) and through readSecretCharArray
        assertEquals("override-token", environment.get("VAULT_MODULE_SECRET_TOKEN"));
        assertTrue(environment.isOverridden("VAULT_MODULE_SECRET_TOKEN"));

        ProcessingResult<char[]> secret = environment.readSecretCharArray("VAULT_MODULE_SECRET_TOKEN");
        assertTrue(secret.getSuccess(), secret.getMessage());
        assertArrayEquals("override-token".toCharArray(), secret.getData());
    }

    // secret-zero s4 review O1: with(key, null) on a DECLARED secret key
    // marks the key overridden while REMOVING the value — the override
    // branch of readSecretCharArray wins and reports missing instead of
    // falling through to the live probe. This is the documented
    // "explicit unset shadows live env" edge: an operator who clears a
    // secret env override also hides the live process value from the
    // secret-grade read.
    @Test
    public void testWithNullValueOnSecretKeyShadowsLiveProbe() {
        Map<String, String> source = new HashMap<>();
        source.put("VAULT_MODULE_SECRET_TOKEN", "live-token");

        LxEnvironmentInt environment = EnvironmentModule.system(source, SecretEnvKeys.DECLARED_SECRET_ENV_KEYS)
            .with("VAULT_MODULE_SECRET_TOKEN", null);

        // the key IS marked overridden (with() adds it unconditionally)
        // while its value was removed from the snapshot
        assertTrue(environment.isOverridden("VAULT_MODULE_SECRET_TOKEN"));
        assertNull(environment.get("VAULT_MODULE_SECRET_TOKEN"));
        assertFalse(environment.asMap().containsKey("VAULT_MODULE_SECRET_TOKEN"));

        // override branch wins over the excluded-key live probe — the
        // read reports missing rather than returning "live-token"
        ProcessingResult<char[]> secret = environment.readSecretCharArray("VAULT_MODULE_SECRET_TOKEN");
        assertFalse(secret.getSuccess(),
            "An explicit null override must shadow the live probe, not fall through to it.");
    }

    @Test
    public void testReadSecretCharArraySnapshotBranchForNonSecretKeys() {
        Map<String, String> values = new HashMap<>();
        values.put("NORMAL_KEY", "normal-value");

        LxEnvironmentInt environment = EnvironmentModule.of(values);

        ProcessingResult<char[]> result = environment.readSecretCharArray("NORMAL_KEY");

        assertTrue(result.getSuccess());
        assertArrayEquals("normal-value".toCharArray(), result.getData());
    }

    @Test
    public void testReadSecretCharArrayMissingKeyReturnsError() {
        LxEnvironmentInt environment = EnvironmentModule.of(new HashMap<String, String>());

        assertFalse(environment.readSecretCharArray("MISSING_KEY_XYZ").getSuccess());
        assertFalse(environment.readSecretCharArray(null).getSuccess());
    }

    @Test
    public void testSystemExclusionSetIsImmutableThroughWith() {
        Map<String, String> source = new HashMap<>();
        source.put("VAULT_MODULE_SECRET_PATH", "secret/data/test");

        LxEnvironmentInt environment = EnvironmentModule.system(source, SecretEnvKeys.DECLARED_SECRET_ENV_KEYS)
            .with("UNRELATED", "x");

        // even after unrelated overrides the secret key stays excluded
        assertFalse(environment.asMap().containsKey("VAULT_MODULE_SECRET_PATH"));
    }
}
