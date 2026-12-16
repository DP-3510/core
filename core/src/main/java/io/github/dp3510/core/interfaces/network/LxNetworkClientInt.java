package io.github.dp3510.core.interfaces.network;
// java
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxNetworkClientInt {

    public <T> ProcessingResult<HttpResponse<T>> trySend(
        HttpRequest request,
        BodyHandler<T> bodyHandler
    );

    public <T> ProcessingResult<HttpResponse<T>> trySend(
        HttpRequest request,
        BodyHandler<T> bodyHandler,
        long timeout
    );
}
