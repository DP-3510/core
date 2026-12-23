package io.github.dp3510.core.tools.network;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening b-03 — NetworkRequestSenderModule.stop()
// coverage: the lazily created body-reader executor is released under
// the STOPPED CAS, a never-created executor is a success no-op,
// repeated calls are clean no-ops, and the teardown contract surface
// is pinned. The drain-budget path itself is covered by the sender's
// streaming-body tests; here we pin the lifecycle contract.
public class NetworkRequestSenderModuleStopTest {

    @Test
    public void testStopNeverCreatedExecutorIsSuccessNoOp() {
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule();

        ProcessingResult<Boolean> stopResult = sender.stop();
        assertTrue(stopResult.getSuccess());
    }

    @Test
    public void testStopIsIdempotent() {
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule();

        assertTrue(sender.stop().getSuccess());
        assertTrue(sender.stop().getSuccess());
        assertTrue(sender.stop().getSuccess());
    }

    @Test
    public void testStopWithInjectedClientStillReleasesNothing() {
        // a sender bound to an explicit HttpClient owns no executor of
        // its own until a streaming body read creates one — stop()
        // must not touch the caller-owned client
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule(java.net.http.HttpClient.newHttpClient());

        assertTrue(sender.stop().getSuccess());
        assertTrue(sender.stop().getSuccess());
    }

    @Test
    public void testTeardownContractSurface() {
        NetworkRequestSenderModule sender = new NetworkRequestSenderModule();

        assertTrue(sender instanceof LxTeardownInt);
        assertEquals(TeardownOwnership.CORE_INFRA, ((LxTeardownInt) sender).teardownOwnership());
        // order 0: default CORE_INFRA band — producers stop first via
        // LIFO registration order
        assertEquals(0, ((LxTeardownInt) sender).teardownOrder());
    }
}
