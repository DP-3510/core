package io.github.dp3510.core.tools.other;
// java
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
// mvn
// own
import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.main.ModuleManager;

public class HttpRequestSender {
    
    private HttpClient client;
    private int maxAttempts = 5;
    private long retryDelayMs;
    
    public HttpRequestSender(
        HttpClient client
    ) {
        this.client = client;
    }    

    public HttpRequestSender(
        HttpClient client,
        int maxAttempts
    ) {
        this(client, maxAttempts, 0);
    }

    public HttpRequestSender(
        HttpClient client,
        int maxAttempts,
        long retryDelayMs
    ) {
        this.client = client;
        this.maxAttempts = maxAttempts;
        this.retryDelayMs = Math.max(0, retryDelayMs);
    }

    private boolean checkBeforeProcessing(
        String uri,
        HttpRequest request,
        long timeout
    ) {
        if (request == null) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send the HTTP request because variable [request] is null.");
            return false;
        }
        if (uri == null) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send the HTTP request because variable [uri] is null.");
            return false;
        }
        if (client == null) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send the HTTP request because variable [client] is null.");
            return false;
        }
        if (maxAttempts <= 0) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send the HTTP request because variable [maxAttempts] is less than or equal to zero.");
            return false;
        }
        if (timeout <= 0) {
            ProcessingResult.error(LogStatus.ERROR, "Cannot send the HTTP request because variable [timeout] is less than or equal to zero.");
            return false;
        }


        return true;
    }

    public <T> ProcessingResult<HttpResponse<T>> trySend(
        HttpRequest request,
        HttpResponse.BodyHandler<T> bodyHandler
    ) {
        ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();
        if (clientsConfigurations == null)
            return ProcessingResult.error(LogStatus.ERROR, "Cannot send the HTTP request because the CLIENTS_CONFIGURATIONS module is null.");

        return processing(request, bodyHandler, clientsConfigurations.HTTP_REQUESTS_TIME_OUT_MS);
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
        String uri = request == null ? null : request.uri().toString();
        if (!checkBeforeProcessing(uri, request, timeout))
            return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because validations did not pass.");

        for (int i = 0; i < maxAttempts; i++) {
            CompletableFuture<HttpResponse<T>> responseFuture = null;
            try {
                HttpRequest timedRequest = HttpRequest.newBuilder(request, (name, value) -> true)
                .timeout(Duration.ofMillis(timeout))
                .build();

                // request timeout covers only response headers, future timeout covers headers and not stream bodies
                responseFuture = client.sendAsync(timedRequest, bodyHandler);
                HttpResponse<T> response = responseFuture.get(timeout, TimeUnit.MILLISECONDS);

                // stream bodies are read here, under stall timeout
                ProcessingResult<HttpResponse<T>> bufferedResponseResult = tryToBufferStreamBody(response, uri, timeout);
                if (!bufferedResponseResult.getSuccess()) {
                    if (Thread.currentThread().isInterrupted())
                        return ProcessingResult.error(LogStatus.ERROR, "The thread was interrupted while reading the response body stream for URI [" + uri + "].");

                    if (!sleepBeforeRetry(uri, maxAttempts-i-1))
                        return ProcessingResult.error(LogStatus.ERROR, "The thread was interrupted before retrying the HTTP request for URI [" + uri + "].");

                    continue;
                }

                return ProcessingResult.success(LogStatus.INFO, "The HTTP request was sent successfully for URI [" + uri + "].", bufferedResponseResult.getData());
            }
            catch (TimeoutException e) {
                if (responseFuture != null)
                    responseFuture.cancel(true);
                ProcessingResult.error(LogStatus.EXCEPTION, "The response was not received within [" + timeout + "] ms for URI [" + uri + "].", e);
                if (!sleepBeforeRetry(uri, maxAttempts-i-1))
                    return ProcessingResult.error(LogStatus.ERROR, "The thread was interrupted before retrying the HTTP request for URI [" + uri + "].");

                continue;
            }
            catch (ExecutionException e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "I/O exception while sending the HTTP request for URI [" + uri + "].", e);
                if (!sleepBeforeRetry(uri, maxAttempts-i-1))
                    return ProcessingResult.error(LogStatus.ERROR, "The thread was interrupted before retrying the HTTP request for URI [" + uri + "].");

                continue;
            }
            catch (InterruptedException e) {
                if (responseFuture != null)
                    responseFuture.cancel(true);
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.EXCEPTION, "The HTTP request was interrupted for URI [" + uri + "].", e);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sending the HTTP request for URI [" + uri + "].", e);
            }
        }
        return ProcessingResult.error(LogStatus.ERROR, "All HTTP request attempts were exhausted; failed to send the request for URI [" + uri + "].");
    }

    private boolean sleepBeforeRetry(
        String uri,
        int leftAttempts
    ) {
        try {
            if (leftAttempts < 1)
                return true;

            ProcessingResult.success(LogStatus.MESSAGE, "Retrying the HTTP request; attempts left [" + leftAttempts + "].");

            if (retryDelayMs > 0)
                Thread.sleep(retryDelayMs);

            return !Thread.currentThread().isInterrupted();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private <T> ProcessingResult<HttpResponse<T>> tryToBufferStreamBody(
        HttpResponse<T> response,
        String uri,
        long timeout
    ) {
        try {
            if (response == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [response] is null; URI [" + uri + "].");
            if (!(response.body() instanceof InputStream))
                return ProcessingResult.success(LogStatus.INFO, "The response body is not a stream; buffering is not needed for URI [" + uri + "].", response);

            ProcessingResult<byte[]> bodyResult = readStreamBody((InputStream) response.body(), uri, timeout);
            if (!bodyResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "The response body stream could not be read for URI [" + uri + "].");

            T bufferedBody = (T) new ByteArrayInputStream(bodyResult.getData());
            return ProcessingResult.success(LogStatus.INFO, "The response body stream was buffered for URI [" + uri + "]; bytes [" + bodyResult.getData().length + "].",
            new BufferedHttpResponse<T>(response, bufferedBody));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while buffering the response body stream for URI [" + uri + "].", e);
        }
    }

    private ProcessingResult<byte[]> readStreamBody(
        InputStream bodyStream,
        String uri,
        long timeout
    ) {
        HttpResponseBodyReader bodyReader = new HttpResponseBodyReader(bodyStream);
        try {
            Thread readerThread = new Thread(bodyReader);
            readerThread.setName("http-body-reader-thread");
            readerThread.setDaemon(true);
            readerThread.start();

            // body is aborted only when no bytes were received during whole timeout
            long lastReadBytes = 0;
            while (true) {
                readerThread.join(timeout);
                if (!readerThread.isAlive())
                    break;

                long currentReadBytes = bodyReader.getReadBytes();
                if (currentReadBytes == lastReadBytes) {
                    bodyReader.close();
                    readerThread.interrupt();
                    return ProcessingResult.error(LogStatus.ERROR, "The response body stalled; no bytes were received within [" + timeout + "] ms for URI [" + uri + "];" +
                    " [" + currentReadBytes + "] bytes were received before the stall.");
                }
                lastReadBytes = currentReadBytes;
            }

            if (!bodyReader.getSuccess())
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the response body stream for URI [" + uri + "].", bodyReader.getException());

            return ProcessingResult.success(LogStatus.INFO, "The response body stream was read for URI [" + uri + "].", bodyReader.getBody());
        }
        catch (InterruptedException e) {
            bodyReader.close();
            Thread.currentThread().interrupt();
            return ProcessingResult.error(LogStatus.EXCEPTION, "Response body reading was interrupted for URI [" + uri + "].", e);
        }
        catch (Exception e) {
            bodyReader.close();
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the response body stream for URI [" + uri + "].", e);
        }
    }

}
