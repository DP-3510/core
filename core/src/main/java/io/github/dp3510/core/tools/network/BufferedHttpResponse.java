package io.github.dp3510.core.tools.network;
// java
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Optional;
import javax.net.ssl.SSLSession;
// mvn
// own

public class BufferedHttpResponse<T> implements HttpResponse<T> {

    // VARIABLES
    private HttpResponse<T> response;
    private T body;

    // CONSTRUCTORS
    public BufferedHttpResponse(
        HttpResponse<T> response,
        T body
    ) {
        this.response = response;
        this.body = body;
    }

    // GETTERS
    @Override
    public int statusCode() { return this.response.statusCode(); }
    @Override
    public HttpRequest request() { return this.response.request(); }
    @Override
    public Optional<HttpResponse<T>> previousResponse() { return this.response.previousResponse(); }
    @Override
    public HttpHeaders headers() { return this.response.headers(); }
    @Override
    public T body() { return this.body; }
    @Override
    public Optional<SSLSession> sslSession() { return this.response.sslSession(); }
    @Override
    public URI uri() { return this.response.uri(); }
    @Override
    public HttpClient.Version version() { return this.response.version(); }
}
