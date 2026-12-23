package io.github.dp3510.core.core;
// java
import java.net.http.HttpClient;
import java.time.Duration;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// okhttp-http-clients s7 — bootstrap-rollback HttpClient restore
// semantics (s6 follow-up). placeHttpClient() shuts down every displaced
// client during the bootstrap rebuild, so by rollback time a snapshot
// client that was displaced is already terminated: restoring it would
// install a corpse. restoreHttpClients() must SKIP terminated snapshots
// (the slot keeps its live bootstrap-built client) and must shut down
// any held ref the restore itself displaces — the quiet setters discard
// displaced refs without shutdown, which would leak the OkHttp executor,
// dispatcher queue and connection pool of every client a failed
// bootstrap built.
public class BootstrapHttpClientRestoreTest {

    @BeforeEach
    public void resetRegistryBefore() {
        ModuleManager.resetForTests();
        BootstrapTransactionModule.resetForTests();
    }

    @AfterEach
    public void resetRegistryAfter() {
        ModuleManager.resetForTests();
        BootstrapTransactionModule.resetForTests();
    }

    // DEAD SNAPSHOT — the pre-bootstrap client was displaced AND shut
    // down by the bootstrap rebuild (exactly what placeHttpClient does):
    // rollback must NOT write the terminated snapshot back; the slot
    // keeps the live bootstrap-built client
    @Test
    public void testRollbackSkipsTerminatedSnapshotAndKeepsLiveClient() throws Exception {
        HttpClient preBootstrap = HttpClient.newHttpClient();
        ModuleManager.setDefaultHttpClient(preBootstrap);

        ProcessingResult<BootstrapTransactionModule> beginResult = BootstrapTransactionModule.begin();
        assertTrue(beginResult.getSuccess());
        BootstrapTransactionModule transaction = beginResult.getData();

        try {
            // simulate the bootstrap rebuild with placeHttpClient semantics:
            // atomic swap + shutdown of the displaced client
            HttpClient bootstrapBuilt = HttpClient.newHttpClient();
            HttpClient displaced = ModuleManager.replaceDefaultHttpClient(bootstrapBuilt);
            assertSame(preBootstrap, displaced);
            displaced.shutdownNow();
            assertTrue(preBootstrap.awaitTermination(Duration.ofSeconds(10)),
                "the displaced snapshot client must be terminated before rollback, like placeHttpClient leaves it");

            BootstrapRollbackReport report = transaction.rollback("http-clients-step", ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "injected step failure."));

            assertEquals(0, report.getCompensationsFailed(), "the http-client restore must not fail, got " + report.getCompensationFailures());
            assertSame(bootstrapBuilt, ModuleManager.getDefaultHttpClient(),
                "a terminated snapshot must not be restored over the live bootstrap-built client");
            assertFalse(bootstrapBuilt.isTerminated(), "the kept bootstrap-built client must stay live");

            bootstrapBuilt.shutdownNow();
        }
        finally {
            preBootstrap.shutdownNow();
        }
    }

    // LIVE SNAPSHOT + DISPLACED HOLDER — a mid-bootstrap swap through the
    // non-shutdown setter path leaves the snapshot live but displaced:
    // rollback restores the snapshot AND shuts the displaced holder down
    // (the leak the quiet setters alone would cause)
    @Test
    public void testRollbackRestoresLiveSnapshotAndShutsDownDisplacedHolder() throws Exception {
        HttpClient preBootstrap = HttpClient.newHttpClient();
        ModuleManager.setCustomHttpClient(preBootstrap);

        ProcessingResult<BootstrapTransactionModule> beginResult = BootstrapTransactionModule.begin();
        assertTrue(beginResult.getSuccess());
        BootstrapTransactionModule transaction = beginResult.getData();

        HttpClient displacedHolder = HttpClient.newHttpClient();

        try {
            // the setter path swaps WITHOUT shutdown — the snapshot stays
            // live while a foreign/bootstrap-built client holds the slot
            ModuleManager.setCustomHttpClient(displacedHolder);
            assertSame(displacedHolder, ModuleManager.getCustomHttpClient());
            assertFalse(preBootstrap.isTerminated());

            BootstrapRollbackReport report = transaction.rollback("http-clients-step", ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "injected step failure."));

            assertEquals(0, report.getCompensationsFailed(), "the http-client restore must not fail, got " + report.getCompensationFailures());
            assertSame(preBootstrap, ModuleManager.getCustomHttpClient(),
                "the live snapshot must be restored over the displaced holder");
            assertTrue(displacedHolder.awaitTermination(Duration.ofSeconds(10)),
                "the client displaced BY the restore must be shut down — the quiet setters alone would leak it");
        }
        finally {
            preBootstrap.shutdownNow();
            displacedHolder.shutdownNow();
        }
    }

    // NULL SNAPSHOT — the slot was empty at begin() and a bootstrap step
    // installed a client: rollback clears the slot AND shuts the
    // bootstrap-built client down
    @Test
    public void testRollbackClearsSlotAndShutsDownBootstrapBuiltClient() throws Exception {
        assertNull(ModuleManager.getDefaultHttpClient());

        ProcessingResult<BootstrapTransactionModule> beginResult = BootstrapTransactionModule.begin();
        assertTrue(beginResult.getSuccess());
        BootstrapTransactionModule transaction = beginResult.getData();

        HttpClient bootstrapBuilt = HttpClient.newHttpClient();

        try {
            ModuleManager.setDefaultHttpClient(bootstrapBuilt);

            BootstrapRollbackReport report = transaction.rollback("http-clients-step", ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "injected step failure."));

            assertEquals(0, report.getCompensationsFailed(), "the http-client restore must not fail, got " + report.getCompensationFailures());
            assertNull(ModuleManager.getDefaultHttpClient(), "an empty snapshot must clear the slot");
            assertTrue(bootstrapBuilt.awaitTermination(Duration.ofSeconds(10)),
                "the bootstrap-built client displaced by the null restore must be shut down");
        }
        finally {
            bootstrapBuilt.shutdownNow();
        }
    }

    // UNTOUCHED SLOT — a client neither displaced nor replaced during
    // bootstrap is the snapshot itself: rollback is a no-op for it and
    // must never shut it down
    @Test
    public void testRollbackLeavesUntouchedClientRunning() throws Exception {
        HttpClient preBootstrap = HttpClient.newHttpClient();
        ModuleManager.setTrustEveryOneHttpClient(preBootstrap);

        ProcessingResult<BootstrapTransactionModule> beginResult = BootstrapTransactionModule.begin();
        assertTrue(beginResult.getSuccess());
        BootstrapTransactionModule transaction = beginResult.getData();

        try {
            BootstrapRollbackReport report = transaction.rollback("http-clients-step", ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "injected step failure."));

            assertEquals(0, report.getCompensationsFailed(), "the http-client restore must not fail, got " + report.getCompensationFailures());
            assertSame(preBootstrap, ModuleManager.getTrustEveryOneHttpClient());
            assertFalse(preBootstrap.isTerminated(), "an untouched client must never be shut down by rollback");
        }
        finally {
            preBootstrap.shutdownNow();
        }
    }

}
