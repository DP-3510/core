package io.github.dp3510.core.tools.debugging;
// java
import java.util.concurrent.CopyOnWriteArrayList;
// mvn
// own
import io.github.dp3510.core.interfaces.logging.LxLogEventGeneratorInt;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.logging.LxLogProcessorInt;
import io.github.dp3510.core.interfaces.logging.LxLogRouterInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// log event pipeline orchestrator: chains the four universal logging
// stages — generation -> interception -> processing -> routing — for
// every emitted LogEvent. ProcessingResult feeds pre-built events into
// emit(); producers without structured fields use emitRaw() which runs
// the generator stage first
//
// interceptor chain order is the REGISTRATION order (getInterceptorId
// is an identity key, not an ordering key — pinned by the ur-10
// contract review); the chain is a CopyOnWriteArrayList so emit() never
// takes a pipeline lock and registration is safe from any thread
//
// stage semantics (pinned by the stage contracts):
//   - interceptor error result DROPS the event before processing
//   - processor error result SUPPRESSES the event before routing
//   - router error result is reported back but sink-level failures
//     still bypass through printStreamFailure
// every stage result inside the pipeline is quiet (*WithoutOutput
// fabrics): an emitting ProcessingResult would re-enter the pipeline
// recursively — the same deadlock class the stream-failure reporter
// bypass exists for
public class LogEventPipelineModule {

    // VARIABLES
    private final LxLogEventGeneratorInt generator;
    private final CopyOnWriteArrayList<LxLogInterceptorInt> interceptors;
    private final LxLogProcessorInt processor;
    private final LxLogRouterInt router;

    // CONSTRUCTORS
    public LogEventPipelineModule(
        LxLogEventGeneratorInt generator,
        LxLogProcessorInt processor,
        LxLogRouterInt router
    ) {
        this.generator = generator;
        this.interceptors = new CopyOnWriteArrayList<>();
        this.processor = processor;
        this.router = router;
    }

    // INTERCEPTOR REGISTRATION
    // registration order defines the chain order; duplicate instances
    // are rejected so one interceptor can never run twice per event
    public ProcessingResult<Boolean> registerInterceptor(
        LxLogInterceptorInt interceptor
    ) {
        try {
            if (interceptor == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [interceptor] is null.");

            // addIfAbsent is atomic on the CopyOnWriteArrayList — closes
            // the contains->add check-then-act race where two concurrent
            // registrations of the same instance could both pass the
            // contains check and register twice
            if (!interceptors.addIfAbsent(interceptor))
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log interceptor [" + interceptor.getInterceptorId() + "] is already registered.", false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log interceptor [" + interceptor.getInterceptorId() + "] was registered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while registering the log interceptor.", e);
        }
    }

    public ProcessingResult<Boolean> unregisterInterceptor(
        LxLogInterceptorInt interceptor
    ) {
        try {
            if (interceptor == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [interceptor] is null.");

            interceptors.remove(interceptor);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log interceptor was unregistered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while unregistering the log interceptor.", e);
        }
    }

    // EMISSION
    // runs one pre-built event through interception -> processing ->
    // routing; the generation stage is the caller's act (ProcessingResult
    // constructs its LogEvent with its own timestamp), use emitRaw when
    // only raw fields are available
    public <T> ProcessingResult<Boolean> emit(
        LogEvent<T> event
    ) {
        try {
            if (event == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [event] is null.");

            LogEvent<?> currentEvent = event;

            // snapshot the chain once: index-based access on the live
            // CopyOnWriteArrayList races a concurrent unregister between
            // size() and get(i) (ArrayIndexOutOfBoundsException); the
            // toArray snapshot is atomic and preserves registration order
            LxLogInterceptorInt[] interceptorSnapshot = interceptors.toArray(new LxLogInterceptorInt[0]);

            for (int i = 0; i < interceptorSnapshot.length; i++) {
                LxLogInterceptorInt interceptor = interceptorSnapshot[i];
                ProcessingResult<LogEvent<?>> interceptedResult = interceptor.intercept(currentEvent);

                if (interceptedResult == null || !interceptedResult.getSuccess())
                    return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Log event was dropped by interceptor [" + interceptor.getInterceptorId() + "].", false);

                LogEvent<?> interceptedEvent = interceptedResult.getData();
                if (interceptedEvent == null)
                    return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Log interceptor [" + interceptor.getInterceptorId() + "] returned no event.", false);

                currentEvent = interceptedEvent;
            }

            ProcessingResult<LogEvent<?>> processedResult = processor.process(currentEvent);
            if (processedResult == null || !processedResult.getSuccess())
                return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Log event was suppressed by the processing policy.", false);

            LogEvent<?> processedEvent = processedResult.getData();
            if (processedEvent == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Log processor returned no event.", false);

            ProcessingResult<Boolean> routedResult = router.route(processedEvent);
            if (routedResult == null || !routedResult.getSuccess())
                return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Log event routing failed.", false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log event was emitted through the pipeline.", true);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while emitting the log event through the pipeline.", e);
        }
    }

    // runs the full chain including generation for producers that only
    // hold raw log fields; the generated event is stamped with the
    // current time
    public <T> ProcessingResult<Boolean> emitRaw(
        LogStatus logStatus,
        Boolean success,
        String message,
        String callerContext,
        T data,
        String stackTrace,
        boolean dataOutput
    ) {
        try {
            ProcessingResult<LogEvent<T>> generatedResult = generator.generate(logStatus, success, message, callerContext, data, stackTrace, dataOutput);
            if (generatedResult == null || !generatedResult.getSuccess() || generatedResult.getData() == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Log event generation failed.", false);

            return emit(generatedResult.getData());
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while generating and emitting the log event.", e);
        }
    }

    // INTERNAL — package-private router accessor for LogOutputModule's
    // shutdown path: the pipeline is composed inside the LogOutputModule
    // singleton (never registry-registered), so the b-03 teardown
    // adapter reaches the route dispatcher through this seam instead of
    // widening the public surface
    LxLogRouterInt getRouter() {
        return this.router;
    }
}
