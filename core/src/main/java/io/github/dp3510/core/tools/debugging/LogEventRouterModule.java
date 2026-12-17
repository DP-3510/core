package io.github.dp3510.core.tools.debugging;
// java
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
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
// (ERROR/EXCEPTION/SECURITY), OUTPUT_LOCK serialization and sink
// dispatch — so the routed line stays byte-identical to the pre-pipeline
// output
//
// dispatch: the built-in console route re-checks the per-status console
// toggle (the old consoleOutput flag) and the built-in file route
// delegates to the registered FILE_SINK whose own gating decides
// visibility, exactly like before; registerRoute/unregisterRoute bind
// ADDITIONAL named sinks that receive the same formatted line under the
// same OUTPUT_LOCK hold. sink failures go through
// LogOutputModule.printStreamFailure — the dedicated reporter bypass —
// never back through ProcessingResult (deadlock rule, see the
// LogOutputModule lock-order comment)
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
    private final Object ROUTES_LOCK;
    private final Map<String, LxLogSinkInt> routes;

    // CONSTRUCTORS
    public LogEventRouterModule(
        LogOutputModule logOutput
    ) {
        this.logOutput = logOutput;
        this.ROUTES_LOCK = new Object();
        this.routes = new LinkedHashMap<>();
    }

    // LxLogRouterInt
    @Override
    public ProcessingResult<Boolean> registerRoute(
        String routeKey,
        LxLogSinkInt sink
    ) {
        try {
            if (routeKey == null || routeKey.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [routeKey] is null or empty.");

            if (sink == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [sink] is null.");

            synchronized (ROUTES_LOCK) {
                routes.put(routeKey, sink);
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log route [" + routeKey + "] was registered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while registering the log route [" + routeKey + "].", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> unregisterRoute(
        String routeKey
    ) {
        try {
            if (routeKey == null || routeKey.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [routeKey] is null or empty.");

            synchronized (ROUTES_LOCK) {
                routes.remove(routeKey);
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log route [" + routeKey + "] was unregistered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while unregistering the log route [" + routeKey + "].", e);
        }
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
            // CORE-category events are gated only by the dedicated
            // CORE_EVENT_OUT_PUT console toggle — never by the per-status
            // *_OUT_PUT toggles (a CORE-category WARNING is not mixed
            // into WARNING_OUT_PUT); ROUTINE events keep the per-status
            // policy unchanged
            boolean consoleOutput = category == LogEventCategory.CORE
                ? isCoreEventConsoleOutputEnabled()
                : LogEventProcessorModule.isConsoleOutputEnabled(logStatus);

            // OUTPUT_LOCK serializes every sink write exactly like the
            // pre-pipeline print(); ROUTES_LOCK is only taken to snapshot
            // the route table, so the lock order stays OUTPUT_LOCK ->
            // ROUTES_LOCK and registerRoute (ROUTES_LOCK only) can never
            // join a cycle
            synchronized (logOutput.getOutputLock()) {
                logOutput.dispatchLocked(outputLine, errorStream, logStatus, consoleOutput, category);

                ArrayList<LxLogSinkInt> additionalSinks = fetchAdditionalSinks();
                for (int i = 0; i < additionalSinks.size(); i++) {
                    try {
                        additionalSinks.get(i).print(outputLine, errorStream, logStatus, category);
                    }
                    catch (Exception e) {
                        // sink failures bypass ProcessingResult through the
                        // dedicated reporter thread (deadlock rule); one bad
                        // route never loses the line in the remaining routes
                        logOutput.printStreamFailure("Log route sink failed while writing the log line: " + e.getClass().getSimpleName() + ": " + e.getMessage());
                    }
                }
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log event was routed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while routing the log event.", e);
        }
    }

    // TOOLS
    // byte-identical port of the pre-pipeline printOutput builder:
    // "[date] [time]\t<colored status prefix>\t<message>" + optional raw
    // stack trace + optional "\n\t"-indented Output.format data block
    private String formatEvent(
        LogEvent<?> event
    ) {
        DebuggingModule debuggingModule = fetchDebuggingModule();
        String date = event.getCreatedAt().minusHours(debuggingModule.TOGGLE_TIME_HOURS).format(DATE_FORMATTER);
        String time = event.getCreatedAt().minusHours(debuggingModule.TOGGLE_TIME_HOURS).format(TIME_FORMATTER);

        StringBuilder outputBuilder = new StringBuilder();
        outputBuilder.append(String.format("[%s] [%s]\t%s\t%s", date, time, getColoredPrefix(event.getLogStatus()), event.getMessage()));

        if (event.getStackTrace() != null)
            outputBuilder.append(event.getStackTrace());

        if (event.isDataOutput()) {
            String formattedData = Output.format("data", event.getData());
            outputBuilder.append("\n\t").append(formattedData.replace("\n", "\n\t"));
        }

        return outputBuilder.toString();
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

    private ArrayList<LxLogSinkInt> fetchAdditionalSinks() {
        ArrayList<LxLogSinkInt> additionalSinks = new ArrayList<>();

        synchronized (ROUTES_LOCK) {
            Iterator<Map.Entry<String, LxLogSinkInt>> iterator = routes.entrySet().iterator();
            while (iterator.hasNext())
                additionalSinks.add(iterator.next().getValue());
        }

        return additionalSinks;
    }
}
