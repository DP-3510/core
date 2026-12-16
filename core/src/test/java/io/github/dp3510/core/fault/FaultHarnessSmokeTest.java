package io.github.dp3510.core.fault;
// java
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.fault.http.HangingHttpClient;
import io.github.dp3510.core.fault.http.ResettingHttpClient;
import io.github.dp3510.core.fault.http.ScriptedHttpClient;
import io.github.dp3510.core.fault.http.StubHttpResponse;
import io.github.dp3510.core.fault.modules.FakeExecutionListener;
import io.github.dp3510.core.fault.modules.FakeMemoryManagement;
import io.github.dp3510.core.fault.modules.FakeNetworkClient;
import io.github.dp3510.core.fault.modules.RecordingProgressController;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.fault.modules.ThrowingTask;
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.modules.perf.models.CleanupPoint;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// mat-09a acceptance: smoke-tests proving each harness piece works —
// FaultPolicy counting/factories, the scripted/hanging/resetting
// HttpClient stubs, and the throwing/recording module fakes.
public class FaultHarnessSmokeTest {

    private static final URI TEST_URI = URI.create("http://unit.test/");

    // TESTS — FaultPolicy
    @Test
    public void testNeverPolicyNeverFires() {
        FaultPolicy policy = FaultPolicy.never().asRuntimeException("boom");

        for (int i = 0; i < 5; i++)
            assertFalse(policy.shouldFire());

        assertEquals(5, policy.invocations());
    }

    @Test
    public void testOncePolicyFiresExactlyOnFirstCall() {
        FaultPolicy policy = FaultPolicy.once().asRuntimeException("boom");

        assertTrue(policy.shouldFire());
        assertFalse(policy.shouldFire());
        assertFalse(policy.shouldFire());
        assertEquals(3, policy.invocations());
    }

    @Test
    public void testOnNthPolicyFiresOnlyOnNthCall() {
        FaultPolicy policy = FaultPolicy.onNth(2).asRuntimeException("boom");

        assertFalse(policy.shouldFire());
        assertTrue(policy.shouldFire());
        assertFalse(policy.shouldFire());
        assertFalse(policy.shouldFire());
        assertEquals(4, policy.invocations());
    }

    @Test
    public void testAlwaysPolicyFiresOnEveryCall() {
        FaultPolicy policy = FaultPolicy.always().asRuntimeException("boom");

        for (int i = 0; i < 3; i++)
            assertTrue(policy.shouldFire());
    }

    @Test
    public void testOnNthRejectsNonPositiveIndex() {
        assertThrows(IllegalArgumentException.class, () -> FaultPolicy.onNth(0));
        assertThrows(IllegalArgumentException.class, () -> FaultPolicy.onNth(-3));
    }

    @Test
    public void testExceptionFactoryProducesCheckedException() {
        Throwable throwable = FaultPolicy.always().asException("checked").createThrowable();

        assertTrue(throwable instanceof Exception);
        assertFalse(throwable instanceof RuntimeException);
        assertFalse(throwable instanceof Error);
        assertEquals("checked", throwable.getMessage());
    }

    @Test
    public void testRuntimeExceptionFactoryProducesRuntimeException() {
        Throwable throwable = FaultPolicy.always().asRuntimeException("runtime").createThrowable();

        assertTrue(throwable instanceof RuntimeException);
        assertFalse(throwable instanceof Error);
        assertEquals("runtime", throwable.getMessage());
    }

    // the Error leg is mandatory: catch (Exception)-only paths must be
    // probed with a real java.lang.Error, never an Exception subtype
    @Test
    public void testErrorFactoryProducesErrorNotException() {
        Throwable throwable = FaultPolicy.always().asError("fatal").createThrowable();

        assertTrue(throwable instanceof Error);
        assertFalse(throwable instanceof Exception);
        assertEquals("fatal", throwable.getMessage());
    }

    @Test
    public void testErrorSupplierProducesCustomErrorSubtype() {
        Throwable throwable = FaultPolicy.always()
        .asError(() -> new OutOfMemoryError("injected oom"))
        .createThrowable();

        assertTrue(throwable instanceof OutOfMemoryError);
        assertFalse(throwable instanceof Exception);
    }

    @Test
    public void testCreateThrowableBuildsFreshInstancePerFire() {
        FaultPolicy policy = FaultPolicy.always().asRuntimeException("boom");

        Throwable first = policy.createThrowable();
        Throwable second = policy.createThrowable();

        assertNotSame(first, second);
    }

    // TESTS — ScriptedHttpClient
    @Test
    public void testScriptedClientFailureThenResponse() throws Exception {
        ScriptedHttpClient client = new ScriptedHttpClient()
        .enqueueFailure(new SocketException("Connection reset"))
        .enqueueResponse(StubHttpResponse.emptyOk());

        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();

        CompletableFuture<HttpResponse<String>> first = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        assertTrue(first.isCompletedExceptionally());

        CompletableFuture<HttpResponse<String>> second = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, second.get(5, TimeUnit.SECONDS).statusCode());
        assertEquals(2, client.sendCount());
    }

    @Test
    public void testScriptedClientRepeatsLastOutcomeWhenScriptExhausted() throws Exception {
        ScriptedHttpClient client = ScriptedHttpClient.alwaysFailing(new SocketException("reset"));

        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();

        for (int i = 0; i < 3; i++) {
            CompletableFuture<HttpResponse<String>> future = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            assertTrue(future.isCompletedExceptionally());
        }

        assertEquals(3, client.sendCount());
    }

    @Test
    public void testScriptedClientSynchronousThrow() {
        ScriptedHttpClient client = ScriptedHttpClient.alwaysThrowing(new IllegalStateException("client exploded"));

        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();

        assertThrows(IllegalStateException.class,
            () -> client.sendAsync(request, HttpResponse.BodyHandlers.ofString()));
    }

    @Test
    public void testScriptedClientFaultPolicyFiresOnNthCall() throws Exception {
        ScriptedHttpClient client = new ScriptedHttpClient()
        .enqueueFault(FaultPolicy.onNth(2).asRuntimeException("policy boom"));

        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();

        CompletableFuture<HttpResponse<String>> first = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, first.get(5, TimeUnit.SECONDS).statusCode());

        CompletableFuture<HttpResponse<String>> second = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        assertTrue(second.isCompletedExceptionally());
        try {
            second.get(5, TimeUnit.SECONDS);
            fail("expected the second call to fail");
        }
        catch (ExecutionException e) {
            assertTrue(e.getCause() instanceof RuntimeException);
        }
    }

    // TESTS — HangingHttpClient
    @Test
    public void testHangingClientBlocksUntilReleased() throws Exception {
        HangingHttpClient client = new HangingHttpClient();
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();

        CompletableFuture<HttpResponse<String>> future = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());

        assertFalse(awaitDone(future, 300, TimeUnit.MILLISECONDS), "the future must not complete on its own");
        assertEquals(1, client.pendingCount());

        client.release();

        assertTrue(awaitDone(future, 5, TimeUnit.SECONDS), "release() must complete the pending future");
        try {
            future.get(5, TimeUnit.SECONDS);
            fail("expected the released future to fail");
        }
        catch (ExecutionException e) {
            assertTrue(e.getCause() instanceof SocketTimeoutException);
        }
    }

    // TESTS — ResettingHttpClient
    @Test
    public void testResettingClientFailsThenRecovers() throws Exception {
        ResettingHttpClient client = new ResettingHttpClient(2, java.io.InputStream.nullInputStream());
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();

        for (int i = 0; i < 2; i++) {
            CompletableFuture<HttpResponse<String>> future = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            assertTrue(future.isCompletedExceptionally());
        }

        CompletableFuture<HttpResponse<String>> recovered = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, recovered.get(5, TimeUnit.SECONDS).statusCode());
        assertEquals(3, client.sendCount());
    }

    @Test
    public void testResettingClientAlwaysResetsByDefault() {
        ResettingHttpClient client = new ResettingHttpClient();
        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();

        for (int i = 0; i < 3; i++) {
            CompletableFuture<HttpResponse<String>> future = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            assertTrue(future.isCompletedExceptionally());
        }
    }

    // TESTS — module fakes
    @Test
    public void testFakeNetworkClientReturnsScriptedResults() {
        FakeNetworkClient client = new FakeNetworkClient()
        .enqueueError("first failure")
        .enqueueSuccess(StubHttpResponse.emptyOk());

        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();

        ProcessingResult<HttpResponse<String>> first = client.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);
        assertFalse(first.getSuccess());

        ProcessingResult<HttpResponse<String>> second = client.trySend(request, HttpResponse.BodyHandlers.ofString(), 1000);
        assertTrue(second.getSuccess());
        assertEquals(2, client.callCount());
        assertEquals(2, client.timeouts().size());
    }

    @Test
    public void testFakeNetworkClientThrowsScriptedThrowable() {
        FakeNetworkClient client = new FakeNetworkClient()
        .enqueueThrowable(new IllegalStateException("fake exploded"));

        HttpRequest request = HttpRequest.newBuilder(TEST_URI).GET().build();

        assertThrows(IllegalStateException.class,
            () -> client.trySend(request, HttpResponse.BodyHandlers.ofString()));
    }

    @Test
    public void testRecordingProgressControllerRecordsAndFaultHooks() {
        RecordingProgressController controller = new RecordingProgressController();

        ProcessingResult<LxProgressSessionInt> startResult =
            controller.startStepProgress("fake-progress", 4, "desc");

        assertTrue(startResult.getSuccess());
        assertEquals("fake-progress", controller.getStartedProgressName());
        assertEquals(4, controller.getStartedTotalSteps());

        controller.getSession().advanceStep();
        assertEquals(1, controller.getSession().getAdvanceStepCalls());

        controller.setThrowable(new IllegalStateException("progress exploded"));
        assertThrows(IllegalStateException.class,
            () -> controller.startProgress("other"));
    }

    @Test
    public void testFakeMemoryManagementReturnsCannedStateAndRecords() {
        FakeMemoryManagement memory = new FakeMemoryManagement(null, MemoryPressureState.CRITICAL);

        ProcessingResult<MemoryPressureState> pressureResult = memory.fetchPressureState();
        assertTrue(pressureResult.getSuccess());
        assertEquals(MemoryPressureState.CRITICAL, pressureResult.getData());
        assertTrue(memory.isActive());

        memory.beginScope("scope-1", 7L);
        memory.requestCleanup(CleanupPoint.AFTER_TASK, "scope-1");
        memory.endScope("scope-1");

        assertEquals(1, memory.getOpenedScopes().size());
        assertEquals(1, memory.getCleanupPoints().size());
        assertEquals(1, memory.getClosedScopes().size());
    }

    @Test
    public void testFakeMemoryManagementInjectsErrorFault() {
        FakeMemoryManagement memory = new FakeMemoryManagement();
        memory.setFailure(new OutOfMemoryError("injected"));

        assertThrows(OutOfMemoryError.class, memory::isExplicitGcDisabled);
        assertThrows(OutOfMemoryError.class, () -> memory.fetchPressureState());
    }

    @Test
    public void testFakeExecutionListenerFaultPolicyThrowsOnNth() {
        FakeExecutionListener listener = new FakeExecutionListener();
        listener.setTaskFaultPolicy(FaultPolicy.once().asError("listener fatal"));

        assertThrows(Error.class, () -> listener.onTaskRunFinished(null));
        // second call: policy exhausted -> recorded normally
        listener.onTaskRunFinished(null);
        assertEquals(1, listener.getTaskFinishedCount());
    }

    @Test
    public void testThrowingTaskHonorsFaultPolicy() {
        ThrowingTask task = new ThrowingTask("throwing-task");
        task.setFaultPolicy(FaultPolicy.always().asRuntimeException("task boom"));

        assertThrows(RuntimeException.class, () -> task.processTask(null));
    }

    // TESTS — ModuleFaultSupport install/restore on fixed roots
    @Test
    public void testModuleFaultSupportInstallsAndRestoresNetworkClient() {
        LxNetworkClientInt original = ModuleFaultSupport.captureNetworkClient();
        FakeNetworkClient fake = new FakeNetworkClient().enqueueError("fake");

        try {
            ModuleFaultSupport.installNetworkClient(fake);
            assertSame(fake, ModuleFaultSupport.captureNetworkClient());
            assertSame(fake, ModuleManager.getNetworkClient());
        }
        finally {
            ModuleFaultSupport.restoreNetworkClient(original);
        }

        assertSame(original, ModuleFaultSupport.captureNetworkClient());
    }

    // TOOLS — bounded poll for future completion; never a sleep-as-sync,
    // the deadline IS the synchronization bound
    private static boolean awaitDone(
        CompletableFuture<?> future,
        long timeout,
        TimeUnit unit
    ) throws InterruptedException {
        long deadline = System.nanoTime() + unit.toNanos(timeout);

        while (!future.isDone() && System.nanoTime() < deadline)
            Thread.sleep(5L);

        return future.isDone();
    }
}
