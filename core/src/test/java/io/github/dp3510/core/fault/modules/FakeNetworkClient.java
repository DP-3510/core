package io.github.dp3510.core.fault.modules;
// java
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
// own
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// mat-09a fault-injection harness — LxNetworkClientInt fake for module-
// boundary tests (secrets loaders, adapters, mat-09b/d legs). Each
// trySend consumes ONE scripted outcome; when the script is exhausted
// the LAST outcome repeats. Outcome kinds:
//   enqueueResult(result)   -> returns the canned ProcessingResult
//   enqueueSuccess(body)    -> returns success(HttpResponse)
//   enqueueError(message)   -> returns error result
//   enqueueThrowable(t)     -> throws synchronously (unchecked only —
//                              use FaultPolicy.sneakyThrow semantics via
//                              asRuntimeException/asError policies)
// Every call records the request and the timeout for assertions.
public final class FakeNetworkClient implements LxNetworkClientInt {

    // SCRIPT ENTRY — package-private value type
    private static final class ScriptEntry {

        // VARIABLES
        final Object PAYLOAD;
        final boolean IS_THROWABLE;

        private ScriptEntry(
            Object payload,
            boolean isThrowable
        ) {
            this.PAYLOAD = payload;
            this.IS_THROWABLE = isThrowable;
        }
    }

    // VARIABLES
    private final Queue<ScriptEntry> SCRIPT;
    private final List<HttpRequest> REQUESTS;
    private final List<Long> TIMEOUTS;
    private final AtomicInteger CALL_COUNT;

    private volatile ScriptEntry LAST_ENTRY;

    // CONSTRUCTORS
    public FakeNetworkClient(

    ) {
        this.SCRIPT = new ConcurrentLinkedQueue<>();
        this.REQUESTS = new CopyOnWriteArrayList<>();
        this.TIMEOUTS = new CopyOnWriteArrayList<>();
        this.CALL_COUNT = new AtomicInteger(0);
    }

    // SCRIPTING
    public FakeNetworkClient enqueueResult(
        ProcessingResult<?> result
    ) {
        this.SCRIPT.add(new ScriptEntry(result, false));
        return this;
    }

    public FakeNetworkClient enqueueSuccess(
        HttpResponse<?> response
    ) {
        return enqueueResult(ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake success.", response));
    }

    public FakeNetworkClient enqueueError(
        String message
    ) {
        return enqueueResult(ProcessingResult.errorWithoutOutput(LogStatus.ERROR, message));
    }

    public FakeNetworkClient enqueueThrowable(
        Throwable throwable
    ) {
        if (!(throwable instanceof RuntimeException) && !(throwable instanceof Error))
            throw new IllegalArgumentException("enqueueThrowable requires an unchecked throwable, got [" + throwable.getClass().getName() + "].");

        this.SCRIPT.add(new ScriptEntry(throwable, true));
        return this;
    }

    // RECORDING
    public int callCount(

    ) {
        return this.CALL_COUNT.get();
    }

    public List<HttpRequest> requests(

    ) {
        return this.REQUESTS;
    }

    public List<Long> timeouts(

    ) {
        return this.TIMEOUTS;
    }

    // LxNetworkClientInt
    @Override
    @SuppressWarnings("unchecked")
    public <T> ProcessingResult<HttpResponse<T>> trySend(
        HttpRequest request,
        BodyHandler<T> bodyHandler
    ) {
        return trySend(request, bodyHandler, -1L);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> ProcessingResult<HttpResponse<T>> trySend(
        HttpRequest request,
        BodyHandler<T> bodyHandler,
        long timeout
    ) {
        this.CALL_COUNT.incrementAndGet();
        this.REQUESTS.add(request);
        this.TIMEOUTS.add(timeout);

        ScriptEntry entry = nextEntry();

        if (entry.IS_THROWABLE)
            io.github.dp3510.core.fault.FaultPolicy.sneakyThrow((Throwable) entry.PAYLOAD);

        return (ProcessingResult<HttpResponse<T>>) entry.PAYLOAD;
    }

    // TOOLS
    private ScriptEntry nextEntry(

    ) {
        ScriptEntry entry = this.SCRIPT.poll();
        if (entry == null)
            entry = this.LAST_ENTRY;

        if (entry == null)
            return new ScriptEntry(
                ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "FakeNetworkClient has no scripted outcome."), false);

        this.LAST_ENTRY = entry;
        return entry;
    }
}
