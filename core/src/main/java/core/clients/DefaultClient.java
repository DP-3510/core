package core.clients;
// java
import java.net.http.HttpClient;
import java.time.Duration;
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.configs.Clients_Configurations;

public class DefaultClient {
    private static HttpClient DEFAULT_HTTP_CLIENT; 
    
    public static ProcessingResult tryToBuild() {
        ProcessingResult result;

        if (DEFAULT_HTTP_CLIENT == null)
            result = build();
        else 
            result = ProcessingResult.success(LogStatus.INFO, "[DEFAULT_HTTP_CLIENT] is alredy build.");
        
        return result;
    }

    public static HttpClient getDEFAULT_HTTP_CLIENT() { return DEFAULT_HTTP_CLIENT; }

    public static ProcessingResult build() {
        ProcessingResult result;
        try {
            DEFAULT_HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(Clients_Configurations.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS))
            .build();
            
            result = ProcessingResult.success(LogStatus.INFO, "DEFAULT_HTTP_CLIENT was build successfully.");
            return result;
        }
        catch (Exception e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building DEFAULT_HTTP_CLIENT", e);
            System.out.println(result.getLog() + ", " + result.getStackTrace());
            return result;
        }
    }
}
