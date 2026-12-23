package io.github.dp3510.core.core;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.registry.RegistryManagerModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// lifecycle-hardening a-03 — BootstrapTransactionModule unit coverage:
// single-flight claim, snapshot restore (typed+keyed, payload identity),
// reverse-order compensations with failure isolation, the secret-key
// diff bound, and the pinned C-9 shutdown-race semantics (best-effort
// rollback under SHUTTING_DOWN, denials reported not forced)
@Tag("unit")
public class BootstrapTransactionModuleTest {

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

    // SINGLE-FLIGHT — two begin() calls without an intervening
    // commit/rollback: exactly one wins; the loser gets a WARNING
    // result; a sequential begin after commit works again
    @Test
    public void testSingleFlightClaimRejectsConcurrentBegin() {
        ProcessingResult<BootstrapTransactionModule> first = BootstrapTransactionModule.begin();
        assertTrue(first.getSuccess());
        assertNotNull(first.getData());

        ProcessingResult<BootstrapTransactionModule> second = BootstrapTransactionModule.begin();
        assertFalse(second.getSuccess());
        assertEquals(LogStatus.WARNING, second.getLogStatus());
        assertNotNull(second.getMessage());
        assertTrue(second.getMessage().contains("already in progress"));

        first.getData().commit();

        ProcessingResult<BootstrapTransactionModule> third = BootstrapTransactionModule.begin();
        assertTrue(third.getSuccess(), "a sequential begin after commit must be allowed, got [" + third.getMessage() + "]");
        third.getData().commit();
    }

    // SNAPSHOT RESTORE — typed+keyed entries added during "bootstrap"
    // are removed, a replaced seeded entry returns to the SNAPSHOT
    // payload instance, and untouched entries are preserved
    @Test
    public void testRollbackRestoresModuleStoreSnapshot() {
        MainModule seededMainModule = ModuleManager.getMainModule();
        assertNotNull(seededMainModule);

        ProcessingResult<BootstrapTransactionModule> beginResult = BootstrapTransactionModule.begin();
        assertTrue(beginResult.getSuccess());
        BootstrapTransactionModule transaction = beginResult.getData();

        // mutations a bootstrap step would perform
        assertTrue(ModuleManager.addModule(RollbackMarkerModule.class, new RollbackMarkerModule()));
        assertTrue(ModuleManager.addAdditionalModule("rollback-marker-key", new Object()));
        MainModule replacement = new MainModule();
        assertTrue(ModuleManager.replaceModule(MainModule.class, replacement));
        assertSame(replacement, ModuleManager.getMainModule());

        BootstrapRollbackReport report = transaction.rollback("test-step", ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "injected step failure."));

        assertNotNull(report);
        assertEquals("test-step", report.getFailedStep());
        assertEquals("injected step failure.", report.getOriginalMessage());
        assertEquals(LogStatus.ERROR, report.getOriginalLogStatus());

        // added entries are gone
        assertNull(ModuleManager.getModule(RollbackMarkerModule.class), "the typed entry added during bootstrap must be rolled back");
        assertNull(ModuleManager.getAdditionalModules("rollback-marker-key"), "the keyed entry added during bootstrap must be rolled back");

        // the seeded entry is restored to the SNAPSHOT payload instance,
        // not the bootstrap-built replacement
        assertSame(seededMainModule, ModuleManager.getMainModule(), "the seeded MainModule instance must be restored, not the replacement");

        // untouched seeded entries survive
        assertNotNull(ModuleManager.getEnvironment());
        assertNotNull(ModuleManager.getDebuggingModule());
    }

    // COMPENSATION ORDER + ISOLATION — compensations run in reverse
    // record order; a failing compensation is recorded in the report and
    // never stops the remaining ones
    @Test
    public void testRollbackRunsCompensationsInReverseOrderWithIsolation() {
        ProcessingResult<BootstrapTransactionModule> beginResult = BootstrapTransactionModule.begin();
        assertTrue(beginResult.getSuccess());
        BootstrapTransactionModule transaction = beginResult.getData();

        List<String> executionOrder = new ArrayList<>();
        AtomicInteger counter = new AtomicInteger();

        transaction.recordCompensation("first-recorded", () -> {
            executionOrder.add("first-recorded");
            counter.incrementAndGet();
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        });
        transaction.recordCompensation("second-recorded", () -> {
            executionOrder.add("second-recorded");
            return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "injected compensation failure.");
        });
        transaction.recordCompensation("third-recorded", () -> {
            executionOrder.add("third-recorded");
            counter.incrementAndGet();
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", true);
        });

        BootstrapRollbackReport report = transaction.rollback("order-step", ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "step failed."));

        // reverse record order: third, second (fails), first — the store
        // snapshot restore recorded inside begin() runs LAST
        int thirdIndex = executionOrder.indexOf("third-recorded");
        int secondIndex = executionOrder.indexOf("second-recorded");
        int firstIndex = executionOrder.indexOf("first-recorded");
        assertTrue(thirdIndex >= 0 && secondIndex > thirdIndex && firstIndex > secondIndex,
            "compensations must run in reverse record order, got " + executionOrder);
        assertEquals(2, counter.get(), "the failing compensation must not stop the remaining ones");

        assertEquals(1, report.getCompensationsFailed(), "the injected compensation failure must land in the report");
        assertEquals("second-recorded", report.getCompensationFailures().get(0).getStepName());
        assertEquals("injected compensation failure.", report.getCompensationFailures().get(0).getMessage());
    }

    // SECRET-KEY DIFF — only keys added AFTER begin() are removed; a
    // pre-existing key survives untouched
    @Test
    public void testRollbackRemovesOnlyBootstrapAddedSecretKeys() {
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        assertNotNull(secretManager);

        char[] preExisting = "pre-existing".toCharArray();
        assertTrue(secretManager.put("PRE_EXISTING_SECRET", preExisting).getSuccess());

        ProcessingResult<BootstrapTransactionModule> beginResult = BootstrapTransactionModule.begin();
        assertTrue(beginResult.getSuccess());
        BootstrapTransactionModule transaction = beginResult.getData();

        assertTrue(secretManager.put("BOOTSTRAP_ADDED_SECRET", "added".toCharArray()).getSuccess());
        assertTrue(secretManager.exist("BOOTSTRAP_ADDED_SECRET"));

        BootstrapRollbackReport report = transaction.rollback("secret-step", ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "step failed."));

        assertFalse(secretManager.exist("BOOTSTRAP_ADDED_SECRET"), "the bootstrap-added secret key must be removed");
        assertTrue(secretManager.exist("PRE_EXISTING_SECRET"), "the pre-existing secret key must survive");
        assertEquals(0, report.getCompensationsFailed(), "the secret diff must not fail, got " + report.getCompensationFailures());
    }

    // C-9 SHUTDOWN RACE (pinned semantics) — with the lifecycle already
    // SHUTTING_DOWN the a-02 gate denies the store mutations: the
    // denials land as CompensationFailure entries (best-effort, no gate
    // bypass), rollback still completes and releases the claim
    @Test
    public void testRollbackUnderShuttingDownIsBestEffort() {
        ProcessingResult<BootstrapTransactionModule> beginResult = BootstrapTransactionModule.begin();
        assertTrue(beginResult.getSuccess());
        BootstrapTransactionModule transaction = beginResult.getData();

        // the "bootstrap" mutation lands while the lifecycle still
        // permits it; the shutdown latch arrives BEFORE the rollback runs
        assertTrue(ModuleManager.addModule(RollbackMarkerModule.class, new RollbackMarkerModule()));
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.SHUTTING_DOWN, "test shutdown in progress.");

        BootstrapRollbackReport report = transaction.rollback("shutdown-race-step", ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "step failed."));

        assertNotNull(report);
        assertTrue(report.getCompensationsFailed() > 0,
            "the gate-denied store restore must be reported as compensation failures under SHUTTING_DOWN, got " + report.getCompensationFailures());

        // the claim was still released — a later begin is not wedged
        ProcessingResult<BootstrapTransactionModule> nextBegin = BootstrapTransactionModule.begin();
        assertTrue(nextBegin.getSuccess(), "the claim must be released even when rollback compensations are denied");
        nextBegin.getData().abort();
    }

    // F4 ALREADY-CLOSED WINDOW — the phase-guarded close compensation
    // treats COMPLETED and TERMINATED as success NOTES, never rollback
    // failures: the window is closed, not re-closed. Open+complete the
    // window directly, record the close compensation on a transaction
    // and roll back — zero failures, phase untouched, note recorded
    @Test
    public void testWindowCloseOnAlreadyClosedPhaseIsSuccessNote() {
        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess(), "Opening the registry bootstrap window failed.");
        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertNotNull(registryManager);
        assertEquals(RegistryBootstrapPhase.IN_PROGRESS, registryManager.getBootstrapPhase());
        assertTrue(registryBootstrap.completeBootstrap().getSuccess(), "Completing the registry bootstrap window failed.");
        assertEquals(RegistryBootstrapPhase.COMPLETED, registryManager.getBootstrapPhase());

        ProcessingResult<BootstrapTransactionModule> beginResult = BootstrapTransactionModule.begin();
        assertTrue(beginResult.getSuccess());
        BootstrapTransactionModule transaction = beginResult.getData();
        transaction.recordCompensation("registry-bootstrap-phase", transaction::closeRegistryWindow);

        BootstrapRollbackReport report = transaction.rollback("window-step", ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "step failed."));

        assertEquals(0, report.getCompensationsFailed(), "an already-COMPLETED window must not fail the rollback, got " + report.getCompensationFailures());
        assertEquals(RegistryBootstrapPhase.COMPLETED, registryManager.getBootstrapPhase(), "the phase must stay COMPLETED — the guard must not re-close");
        assertTrue(report.getNotes().stream().anyMatch(note -> note.contains("already closed")),
            "the already-closed window must be recorded as a success note, got " + report.getNotes());

        // TERMINATED (the a-04 shutdown freeze) is the same success-note
        // branch — terminateRegistryManagement is reachable from
        // COMPLETED and lives on the concrete manager
        assertTrue(((RegistryManagerModule) registryManager).terminateRegistryManagement().getSuccess(), "Terminating registry management failed.");
        assertEquals(RegistryBootstrapPhase.TERMINATED, registryManager.getBootstrapPhase());

        ProcessingResult<BootstrapTransactionModule> secondBegin = BootstrapTransactionModule.begin();
        assertTrue(secondBegin.getSuccess());
        BootstrapTransactionModule secondTransaction = secondBegin.getData();
        secondTransaction.recordCompensation("registry-bootstrap-phase", secondTransaction::closeRegistryWindow);

        BootstrapRollbackReport secondReport = secondTransaction.rollback("window-step-2", ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "step failed."));

        assertEquals(0, secondReport.getCompensationsFailed(), "an already-TERMINATED window must not fail the rollback, got " + secondReport.getCompensationFailures());
        assertEquals(RegistryBootstrapPhase.TERMINATED, registryManager.getBootstrapPhase());
        assertTrue(secondReport.getNotes().stream().anyMatch(note -> note.contains("already closed")),
            "the TERMINATED window must be recorded as a success note, got " + secondReport.getNotes());
    }

    // COMMIT DISCARDS — after commit the undo list is gone: a rollback
    // call is a no-op that still releases cleanly and restores nothing
    @Test
    public void testCommitDiscardsUndoState() {
        ProcessingResult<BootstrapTransactionModule> beginResult = BootstrapTransactionModule.begin();
        assertTrue(beginResult.getSuccess());
        BootstrapTransactionModule transaction = beginResult.getData();

        transaction.recordCompensation("never-run", () -> {
            fail("a committed transaction must never run compensations");
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "unreachable", true);
        });

        transaction.commit();

        BootstrapRollbackReport report = transaction.rollback("post-commit-step", ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "step failed."));
        assertNotNull(report);
        assertEquals(0, report.getCompensationsRun(), "a committed transaction must not run any rollback step");

        // sequential re-run works
        ProcessingResult<BootstrapTransactionModule> nextBegin = BootstrapTransactionModule.begin();
        assertTrue(nextBegin.getSuccess());
        nextBegin.getData().commit();
    }

    // HELPERS
    // throwaway typed module used to prove store snapshot restore
    public static class RollbackMarkerModule {
    }

}
