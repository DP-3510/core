package io.github.dp3510.core.fault.http;
// java
import java.io.InputStream;
import java.net.SocketException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
// own

// mat-09a fault-injection harness — HttpClient stub modeling a peer
// that resets the connection. Every sendAsync completes exceptionally
// with SocketException("Connection reset by peer") — the "reset" leg of
// the network failure matrix — until the configured number of reset
// failures is exhausted, after which calls return the canned success
// response (models a retry that recovers after a reset).
public class ResettingHttpClient extends StubHttpClient {

    // DEFAULTS
    private static final int ALWAYS_RESET = Integer.MAX_VALUE;

    // VARIABLES
    private final int RESET_FAILURES;
    private final HttpResponse<InputStream> SUCCESS_RESPONSE;
    private final AtomicInteger CALL_COUNT;

    // CONSTRUCTORS — no-arg: every call resets (pure reset leg)
    public ResettingHttpClient(

    ) {
        this(ALWAYS_RESET, null);
    }

    // CONSTRUCTORS — fail the first resetFailures calls with a reset,
    // then answer with a 200 response carrying the given body stream
    public ResettingHttpClient(
        int resetFailures,
        InputStream successBody
    ) {
        this.RESET_FAILURES = resetFailures;
        this.SUCCESS_RESPONSE = successBody == null ? null : new StubHttpResponse(successBody);
        this.CALL_COUNT = new AtomicInteger(0);
    }

    // SEND
    @Override
    @SuppressWarnings("unchecked")
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler
    ) {
        int call = this.CALL_COUNT.incrementAndGet();

        if (call <= this.RESET_FAILURES) {
            CompletableFuture<HttpResponse<T>> failedFuture = new CompletableFuture<>();
            failedFuture.completeExceptionally(new SocketException("Connection reset by peer"));
            return failedFuture;
        }

        if (this.SUCCESS_RESPONSE == null) {
            CompletableFuture<HttpResponse<T>> failedFuture = new CompletableFuture<>();
            failedFuture.completeExceptionally(new SocketException("Connection reset by peer"));
            return failedFuture;
        }

        return CompletableFuture.completedFuture((HttpResponse<T>) this.SUCCESS_RESPONSE);
    }

    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler,
        HttpResponse.PushPromiseHandler<T> pushPromiseHandler
    ) {
        return sendAsync(request, responseBodyHandler);
    }

    // STATE
    public int sendCount(

    ) {
        return this.CALL_COUNT.get();
    }
}
