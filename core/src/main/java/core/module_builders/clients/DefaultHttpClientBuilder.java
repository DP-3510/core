package core.module_builders.clients;
// java
import java.net.http.HttpClient;
import java.time.Duration;
// mvn
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.configs.ClientsConfigurations;
import core.main.ModuleManager;

public class DefaultHttpClientBuilder {
    
    public ProcessingResult<HttpClient> tryToBuild() {
        ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();
        
        if (clientsConfigurations == null) {
            return ProcessingResult.error(LogStatus.INFO, "Not all modules were build yet to build DEFAULT_HTTP_CLIENT");
        }        

        if (clientsConfigurations.BUILD_DEFAULT_HTTP_CLIENT) {
            return ProcessingResult.error(LogStatus.INFO, "DEFAULT_HTTP_CLIENT is not signed to be build.");
        }

        try {
            HttpClient defaultHttpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(clientsConfigurations.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS))
            .build();
            
            return ProcessingResult.success(LogStatus.INFO, "DEFAULT_HTTP_CLIENT was build successfully.", defaultHttpClient);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building DEFAULT_HTTP_CLIENT", e);
        }
    }
}
