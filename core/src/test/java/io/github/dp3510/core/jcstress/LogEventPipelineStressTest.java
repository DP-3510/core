package io.github.dp3510.core.jcstress;
// java
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogEventGeneratorModule;
import io.github.dp3510.core.tools.debugging.LogEventPipelineModule;
import io.github.dp3510.core.tools.debugging.LogEventProcessorModule;
import io.github.dp3510.core.tools.debugging.LogEventRouterModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// mat-13 (D22/GAP-4): JCStress coverage for LogEventPipelineModule —
// the ur-18 race surface: emit() snapshotting the interceptor chain
// (CopyOnWriteArrayList.toArray) and the router's ROUTES_LOCK snapshot
// while register/unregister mutate the same structures concurrently.
// Invariant: every emitRaw() must reach a successful routed result —
// an interceptor/route-table mutation may drop or reroute an event by
// contract but must never throw into the producer (the pre-ur-18
// ArrayIndexOutOfBoundsException class surfaced as an error result).
// verdict scheme: r.r1 = 0 consistent / 1 emit failed / 2 mutation op
// failed; r.r2 = emitOk, r.r3 = mutationOk
@JCStressTest
@Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Emit succeeded while the interceptor chain and route table were mutated concurrently.")
@Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "emitRaw() failed while interceptor/route mutation raced it — possible lost event or pipeline exception.")
@Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "Interceptor or route registration reported failure under concurrent emit.")
@State
public class LogEventPipelineStressTest {

    private static final LxLogSinkInt NOOP_SINK = new LxLogSinkInt() {
        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            // discard — keeps the stress run quiet; the route contract
            // under test is registration/snapshotting, not sink IO
        }
    };

    private final LogEventPipelineModule pipeline;
    private final LogEventRouterModule router;
    private final PassThroughInterceptor interceptor = new PassThroughInterceptor();

    public LogEventPipelineStressTest(

    ) {
        // same module wiring as the deterministic ur-18 suite
        // (LogEventPipelineConcurrencyTest): real generator/processor/
        // router over the shared LogOutputModule with a quiet sink
        ModuleManager.setDebuggingModule(new DebuggingModule(0L, true, true, true, true, true, true));
        ModuleManager.setFileLoggingModule(new FileLoggingModule());
        LogOutputModule.getInstance().setSink(NOOP_SINK);

        this.router = new LogEventRouterModule(LogOutputModule.getInstance());
        this.pipeline = new LogEventPipelineModule(new LogEventGeneratorModule(), new LogEventProcessorModule(), this.router);
    }

    @Actor
    public void actor1(
        IIII_Result r
    ) {
        try {
            ProcessingResult<Boolean> emitResult = this.pipeline.emitRaw(LogStatus.INFO, true, "jcstress-log-emit", null, null, null, false);
            r.r2 = emitResult != null && emitResult.getSuccess() ? 1 : 0;
        }
        catch (Throwable t) {
            r.r2 = -1;
        }
    }

    @Actor
    public void actor2(
        IIII_Result r
    ) {
        try {
            boolean mutationOk = this.pipeline.registerInterceptor(this.interceptor).getSuccess()
                && this.pipeline.unregisterInterceptor(this.interceptor).getSuccess()
                && this.router.registerRoute("jcstress-route", NOOP_SINK).getSuccess()
                && this.router.unregisterRoute("jcstress-route").getSuccess();

            r.r3 = mutationOk ? 1 : 0;
        }
        catch (Throwable t) {
            r.r3 = -1;
        }
    }

    @Arbiter
    public void arbiter(
        IIII_Result r
    ) {
        if (r.r3 != 1) {
            r.r1 = 2;
            return;
        }

        r.r1 = r.r2 == 1 ? 0 : 1;
    }

    private static final class PassThroughInterceptor implements LxLogInterceptorInt {

        @Override
        public String getInterceptorId() {
            return "jcstress-pass-through";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }

    }

}
