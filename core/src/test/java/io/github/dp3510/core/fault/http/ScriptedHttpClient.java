package io.github.dp3510.core.fault.http;
// java
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
// own
import io.github.dp3510.core.fault.FaultPolicy;

// mat-09a fault-injection harness — scripted HttpClient stub.
//
// Each sendAsync consumes ONE scripted outcome; when the script is
// exhausted the LAST outcome repeats, so a single enqueued outcome acts
// as "always". Outcome kinds:
//   enqueueFailure(t)      -> future completes exceptionally (any
//                             Throwable, incl. checked — mirrors a real
//                             transport failure surfacing through
//                             CompletableFuture)
//   enqueueThrow(t)        -> sendAsync throws synchronously (must be
//                             unchecked; exercises catch-Throwable
//                             safety nets)
//   enqueueResponse(r)     -> future completes with the canned
//                             HttpResponse (cast unchecked, same as the
//                             historical stubs)
//   enqueueHang()          -> future never completes (timeout/interrupt
//                             legs; prefer HangingHttpClient when a
//                             release() is needed)
//   enqueueFault(policy)   -> policy.shouldFire() ? completes
//                             exceptionally with
//                             policy.createThrowable() : falls back to
//                             an empty 200 OK response
//
// Every call is recorded (requests + sendCount) for retry assertions.
public class ScriptedHttpClient extends StubHttpClient {

    // SCRIPTED OUTCOME — package-private value type
    static final class ScriptedOutcome {

        // ENUMS
        enum Kind {
            COMPLETE_EXCEPTIONALLY,
            THROW,
            RESPOND,
            HANG,
            FAULT_POLICY
        }

        // VARIABLES
        final Kind KIND;
        final Throwable THROWABLE;
        final HttpResponse<?> RESPONSE;
        final FaultPolicy POLICY;

        private ScriptedOutcome(
            Kind kind,
            Throwable throwable,
            HttpResponse<?> response,
            FaultPolicy policy
        ) {
            this.KIND = kind;
            this.THROWABLE = throwable;
            this.RESPONSE = response;
            this.POLICY = policy;
        }

        static ScriptedOutcome exceptionally(
            Throwable throwable
        ) {
            return new ScriptedOutcome(Kind.COMPLETE_EXCEPTIONALLY, throwable, null, null);
        }

        static ScriptedOutcome throwSync(
            Throwable throwable
        ) {
            return new ScriptedOutcome(Kind.THROW, throwable, null, null);
        }

        static ScriptedOutcome respond(
            HttpResponse<?> response
        ) {
            return new ScriptedOutcome(Kind.RESPOND, null, response, null);
        }

        static ScriptedOutcome hang(

        ) {
            return new ScriptedOutcome(Kind.HANG, null, null, null);
        }

        static ScriptedOutcome fault(
            FaultPolicy policy
        ) {
            return new ScriptedOutcome(Kind.FAULT_POLICY, null, null, policy);
        }
    }

    // VARIABLES
    private final Queue<ScriptedOutcome> SCRIPT;
    private final List<HttpRequest> REQUESTS;
    private final AtomicInteger SEND_COUNT;

    private volatile ScriptedOutcome LAST_OUTCOME;

    // CONSTRUCTORS
    public ScriptedHttpClient(

    ) {
        this.SCRIPT = new ConcurrentLinkedQueue<>();
        this.REQUESTS = new CopyOnWriteArrayList<>();
        this.SEND_COUNT = new AtomicInteger(0);
    }

    // FACTORIES — common one-outcome scripts
    public static ScriptedHttpClient alwaysFailing(
        Throwable failure
    ) {
        ScriptedHttpClient client = new ScriptedHttpClient();
        client.enqueueFailure(failure);
        return client;
    }

    public static ScriptedHttpClient alwaysThrowing(
        Throwable throwable
    ) {
        ScriptedHttpClient client = new ScriptedHttpClient();
        client.enqueueThrow(throwable);
        return client;
    }

    public static ScriptedHttpClient responding(
        HttpResponse<?> response
    ) {
        ScriptedHttpClient client = new ScriptedHttpClient();
        client.enqueueResponse(response);
        return client;
    }

    // SCRIPTING
    public ScriptedHttpClient enqueueFailure(
        Throwable throwable
    ) {
        this.SCRIPT.add(ScriptedOutcome.exceptionally(throwable));
        return this;
    }

    public ScriptedHttpClient enqueueThrow(
        Throwable throwable
    ) {
        if (!(throwable instanceof RuntimeException) && !(throwable instanceof Error))
            throw new IllegalArgumentException("enqueueThrow requires an unchecked throwable, got [" + throwable.getClass().getName() + "].");

        this.SCRIPT.add(ScriptedOutcome.throwSync(throwable));
        return this;
    }

    public ScriptedHttpClient enqueueResponse(
        HttpResponse<?> response
    ) {
        this.SCRIPT.add(ScriptedOutcome.respond(response));
        return this;
    }

    public ScriptedHttpClient enqueueHang(

    ) {
        this.SCRIPT.add(ScriptedOutcome.hang());
        return this;
    }

    // policy-driven failure: when the policy does not fire the call falls
    // back to an empty 200 OK response so "fail on nth, succeed
    // otherwise" scripts need no extra entries
    public ScriptedHttpClient enqueueFault(
        FaultPolicy policy
    ) {
        this.SCRIPT.add(ScriptedOutcome.fault(policy));
        return this;
    }

    // RECORDING
    public int sendCount(

    ) {
        return this.SEND_COUNT.get();
    }

    public List<HttpRequest> requests(

    ) {
        return this.REQUESTS;
    }

    // SEND
    @Override
    @SuppressWarnings("unchecked")
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler
    ) {
        this.SEND_COUNT.incrementAndGet();
        this.REQUESTS.add(request);

        ScriptedOutcome outcome = nextOutcome();

        switch (outcome.KIND) {
            case THROW:
                FaultPolicy.sneakyThrow(outcome.THROWABLE);
                return null;
            case HANG:
                return new CompletableFuture<>();
            case RESPOND:
                return CompletableFuture.completedFuture((HttpResponse<T>) outcome.RESPONSE);
            case FAULT_POLICY:
                if (outcome.POLICY.shouldFire()) {
                    CompletableFuture<HttpResponse<T>> faultFuture = new CompletableFuture<>();
                    faultFuture.completeExceptionally(outcome.POLICY.createThrowable());
                    return faultFuture;
                }

                return CompletableFuture.completedFuture(
                    (HttpResponse<T>) StubHttpResponse.emptyOk());
            case COMPLETE_EXCEPTIONALLY:
            default:
                CompletableFuture<HttpResponse<T>> failedFuture = new CompletableFuture<>();
                failedFuture.completeExceptionally(outcome.THROWABLE);
                return failedFuture;
        }
    }

    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(
        HttpRequest request,
        BodyHandler<T> responseBodyHandler,
        HttpResponse.PushPromiseHandler<T> pushPromiseHandler
    ) {
        return sendAsync(request, responseBodyHandler);
    }

    // TOOLS
    private ScriptedOutcome nextOutcome(

    ) {
        ScriptedOutcome outcome = this.SCRIPT.poll();
        if (outcome == null)
            outcome = this.LAST_OUTCOME;

        if (outcome == null)
            return ScriptedOutcome.exceptionally(
                new IllegalStateException("ScriptedHttpClient has no scripted outcome for call [" + this.SEND_COUNT.get() + "]."));

        this.LAST_OUTCOME = outcome;
        return outcome;
    }
}
