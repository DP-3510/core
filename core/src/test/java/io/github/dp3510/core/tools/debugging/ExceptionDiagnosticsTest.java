package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import org.junit.jupiter.api.Test;

public class ExceptionDiagnosticsTest {

    @Test
    public void testExceptionDiagnosticsExposeRootCauseAndReportedCaller() {
        IOException rootCause = new IOException("root disk failure");
        IllegalArgumentException middleCause = new IllegalArgumentException("invalid storage settings", rootCause);
        IllegalStateException wrapper = new IllegalStateException("wrapper failure", middleCause);

        ProcessingResult<Object> result = ProcessingResult.error(ProcessingResult.LogStatus.EXCEPTION, "Operation failed.", wrapper);
        String diagnostics = result.getStackTrace();

        assertNotNull(diagnostics);
        assertTrue(diagnostics.contains("Reported at:"));
        assertTrue(diagnostics.contains("Root cause: java.io.IOException: root disk failure"));
        assertTrue(diagnostics.contains("Root cause location:"));
        assertTrue(diagnostics.contains("Exception chain:"));
        assertTrue(diagnostics.contains("java.lang.IllegalStateException: wrapper failure"));
        assertTrue(diagnostics.contains("java.lang.IllegalArgumentException: invalid storage settings"));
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
    public void testExceptionDiagnosticsRedactCredentialFragments() {
        RuntimeException exception = new RuntimeException("connect failed token=abc123 password=hunter2");

        String diagnostics = ExceptionDiagnostics.build(exception);

        assertNotNull(diagnostics);
        assertTrue(diagnostics.contains("token=<redacted>"));
        assertTrue(diagnostics.contains("password=<redacted>"));
        assertFalse(diagnostics.contains("abc123"));
        assertFalse(diagnostics.contains("hunter2"));
    }

    @Test
    public void testExceptionDiagnosticsRedactAuthorizationHeader() {
        RuntimeException exception = new RuntimeException("request failed: Authorization: Bearer xyz789");

        String diagnostics = ExceptionDiagnostics.build(exception);

        assertNotNull(diagnostics);
        assertTrue(diagnostics.contains("<redacted>"));
        assertFalse(diagnostics.contains("xyz789"));
        assertFalse(diagnostics.contains("Bearer xyz789"));
    }

    @Test
    public void testExceptionDiagnosticsRedactEveryCauseInChain() {
        IOException rootCause = new IOException("vault unreachable secret=topsecret1");
        IllegalStateException wrapper = new IllegalStateException("wrapper token=wrappertoken", rootCause);

        String diagnostics = ExceptionDiagnostics.build(wrapper);

        assertNotNull(diagnostics);
        assertTrue(diagnostics.contains("token=<redacted>"));
        assertTrue(diagnostics.contains("secret=<redacted>"));
        assertFalse(diagnostics.contains("wrappertoken"));
        assertFalse(diagnostics.contains("topsecret1"));
        assertTrue(diagnostics.contains("Root cause: java.io.IOException: vault unreachable secret=<redacted>"));
    }

    @Test
    public void testExceptionDiagnosticsKeepBenignMessagesUnchanged() {
        RuntimeException exception = new RuntimeException("connection timeout after 30s, retries=3");

        String diagnostics = ExceptionDiagnostics.build(exception);

        assertNotNull(diagnostics);
        assertTrue(diagnostics.contains("java.lang.RuntimeException: connection timeout after 30s, retries=3"));
        assertFalse(diagnostics.contains("<redacted>"));
    }

    @Test
    public void testCallerUsesStandardLocationFormat() {
        String caller = CallerUtil.getCaller();

        assertTrue(caller.contains("ExceptionDiagnosticsTest"));
        assertTrue(caller.contains("testCallerUsesStandardLocationFormat"));
        assertTrue(caller.contains(".java:"));
    }
}
