package io.github.dp3510.core.loaders.env.secrets;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// mat-09b: behavioral coverage for MOD-LDR-02 — env-parse failure legs
// (missing KEY_STORE_PWD / TRUST_STORE_PWD), missing-seed legs and the
// documented skip gates (SSL disabled, Vault enabled)
public class NetworkSecretsEnvLoaderModuleTest {

    @BeforeEach
    public void resetRegistryBefore() {
        ModuleManager.resetForTests();
    }

    @AfterEach
    public void resetRegistryAfter() {
        ModuleManager.resetForTests();
    }

    // TESTS
    @Test
    public void testExecuteFailsWhenNetworkModuleIsNotBuilt() {
        ProcessingResult<Boolean> result = new NetworkSecretsEnvLoaderModule().execute();

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("NETWORK_MODULE"), result.getMessage());
    }

    @Test
    public void testExecuteSkipsWhenSslIsDisabled() {
        ModuleManager.setNetworkModule(new NetworkModule());
        installEnvironment(secretValues("key-pwd", "trust-pwd"));

        ProcessingResult<Boolean> result = new NetworkSecretsEnvLoaderModule().execute();

        assertTrue(result.getSuccess(), result.getMessage());
        assertFalse(ModuleManager.getSecretManager().exist("KEY_STORE_PWD"));
        assertFalse(ModuleManager.getSecretManager().exist("TRUST_STORE_PWD"));
    }

    @Test
    public void testExecuteSkipsWhenVaultIsEnabled() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        installEnvironment(secretValues("key-pwd", "trust-pwd"));

        ProcessingResult<Boolean> result = new NetworkSecretsEnvLoaderModule().execute();

        assertTrue(result.getSuccess(), result.getMessage());
        assertFalse(ModuleManager.getSecretManager().exist("KEY_STORE_PWD"));
        assertFalse(ModuleManager.getSecretManager().exist("TRUST_STORE_PWD"));
    }

    @Test
    public void testExecuteFailsWhenSecretManagerIsMissing() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        ModuleManager.removeModule(LxSecretStoreInt.class);
        installEnvironment(secretValues("key-pwd", "trust-pwd"));

        ProcessingResult<Boolean> result = new NetworkSecretsEnvLoaderModule().execute();

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("LxSecretStoreInt"), result.getMessage());
    }

    @Test
    public void testExecuteFailsWhenKeyStorePasswordIsMissing() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        installEnvironment(secretValues(null, "trust-pwd"));

        ProcessingResult<Boolean> result = new NetworkSecretsEnvLoaderModule().execute();

        assertFalse(result.getSuccess());
        // the parseable trust-store password is still stored; the missing
        // key-store password must not fabricate a secret
        assertFalse(ModuleManager.getSecretManager().exist("KEY_STORE_PWD"));
        assertTrue(ModuleManager.getSecretManager().exist("TRUST_STORE_PWD"));
    }

    @Test
    public void testExecuteFailsWhenTrustStorePasswordIsMissing() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        installEnvironment(secretValues("key-pwd", null));

        ProcessingResult<Boolean> result = new NetworkSecretsEnvLoaderModule().execute();

        assertFalse(result.getSuccess());
        assertTrue(ModuleManager.getSecretManager().exist("KEY_STORE_PWD"));
        assertFalse(ModuleManager.getSecretManager().exist("TRUST_STORE_PWD"));
    }

    @Test
    public void testExecuteFailsWhenBothSecretsAreMissing() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        installEnvironment(new HashMap<>());

        ProcessingResult<Boolean> result = new NetworkSecretsEnvLoaderModule().execute();

        assertFalse(result.getSuccess());
        assertFalse(ModuleManager.getSecretManager().exist("KEY_STORE_PWD"));
        assertFalse(ModuleManager.getSecretManager().exist("TRUST_STORE_PWD"));
    }

    @Test
    public void testExecuteFailsWhenSecretValuesAreEmpty() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        installEnvironment(secretValues("", ""));

        ProcessingResult<Boolean> result = new NetworkSecretsEnvLoaderModule().execute();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testExecuteLoadsBothNetworkSecrets() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        installEnvironment(secretValues("key-pwd", "trust-pwd"));

        ProcessingResult<Boolean> result = new NetworkSecretsEnvLoaderModule().execute();

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("key-pwd", new String(ModuleManager.getSecretManager().get("KEY_STORE_PWD").getData()));
        assertEquals("trust-pwd", new String(ModuleManager.getSecretManager().get("TRUST_STORE_PWD").getData()));
    }

    @Test
    public void testExecuteKeepsPreexistingSecretsWithoutReparsing() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        // empty environment: the exist() short-circuit must keep the
        // already-stored secrets untouched instead of failing the parse
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        secretManager.put("KEY_STORE_PWD", "preset-key".toCharArray());
        secretManager.put("TRUST_STORE_PWD", "preset-trust".toCharArray());
        installEnvironment(new HashMap<>());

        ProcessingResult<Boolean> result = new NetworkSecretsEnvLoaderModule().execute();

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("preset-key", new String(secretManager.get("KEY_STORE_PWD").getData()));
        assertEquals("preset-trust", new String(secretManager.get("TRUST_STORE_PWD").getData()));
    }

    // lifecycle-hardening c-07: every parseCharArray intermediate is wiped
    // after put() on ALL paths — put stores a defensive copy, so the stored
    // secret survives the source-array wipe
    @Test
    public void testExecuteWipesParsedSecretArrays() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());

        List<char[]> issuedSecrets = new ArrayList<>();
        LxEnvironmentInt environment = trackingEnvironment(secretValues("key-pwd", "trust-pwd"), issuedSecrets);

        ProcessingResult<Boolean> result = new NetworkSecretsEnvLoaderModule(environment).execute();

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals(2, issuedSecrets.size(), "Both secrets must be parsed exactly once.");
        for (char[] issued : issuedSecrets)
            for (char c : issued)
                assertEquals('\0', c, "Every parseCharArray intermediate must be fully zeroed after execute().");

        // the stored secrets are unaffected — put() kept its own copy
        assertEquals("key-pwd", new String(ModuleManager.getSecretManager().get("KEY_STORE_PWD").getData()));
        assertEquals("trust-pwd", new String(ModuleManager.getSecretManager().get("TRUST_STORE_PWD").getData()));
    }

    @Test
    public void testExecuteWipesParsedArrayOnPartialFailure() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());

        // key-store password missing: the trust-store array is still parsed
        // and must be wiped even though the load fails overall
        List<char[]> issuedSecrets = new ArrayList<>();
        LxEnvironmentInt environment = trackingEnvironment(secretValues(null, "trust-pwd"), issuedSecrets);

        ProcessingResult<Boolean> result = new NetworkSecretsEnvLoaderModule(environment).execute();

        assertFalse(result.getSuccess());
        assertFalse(issuedSecrets.isEmpty(), "The parseable secret must still have been parsed.");
        for (char[] issued : issuedSecrets)
            for (char c : issued)
                assertEquals('\0', c, "A failed load must still wipe every parsed intermediate.");
        assertFalse(ModuleManager.getSecretManager().exist("KEY_STORE_PWD"));
        assertTrue(ModuleManager.getSecretManager().exist("TRUST_STORE_PWD"));
    }

    @Test
    public void testExecuteParsesNothingWhenSecretsPreexist() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        secretManager.put("KEY_STORE_PWD", "preset-key".toCharArray());
        secretManager.put("TRUST_STORE_PWD", "preset-trust".toCharArray());

        // the exist() guard skips parseCharArray entirely — no intermediate
        // is ever created, so there is nothing to wipe
        List<char[]> issuedSecrets = new ArrayList<>();
        LxEnvironmentInt environment = trackingEnvironment(secretValues("ignored", "ignored"), issuedSecrets);

        ProcessingResult<Boolean> result = new NetworkSecretsEnvLoaderModule(environment).execute();

        assertTrue(result.getSuccess(), result.getMessage());
        assertTrue(issuedSecrets.isEmpty(), "Preexisting secrets must short-circuit before any parse.");
        assertEquals("preset-key", new String(secretManager.get("KEY_STORE_PWD").getData()));
    }

    // secret-zero s4: the loader must read declared secret env keys
    // through the secret-grade readSecretCharArray seam — never the
    // plain parseCharArray snapshot parse
    @Test
    public void testExecuteReadsSecretsThroughReadSecretCharArraySeam() {
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());

        List<String> seamLog = new ArrayList<>();
        LxEnvironmentInt environment = trackingEnvironment(
            secretValues("key-pwd", "trust-pwd"), new ArrayList<>(), seamLog);

        ProcessingResult<Boolean> result = new NetworkSecretsEnvLoaderModule(environment).execute();

        assertTrue(result.getSuccess(), result.getMessage());
        assertTrue(seamLog.contains("readSecretCharArray:NETWORK_MODULE_KEY_STORE_PWD"), seamLog.toString());
        assertTrue(seamLog.contains("readSecretCharArray:NETWORK_MODULE_TRUST_STORE_PWD"), seamLog.toString());
        for (String call : seamLog)
            assertFalse(call.startsWith("parseCharArray:"), "parseCharArray must not be used for secret env reads: " + seamLog);
    }

    // SUPPORT
    private NetworkModule sslEnabledNetworkModule() {
        return new NetworkModule(
            8080,
            true,
            "TLS",
            "TLSv1.3",
            false,
            "not-set",
            "JKS",
            "not-set",
            "JKS",
            "not-set");
    }

    private Map<String, String> secretValues(
        String keyStorePwd,
        String trustStorePwd
    ) {
        Map<String, String> values = new HashMap<>();
        if (keyStorePwd != null)
            values.put("NETWORK_MODULE_KEY_STORE_PWD", keyStorePwd);
        if (trustStorePwd != null)
            values.put("NETWORK_MODULE_TRUST_STORE_PWD", trustStorePwd);

        return values;
    }

    private void installEnvironment(
        Map<String, String> values
    ) {
        ModuleManager.setEnvironment(EnvironmentModule.of(values));
    }

    // wraps a real environment so every char[] handed out by the secret
    // read seam is tracked — the loader must zero each one
    private LxEnvironmentInt trackingEnvironment(
        Map<String, String> values,
        List<char[]> issuedSecrets
    ) {
        return trackingEnvironment(values, issuedSecrets, null);
    }

    private LxEnvironmentInt trackingEnvironment(
        Map<String, String> values,
        List<char[]> issuedSecrets,
        List<String> seamLog
    ) {
        final LxEnvironmentInt delegate = EnvironmentModule.of(values);
        return (LxEnvironmentInt) Proxy.newProxyInstance(
            LxEnvironmentInt.class.getClassLoader(),
            new Class<?>[] { LxEnvironmentInt.class },
            (proxy, method, args) -> {
                String name = method.getName();
                if (("readSecretCharArray".equals(name) || "parseCharArray".equals(name))
                    && args != null && args.length == 1) {
                    if (seamLog != null)
                        seamLog.add(name + ":" + args[0]);

                    ProcessingResult<char[]> parsed = "readSecretCharArray".equals(name)
                        ? delegate.readSecretCharArray((String) args[0])
                        : delegate.parseCharArray((String) args[0]);
                    if (parsed.getSuccess() && parsed.getData() != null)
                        issuedSecrets.add(parsed.getData());
                    return parsed;
                }

                try {
                    return method.invoke(delegate, args);
                }
                catch (InvocationTargetException e) {
                    throw e.getCause();
                }
            });
    }
}
