package io.github.dp3510.core;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.builders.ModuleBuilderControllerModule;
import io.github.dp3510.core.loaders.DataLoadControllerModule;
import io.github.dp3510.core.loaders.variables.secrets.NetworkSecretsVarLoaderModule;
import io.github.dp3510.core.loaders.variables.secrets.VaultSecretsVarLoaderModule;
import io.github.dp3510.core.loaders.remote.secrets.NetworkSecretsLoaderModule;
import io.github.dp3510.core.core.CoreStarterModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.secrets.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.interfaces.secrets.LxRemoteSecretsEntriesInt;
import io.github.dp3510.core.interfaces.secrets.LxRemoteSecretsSourceInt;
import io.github.dp3510.core.interfaces.secrets.RemoteSecretEntry;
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
        assertEquals(ProcessingResult.class, CoreStarterModule.class.getMethod("processing", LxVariablesInt.class).getReturnType());
        assertEquals(ProcessingResult.class, CoreStarterModule.class.getMethod("processingWithResult").getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderControllerModule.class.getMethod("buildBasicModules", LxVariablesInt.class).getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderControllerModule.class.getMethod("buildBasicModulesWithResult").getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderControllerModule.class.getMethod("buildAdditionalModules", LxVariablesInt.class).getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderControllerModule.class.getMethod("buildAdditionalModulesWithResult").getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderControllerModule.class.getMethod("buildBasicToolsWithResult").getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderControllerModule.class.getMethod("buildHttpClientsWithResult").getReturnType());
        assertEquals(ProcessingResult.class, DataLoadControllerModule.class.getMethod("loadVarData").getReturnType());
        assertEquals(ProcessingResult.class, DataLoadControllerModule.class.getMethod("loadRemoteData").getReturnType());
        assertEquals(ProcessingResult.class, DataLoadControllerModule.class.getMethod("loadVarSecrets").getReturnType());
        assertEquals(ProcessingResult.class, DataLoadControllerModule.class.getMethod("loadRemoteSecrets").getReturnType());
        assertEquals(ProcessingResult.class, NetworkSecretsVarLoaderModule.class.getMethod("execute").getReturnType());
        assertEquals(ProcessingResult.class, VaultSecretsVarLoaderModule.class.getMethod("execute").getReturnType());
        assertEquals(ProcessingResult.class, NetworkSecretsLoaderModule.class.getMethod("execute").getReturnType());
    }

    @Test
    public void testStatusReturningModuleMethodsExist() throws Exception {
        assertEquals(boolean.class, ModuleManager.class.getMethod("addAdditionalModule", String.class, Object.class).getReturnType());
        assertEquals(boolean.class, ModuleManager.class.getMethod("replaceAdditionalModule", String.class, Object.class).getReturnType());
        assertEquals(boolean.class, ModuleManager.class.getMethod("removeAdditionalModule", String.class).getReturnType());
    }
}
