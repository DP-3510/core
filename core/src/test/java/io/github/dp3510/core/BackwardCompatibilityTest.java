package io.github.dp3510.core;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.builders.ModuleBuilderControllerModule;
import io.github.dp3510.core.loaders.DataLoadControllerModule;
import io.github.dp3510.core.loaders.env.secrets.NetworkSecretsEnvLoaderModule;
import io.github.dp3510.core.loaders.env.secrets.VaultSecretsEnvLoaderModule;
import io.github.dp3510.core.loaders.remote.secrets.NetworkSecretsLoaderModule;
import io.github.dp3510.core.core.CoreStarterModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.environment.LxRemoteSecretsEntriesInt;
import io.github.dp3510.core.interfaces.environment.LxRemoteSecretsSourceInt;
import io.github.dp3510.core.interfaces.environment.RemoteSecretEntry;
import io.github.dp3510.core.tools.adapters.VaultServerAdapterModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.net.http.HttpClient;
import org.junit.jupiter.api.Test;

public class BackwardCompatibilityTest {

    @Test
    public void testLegacyClassNamesExist() throws Exception {
        assertTrue(LxRemoteSecretsSourceInt.class.isAssignableFrom(VaultServerAdapterModule.class));
        assertNotNull(VaultServerAdapterModule.class.getMethod("fetchSecrets", HttpClient.class, LxSecretStoreInt.class, String.class, String.class));

        // secret-zero s1: the additive entries contract is BC-safe — the
        // legacy JsonNode signature above is unchanged while the adapter
        // additionally exposes the wipeable char[] entries fetch
        assertTrue(LxRemoteSecretsEntriesInt.class.isAssignableFrom(VaultServerAdapterModule.class));
        assertNotNull(VaultServerAdapterModule.class.getMethod("fetchSecretEntries", HttpClient.class, LxSecretStoreInt.class, String.class, String.class));
        assertNotNull(RemoteSecretEntry.class.getMethod("key"));
        assertNotNull(RemoteSecretEntry.class.getMethod("secret"));
        assertNotNull(RemoteSecretEntry.class.getMethod("wipe"));
    }

    @Test
    public void testResultReturningSignaturesExist() throws Exception {
        assertEquals(ProcessingResult.class, CoreStarterModule.class.getMethod("processing", LxEnvironmentInt.class).getReturnType());
        assertEquals(ProcessingResult.class, CoreStarterModule.class.getMethod("processingWithResult").getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderControllerModule.class.getMethod("buildBasicModules", LxEnvironmentInt.class).getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderControllerModule.class.getMethod("buildBasicModulesWithResult").getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderControllerModule.class.getMethod("buildAdditionalModules", LxEnvironmentInt.class).getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderControllerModule.class.getMethod("buildAdditionalModulesWithResult").getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderControllerModule.class.getMethod("buildBasicToolsWithResult").getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderControllerModule.class.getMethod("buildHttpClientsWithResult").getReturnType());
        assertEquals(ProcessingResult.class, DataLoadControllerModule.class.getMethod("loadEnvData").getReturnType());
        assertEquals(ProcessingResult.class, DataLoadControllerModule.class.getMethod("loadRemoteData").getReturnType());
        assertEquals(ProcessingResult.class, DataLoadControllerModule.class.getMethod("loadEnvSecrets").getReturnType());
        assertEquals(ProcessingResult.class, DataLoadControllerModule.class.getMethod("loadRemoteSecrets").getReturnType());
        assertEquals(ProcessingResult.class, NetworkSecretsEnvLoaderModule.class.getMethod("execute").getReturnType());
        assertEquals(ProcessingResult.class, VaultSecretsEnvLoaderModule.class.getMethod("execute").getReturnType());
        assertEquals(ProcessingResult.class, NetworkSecretsLoaderModule.class.getMethod("execute").getReturnType());
    }

    @Test
    public void testStatusReturningModuleMethodsExist() throws Exception {
        assertEquals(boolean.class, ModuleManager.class.getMethod("addAdditionalModule", String.class, Object.class).getReturnType());
        assertEquals(boolean.class, ModuleManager.class.getMethod("replaceAdditionalModule", String.class, Object.class).getReturnType());
        assertEquals(boolean.class, ModuleManager.class.getMethod("removeAdditionalModule", String.class).getReturnType());
    }
}
