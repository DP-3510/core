package core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import core.interfaces.LxCommandInt;
import core.main.ModuleManager;
import core.configs.NetworkConfigurations;
import core.tools.Output;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class NetworkStatusCommand implements LxCommandInt {
    @Override
    public void processing() {
        try {
            NetworkConfigurations networkConfigurations = ModuleManager.getNetworkConfigurations();

            if (networkConfigurations == null) {
                Output.printSection("Network configurations", "Network configurations module was not built yet.");
                return;
            }

            LinkedHashMap<String, Object> applicationRows = new LinkedHashMap<>();
            applicationRows.put("APP_PORT", networkConfigurations.APP_PORT);

            LinkedHashMap<String, Object> sslRows = new LinkedHashMap<>();
            sslRows.put("SSL_ENABLED", networkConfigurations.SSL_ENABLED);
            sslRows.put("SSL_CONTEXT_NAME", networkConfigurations.SSL_CONTEXT_NAME);
            sslRows.put("TLS_VERSION", networkConfigurations.TLS_VERSION);
            sslRows.put("mTLS_ENABLED", networkConfigurations.mTLS_ENABLED);

            LinkedHashMap<String, Object> keyStoreRows = new LinkedHashMap<>();
            keyStoreRows.put("KEY_STORE_PATH", networkConfigurations.KEY_STORE_PATH);
            keyStoreRows.put("KEY_STORE_TYPE", networkConfigurations.KEY_STORE_TYPE);
            keyStoreRows.put("KEY_STORE_ALIAS", networkConfigurations.KEY_STORE_ALIAS);

            LinkedHashMap<String, Object> trustStoreRows = new LinkedHashMap<>();
            trustStoreRows.put("TRUST_STORE_PATH", networkConfigurations.TRUST_STORE_PATH);
            trustStoreRows.put("TRUST_STORE_TYPE", networkConfigurations.TRUST_STORE_TYPE);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Application", applicationRows);
            outputRows.put("SSL", sslRows);
            outputRows.put("Key store", keyStoreRows);
            outputRows.put("Trust store", trustStoreRows);

            Output.printSection("Network configurations", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [NetworkStatusCommand].", e);
        }
    }
}
