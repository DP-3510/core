package io.github.dp3510.core.tools.debugging;
// java
// mvn
// own

public class CallerUtil {

    private static StackTraceElement getCallerElement() {
        StackTraceElement[] stack = Thread.currentThread().getStackTrace();

        for (int i = 0; i < stack.length; i++) {
            StackTraceElement frame = stack[i];
            String className = frame.getClassName();

            if (className.equals("java.lang.Thread"))
                continue;
            if (className.equals("io.github.dp3510.core.tools.debugging.CallerUtil"))
                continue;
            if (className.equals("io.github.dp3510.core.tools.debugging.ProcessingResult"))
                continue;
            if (className.equals("io.github.dp3510.core.tools.debugging.ExceptionDiagnostics"))
                continue;
            if (className.startsWith("java.lang.reflect."))
                continue;
            if (className.startsWith("jdk.internal.reflect."))
                continue;

            return frame;
        }

        return null;
    }

    public static String getCaller() {
        return formatStackTraceElement(getCallerElement());
    }

    public static String formatStackTraceElement(
        StackTraceElement element
    ) {
        if (element == null)
            return "unknown";

        String fileName = element.getFileName() == null ? "Unknown Source" : element.getFileName();
        int lineNumber = element.getLineNumber();

        return element.getClassName()
            + "."
            + element.getMethodName()
            + "("
            + fileName
            + ":"
            + lineNumber
            + ")";
    }
}
