package io.github.dp3510.core.fault.http;
// java
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Executor;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;

// mat-09a fault-injection harness — abstract HttpClient base for the
// scripted stubs. Implements the whole non-send surface with inert
// defaults (matching the historical per-test stub copies) so concrete
// stubs only override send/sendAsync. Extracted from
// NetworkRequestFailureClassificationTest / NetworkRequestSenderModuleTest.
public abstract class StubHttpClient extends HttpClient {

    // SEND — synchronous send is never exercised by the modules under
    // test; concrete stubs may override when they need it
    @Override
    public <T> HttpResponse<T> send(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler
    ) {
        throw new UnsupportedOperationException("StubHttpClient does not support synchronous send().");
    }

    // INERT CLIENT METADATA — same defaults the historical stubs used
    @Override
    public Optional<CookieHandler> cookieHandler() {
        return Optional.empty();
    }

    @Override
    public Optional<Duration> connectTimeout() {
        return Optional.empty();
    }

    @Override
    public Redirect followRedirects() {
        return Redirect.NEVER;
    }

    @Override
    public Optional<ProxySelector> proxy() {
        return Optional.empty();
    }

    @Override
    public SSLContext sslContext() {
        return null;
    }

    @Override
    public SSLParameters sslParameters() {
        return null;
    }

    @Override
    public Optional<Authenticator> authenticator() {
        return Optional.empty();
    }

    @Override
    public Version version() {
        return Version.HTTP_1_1;
    }

    @Override
    public Optional<Executor> executor() {
        return Optional.empty();
    }

    @Override
    public WebSocket.Builder newWebSocketBuilder() {
        throw new UnsupportedOperationException("StubHttpClient does not support WebSocket.");
    }
}
