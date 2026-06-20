package core.clients;
// java
import java.net.http.HttpClient;
import java.time.Duration;
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.configs.Clients_Configurations;

public class DefaultClient {
    private static HttpClient DEFAULT_HTTP_CLIENT; 
    private static boolean WAS_BUILD = false;

    public static HttpClient getDEFAULT_HTTP_CLIENT() { return DEFAULT_HTTP_CLIENT; }
    public static boolean getWAS_BUILD() { return WAS_BUILD; }

    public static void tryToBuild() {
        if (WAS_BUILD) {
            ProcessingResult.error(LogStatus.INFO, "DEFAULT_HTTP_CLIENT was alredy build.");
            return;
        }

        if (!Clients_Configurations.WERE_LOADED) {
            ProcessingResult.error(LogStatus.INFO, "Can`t build DEFAULT_HTTP_CLIENT, cause client configurations weren`t load yet.");
            return;
        }

        try {
            DEFAULT_HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(Clients_Configurations.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS))
            .build();
            
            WAS_BUILD = true;
            ProcessingResult.success(LogStatus.INFO, "DEFAULT_HTTP_CLIENT was build successfully.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building DEFAULT_HTTP_CLIENT", e);
        }
    }
}
