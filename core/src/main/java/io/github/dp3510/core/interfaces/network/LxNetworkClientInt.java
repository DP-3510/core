package io.github.dp3510.core.interfaces.network;
// java
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Network client contract: sends an {@link HttpRequest} and returns the
 * {@link HttpResponse} wrapped in a {@link ProcessingResult}.
 *
 * <p>Implemented by {@code NetworkRequestSenderModule}, which applies
 * retry policy, response-body size caps and progress reporting around the
 * raw {@code HttpClient} send. Timeouts are in milliseconds and must be
 * positive.
 *
 * @since 2.0.0-beta
 */
public interface LxNetworkClientInt {

    /**
     * Sends the request with the module's default timeout.
     *
     * @param request the request to send
     * @param bodyHandler the response body handler
     * @param <T> the response body type
     * @return the response; an error {@link ProcessingResult} on
     *         transport failure, timeout or retry exhaustion
     */
    public <T> ProcessingResult<HttpResponse<T>> trySend(
        HttpRequest request,
        BodyHandler<T> bodyHandler
    );

    /**
     * Sends the request with an explicit timeout.
     *
     * @param request the request to send
     * @param bodyHandler the response body handler
     * @param timeout the request timeout in milliseconds; must be
     *        {@code > 0}
     * @param <T> the response body type
     * @return the response; an error {@link ProcessingResult} on
     *         transport failure, timeout or retry exhaustion
     */
    public <T> ProcessingResult<HttpResponse<T>> trySend(
        HttpRequest request,
        BodyHandler<T> bodyHandler,
        long timeout
    );
}
