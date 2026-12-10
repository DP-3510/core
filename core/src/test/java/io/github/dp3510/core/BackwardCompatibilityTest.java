package io.github.dp3510.core;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.builders.ModuleBuilderController;
import io.github.dp3510.core.builders.env.configurations.DebuggingConfigurationsBuilder;
import io.github.dp3510.core.loaders.DataLoadController;
import io.github.dp3510.core.loaders.env.secrets.NetworkSecretsEnvLoader;
import io.github.dp3510.core.loaders.env.secrets.VaultSecretsEnvLoader;
import io.github.dp3510.core.loaders.remote.secrets.NetworkSecretsLoader;
import io.github.dp3510.core.main.CoreStarter;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.secrets.SecretManager;
import io.github.dp3510.core.setters.CommandSetter;
import io.github.dp3510.core.setters.Command_Setter;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.adapters.VaultServerAdapter;
import io.github.dp3510.core.tools.adapters.VaultServerAddapter;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.terminal.Terminal;
import java.lang.reflect.Method;
import java.net.http.HttpClient;
import java.lang.reflect.Modifier;
import org.junit.jupiter.api.Test;

@SuppressWarnings({"deprecation", "removal"})
public class BackwardCompatibilityTest {

    @Test
    public void testLegacyVoidSignaturesExist() throws Exception {
        assertEquals(void.class, CoreStarter.class.getMethod("processing").getReturnType());
        assertEquals(void.class, ModuleBuilderController.class.getMethod("builBasicConfigModules").getReturnType());
        assertEquals(void.class, ModuleBuilderController.class.getMethod("buildBasicConfigModules").getReturnType());
        assertEquals(void.class, ModuleBuilderController.class.getMethod("buildAdditionalConfigModules").getReturnType());
        assertEquals(void.class, ModuleBuilderController.class.getMethod("buildBasicTools").getReturnType());
        assertEquals(void.class, ModuleBuilderController.class.getMethod("buildHttpClients").getReturnType());
        assertEquals(void.class, DataLoadController.class.getMethod("loadEnvSecrets").getReturnType());
        assertEquals(void.class, DataLoadController.class.getMethod("loadRemoteSecrets").getReturnType());
        assertEquals(void.class, NetworkSecretsEnvLoader.class.getMethod("processing").getReturnType());
        assertEquals(void.class, VaultSecretsEnvLoader.class.getMethod("processing").getReturnType());
        assertEquals(void.class, NetworkSecretsLoader.class.getMethod("processing").getReturnType());
    }

    @Test
    public void testLegacyModuleManagerSignaturesExist() throws Exception {
        Method addMethod = ModuleManager.class.getMethod("addAdditionalModules", String.class, Object.class);
        Method replaceMethod = ModuleManager.class.getMethod("replaceAdditionalModules", String.class, Object.class);
        Method removeMethod = ModuleManager.class.getMethod("removeAdditionalModules", String.class);

        assertEquals(void.class, addMethod.getReturnType());
        assertEquals(void.class, replaceMethod.getReturnType());
        assertEquals(void.class, removeMethod.getReturnType());
    }

    @Test
    public void testLegacyStaticDebuggingBuilderExists() throws Exception {
        Method method = DebuggingConfigurationsBuilder.class.getMethod("processing");

        assertTrue(Modifier.isStatic(method.getModifiers()));
        assertEquals(ProcessingResult.class, method.getReturnType());
    }

    @Test
    public void testLegacyClassNamesExist() throws Exception {
        assertTrue(VaultServerAdapter.class.isAssignableFrom(VaultServerAddapter.class));
        assertTrue(CommandSetter.class.isAssignableFrom(Command_Setter.class));
        assertNotNull(new VaultServerAddapter());
        assertNotNull(new Command_Setter());
        assertNotNull(VaultServerAddapter.class.getMethod("fetchSecrets", HttpClient.class, SecretManager.class, String.class, String.class));
        assertNotNull(Command_Setter.class.getMethod("setBuildInCommands", Terminal.class));
    }

    @Test
    public void testResultReturningOverloadsExist() throws Exception {
        assertEquals(ProcessingResult.class, CoreStarter.class.getMethod("processing", Environment.class).getReturnType());
        assertEquals(ProcessingResult.class, CoreStarter.class.getMethod("processingWithResult").getReturnType());
        assertEquals(ProcessingResult.class, DebuggingConfigurationsBuilder.class.getMethod("processing", Environment.class).getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderController.class.getMethod("builBasicConfigModules", Environment.class).getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderController.class.getMethod("buildBasicConfigModules", Environment.class).getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderController.class.getMethod("buildBasicConfigModulesWithResult").getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderController.class.getMethod("buildAdditionalConfigModules", Environment.class).getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderController.class.getMethod("buildAdditionalConfigModulesWithResult").getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderController.class.getMethod("buildBasicToolsWithResult").getReturnType());
        assertEquals(ProcessingResult.class, ModuleBuilderController.class.getMethod("buildHttpClientsWithResult").getReturnType());
        assertEquals(ProcessingResult.class, DataLoadController.class.getMethod("loadEnvSecretsWithResult").getReturnType());
        assertEquals(ProcessingResult.class, DataLoadController.class.getMethod("loadRemoteSecretsWithResult").getReturnType());
        assertEquals(ProcessingResult.class, NetworkSecretsEnvLoader.class.getMethod("processingWithResult").getReturnType());
        assertEquals(ProcessingResult.class, VaultSecretsEnvLoader.class.getMethod("processingWithResult").getReturnType());
        assertEquals(ProcessingResult.class, NetworkSecretsLoader.class.getMethod("processingWithResult").getReturnType());
    }

    @Test
    public void testStatusReturningModuleMethodsExist() throws Exception {
        assertEquals(boolean.class, ModuleManager.class.getMethod("addAdditionalModule", String.class, Object.class).getReturnType());
        assertEquals(boolean.class, ModuleManager.class.getMethod("replaceAdditionalModule", String.class, Object.class).getReturnType());
        assertEquals(boolean.class, ModuleManager.class.getMethod("removeAdditionalModule", String.class).getReturnType());
    }
}
