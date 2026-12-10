package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import org.junit.jupiter.api.Test;

public class ExceptionDiagnosticsTest {

    @Test
    public void testExceptionDiagnosticsExposeRootCauseAndReportedCaller() {
        IOException rootCause = new IOException("root disk failure");
        IllegalArgumentException middleCause = new IllegalArgumentException("invalid storage configuration", rootCause);
        IllegalStateException wrapper = new IllegalStateException("wrapper failure", middleCause);

        ProcessingResult<Object> result = ProcessingResult.error(ProcessingResult.LogStatus.EXCEPTION, "Operation failed.", wrapper);
        String diagnostics = result.getStackTrace();

        assertNotNull(diagnostics);
        assertTrue(diagnostics.contains("Reported at:"));
        assertTrue(diagnostics.contains("Root cause: java.io.IOException: root disk failure"));
        assertTrue(diagnostics.contains("Root cause location:"));
        assertTrue(diagnostics.contains("Exception chain:"));
        assertTrue(diagnostics.contains("java.lang.IllegalStateException: wrapper failure"));
        assertTrue(diagnostics.contains("java.lang.IllegalArgumentException: invalid storage configuration"));
        assertTrue(diagnostics.contains("java.io.IOException: root disk failure (root cause)"));
        assertTrue(diagnostics.contains("testExceptionDiagnosticsExposeRootCauseAndReportedCaller"));
    }

    @Test
    public void testExceptionDiagnosticsHandleMissingMessages() {
        RuntimeException exception = new RuntimeException((String) null);

        String diagnostics = ExceptionDiagnostics.build(exception);

        assertNotNull(diagnostics);
        assertTrue(diagnostics.contains("java.lang.RuntimeException: <no message> (root cause)"));
        assertTrue(diagnostics.contains("Root cause: java.lang.RuntimeException: <no message>"));
    }

    @Test
    public void testCallerUsesStandardLocationFormat() {
        String caller = CallerUtil.getCaller();

        assertTrue(caller.contains("ExceptionDiagnosticsTest"));
        assertTrue(caller.contains("testCallerUsesStandardLocationFormat"));
        assertTrue(caller.contains(".java:"));
    }
}
