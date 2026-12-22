package io.github.dp3510.core.loaders.env.secrets;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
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
}
