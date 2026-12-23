package io.github.dp3510.core.tools.security;
// java
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// lifecycle-hardening c-06 — the built-in FIRST stage of the log event
// pipeline (registered by LogOutputModule at construction, before any
// embedder interceptor): every emitted LogEvent passes through
// SecretScrubber here, so a secret interpolated into ANY
// ProcessingResult message or stack trace is masked before it can
// reach the console sink, the file sink or route sinks. Heuristic
// scrubbing is defense-in-depth, not the primary mechanism — producers
// must still never put secrets into messages (char[] discipline,
// argSpec.sensitive masking, Output.isSensitiveName at format time);
// the opaque `data` payload is producer responsibility (it is rendered
// by Output.format at route time and is deliberately not serialized
// here — see plan/lifecycle-hardening/sections/c-06).
//
// knob: RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED on the shared
// RuntimeResilienceConfigurationsModule, resolved LIVE per event
// through ModuleManager.getRuntimeResilienceConfigurations() — the
// same per-dispatch resolution the c-04 console-async toggle uses
// (LogOutputModule.isConsoleAsyncEnabled); the module is immutable
// post-build, so "live" means a rebuilt/replaced configurations module
// takes effect without a pipeline restart, and an absent module falls
// back to the documented default (enabled). Per-event resolution was
// chosen over a cached interval because getModule is a registry map
// lookup — cheaper than the scrub fast-path it gates.
//
// interceptor contract (LxLogInterceptorInt): NEVER throws, NEVER
// emits log events, results are quiet (*WithoutOutput) — a failure
// returns the ORIGINAL event (fail-open: a broken scrubber must not
// eat log lines; SecretScrubber's own catch-all already degrades to
// "<message sanitization failed>" which is safer than leaking, so only
// interceptor-level bugs fall back to the unscathed original)
public class SecretRedactionInterceptor implements LxLogInterceptorInt {

    // VARIABLES
    public static final String INTERCEPTOR_ID = "secret-redaction";

    // CONSTRUCTORS
    public SecretRedactionInterceptor(

    ) {

    }

    // LxLogInterceptorInt
    @Override
    public String getInterceptorId() {
        return INTERCEPTOR_ID;
    }

    @Override
    public ProcessingResult<LogEvent<?>> intercept(
        LogEvent<?> event
    ) {
        try {
            if (event == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [event] is null.");

            if (!isRedactionEnabled())
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Secret redaction is disabled; the log event passed through unchanged.", event);

            String message = event.getMessage();
            String stackTrace = event.getStackTrace();

            // SecretScrubber.scrub returns the SAME instance when the
            // mightContainSecret fast-path finds no trigger, so a clean
            // event costs one scan and produces zero allocation; the
            // equals guard additionally covers the scrubbed-but-unchanged
            // case (trigger present, no sensitive pair matched)
            String scrubbedMessage = SecretScrubber.scrub(message);
            String scrubbedStackTrace = SecretScrubber.scrub(stackTrace);

            boolean messageChanged = scrubbedMessage != message && !scrubbedMessage.equals(message);
            boolean stackTraceChanged = scrubbedStackTrace != stackTrace &&
                (scrubbedStackTrace == null || !scrubbedStackTrace.equals(stackTrace));

            if (!messageChanged && !stackTraceChanged)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The log event contained no detectable secret material.", event);

            LogEvent<?> scrubbedEvent = messageChanged
                ? event.withMessage(scrubbedMessage)
                : event;
            if (stackTraceChanged)
                scrubbedEvent = scrubbedEvent.withStackTrace(scrubbedStackTrace);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Secret material was redacted from the log event.", scrubbedEvent);
        }
        catch (Exception e) {
            // interceptor-level failure: fail OPEN with the original
            // event — dropping or muting a log line because the scrubber
            // broke would hide the very diagnostics needed to see why
            try {
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Secret redaction failed; the log event passed through unchanged.", event);
            }
            catch (Exception ignored) {
                return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Secret redaction failed and the fallback result could not be built.", e);
            }
        }
    }

    // live knob resolution (c-01 rule): read per event so a replaced
    // RuntimeResilienceConfigurationsModule toggles redaction without a
    // pipeline restart; absent-module default reproduces enabled=true
    // exactly (same fail-safe shape as LogOutputModule's console-async
    // and saturation-interval resolvers)
    private boolean isRedactionEnabled() {
        try {
            RuntimeResilienceConfigurationsModule configurations = ModuleManager.getRuntimeResilienceConfigurations();
            return configurations == null || configurations.RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED;
        }
        catch (Exception e) {
            return true;
        }
    }
}
