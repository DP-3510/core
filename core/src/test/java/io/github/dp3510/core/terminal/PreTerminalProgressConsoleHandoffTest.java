package io.github.dp3510.core.terminal;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.PreTerminalProgressRendererModule;
import io.github.dp3510.core.tools.progress.TerminalProgressDisplayControllerModule;
import io.github.dp3510.core.tools.progress.TerminalProgressLineBuilderModule;
import io.github.dp3510.core.tools.progress.TerminalProgressMode;
import io.github.dp3510.core.tools.progress.TerminalProgressState;
import io.github.dp3510.core.tools.progress.TerminalProgressStatus;

// regression coverage for the pre-terminal -> interactive handoff at the
// display-controller level: a composite footer block carrying workload and
// task progress rows is painted through the transient \r-frame protocol
// while no console streams are installed; once ConsoleControllerModule
// takes over the cursor every subsequent frame must be delegated to the
// console footer machinery so NOTHING lands on the "> " input row — the
// transient stream must go completely silent after the handoff
public class PreTerminalProgressConsoleHandoffTest {

    private final TerminalModule originalTerminal = ModuleManager.fetchTerminal();

    @AfterEach
    public void restoreTerminalModule() {
        if (this.originalTerminal != null)
            ModuleManager.setTerminal(this.originalTerminal);
        else
            TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);
    }

    // SUPPORT
    private TerminalFooterLine buildPercentLine(
        String progressId,
        int percent
    ) {
        TerminalProgressState state = new TerminalProgressState(progressId, "test-progress", TerminalProgressMode.PERCENT, percent, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, System.nanoTime(), null, -1, 0, System.nanoTime());

        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(state, 80);
        assertTrue(lineResult.getSuccess());
        return lineResult.getData();
    }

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
    public void testWorkloadTaskFramesDelegateToConsoleFooterAfterHandoff() {
        ByteArrayOutputStream transientOutCapture = new ByteArrayOutputStream();
        ByteArrayOutputStream consoleOutCapture = new ByteArrayOutputStream();

        // phase 1 — pre-terminal: the display backend is the transient
        // renderer bound to the captured stream; a terminal exists but its
        // console controller was never stream-installed, exactly like a
        // progress session that started before the line editor came up
        TerminalModule terminal = new TerminalModule(true);
        ModuleManager.setTerminal(terminal);

        PreTerminalProgressRendererModule preTerminalBackend = new PreTerminalProgressRendererModule(
            new PrintStream(transientOutCapture), true, 80);
        TerminalProgressDisplayControllerModule displayController =
            new TerminalProgressDisplayControllerModule(preTerminalBackend);

        // the workload/task pair mirrors ExecutionManagerModule session ids
        assertTrue(displayController.registerSession("workload-wrun-1").getSuccess());
        assertTrue(displayController.registerSession("task-wrun-1-t1").getSuccess());

        TerminalFooterLine workloadLine = buildPercentLine("workload-wrun-1", 25);
        TerminalFooterLine taskLine = buildPercentLine("task-wrun-1-t1", 50);

        assertTrue(displayController.renderSessionFrame("workload-wrun-1", workloadLine).getSuccess());
        assertTrue(displayController.renderSessionFrame("task-wrun-1-t1", taskLine).getSuccess());

        // pre-terminal frames DO paint through the transient \r protocol —
        // that path stays intact for batch/pre-console rendering
        String preHandoffOutput = fetchOutput(transientOutCapture);
        assertTrue(preHandoffOutput.contains("\r"), "expected transient \\r frames before the handoff");
        assertTrue(preHandoffOutput.contains(workloadLine.getPlainText().substring(0, 8))
            || preHandoffOutput.contains(taskLine.getPlainText().substring(0, 8)));
        assertEquals("", fetchOutput(consoleOutCapture));

        int bytesBeforeHandoff = transientOutCapture.size();

        // phase 2 — the interactive console installs its streams mid-session;
        // the SAME display controller and backend keep running (the backend
        // is only re-resolved after a full teardown)
        ConsoleControllerModule consoleController = installedConsoleController(consoleOutCapture);
        terminal.setConsoleController(consoleController);

        TerminalFooterLine secondWorkloadLine = buildPercentLine("workload-wrun-1", 75);
        TerminalFooterLine secondTaskLine = buildPercentLine("task-wrun-1-t1", 100);

        assertTrue(displayController.renderSessionFrame("workload-wrun-1", secondWorkloadLine).getSuccess());
        assertTrue(displayController.renderSessionFrame("task-wrun-1-t1", secondTaskLine).getSuccess());

        // the transient stream received ZERO bytes after the console took
        // over: no \r-frame may reach the stream the line editor shares
        assertEquals(bytesBeforeHandoff, transientOutCapture.size(),
            "transient progress stream must go silent once the console footer owns the cursor");

        // the frames landed in the console footer slot instead — drawn
        // above the input row by the console cursor machinery
        String consoleOutput = fetchOutput(consoleOutCapture);
        assertTrue(consoleOutput.contains(secondWorkloadLine.getColoredText())
            || consoleOutput.contains(secondTaskLine.getColoredText()),
            "delegated frames must reach the console footer");

        // teardown: the final commits deactivate the delegated session —
        // still nothing may be written to the transient stream
        assertTrue(displayController.commitSessionFinal("workload-wrun-1", secondWorkloadLine).getSuccess());
        assertTrue(displayController.commitSessionFinal("task-wrun-1-t1", secondTaskLine).getSuccess());

        assertEquals(bytesBeforeHandoff, transientOutCapture.size(),
            "transient progress stream must stay silent through session teardown");
    }

    // a progress session that starts AND ends while the console owns the
    // cursor never touches the transient protocol at all — covered here at
    // the display level with the same pre-terminal backend to prove the
    // delegation is per-frame, not per-session-lifetime
    @Test
    public void testDelegatedSessionLifetimeEmitsNoTransientBytes() {
        ByteArrayOutputStream transientOutCapture = new ByteArrayOutputStream();
        ByteArrayOutputStream consoleOutCapture = new ByteArrayOutputStream();

        ConsoleControllerModule consoleController = installedConsoleController(consoleOutCapture);

        TerminalModule terminal = new TerminalModule(true);
        terminal.setConsoleController(consoleController);
        ModuleManager.setTerminal(terminal);

        PreTerminalProgressRendererModule preTerminalBackend = new PreTerminalProgressRendererModule(
            new PrintStream(transientOutCapture), true, 80);
        TerminalProgressDisplayControllerModule displayController =
            new TerminalProgressDisplayControllerModule(preTerminalBackend);

        assertTrue(displayController.registerSession("workload-wrun-2").getSuccess());

        TerminalFooterLine line = buildPercentLine("workload-wrun-2", 40);
        assertTrue(displayController.renderSessionFrame("workload-wrun-2", line).getSuccess());
        assertTrue(displayController.renderSessionFrame("workload-wrun-2", line).getSuccess());
        assertTrue(displayController.commitSessionFinal("workload-wrun-2", line).getSuccess());

        // every frame of this session was delegated: the transient stream
        // never installed its wrapper and never emitted a single byte
        assertEquals(0, transientOutCapture.size(),
            "a fully delegated session must not emit transient \\r frames");
        assertTrue(fetchOutput(consoleOutCapture).contains(line.getColoredText()));
    }
}
