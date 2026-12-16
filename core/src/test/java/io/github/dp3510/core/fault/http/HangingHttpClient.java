package io.github.dp3510.core.fault.http;
// java
import java.net.SocketTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
// mvn
// own

// mat-09a fault-injection harness — HttpClient stub whose sendAsync
// futures NEVER complete on their own, exercising client-timeout and
// interrupt paths deterministically. Every pending future is tracked;
// release()/releaseWith(...) completes them so a test can also assert
// the post-release behavior instead of leaking futures.
public class HangingHttpClient extends StubHttpClient {

    // VARIABLES
    private final List<CompletableFuture<?>> PENDING_FUTURES;

    // CONSTRUCTORS
    public HangingHttpClient(

    ) {
        this.PENDING_FUTURES = new CopyOnWriteArrayList<>();
    }

    // SEND
    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler
    ) {
        CompletableFuture<HttpResponse<T>> future = new CompletableFuture<>();
        this.PENDING_FUTURES.add(future);
        return future;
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
    public int pendingCount(

    ) {
        return this.PENDING_FUTURES.size();
    }

    // RELEASE — completes every still-pending future; already-completed
    // futures are skipped by CompletableFuture semantics
    public void release(

    ) {
        releaseWith(new SocketTimeoutException("HangingHttpClient released by the test."));
    }

    public void releaseWith(
        Throwable throwable
    ) {
        for (CompletableFuture<?> future : this.PENDING_FUTURES) {
            if (!future.isDone())
                future.completeExceptionally(throwable);
        }
    }

    @SuppressWarnings("unchecked")
    public void releaseWithResponse(
        HttpResponse<?> response
    ) {
        for (CompletableFuture<?> future : this.PENDING_FUTURES) {
            if (!future.isDone())
                ((CompletableFuture<HttpResponse<?>>) future).complete(response);
        }
    }
}
