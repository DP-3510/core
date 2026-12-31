package io.github.dp3510.core.tools.debugging;
// java
import java.time.format.DateTimeFormatter;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogRouterInt;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// default LxLogRouterInt of the log event pipeline: the terminal stage.
// owns everything the flattened-string design used to do inside
// ProcessingResult.printOutput + LogOutputModule.print — event
// formatting (timestamp header, colored status prefix, stack trace,
// Output.format data expansion), error-stream derivation from LogStatus
// (ERROR/EXCEPTION/SECURITY), OUTPUT_LOCK serialization of the built-in
// console/file fan-out and dispatch to registered route sinks — so the
// routed line stays byte-identical to the pre-pipeline output
//
// dispatch (lifecycle-hardening c-04): the built-in console/file routes
// stay serialized under OUTPUT_LOCK via LogOutputModule.dispatchLocked
// (ordering preserved for the primary channels); ADDITIONAL named
// route sinks moved OFF the lock into AsyncLogRouteDispatcher — one
// shared daemon writer + per-route bounded sub-queues (per-sink FIFO
// preserved, unordered relative to console — documented BC change on
// LxLogSinkInt). route() therefore returns promptly even when a route
// sink blocks; when RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED=false
// the dispatcher falls back to synchronous sink.print, still off-lock.
// sink failures go through LogOutputModule.printStreamFailure /
// reportThrottledStreamFailure — the dedicated reporter bypass — never
// back through ProcessingResult (deadlock rule)
//
// stage results are quiet (*WithoutOutput fabrics): routing is pipeline
// plumbing, and an emitting result would re-enter the pipeline
// recursively while OUTPUT_LOCK discipline must be preserved
public class LogEventRouterModule implements LxLogRouterInt {

    // VARIABLES
    private static final String RESET  = "\u001B[0m";

    private static final String GREEN  = "\u001B[32m";          // INFO
    private static final String CYAN = "\u001B[36m";            // MESSAGE
    private static final String YELLOW = "\u001B[33m";          // WARNING
    private static final String ORANGE = "\u001B[38;5;208m";    // SECURITY
    private static final String RED    = "\u001B[31m";          // ERROR
    private static final String BOLD_RED = "\u001B[1;31m";      // EXCEPTION
    private static final String BOLD_CYAN = "\u001B[1;36m";     // CORE

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private final LogOutputModule logOutput;
    private final AsyncLogRouteDispatcher routeDispatcher;

    // CONSTRUCTORS
    public LogEventRouterModule(
        LogOutputModule logOutput
    ) {
        this.logOutput = logOutput;
        this.routeDispatcher = new AsyncLogRouteDispatcher(logOutput);
    }

    // LxLogRouterInt — route-table operations delegate to the async
    // dispatcher, which owns the bounded per-route queues, the shared
    // writer, the max-routes cap and the drain-on-unregister contract
    @Override
    public ProcessingResult<Boolean> registerRoute(
        String routeKey,
        LxLogSinkInt sink
    ) {
        return routeDispatcher.registerRoute(routeKey, sink);
    }

    @Override
    public ProcessingResult<Boolean> unregisterRoute(
        String routeKey
    ) {
        return routeDispatcher.unregisterRoute(routeKey);
    }

    // INTERNAL — package-private dispatcher accessor for the b-03
    // shutdown path: LogOutputModule stops the async route dispatch
    // through this seam; the router itself stays LxLogRouterInt-only
    // (the walk reaches it via the LogOutputTeardownModule adapter,
    // never through the registry)
    AsyncLogRouteDispatcher getRouteDispatcher() {
        return this.routeDispatcher;
    }

    @Override
    public ProcessingResult<Boolean> route(
        LogEvent<?> event
    ) {
        try {
            if (event == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [event] is null.");

            LogStatus logStatus = event.getLogStatus();
            LogEventCategory category = event.getCategory();
            String outputLine = formatEvent(event);
            boolean errorStream = isErrorStream(logStatus);
            // console visibility = the dedicated CORE-event channel toggle
            // (CORE-category events only) AND the per-status console toggle —
            // a CORE-category INFO line is still an INFO line and must honor
            // INFO_OUT_PUT; ROUTINE events keep the per-status policy alone
            boolean consoleOutput = LogEventProcessorModule.isConsoleOutputEnabled(logStatus)
                && (category != LogEventCategory.CORE || isCoreEventConsoleOutputEnabled());

            // OUTPUT_LOCK serializes the built-in console/file fan-out
            // exactly like the pre-pipeline print(); additional route
            // sinks are dispatched AFTER the lock is released through the
            // bounded async dispatcher — user sink code can never hold
            // or wait on OUTPUT_LOCK (c-04 lock-discipline fix)
            synchronized (logOutput.getOutputLock()) {
                logOutput.dispatchLocked(outputLine, errorStream, logStatus, consoleOutput, category);
            }

            routeDispatcher.dispatchAll(outputLine, errorStream, logStatus, category);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log event was routed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while routing the log event.", e);
        }
    }

    // TOOLS
    // byte-identical port of the pre-pipeline printOutput builder:
    // "[date] [time]<pad><colored status prefix><pad><message>" —
    // fixed-column space padding via LogLineLayout (the retired '\t'
    // separators rendered as ~zero-width in non-emulator consumers,
    // collapsing the columns; spaces are identical in every renderer)
    // + optional raw stack trace + optional "\n\t"-indented
    // Output.format data block
    private String formatEvent(
        LogEvent<?> event
    ) {
        DebuggingModule debuggingModule = fetchDebuggingModule();
        String date = event.getCreatedAt().minusHours(debuggingModule.TOGGLE_TIME_HOURS).format(DATE_FORMATTER);
        String time = event.getCreatedAt().minusHours(debuggingModule.TOGGLE_TIME_HOURS).format(TIME_FORMATTER);

        StringBuilder outputBuilder = new StringBuilder();
        outputBuilder.append(LogLineLayout.header(date, time, getColoredPrefix(event.getLogStatus())));
        outputBuilder.append(event.getMessage());

        if (event.getStackTrace() != null)
            outputBuilder.append(event.getStackTrace());

        if (event.isDataOutput()) {
            String formattedData = Output.format("data", event.getData());
            outputBuilder.append("\n\t").append(formattedData.replace("\n", "\n\t"));
        }

        // expandTabs rewrites the data block's (and any message's)
        // tabs to the 8-cell stops an emulator would produce — the
        // scrollback text painter and file viewers render the same
        // columns instead of collapsing the control character
        return LogLineLayout.expandTabs(outputBuilder.toString());
    }

    // ANSI prefixes identical to ProcessingResult.getColoredPrefix; the
    // file sink strips them before writing, so the on-disk line format is
    // unchanged (same duplication precedent as TaskLogSessionControllerModule)
    private String getColoredPrefix(
        LogStatus status
    ) {
        switch (status) {
            case CORE:      return BOLD_CYAN + "[CORE]     " + RESET;
            case MESSAGE:   return CYAN     + "[MESSAGE]  " + RESET;
            case SECURITY:  return ORANGE   + "[SECURITY] " + RESET;
            case WARNING:   return YELLOW   + "[WARNING]  " + RESET;
            case ERROR:     return RED      + "[ERROR]    " + RESET;
            case EXCEPTION: return BOLD_RED + "[EXCEPTION]" + RESET;
            default:        return GREEN    + "[INFO]     " + RESET;
        }
    }

    private boolean isErrorStream(
        LogStatus logStatus
    ) {
        if (logStatus == null)
            return false;

        return logStatus == LogStatus.ERROR
            || logStatus == LogStatus.EXCEPTION
            || logStatus == LogStatus.SECURITY;
    }

    // dedicated console channel toggle for CORE-category events
    // (DebuggingModule.CORE_EVENT_OUT_PUT); absent module falls back to
    // the documented default (enabled), mirroring fetchDebuggingModule
    private boolean isCoreEventConsoleOutputEnabled() {
        return fetchDebuggingModule().CORE_EVENT_OUT_PUT;
    }

    private DebuggingModule fetchDebuggingModule() {
        DebuggingModule debuggingModule = ModuleManager.getDebuggingModule();
        if (debuggingModule == null)
            return new DebuggingModule();

        return debuggingModule;
    }
}
