package io.github.dp3510.core.core;
// java
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
// core
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.AsyncFileLogSinkModule;
import io.github.dp3510.core.tools.debugging.FileLogSinkModule;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogEventCategory;
import io.github.dp3510.core.tools.debugging.LogOverflowPolicies;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.LogSaturationMetrics;
import io.github.dp3510.core.tools.debugging.MemoryReserveModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeControllerModule;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeModule;

import static org.junit.jupiter.api.Assertions.*;

// lifecycle-hardening c-08 — cross-cutting integration tests spanning
// the c-01..c-07 areas:
//   1. bootstrap-failure path with a COMMITTED emergency reserve —
//      the a-03 rollback compensation must release it exactly once;
//   2. bootstrap with an UNALLOCATABLE reserve — degraded-but-running:
//      the bootstrap must still succeed and report the failed reserve;
//   3. degraded mode DURING shutdown — recovery evaluations are
//      refused under SHUTTING_DOWN (no resurrection), and teardown
//      (controller.stop) still releases the reserve and stops the
//      probe while state stays readable;
//   4. degraded mode with a STALLED file sink — c-04 bounded drops are
//      counted per category and the console channel keeps working;
//   5. secret redaction ON during an OOM emergency report — the
//      context string is scrubbed before it can reach any sink.
@Tag("integration")
public class LifecycleHardeningCrossCuttingTest {

    @TempDir
    Path tempDir;

    @BeforeEach
    public void resetRegistryBefore() {
        ModuleManager.resetForTests();
        BootstrapTransactionModule.resetForTests();
        MemoryReserveModule.resetForTests();
    }

    @AfterEach
    public void resetRegistryAfter() {
        ModuleManager.resetForTests();
        BootstrapTransactionModule.resetForTests();
        MemoryReserveModule.resetForTests();
    }

    // -----------------------------------------------------------------
    // 1 — bootstrap failure AFTER the reserve was committed: the a-03
    //     rollback compensation ("memory-reserve" -> releaseForEmergency)
    //     must return the bytes to the heap; a failed bootstrap must
    //     never leak the reserve into the next runtime
    // -----------------------------------------------------------------
    @Test
    public void testBootstrapFailureReleasesCommittedReserve() {
        Map<String, String> values = baseValues();
        values.put("RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES", "1048576");
        // fails deep in "building additional modules" — AFTER the
        // memory-reserve bootstrap step committed the reserve
        values.put("NETWORK_MODULE_TLS_VERSION", "TLSv1.0");

        ProcessingResult<Boolean> result = new CoreStarterModule(
            "c08-reserve-rollback",
            EnvironmentModule.of(values)
        ).processingWithResult();

        assertNotNull(result);
        assertFalse(result.getSuccess(), "the invalid TLS version must fail the bootstrap");
        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleStatus().getState());
        assertFalse(MemoryReserveModule.isReserveHeld(),
            "the rollback compensation must release the committed reserve");
        assertTrue(MemoryReserveModule.isReserveReleased(),
            "releaseForEmergency must have run exactly once through the compensation");
        assertFalse(MemoryReserveModule.isReserveAllocationFailed());
    }

    // -----------------------------------------------------------------
    // 2 — reserve ALLOCATION failure must degrade, never fail: an
    //     oversized configured reserve (> max byte[] capacity) leaves
    //     the runtime running WITHOUT a reserve
    // -----------------------------------------------------------------
    @Test
    public void testUnallocatableReserveDoesNotFailBootstrap() {
        Map<String, String> values = baseValues();
        values.put("RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES", "999999999999");

        ProcessingResult<Boolean> result = new CoreStarterModule(
            "c08-reserve-degraded",
            EnvironmentModule.of(values)
        ).processingWithResult();

        assertNotNull(result);
        assertTrue(result.getSuccess(),
            "a reserve that cannot be allocated must degrade to no-reserve, not fail bootstrap — got [" + result.getMessage() + "]");
        assertTrue(MemoryReserveModule.isReserveAllocationFailed(),
            "the oversized reserve must be recorded as an allocation failure");
        assertFalse(MemoryReserveModule.isReserveHeld());
    }

    // -----------------------------------------------------------------
    // 3 — degraded mode DURING shutdown: EMERGENCY latched, lifecycle
    //     SHUTTING_DOWN — recovery evaluations are refused (no
    //     resurrection), and teardown still releases the reserve,
    //     stops the probe and leaves state readable
    // -----------------------------------------------------------------
    @Test
    public void testDegradedModeDuringShutdownHasNoRecoveryResurrection() {
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.STARTED, "c08-running");

        MemoryReserveModule.installReserveForTests(new byte[2048]);
        assertTrue(MemoryReserveModule.isReserveHeld());

        // latch EMERGENCY through the real production path
        ModuleManager.setOutOfMemoryDetected(true);
        assertTrue(ModuleManager.isOutOfMemoryDetected());

        LxDegradedModeInt degradedMode = ModuleManager.getDegradedMode();
        assertNotNull(degradedMode, "the seeded degraded-mode controller must be registered");
        assertTrue(degradedMode.isDegraded());

        // shutdown begins — the lifecycle mirror flips to SHUTTING_DOWN
        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.SHUTTING_DOWN, "c08-shutdown");

        // recovery evaluations must be REFUSED: even with a healthy
        // heap the state can never step down during shutdown
        for (int i = 0; i < 5; i++) {
            degradedMode.requestRecoveryEvaluation();
            assertTrue(degradedMode.isDegraded(),
                "recovery evaluation " + i + " must not resurrect the runtime during shutdown");
        }

        // resource release is unaffected by the degraded state:
        // teardown stops the probe AND releases the reserve while the
        // state stays readable
        assertTrue(degradedMode instanceof RuntimeDegradedModeControllerModule);
        ProcessingResult<Boolean> stopResult =
            ((RuntimeDegradedModeControllerModule) degradedMode).stop();

        assertNotNull(stopResult);
        assertTrue(stopResult.getSuccess(), "controller teardown must succeed during degraded shutdown");
        assertFalse(MemoryReserveModule.isReserveHeld(),
            "teardown must release the still-held reserve");
        assertTrue(MemoryReserveModule.isReserveReleased());
        assertTrue(degradedMode.isDegraded(),
            "the EMERGENCY state must remain readable after teardown — sticky for the session");
    }

    // -----------------------------------------------------------------
    // 4 — degraded mode with a STALLED file sink: CORE-category lines
    //     take the bounded time-boxed drop path (counted as audit
    //     loss), and the console channel keeps delivering every line
    // -----------------------------------------------------------------
    @Test
    public void testDegradedModeWithStalledFileSinkCountsBoundedDrops() throws Exception {
        LogOutputModule logOutput = LogOutputModule.getInstance();

        RecordingSink consoleSink = new RecordingSink();

        // install a small enqueue timeout so the bounded-offer drops
        // resolve in milliseconds, not the 250 ms default — the
        // configurations module is replaceable through the standard
        // typed-module path and removed again in finally
        boolean configsInstalled = ModuleManager.addModule(
            RuntimeResilienceConfigurationsModule.class, fastDropConfigs());

        FileLogSinkModule blockingDelegate = newStallingDelegate();
        LogSaturationMetrics metrics = new LogSaturationMetrics();
        AsyncFileLogSinkModule fileSink =
            new AsyncFileLogSinkModule(blockingDelegate, 4, metrics, LogOverflowPolicies.DEFAULT_RESOLVER);

        try {
            logOutput.setSink(consoleSink);
            logOutput.setFileSink(fileSink);

            // enter degraded mode, then drive CORE audit traffic into
            // the stalled file channel
            ModuleManager.setOutOfMemoryDetected(true);

            CountDownLatch writerEntered = this.stallingDelegateEntered;
            fileSink.print("stall-seed", false, LogStatus.CORE, LogEventCategory.CORE);
            assertTrue(writerEntered.await(10, TimeUnit.SECONDS),
                "the file-sink writer never reached the stalled delegate");

            int emitted = 0;
            for (int i = 0; i < 12; i++) {
                // MESSAGE (not INFO): the default DebuggingModule has
                // INFO_OUT_PUT=false, so INFO events never reach the
                // console channel — MESSAGE is console-enabled by
                // default while the CORE category still drives the
                // audit-drop accounting on the file channel
                logOutput.emitEvent(new LogEvent<>(
                    (ZonedDateTime) null, LogStatus.MESSAGE, true,
                    "c08-core-stall-" + i, null, null, null, false,
                    LogEventCategory.CORE));
                emitted++;
            }

            // bounded drops MUST be counted — a stalled file sink can
            // never strand or block the producer unboundedly
            assertTrue(metrics.getDroppedCoreTimeout() > 0,
                "CORE lines dropped under the stalled file sink must be counted as audit loss, got ["
                    + metrics.getDroppedCoreTimeout() + "]");

            // the console channel keeps working: every emitted event
            // reached the recording sink regardless of the file stall
            Set<String> consoleLines = consoleSink.snapshot();
            for (int i = 0; i < emitted; i++)
                assertTrue(consoleLines.toString().contains("c08-core-stall-" + i),
                    "console sink lost CORE line [" + i + "] while the file sink was stalled");
        }
        finally {
            // release the stalled delegate BEFORE close() — the writer
            // join inside close() would otherwise wait out the stall
            this.releaseStallingDelegate.countDown();
            fileSink.close();
            logOutput.setFileSink(null);
            logOutput.resetSink();

            if (configsInstalled)
                ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
        }
    }

    // -----------------------------------------------------------------
    // 5 — secret redaction ON during an OOM emergency report: the
    //     report context passes through the same scrub gate as every
    //     other emission, so secret-shaped material can never reach a
    //     sink even on the degraded-mode path
    // -----------------------------------------------------------------
    @Test
    public void testSecretRedactionAppliesToOutOfMemoryEmergencyReport() {
        LogOutputModule logOutput = LogOutputModule.getInstance();
        RecordingSink consoleSink = new RecordingSink();

        try {
            logOutput.setSink(consoleSink);

            ProcessingResult<Boolean> report = RuntimeDegradedModeModule.reportOutOfMemory(
                "login password=hunter2 token=abc123",
                new OutOfMemoryError("c08-redaction-oom"));

            assertNotNull(report, "the emergency report must return a bounded result");

            Set<String> lines = consoleSink.snapshot();
            String all = String.join("\n", lines);

            assertFalse(all.contains("hunter2"),
                "the secret value must never reach a sink — got [" + all + "]");
            assertFalse(all.contains("abc123"),
                "the token value must never reach a sink — got [" + all + "]");
            assertTrue(all.contains("<redacted>"),
                "the scrubbed markers must be present — got [" + all + "]");
            assertTrue(all.contains("degraded mode"),
                "the emergency report line itself must still be delivered — got [" + all + "]");

            // once-only: a second OOM while EMERGENCY returns the
            // preallocated fallback WITHOUT a second report line
            int degradedLines = 0;
            for (String line : lines) {
                if (line.contains("entered degraded mode"))
                    degradedLines++;
            }
            assertEquals(1, degradedLines, "exactly one emergency report line per EMERGENCY entry");

            ProcessingResult<Boolean> second = RuntimeDegradedModeModule.reportOutOfMemory(
                "again password=hunter2", new OutOfMemoryError("c08-redaction-oom-2"));
            assertNotNull(second);
            assertFalse(second.getSuccess(), "the repeat OOM must return the preallocated fallback");

            Set<String> after = consoleSink.snapshot();
            for (String line : after) {
                if (line.contains("entered degraded mode") && !lines.contains(line))
                    fail("a second emergency report line was emitted: [" + line + "]");
            }
        }
        finally {
            logOutput.resetSink();
        }
    }

    // HELPERS
    private static Map<String, String> baseValues() {
        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", "true");
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "c08-cross-cutting-test");
        values.put("NETWORK_MODULE_SSL_ENABLED", "false");
        values.put("VAULT_MODULE_USE", "false");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");
        values.put("NETWORK_MODULE_TLS_VERSION", "TLSv1.3");
        return values;
    }

    // configurations identical to the absent-module defaults except a
    // 20 ms log enqueue timeout — the bounded-offer drops in the
    // stalled-sink test resolve in milliseconds
    private static RuntimeResilienceConfigurationsModule fastDropConfigs() {
        return new RuntimeResilienceConfigurationsModule(
            70, 3, 30000L, 85, 4194304L, 0L, true, "",
            20L, 60000L, true, 1024
        );
    }

    // stall latches for the file-sink delegate — instance fields so the
    // anonymous FileLogSinkModule subclass can reach them
    private final CountDownLatch stallingDelegateEntered = new CountDownLatch(1);
    private final CountDownLatch releaseStallingDelegate = new CountDownLatch(1);

    // a FileLogSinkModule whose FIRST delegate print blocks until the
    // test releases it — models a stalled file channel
    private FileLogSinkModule newStallingDelegate() {
        return new FileLogSinkModule(
            this.tempDir, fetchFileLoggingModule()) {
            private final AtomicBoolean firstDelegateCall = new AtomicBoolean(true);

            @Override
            public void print(
                String output,
                boolean errorStream,
                LogStatus logStatus
            ) {
                if (this.firstDelegateCall.compareAndSet(true, false)) {
                    stallingDelegateEntered.countDown();

                    try {
                        releaseStallingDelegate.await(60, TimeUnit.SECONDS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }

                super.print(output, errorStream, logStatus);
            }
        };
    }

    private FileLoggingModule fetchFileLoggingModule() {
        return new FileLoggingModule(
            true,
            this.tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            true,
            true,
            true,
            true,
            true,
            true,
            false,
            "terminal-session.log",
            "tasks",
            true
        );
    }

    // recording console sink — every print overload funnels into the
    // 2-arg record via the interface defaults
    private static class RecordingSink implements LxLogSinkInt {

        private final Set<String> lines =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            this.lines.add(String.valueOf(output));
        }

        public Set<String> snapshot(
        ) {
            return new HashSet<>(this.lines);
        }
    }
}
