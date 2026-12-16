package io.github.dp3510.core.tools.debugging;
// java
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ConsoleLogSinkModuleTest {

    private PrintStream originalOut;
    private PrintStream originalErr;

    @AfterEach
    public void restoreRuntimeState() {
        System.setOut(this.originalOut);
        System.setErr(this.originalErr);
    }

    // SUPPORT
    private void captureStreams() {
        this.originalOut = System.out;
        this.originalErr = System.err;
    }

    private ByteArrayOutputStream installCapturedOut() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        System.setOut(new PrintStream(outputCapture));
        return outputCapture;
    }

    private ByteArrayOutputStream installCapturedErr() {
        ByteArrayOutputStream errorCapture = new ByteArrayOutputStream();
        System.setErr(new PrintStream(errorCapture));
        return errorCapture;
    }

    // TESTS
    @Test
    public void testPrintRoutesStandardStreamToSystemOut() {
        captureStreams();
        ByteArrayOutputStream outputCapture = installCapturedOut();
        ByteArrayOutputStream errorCapture = installCapturedErr();

        new ConsoleLogSinkModule().print("console-out-line", false);

        assertTrue(outputCapture.toString(StandardCharsets.UTF_8).contains("console-out-line"));
        assertFalse(errorCapture.toString(StandardCharsets.UTF_8).contains("console-out-line"));
    }

    @Test
    public void testPrintRoutesErrorStreamToSystemErr() {
        captureStreams();
        ByteArrayOutputStream outputCapture = installCapturedOut();
        ByteArrayOutputStream errorCapture = installCapturedErr();

        new ConsoleLogSinkModule().print("console-err-line", true);

        assertTrue(errorCapture.toString(StandardCharsets.UTF_8).contains("console-err-line"));
        assertFalse(outputCapture.toString(StandardCharsets.UTF_8).contains("console-err-line"));
    }

    @Test
    public void testStatusAwareOverloadDelegatesToTwoArgPrint() {
        captureStreams();
        ByteArrayOutputStream outputCapture = installCapturedOut();
        ByteArrayOutputStream errorCapture = installCapturedErr();

        // the LxLogSinkInt default 3-arg overload ignores the LogStatus and
        // delegates to print(output, errorStream): an ERROR-status line with
        // errorStream=false still lands on the standard stream
        LxLogSinkInt sink = new ConsoleLogSinkModule();
        sink.print("status-passthrough-line", false, LogStatus.ERROR);

        assertTrue(outputCapture.toString(StandardCharsets.UTF_8).contains("status-passthrough-line"));
        assertFalse(errorCapture.toString(StandardCharsets.UTF_8).contains("status-passthrough-line"));
    }

    @Test
    public void testPrintDoesNotThrowWhenConsoleStreamFails() {
        captureStreams();

        // a console whose underlying stream is broken: PrintStream swallows
        // the IOException internally, so the sink write must complete
        // normally instead of propagating a headless/broken-console failure
        System.setOut(new PrintStream(new OutputStream() {
            @Override
            public void write(
                int b
            ) throws IOException {
                throw new IOException("Injected console stream failure.");
            }
        }));
        System.setErr(new PrintStream(new OutputStream() {
            @Override
            public void write(
                int b
            ) throws IOException {
                throw new IOException("Injected console stream failure.");
            }
        }));

        ConsoleLogSinkModule sink = new ConsoleLogSinkModule();

        assertDoesNotThrow(new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() {
                sink.print("broken-console-line", false);
                sink.print("broken-console-line", true);
            }
        });
    }
}
