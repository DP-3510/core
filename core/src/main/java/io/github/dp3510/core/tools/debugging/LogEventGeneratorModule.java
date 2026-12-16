package io.github.dp3510.core.tools.debugging;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.logging.LxLogEventGeneratorInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// default LxLogEventGeneratorInt of the log event pipeline: turns raw log
// inputs into a structured LogEvent. the event is NEVER formatted and
// NOTHING is written — formatting and sink dispatch are the routing
// stage's job. the timestamp is stamped at generation time
//
// stage results are quiet (*WithoutOutput fabrics): generating an event
// must not itself emit a log line, which would re-enter the pipeline
// recursively; pipeline-internal ProcessingResult values are plumbing,
// not operator output
public class LogEventGeneratorModule implements LxLogEventGeneratorInt {

    @Override
    public <T> ProcessingResult<LogEvent<T>> generate(
        LogStatus logStatus,
        Boolean success,
        String message,
        String callerContext,
        T data,
        String stackTrace,
        boolean dataOutput
    ) {
        try {
            LogEvent<T> event = new LogEvent<>(logStatus, success, message, callerContext, data, stackTrace, dataOutput);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log event generated.", event);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while generating the log event.", e);
        }
    }
}
