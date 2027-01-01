package io.github.dp3510.core.terminal;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressControllerModule;

// regression coverage for the interactive-session invariant: while the
// console stream controller owns the cursor the "> " input row is
// bottom-most and NOTHING may paint on it. workload/task progress bars
// ([###...] frames) must reach the screen exclusively through the console
// footer machinery, which draws the block ABOVE the input row and always
// repaints the prompt last — never through a transient \r-frame written
// at the cursor row
public class ProgressInputRowTest {

    private final TerminalModule originalTerminal = ModuleManager.fetchTerminal();

    @AfterEach
    public void restoreTerminalModule() {
        if (this.originalTerminal != null)
            ModuleManager.setTerminal(this.originalTerminal);
        else
            TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);
    }

    // SUPPORT
    // a real ConsoleControllerModule whose stream-installation flag reports
    // true without touching stty/System streams; the footer lease machinery
    // stays fully real so the interactive progress path is exercised end
    // to end (same seam as TransientProgressFooterConsoleHandoffTest)
    private ConsoleControllerModule installedConsoleController(
        ByteArrayOutputStream consoleOutCapture
    ) {
        return new ConsoleControllerModule(
            new PrintStream(consoleOutCapture),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0])
        ) {
            @Override
            public boolean fetchConsoleStreamsInstalled() {
                return true;
            }

            @Override
            public int fetchTerminalWidth() {
                return 80;
            }
        };
    }

    private String fetchOutput(
        ByteArrayOutputStream capturedBytes
    ) {
        return new String(capturedBytes.toByteArray(), StandardCharsets.UTF_8);
    }

    // TESTS
    @Test
    public void testWorkloadAndTaskProgressNeverPaintOnTheInputRow() throws Exception {
        ByteArrayOutputStream consoleOutCapture = new ByteArrayOutputStream();

        ConsoleControllerModule consoleController = installedConsoleController(consoleOutCapture);

        TerminalModule terminal = new TerminalModule(true);
        terminal.setConsoleController(consoleController);
        ModuleManager.setTerminal(terminal);

        // drive the line editor into the "> " drawn state: read() runs
        // startLineSession (waitingForCommand=true) then hits EOF
        assertEquals(-1, consoleController.fetchTerminalInputStream().read());

        TerminalProgressControllerModule controller = new TerminalProgressControllerModule();

        // the workload/task pair mirrors ExecutionManagerModule:
        // "workload-<runId>" parent, "task-<taskRunId>" child nested under it
        ProcessingResult<LxProgressSessionInt> parentResult = controller.startStepProgress(
            "workload-wrun-1", 4, "Workload [w] run [r];");
        assertTrue(parentResult.getSuccess());
        LxProgressSessionInt parent = parentResult.getData();

        ProcessingResult<LxProgressSessionInt> childResult = controller.startStepProgress(
            "task-wrun-1-t1", 1, "Task run [t];", parent);
        assertTrue(childResult.getSuccess());
        LxProgressSessionInt child = childResult.getData();

        parent.advanceSteps(2);
        child.advanceSteps(1);

        // an application log line while progress is live
        PrintStream consoleOut = new PrintStream(consoleOutCapture);
        consoleOut.println("app log line");
        consoleOut.flush();

        parent.advanceSteps(2);
        parent.complete();
        child.complete();

        String output = fetchOutput(consoleOutCapture);

        // the bars really were painted through the console footer —
        // the assertion below is meaningful only when frames exist
        assertTrue(output.contains("["), "expected progress bar frames in console output");

        // INVARIANT 1: every carriage return in the console-footer protocol
        // is immediately followed by an ESC[ cursor/erase sequence (the
        // footer is drawn ABOVE the input row). a bare \r<frame>\r would be
        // the transient protocol painting at the cursor row — the input row
        for (int i = 0; i < output.length(); i++) {
            if (output.charAt(i) == '\r') {
                assertTrue(i + 1 < output.length() && output.charAt(i + 1) == '\u001B'
                        && i + 2 < output.length() && output.charAt(i + 2) == '[',
                    "bare carriage return at offset " + i + " can paint on the input row: "
                        + escape(output));
            }
        }

        // INVARIANT 2: the input row is bottom-most — the prompt "> " is the
        // last thing painted; no footer row may sit below it
        assertTrue(output.endsWith("> "), "input prompt must be the bottom-most row: " + escape(output));
    }

    private static String escape(
        String raw
    ) {
        return raw.replace("\u001B", "<ESC>").replace("\r", "<CR>").replace("\n", "<LF>\n");
    }
}
