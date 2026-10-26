package core.tools.other;
// java
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.io.IOException;
// mvn
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.main.ModuleManager;

public class HttpRequestSender {
    
    private HttpClient client;
    private int maxAttempts = 5;
    
    public HttpRequestSender(
        HttpClient client
    ) {
        this.client = client;
    }    

    public HttpRequestSender(
        HttpClient client,
        int maxAttempts
    ) {
        this.client = client;
        this.maxAttempts = maxAttempts;
    }

    private boolean checkBeforeProcessing(
        String uri,
        HttpRequest request,
        long timeout
    ) {
        if (uri == null) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send http request, variable [uri] is null.");
            return false;
        }
        if (client == null) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send http request, variable [client] is null.");
            return false;
        }
        if (request == null) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send http request, variable [request] is null.");
            return false;
        }        
        if (maxAttempts == 0) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send http request, variable [maxAttempts] is equal to 0.");
            return false;
        }
        if (timeout <= 0) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send http request, variable [timeout] is 0 or less.");
            return false;
        }


        return true;
    }

    public <T> ProcessingResult<HttpResponse<T>> trySend(
        HttpRequest request,
        HttpResponse.BodyHandler<T> bodyHandler
    ) {
        return processing(request, bodyHandler, ModuleManager.getClientsConfigurations().HTTP_REQUESTS_TIME_OUT_MS);
    }

    public <T> ProcessingResult<HttpResponse<T>> trySend(
        HttpRequest request,
        HttpResponse.BodyHandler<T> bodyHandler,
        long timeout
    ) {
        return processing(request, bodyHandler, timeout);
    }


    private <T> ProcessingResult<HttpResponse<T>> processing(
        HttpRequest request,
        HttpResponse.BodyHandler<T> bodyHandler,
        long timeout
    ) {
        String uri = request.uri().toString();
        if (!checkBeforeProcessing(uri, request, timeout))
            return ProcessingResult.error(LogStatus.ERROR, "Cannot processing, validations are not passed.");

        for (int i = 0; i < maxAttempts; i++) {
            try {
                HttpRequest timedRequest = HttpRequest.newBuilder(request, (name, value) -> true)
                .timeout(Duration.ofMillis(timeout))
                .build();

                HttpResponse<T> response = client.send(timedRequest, bodyHandler);
                return ProcessingResult.success(LogStatus.INFO, "Made http request with out any exceptions, for uri [" + uri + "].", response);
            }
            catch (IOException e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "I/O Exception for uri [" + uri + "]", e);
                ProcessingResult.error(LogStatus.MESSAGE, "Retyring to send http request, left attempts [" + (maxAttempts-i) + "].");
                continue;
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.EXCEPTION, "Interrupt exception for uri [" + uri + "]", e);
            }
        }
        return ProcessingResult.error(LogStatus.ERROR, "Out of attempts, failed send http request for uri [" + uri + "].");
    }

}
