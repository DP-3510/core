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

// mat-09b: behavioral coverage for MOD-LDR-03 — env-parse failure legs for
// the NTW_VAULT_SECRET_* coordinates, missing-seed legs, the documented
// skip gates and the no-partial-store invariant on failure (ki-13)
public class VaultSecretsEnvLoaderModuleTest {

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
    public void testExecuteSkipsWhenVaultIsDisabled() {
        // post-reset state has no VAULT_MODULE: the loader must skip, not fail
        ProcessingResult<Boolean> result = new VaultSecretsEnvLoaderModule().execute();

        assertTrue(result.getSuccess(), result.getMessage());
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_PATH"));
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_TOKEN"));
    }

    @Test
    public void testExecuteSkipsWhenVaultEnabledButSslDisabled() {
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        ModuleManager.setNetworkModule(new NetworkModule());
        installEnvironment(coordinateValues("secret/data/test", "token"));

        ProcessingResult<Boolean> result = new VaultSecretsEnvLoaderModule().execute();

        assertTrue(result.getSuccess(), result.getMessage());
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_PATH"));
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_TOKEN"));
    }

    @Test
    public void testExecuteSkipsWhenNetworkModuleIsMissing() {
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        installEnvironment(coordinateValues("secret/data/test", "token"));

        // SSL cannot be proven without NETWORK_MODULE, so the loader skips —
        // this leg pins the documented null-module gate
        ProcessingResult<Boolean> result = new VaultSecretsEnvLoaderModule().execute();

        assertTrue(result.getSuccess(), result.getMessage());
    }

    @Test
    public void testExecuteFailsWhenSecretManagerIsMissing() {
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        ModuleManager.removeModule(LxSecretStoreInt.class);
        installEnvironment(coordinateValues("secret/data/test", "token"));

        ProcessingResult<Boolean> result = new VaultSecretsEnvLoaderModule().execute();

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("LxSecretStoreInt"), result.getMessage());
    }

    @Test
    public void testExecuteFailsWhenSecretPathIsMissing() {
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        installEnvironment(coordinateValues(null, "token"));

        ProcessingResult<Boolean> result = new VaultSecretsEnvLoaderModule().execute();

        assertFalse(result.getSuccess());
        // ki-13: a failed coordinate load must not leave a partial pair behind
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_PATH"));
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_TOKEN"));
    }

    @Test
    public void testExecuteFailsWhenSecretTokenIsMissing() {
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        installEnvironment(coordinateValues("secret/data/test", null));

        ProcessingResult<Boolean> result = new VaultSecretsEnvLoaderModule().execute();

        assertFalse(result.getSuccess());
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_PATH"));
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_TOKEN"));
    }

    @Test
    public void testExecuteFailsWhenBothCoordinatesAreMissing() {
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        installEnvironment(new HashMap<>());

        ProcessingResult<Boolean> result = new VaultSecretsEnvLoaderModule().execute();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testExecuteFailsWhenCoordinateValuesAreEmpty() {
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        installEnvironment(coordinateValues("", ""));

        ProcessingResult<Boolean> result = new VaultSecretsEnvLoaderModule().execute();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testExecuteLoadsVaultSecretCoordinates() {
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());
        installEnvironment(coordinateValues("secret/data/test", "token"));

        ProcessingResult<Boolean> result = new VaultSecretsEnvLoaderModule().execute();

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("secret/data/test", new String(ModuleManager.getSecretManager().get("NTW_VAULT_SECRET_PATH").getData()));
        assertEquals("token", new String(ModuleManager.getSecretManager().get("NTW_VAULT_SECRET_TOKEN").getData()));
    }

    // lifecycle-hardening c-07: every parseCharArray intermediate is wiped
    // after put() on ALL paths — put stores a defensive copy, so the stored
    // secret survives the source-array wipe
    @Test
    public void testExecuteWipesParsedCoordinateArrays() {
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());

        List<char[]> issuedSecrets = new ArrayList<>();
        LxEnvironmentInt environment = trackingEnvironment(coordinateValues("secret/data/test", "token"), issuedSecrets);

        ProcessingResult<Boolean> result = new VaultSecretsEnvLoaderModule(environment).execute();

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals(2, issuedSecrets.size(), "Both coordinates must be parsed exactly once.");
        for (char[] issued : issuedSecrets)
            for (char c : issued)
                assertEquals('\0', c, "Every parseCharArray intermediate must be fully zeroed after execute().");

        // the stored secrets are unaffected — put() kept its own copy
        assertEquals("secret/data/test", new String(ModuleManager.getSecretManager().get("NTW_VAULT_SECRET_PATH").getData()));
        assertEquals("token", new String(ModuleManager.getSecretManager().get("NTW_VAULT_SECRET_TOKEN").getData()));
    }

    @Test
    public void testExecuteWipesParsedArrayOnPartialFailure() {
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());

        // token missing: the path array is still parsed and must be wiped
        List<char[]> issuedSecrets = new ArrayList<>();
        LxEnvironmentInt environment = trackingEnvironment(coordinateValues("secret/data/test", null), issuedSecrets);

        ProcessingResult<Boolean> result = new VaultSecretsEnvLoaderModule(environment).execute();

        assertFalse(result.getSuccess());
        assertFalse(issuedSecrets.isEmpty(), "The parseable coordinate must still have been parsed.");
        for (char[] issued : issuedSecrets)
            for (char c : issued)
                assertEquals('\0', c, "A failed load must still wipe every parsed intermediate.");
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_PATH"));
        assertFalse(ModuleManager.getSecretManager().exist("NTW_VAULT_SECRET_TOKEN"));
    }

    // secret-zero s4: the loader must read declared secret env keys
    // through the secret-grade readSecretCharArray seam — never the
    // plain parseCharArray snapshot parse
    @Test
    public void testExecuteReadsSecretsThroughReadSecretCharArraySeam() {
        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        ModuleManager.setNetworkModule(sslEnabledNetworkModule());

        List<String> seamLog = new ArrayList<>();
        LxEnvironmentInt environment = trackingEnvironment(
            coordinateValues("secret/data/test", "token"), new ArrayList<>(), seamLog);

        ProcessingResult<Boolean> result = new VaultSecretsEnvLoaderModule(environment).execute();

        assertTrue(result.getSuccess(), result.getMessage());
        assertTrue(seamLog.contains("readSecretCharArray:VAULT_MODULE_SECRET_PATH"), seamLog.toString());
        assertTrue(seamLog.contains("readSecretCharArray:VAULT_MODULE_SECRET_TOKEN"), seamLog.toString());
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

    private Map<String, String> coordinateValues(
        String secretPath,
        String secretToken
    ) {
        Map<String, String> values = new HashMap<>();
        if (secretPath != null)
            values.put("VAULT_MODULE_SECRET_PATH", secretPath);
        if (secretToken != null)
            values.put("VAULT_MODULE_SECRET_TOKEN", secretToken);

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
