package core.builders.env.configurations;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse;
import core.configs.ClientsConfigurations;

public class ClientsConfigurationsBuilder {
    
    private ClientsConfigurations tryoToBuild() {
        
        ProcessingResult<Long> customHttpClientConnectionTimeOutMsResult = 
        Parse.toLong("CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", System.getenv("CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS"));
        ProcessingResult<String> customHttpClientTlsVersionOutResult = 
        Parse.toString("CUSTOM_HTTP_CLIENT_TLS_VERSION", System.getenv("CUSTOM_HTTP_CLIENT_TLS_VERSION"));
        ProcessingResult<Boolean> buildCustomHttpClientResult = 
        Parse.toBoolean("BUILD_CUSTOM_HTTP_CLIENT", System.getenv("BUILD_CUSTOM_HTTP_CLIENT"));

        ProcessingResult<Long> defaultHttpClientConnectionTimeOutMsResult = 
        Parse.toLong("DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", System.getenv("DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS"));
        ProcessingResult<String> defaultHttpClientTlsVersionOutResult = 
        Parse.toString("DEFAULT_HTTP_CLIENT_TLS_VERSION", System.getenv("DEFAULT_HTTP_CLIENT_TLS_VERSION"));
        ProcessingResult<Boolean> buildDefaultHttpClientResult = 
        Parse.toBoolean("BUILD_DEFAULT_HTTP_CLIENT", System.getenv("BUILD_DEFAULT_HTTP_CLIENT"));

        ProcessingResult<Long> trustEveryOneHttpClientConnectionTimeOutMsResult = 
        Parse.toLong("TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", System.getenv("TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS"));
        ProcessingResult<String> trustEveryOneHttpClientTlsVersionOutResult = 
        Parse.toString("TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION", System.getenv("TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION"));
        ProcessingResult<Boolean> buildEveryOneHttpClientResult = 
        Parse.toBoolean("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", System.getenv("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT"));
        
        ProcessingResult<Long> httpRequestsTimeOutMsResult = 
        Parse.toLong("HTTP_REQUESTS_TIME_OUT_MS", System.getenv("HTTP_REQUESTS_TIME_OUT_MS"));

        if (customHttpClientConnectionTimeOutMsResult.getSuccess() && 
            customHttpClientTlsVersionOutResult.getSuccess() &&
            buildCustomHttpClientResult.getSuccess() && 
            
            defaultHttpClientConnectionTimeOutMsResult.getSuccess() && 
            defaultHttpClientTlsVersionOutResult.getSuccess() && 
            buildDefaultHttpClientResult.getSuccess() && 
            
            trustEveryOneHttpClientConnectionTimeOutMsResult.getSuccess() && 
            trustEveryOneHttpClientTlsVersionOutResult.getSuccess() &&
            buildEveryOneHttpClientResult.getSuccess() &&
            
            httpRequestsTimeOutMsResult.getSuccess()
        ) {
            return new ClientsConfigurations(
                customHttpClientConnectionTimeOutMsResult.getData(), 
                customHttpClientTlsVersionOutResult.getData(), 
                buildCustomHttpClientResult.getData(), 
            
                defaultHttpClientConnectionTimeOutMsResult.getData(), 
                defaultHttpClientTlsVersionOutResult.getData(),
                buildDefaultHttpClientResult.getData(),
            
                trustEveryOneHttpClientConnectionTimeOutMsResult.getData(), 
                trustEveryOneHttpClientTlsVersionOutResult.getData(), 
                buildEveryOneHttpClientResult.getData(),

                httpRequestsTimeOutMsResult.getData()
            );
        }

        return null;
    }

    public ProcessingResult<ClientsConfigurations> processing() {
        try {
            ClientsConfigurations CLIENTS_CONFIGURATIONS = tryoToBuild();
            
            if (CLIENTS_CONFIGURATIONS == null)
                return ProcessingResult.error(LogStatus.ERROR, "Faild built CLIENTS_CONFIGURATIONS module.");

            return ProcessingResult.success(LogStatus.INFO, "CLIENTS_CONFIGURATIONS module was built successfully.", CLIENTS_CONFIGURATIONS);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building CLIENTS_CONFIGURATIONS module", e);
        }
    }
}
