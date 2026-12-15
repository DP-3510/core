package io.github.dp3510.core.tools.network;
// java
// mvn
// own

// fixed stage vocabulary for classified network request failures (section 03 §1.2-1.3);
// java.net.http exposes no granular phase hooks, so stages are inferred from the
// exception type plus the operational context (send window vs body-read window)
public enum NetworkRequestStage {

    VALIDATION,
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
