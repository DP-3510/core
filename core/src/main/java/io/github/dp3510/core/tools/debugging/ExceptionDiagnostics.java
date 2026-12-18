package io.github.dp3510.core.tools.debugging;
// java
import java.util.IdentityHashMap;
// mvn
// own
import io.github.dp3510.core.tools.security.SecretScrubber;

public class ExceptionDiagnostics {

    private static final int MAX_CAUSE_CHAIN_SIZE = 10;

    public static String build(
        Throwable throwable
    ) {
        if (throwable == null)
            return null;

        IdentityHashMap<Throwable, Boolean> visited = new IdentityHashMap<>();
        StringBuilder chainBuilder = new StringBuilder();
        Throwable current = throwable;
        Throwable rootCause = null;
        int index = 1;
        boolean chainWasTruncated = false;
        boolean cyclicCauseDetected = false;

        while (current != null && !visited.containsKey(current)) {
            visited.put(current, true);

            Throwable nextCause = current.getCause();
            boolean rootCauseFrame = nextCause == null;
            boolean cyclicCauseFrame = nextCause != null && visited.containsKey(nextCause);

            if (rootCauseFrame)
                rootCause = current;
            if (cyclicCauseFrame)
                cyclicCauseDetected = true;

            if (index <= MAX_CAUSE_CHAIN_SIZE) {
                chainBuilder.append("\n  [").append(index).append("] ")
                    .append(current.getClass().getName())
                    .append(": ")
                    .append(normalizeMessage(current.getMessage()));

                if (rootCauseFrame)
                    chainBuilder.append(" (root cause)");
                if (cyclicCauseFrame)
                    chainBuilder.append(" (cyclic cause detected)");

                chainBuilder.append("\n      at ").append(CallerUtil.formatStackTraceElement(fetchFirstStackTraceElement(current)));
            }
            else {
                chainWasTruncated = true;
            }

            current = nextCause;
            index++;
        }

        if (current != null)
            cyclicCauseDetected = true;

        StringBuilder sb = new StringBuilder();
        sb.append("\nReported at: ").append(CallerUtil.getCaller());

        if (rootCause != null) {
            sb.append("\nRoot cause: ")
                .append(rootCause.getClass().getName())
                .append(": ")
                .append(normalizeMessage(rootCause.getMessage()));
            sb.append("\nRoot cause location: ")
                .append(CallerUtil.formatStackTraceElement(fetchFirstStackTraceElement(rootCause)));
        }

        sb.append("\nException chain:").append(chainBuilder);

        if (chainWasTruncated)
            sb.append("\n  Cause chain was truncated.");
        if (cyclicCauseDetected)
            sb.append("\n  Cause chain contains a cycle.");

        int suppressedCount = throwable.getSuppressed().length;
        if (suppressedCount > 0)
            sb.append("\n  Suppressed exceptions: [").append(suppressedCount).append("]");

        return sb.toString();
    }

    private static StackTraceElement fetchFirstStackTraceElement(
        Throwable throwable
    ) {
        StackTraceElement[] stackTrace = throwable.getStackTrace();
        if (stackTrace == null || stackTrace.length == 0)
            return null;

        return stackTrace[0];
    }

    private static String normalizeMessage(
        String message
    ) {
        if (message == null || message.isEmpty())
            return "<no message>";

        return SecretScrubber.scrub(message).replace('\n', ' ').replace('\r', ' ');
    }
}
