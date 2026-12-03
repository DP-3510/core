package io.github.dp3510.core.tools.debugging;
// java
// mvn
// own

public class CallerUtil {

    private static StackTraceElement getCallerElement() {
        StackTraceElement[] stack = Thread.currentThread().getStackTrace();

        for (StackTraceElement frame : stack) {
            String className = frame.getClassName();

            if (className.equals("java.lang.Thread"))   continue;
            if (className.equals("io.github.dp3510.core.tools.debugging.CallerUtil")) continue;

            return frame;
        }

        return null;
    }

    public static String getCaller() {
        StackTraceElement caller = getCallerElement();

        if (caller == null)
            return "unknown";

        return caller.getFileName()
            + " => " + caller.getClassName()
            + " => " + caller.getMethodName()
            + " (line " + caller.getLineNumber() + ")";
    }
}