package io.github.dp3510.core.tools.network;
// java
import java.io.IOException;

// package-private marker thrown ONLY for async-admission-semaphore
// rejections — never for in-flight call failures. The dedicated type lets
// NetworkRequestSenderModule.inferStage classify the rejection as provably
// pre-send (the ADMISSION stage) without widening the public API.
final class HttpClientAdmissionSaturatedException extends IOException {

    // VARIABLES
    private static final long serialVersionUID = 1L;

    // CONSTRUCTORS
    HttpClientAdmissionSaturatedException(
        String message,
        Throwable cause
    ) {
        super(message, cause);
    }
}
