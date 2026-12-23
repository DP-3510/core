package io.github.dp3510.core.tools.network;
// java
// mvn
// own

// fixed stage vocabulary for classified network request failures (section 03 §1.2-1.3);
// neither java.net.http nor the OkHttp adapter exposes granular phase hooks, so
// stages are inferred from the exception type plus the operational context
// (send window vs body-read window). ADMISSION is additive for the OkHttp
// adapter's bounded sendAsync queue: its saturation marker is provably
// pre-send (the request never left this JVM)
public enum NetworkRequestStage {

    VALIDATION,
    ADMISSION,
    DNS_RESOLVE,
    CONNECT,
    TLS_HANDSHAKE,
    REQUEST_WRITE,
    RESPONSE_HEADERS,
    BODY_READ,
    TIMEOUT,
    INTERRUPTED,
    UNKNOWN;

    // OTHER
    public String getTag() {
        return this.name().toLowerCase().replace('_', '-');
    }
}
