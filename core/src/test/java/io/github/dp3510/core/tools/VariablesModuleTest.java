package io.github.dp3510.core.tools;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

public class VariablesModuleTest {

    @Test
    public void testTypedVariablesParsing() {
        Map<String, String> values = new HashMap<>();
        values.put("TEST_STRING", "value");
        values.put("TEST_BOOLEAN", "true");
        values.put("TEST_INT", "42");
        values.put("TEST_PORT", "8080");
        values.put("TEST_LONG", "30000");
        values.put("TEST_BYTES", "1.5GB");
        values.put("TEST_SECRET", "secret");

        LxVariablesInt variables = VariablesModule.of(values);

        assertEquals("value", variables.parseString("TEST_STRING").getData());
        assertTrue(variables.parseBoolean("TEST_BOOLEAN").getData());
        assertEquals(42, variables.parseInt("TEST_INT").getData());
        assertEquals(8080, variables.parsePort("TEST_PORT").getData());
        assertEquals(30000L, variables.parseLong("TEST_LONG").getData());
        assertEquals(1500000000L, variables.parseBytes("TEST_BYTES").getData());
        assertArrayEquals("secret".toCharArray(), variables.parseCharArray("TEST_SECRET").getData());
    }

    @Test
    public void testTypedVariablesDefaults() {
        LxVariablesInt variables = VariablesModule.of(new HashMap<String, String>());

        assertEquals("default", variables.parseString("MISSING_STRING", "default").getData());
        assertTrue(variables.parseBoolean("MISSING_BOOLEAN", true).getData());
        assertEquals(10, variables.parseInt("MISSING_INT", 10).getData());
        assertEquals(8080, variables.parsePort("MISSING_PORT", 8080).getData());
        assertEquals(30000L, variables.parseLong("MISSING_LONG", 30000L).getData());
        assertEquals(64000000L, variables.parseBytes("MISSING_BYTES", 64000000L).getData());
    }

    @Test
    public void testTypedVariablesBytesValidationFailure() {
        Map<String, String> values = new HashMap<>();
        values.put("TEST_BYTES", "10XB");

        ProcessingResult<Long> result = VariablesModule.of(values).parseBytes("TEST_BYTES");

        assertFalse(result.getSuccess());
    }

    @Test
    public void testTypedVariablesValidationFailure() {
        Map<String, String> values = new HashMap<>();
        values.put("TEST_BOOLEAN", "yes");

        ProcessingResult<Boolean> result = VariablesModule.of(values).parseBoolean("TEST_BOOLEAN");

        assertFalse(result.getSuccess());
    }

    @Test
    public void testVariablesIsSet() {
        Map<String, String> values = new HashMap<>();
        values.put("SET_VALUE", "value");
        values.put("EMPTY_VALUE", "");

        LxVariablesInt variables = VariablesModule.of(values);

        assertTrue(variables.isSet("SET_VALUE"));
        assertFalse(variables.isSet("EMPTY_VALUE"));
        assertFalse(variables.isSet("MISSING_VALUE"));
        assertFalse(variables.isSet(null));
    }

    @Test
    public void testSystemVariablesHasNoOverriddenKeys() {
        LxVariablesInt variables = VariablesModule.system();

        assertFalse(variables.isOverridden("PATH"));
        assertFalse(variables.isOverridden("DEFINITELY_MISSING_ENV_KEY"));
        assertFalse(variables.isOverridden(null));
        assertTrue(variables.fetchOverriddenKeys().isEmpty());
    }

    @Test
    public void testOfVariablesHasNoOverriddenKeys() {
        Map<String, String> values = new HashMap<>();
        values.put("TEST_VALUE", "value");

        LxVariablesInt variables = VariablesModule.of(values);

        assertFalse(variables.isOverridden("TEST_VALUE"));
        assertTrue(variables.fetchOverriddenKeys().isEmpty());
    }

    @Test
    public void testWithMarksOnlyItsKeyAsOverridden() {
        LxVariablesInt variables = VariablesModule.of(new HashMap<String, String>())
            .with("FIRST_KEY", "first")
            .with("SECOND_KEY", "second");

        assertTrue(variables.isOverridden("FIRST_KEY"));
        assertTrue(variables.isOverridden("SECOND_KEY"));
        assertFalse(variables.isOverridden("THIRD_KEY"));
        assertFalse(variables.isOverridden(null));

        Set<String> overriddenKeys = variables.fetchOverriddenKeys();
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

        LxVariablesInt variables = VariablesModule.of(new HashMap<String, String>())
            .withAll(firstOverrides)
            .withAll(secondOverrides);

        assertEquals("first-updated", variables.get("FIRST_KEY"));
        assertEquals("second", variables.get("SECOND_KEY"));
        assertTrue(variables.isOverridden("FIRST_KEY"));
        assertTrue(variables.isOverridden("SECOND_KEY"));

        Set<String> overriddenKeys = variables.fetchOverriddenKeys();
        assertEquals(2, overriddenKeys.size());
    }

    @Test
    public void testFetchOverriddenKeysReturnsImmutableCopy() {
        LxVariablesInt variables = VariablesModule.of(new HashMap<String, String>())
            .with("TEST_KEY", "value");

        Set<String> overriddenKeys = variables.fetchOverriddenKeys();

        assertThrows(UnsupportedOperationException.class, () -> overriddenKeys.add("NEW_KEY"));

        Set<String> mutatedCopy = new HashSet<>(overriddenKeys);
        mutatedCopy.add("NEW_KEY");
        assertFalse(variables.isOverridden("NEW_KEY"));
        assertEquals(1, variables.fetchOverriddenKeys().size());
    }

    @Test
    public void testWithNullKeyDoesNotMarkOverride() {
        LxVariablesInt variables = VariablesModule.of(new HashMap<String, String>())
            .with(null, "value");

        assertTrue(variables.fetchOverriddenKeys().isEmpty());
    }

    @Test
    public void testWithNullValueStillMarksOverride() {
        Map<String, String> values = new HashMap<>();
        values.put("REMOVED_KEY", "value");

        LxVariablesInt variables = VariablesModule.of(values)
            .with("REMOVED_KEY", null);

        assertNull(variables.get("REMOVED_KEY"));
        assertFalse(variables.asMap().containsKey("REMOVED_KEY"));
        assertTrue(variables.isOverridden("REMOVED_KEY"));
    }

    // lifecycle-hardening c-07 — LxVariablesInt.getSecretCharArray: the
    // secret-safe char[] seam; the backing String stays in the var
    // snapshot (documented JVM residual), the returned array is owned by
    // the caller
    @Test
    public void testGetSecretCharArrayReturnsValueChars() {
        Map<String, String> values = new HashMap<>();
        values.put("TEST_SECRET", "s3cr3t");

        LxVariablesInt variables = VariablesModule.of(values);

        ProcessingResult<char[]> result = variables.getSecretCharArray("TEST_SECRET");

        assertTrue(result.getSuccess());
        assertArrayEquals("s3cr3t".toCharArray(), result.getData());

        // the caller owns the array — mutating it must not corrupt the
        // variables snapshot
        result.getData()[0] = 'X';
        assertEquals("s3cr3t", variables.get("TEST_SECRET"));
    }

    @Test
    public void testGetSecretCharArrayFailsForMissingAndEmptyKeys() {
        Map<String, String> values = new HashMap<>();
        values.put("EMPTY_SECRET", "");

        LxVariablesInt variables = VariablesModule.of(values);

        assertFalse(variables.getSecretCharArray("MISSING_SECRET").getSuccess());
        assertFalse(variables.getSecretCharArray("EMPTY_SECRET").getSuccess());
        assertFalse(variables.getSecretCharArray(null).getSuccess());
    }

    // secret-zero s4 — VariablesModule.system() excludes declared
    // secret keys from the snapshot; reads route through
    // readSecretCharArray (live probe for excluded keys, snapshot
    // otherwise). The package-private system(Map, Set) seam injects the
    // source map so tests never depend on the real process variables.
    @Test
    public void testSystemSnapshotExcludesDeclaredSecretKeys() {
        Map<String, String> source = new HashMap<>();
        source.put("PLAIN_KEY", "plain-value");
        source.put("VAULT_MODULE_SECRET_PATH", "secret/data/test");
        source.put("VAULT_MODULE_SECRET_TOKEN", "vault-token");
        source.put("NETWORK_MODULE_KEY_STORE_PWD", "key-pwd");
        source.put("NETWORK_MODULE_TRUST_STORE_PWD", "trust-pwd");

        LxVariablesInt variables = VariablesModule.system(source, SecretVarKeys.DECLARED_SECRET_VAR_KEYS);

        // excluded keys behave as ABSENT across every snapshot read
        for (String secretKey : SecretVarKeys.DECLARED_SECRET_VAR_KEYS) {
            assertNull(variables.get(secretKey), secretKey);
            assertFalse(variables.isSet(secretKey), secretKey);
            assertFalse(variables.asMap().containsKey(secretKey), secretKey);
            assertFalse(variables.parseString(secretKey).getSuccess(), secretKey);
            assertFalse(variables.parseCharArray(secretKey).getSuccess(), secretKey);
            assertFalse(variables.getSecretCharArray(secretKey).getSuccess(), secretKey);
        }

        // non-secret keys are untouched
        assertEquals("plain-value", variables.get("PLAIN_KEY"));
        assertTrue(variables.isSet("PLAIN_KEY"));
        assertEquals("plain-value", variables.parseString("PLAIN_KEY").getData());
    }

    @Test
    public void testSystemSnapshotWithEmptyExclusionSetKeepsAllKeys() {
        Map<String, String> source = new HashMap<>();
        source.put("VAULT_MODULE_SECRET_PATH", "secret/data/test");

        LxVariablesInt variables = VariablesModule.system(source, new HashSet<>());

        assertEquals("secret/data/test", variables.get("VAULT_MODULE_SECRET_PATH"));
    }

    @Test
    public void testOfVariablesIsTrustedVerbatim() {
        // of() maps carry no exclusion set: injected secret keys stay in
        // the snapshot and resolve through the snapshot branch — this is
        // what keeps every existing loader/builder test working
        Map<String, String> values = new HashMap<>();
        values.put("NETWORK_MODULE_KEY_STORE_PWD", "injected-pwd");

        LxVariablesInt variables = VariablesModule.of(values);

        assertEquals("injected-pwd", variables.get("NETWORK_MODULE_KEY_STORE_PWD"));
        assertTrue(variables.readSecretCharArray("NETWORK_MODULE_KEY_STORE_PWD").getSuccess());
        assertArrayEquals("injected-pwd".toCharArray(),
            variables.readSecretCharArray("NETWORK_MODULE_KEY_STORE_PWD").getData());
    }

    @Test
    public void testWithPreservesExclusionSet() {
        Map<String, String> source = new HashMap<>();
        source.put("PLAIN_KEY", "plain-value");
        source.put("VAULT_MODULE_SECRET_TOKEN", "vault-token");

        Map<String, String> extra = new HashMap<>();
        extra.put("OTHER_KEY", "other");

        LxVariablesInt variables = VariablesModule.system(source, SecretVarKeys.DECLARED_SECRET_VAR_KEYS)
            .with("NEW_KEY", "new-value")
            .withAll(extra);

        // the derived snapshot still excludes the declared secret key
        assertFalse(variables.asMap().containsKey("VAULT_MODULE_SECRET_TOKEN"));
        assertNull(variables.get("VAULT_MODULE_SECRET_TOKEN"));
        assertEquals("new-value", variables.get("NEW_KEY"));
        assertEquals("other", variables.get("OTHER_KEY"));
    }

    @Test
    public void testWithSecretKeyOverrideWinsOverLiveProbe() {
        // runtime override of a declared secret key: String-typed by
        // LxVariablesInt.with (BC-forced) — documented residual; the
        // override branch of readSecretCharArray must serve it
        Map<String, String> source = new HashMap<>();
        source.put("VAULT_MODULE_SECRET_TOKEN", "live-token");

        LxVariablesInt variables = VariablesModule.system(source, SecretVarKeys.DECLARED_SECRET_VAR_KEYS)
            .with("VAULT_MODULE_SECRET_TOKEN", "override-token");

        // the override IS visible through the snapshot reads (explicit
        // operator-provided value) and through readSecretCharArray
        assertEquals("override-token", variables.get("VAULT_MODULE_SECRET_TOKEN"));
        assertTrue(variables.isOverridden("VAULT_MODULE_SECRET_TOKEN"));

        ProcessingResult<char[]> secret = variables.readSecretCharArray("VAULT_MODULE_SECRET_TOKEN");
        assertTrue(secret.getSuccess(), secret.getMessage());
        assertArrayEquals("override-token".toCharArray(), secret.getData());
    }

    // secret-zero s4 review O1: with(key, null) on a DECLARED secret key
    // marks the key overridden while REMOVING the value — the override
    // branch of readSecretCharArray wins and reports missing instead of
    // falling through to the live probe. This is the documented
    // "explicit unset shadows live var" edge: an operator who clears a
    // secret var override also hides the live process value from the
    // secret-grade read.
    @Test
    public void testWithNullValueOnSecretKeyShadowsLiveProbe() {
        Map<String, String> source = new HashMap<>();
        source.put("VAULT_MODULE_SECRET_TOKEN", "live-token");

        LxVariablesInt variables = VariablesModule.system(source, SecretVarKeys.DECLARED_SECRET_VAR_KEYS)
            .with("VAULT_MODULE_SECRET_TOKEN", null);

        // the key IS marked overridden (with() adds it unconditionally)
        // while its value was removed from the snapshot
        assertTrue(variables.isOverridden("VAULT_MODULE_SECRET_TOKEN"));
        assertNull(variables.get("VAULT_MODULE_SECRET_TOKEN"));
        assertFalse(variables.asMap().containsKey("VAULT_MODULE_SECRET_TOKEN"));

        // override branch wins over the excluded-key live probe — the
        // read reports missing rather than returning "live-token"
        ProcessingResult<char[]> secret = variables.readSecretCharArray("VAULT_MODULE_SECRET_TOKEN");
        assertFalse(secret.getSuccess(),
            "An explicit null override must shadow the live probe, not fall through to it.");
    }

    @Test
    public void testReadSecretCharArraySnapshotBranchForNonSecretKeys() {
        Map<String, String> values = new HashMap<>();
        values.put("NORMAL_KEY", "normal-value");

        LxVariablesInt variables = VariablesModule.of(values);

        ProcessingResult<char[]> result = variables.readSecretCharArray("NORMAL_KEY");

        assertTrue(result.getSuccess());
        assertArrayEquals("normal-value".toCharArray(), result.getData());
    }

    @Test
    public void testReadSecretCharArrayMissingKeyReturnsError() {
        LxVariablesInt variables = VariablesModule.of(new HashMap<String, String>());

        assertFalse(variables.readSecretCharArray("MISSING_KEY_XYZ").getSuccess());
        assertFalse(variables.readSecretCharArray(null).getSuccess());
    }

    @Test
    public void testSystemExclusionSetIsImmutableThroughWith() {
        Map<String, String> source = new HashMap<>();
        source.put("VAULT_MODULE_SECRET_PATH", "secret/data/test");

        LxVariablesInt variables = VariablesModule.system(source, SecretVarKeys.DECLARED_SECRET_VAR_KEYS)
            .with("UNRELATED", "x");

        // even after unrelated overrides the secret key stays excluded
        assertFalse(variables.asMap().containsKey("VAULT_MODULE_SECRET_PATH"));
    }

    // var-layer visibility — withFileLayer/fetchFileLayerKeys: the file
    // configuration layers (.conf / application.properties overlay sets)
    // supply values through a dedicated verb so $ var/$ var-get can
    // report an honest "file" origin distinct from runtime overrides
    @Test
    public void testWithFileLayerAppliesAbsentKeysAndMarksOrigin() {
        Map<String, String> fileValues = new HashMap<>();
        fileValues.put("APP_DOTCONF_KEY", "conf-value");
        fileValues.put("APP_SECOND_KEY", "second-value");

        LxVariablesInt variables = VariablesModule.of(new HashMap<String, String>())
            .withFileLayer(fileValues);

        assertEquals("conf-value", variables.get("APP_DOTCONF_KEY"));
        assertEquals("second-value", variables.get("APP_SECOND_KEY"));
        assertTrue(variables.isOverridden("APP_DOTCONF_KEY"));
        assertTrue(variables.isOverridden("APP_SECOND_KEY"));

        Set<String> fileLayerKeys = variables.fetchFileLayerKeys();
        assertEquals(2, fileLayerKeys.size());
        assertTrue(fileLayerKeys.contains("APP_DOTCONF_KEY"));
        assertTrue(fileLayerKeys.contains("APP_SECOND_KEY"));
    }

    @Test
    public void testWithFileLayerOverridesEnvSourcedButNeverArgSourced() {
        // precedence: args > file > env. A genuinely var-sourced
        // (OS env, non-overridden) value LOSES to the file layer and
        // takes the "file" origin; an arg-layer value
        // (--KEY=VALUE bootstrap args) is NEVER overwritten
        Map<String, String> baseValues = new HashMap<>();
        baseValues.put("ENV_KEY", "env-value");
        baseValues.put("ARG_KEY", "arg-value");

        LxVariablesInt base = VariablesModule.resolved(
            baseValues,
            Set.of("ARG_KEY"),
            Set.of(),
            Set.of("ARG_KEY"));

        Map<String, String> fileValues = new HashMap<>();
        fileValues.put("ENV_KEY", "file-value");
        fileValues.put("ARG_KEY", "file-arg-value");
        fileValues.put("FILE_ONLY_KEY", "file-only-value");

        LxVariablesInt variables = base.withFileLayer(fileValues);

        // env-sourced key: file wins, origin becomes "file"
        assertEquals("file-value", variables.get("ENV_KEY"));
        assertTrue(variables.isOverridden("ENV_KEY"));
        assertTrue(variables.fetchFileLayerKeys().contains("ENV_KEY"));

        // arg-sourced key: untouched, keeps "arg" origin
        assertEquals("arg-value", variables.get("ARG_KEY"));
        assertTrue(variables.fetchArgLayerKeys().contains("ARG_KEY"));
        assertFalse(variables.fetchFileLayerKeys().contains("ARG_KEY"));

        assertEquals("file-only-value", variables.get("FILE_ONLY_KEY"));
        assertTrue(variables.fetchFileLayerKeys().contains("FILE_ONLY_KEY"));
    }

    @Test
    public void testWithFileLayerResubmitsOverriddenKeys() {
        // reload semantics: a key whose current value is an override
        // (previous file layer or runtime edit) IS re-supplied by the
        // file layer — this is what lets overlay reloads pick up .conf
        // edits; a genuinely var-sourced (env) value also loses to the
        // file layer because env is the fallback source
        Map<String, String> baseValues = new HashMap<>();
        baseValues.put("REAL_ENV_KEY", "");

        Map<String, String> firstFileValues = new HashMap<>();
        firstFileValues.put("RELOADED_KEY", "old-file-value");

        LxVariablesInt variables = VariablesModule.of(baseValues)
            .withFileLayer(firstFileValues)
            .with("RELOADED_KEY", "runtime-edit")
            .withFileLayer(Map.of("RELOADED_KEY", "new-file-value", "REAL_ENV_KEY", "file-value"));

        // the runtime edit is reverted by the file layer and re-marked
        assertEquals("new-file-value", variables.get("RELOADED_KEY"));
        assertTrue(variables.fetchFileLayerKeys().contains("RELOADED_KEY"));

        // the env-sourced empty value loses to the file layer too
        assertEquals("file-value", variables.get("REAL_ENV_KEY"));
        assertTrue(variables.fetchFileLayerKeys().contains("REAL_ENV_KEY"));
    }

    @Test
    public void testWithClearsFileLayerOrigin() {
        // var-set semantics: with() re-supplies the value outside the
        // file layers — the key becomes a plain runtime override and
        // $ var reports "override" instead of "file"
        Map<String, String> fileValues = new HashMap<>();
        fileValues.put("EDITED_KEY", "file-value");
        fileValues.put("UNTOUCHED_KEY", "untouched-value");

        LxVariablesInt variables = VariablesModule.of(new HashMap<String, String>())
            .withFileLayer(fileValues)
            .with("EDITED_KEY", "edited-value");

        assertEquals("edited-value", variables.get("EDITED_KEY"));
        assertTrue(variables.isOverridden("EDITED_KEY"));
        assertFalse(variables.fetchFileLayerKeys().contains("EDITED_KEY"));

        // untouched file-layer keys keep their origin
        assertTrue(variables.fetchFileLayerKeys().contains("UNTOUCHED_KEY"));
    }

    @Test
    public void testWithNullValueOnFileLayerKeyDropsOriginAndValue() {
        Map<String, String> fileValues = new HashMap<>();
        fileValues.put("REMOVED_FILE_KEY", "file-value");

        LxVariablesInt variables = VariablesModule.of(new HashMap<String, String>())
            .withFileLayer(fileValues)
            .with("REMOVED_FILE_KEY", null);

        assertNull(variables.get("REMOVED_FILE_KEY"));
        assertFalse(variables.asMap().containsKey("REMOVED_FILE_KEY"));
        assertFalse(variables.fetchFileLayerKeys().contains("REMOVED_FILE_KEY"));
    }

    @Test
    public void testWithAllClearsFileLayerOriginOnlyForTouchedKeys() {
        Map<String, String> fileValues = new HashMap<>();
        fileValues.put("FIRST_FILE_KEY", "first");
        fileValues.put("SECOND_FILE_KEY", "second");

        Map<String, String> genericOverrides = new HashMap<>();
        genericOverrides.put("FIRST_FILE_KEY", "generic-override");

        LxVariablesInt variables = VariablesModule.of(new HashMap<String, String>())
            .withFileLayer(fileValues)
            .withAll(genericOverrides);

        assertEquals("generic-override", variables.get("FIRST_FILE_KEY"));
        assertFalse(variables.fetchFileLayerKeys().contains("FIRST_FILE_KEY"));
        assertTrue(variables.fetchFileLayerKeys().contains("SECOND_FILE_KEY"));
    }

    @Test
    public void testWithFileLayerCannotInjectDeclaredSecretKeys() {
        // secret-zero s4 invariant: a file layer must never smuggle a
        // declared secret key into the String-typed snapshot — the
        // system() exclusion set stays authoritative
        Map<String, String> fileValues = new HashMap<>();
        fileValues.put("VAULT_MODULE_SECRET_TOKEN", "file-supplied-secret");
        fileValues.put("PLAIN_FILE_KEY", "plain");

        LxVariablesInt variables = VariablesModule.system(new HashMap<String, String>(), SecretVarKeys.DECLARED_SECRET_VAR_KEYS)
            .withFileLayer(fileValues);

        assertNull(variables.get("VAULT_MODULE_SECRET_TOKEN"));
        assertFalse(variables.asMap().containsKey("VAULT_MODULE_SECRET_TOKEN"));
        assertFalse(variables.fetchFileLayerKeys().contains("VAULT_MODULE_SECRET_TOKEN"));
        assertEquals("plain", variables.get("PLAIN_FILE_KEY"));
        assertTrue(variables.fetchFileLayerKeys().contains("PLAIN_FILE_KEY"));
    }

    @Test
    public void testFetchFileLayerKeysReturnsImmutableCopyAndDefaultsEmpty() {
        LxVariablesInt plain = VariablesModule.of(new HashMap<String, String>());
        assertTrue(plain.fetchFileLayerKeys().isEmpty());

        LxVariablesInt variables = VariablesModule.of(new HashMap<String, String>())
            .withFileLayer(Map.of("FILE_KEY", "value"));

        Set<String> fileLayerKeys = variables.fetchFileLayerKeys();
        assertThrows(UnsupportedOperationException.class, () -> fileLayerKeys.add("NEW_KEY"));

        Set<String> mutatedCopy = new HashSet<>(fileLayerKeys);
        mutatedCopy.add("NEW_KEY");
        assertFalse(variables.fetchFileLayerKeys().contains("NEW_KEY"));
    }

    @Test
    public void testWithFileLayerNullAndEmptyAreNoOps() {
        LxVariablesInt variables = VariablesModule.of(new HashMap<String, String>());

        assertSame(variables, variables.withFileLayer(null));
        assertSame(variables, variables.withFileLayer(new HashMap<String, String>()));
        assertTrue(variables.fetchFileLayerKeys().isEmpty());
    }

    // "$ var-sync" bookkeeping — withSyncedFileKeys marks persisted
    // keys file-sourced so they leave the runtime-edited set
    // (overridden - file - arg); failed/absent keys are untouched
    @Test
    public void testWithSyncedFileKeysMarksOriginAndClearsEditedSet() {
        Map<String, String> baseValues = new HashMap<>();
        baseValues.put("EDITED_KEY", "edited");
        baseValues.put("ARG_KEY", "arg-value");
        baseValues.put("FILE_KEY", "file-value");
        baseValues.put("PLAIN_KEY", "plain");

        LxVariablesInt base = VariablesModule.resolved(
            baseValues,
            Set.of("ARG_KEY", "FILE_KEY", "EDITED_KEY"),
            Set.of("FILE_KEY"),
            Set.of("ARG_KEY"));

        // runtime edit on top: EDITED_KEY stays edited, ARG_KEY edited too
        LxVariablesInt edited = base.with("EDITED_KEY", "edited-v2")
            .with("ARG_KEY", "arg-edited");

        // before sync: edited set = overridden - file - arg
        assertTrue(edited.isOverridden("EDITED_KEY"));
        assertFalse(edited.fetchFileLayerKeys().contains("EDITED_KEY"));
        assertFalse(edited.fetchArgLayerKeys().contains("EDITED_KEY"));

        LxVariablesInt synced = edited.withSyncedFileKeys(
            Set.of("EDITED_KEY", "ABSENT_KEY"));

        // synced key: file origin, leaves the edited set
        assertTrue(synced.fetchFileLayerKeys().contains("EDITED_KEY"));
        assertFalse(synced.fetchArgLayerKeys().contains("EDITED_KEY"));
        assertTrue(synced.isOverridden("EDITED_KEY"));

        // the other runtime-edited key is untouched — still edited
        assertFalse(synced.fetchFileLayerKeys().contains("ARG_KEY"));
        assertFalse(synced.fetchArgLayerKeys().contains("ARG_KEY"));

        // untouched origins are preserved
        assertTrue(synced.fetchFileLayerKeys().contains("FILE_KEY"));
        assertFalse(synced.fetchFileLayerKeys().contains("PLAIN_KEY"));

        // null/empty/absent-only inputs are no-ops
        assertSame(synced, synced.withSyncedFileKeys(null));
        assertSame(synced, synced.withSyncedFileKeys(Set.of()));
        assertSame(synced, synced.withSyncedFileKeys(Set.of("ABSENT_KEY")));
    }
}
