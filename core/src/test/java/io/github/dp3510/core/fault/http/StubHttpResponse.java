package io.github.dp3510.core.fault.http;
// java
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.Optional;
import javax.net.ssl.SSLSession;
// mvn
// own

// mat-09a fault-injection harness — minimal canned HttpResponse used by
// the scripted stubs. Extracted from the historical per-test copies;
// parameterized on URI/status/headers so non-2xx legs (mat-09b) reuse
// the same class.
public class StubHttpResponse implements HttpResponse<InputStream> {

    // DEFAULTS
    public static final URI DEFAULT_URI = URI.create("http://127.0.0.1/");

    // VARIABLES
    private final int STATUS_CODE;
    private final InputStream BODY;
    private final HttpRequest REQUEST;
    private final HttpHeaders HEADERS;
    private final URI RESPONSE_URI;

    // CONSTRUCTORS
    public StubHttpResponse(
        InputStream body
    ) {
        this(200, body, DEFAULT_URI, Map.of());
    }

    public StubHttpResponse(
        InputStream body,
        URI uri
    ) {
        this(200, body, uri, Map.of());
    }

    public StubHttpResponse(
        int statusCode,
        InputStream body,
        URI uri,
        Map<String, java.util.List<String>> headers
    ) {
        this.STATUS_CODE = statusCode;
        this.BODY = body;
        this.RESPONSE_URI = uri;
        this.REQUEST = HttpRequest.newBuilder(uri).GET().build();
        this.HEADERS = HttpHeaders.of(headers, (a, b) -> true);
    }

    // FACTORIES
    public static StubHttpResponse ok(
        InputStream body
    ) {
        return new StubHttpResponse(200, body, DEFAULT_URI, Map.of());
    }

    public static StubHttpResponse emptyOk(

    ) {
        return new StubHttpResponse(200, InputStream.nullInputStream(), DEFAULT_URI, Map.of());
    }

    // HttpResponse
    @Override
    public int statusCode() {
        return this.STATUS_CODE;
    }

    @Override
    public HttpRequest request() {
        return this.REQUEST;
    }

    @Override
    public Optional<HttpResponse<InputStream>> previousResponse() {
        return Optional.empty();
    }

    @Override
    public HttpHeaders headers() {
        return this.HEADERS;
    }

    @Override
    public InputStream body() {
        return this.BODY;
    }

    @Override
    public Optional<SSLSession> sslSession() {
        return Optional.empty();
    }

    @Override
    public URI uri() {
        return this.RESPONSE_URI;
    }

    @Override
    public HttpClient.Version version() {
        return HttpClient.Version.HTTP_1_1;
    }
}
