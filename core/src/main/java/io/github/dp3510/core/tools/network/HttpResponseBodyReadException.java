package io.github.dp3510.core.tools.network;
// java
import java.io.IOException;

// package-private marker for ANY failure after response headers while the
// adapter materializes the response body — transport read errors AND
// per-response/aggregate cap rejections (the message carries the same limit
// text HttpResponseBodyReaderModule produces). Kept package-private in
// tools.network so NetworkRequestSenderModule.inferStage maps it to the
// BODY_READ stage without widening the public API.
final class HttpResponseBodyReadException extends IOException {

    // VARIABLES
    private static final long serialVersionUID = 1L;

    // CONSTRUCTORS
    HttpResponseBodyReadException(
        String message
    ) {
        super(message);
    }

    HttpResponseBodyReadException(
        String message,
        Throwable cause
    ) {
        super(message, cause);
    }
}
