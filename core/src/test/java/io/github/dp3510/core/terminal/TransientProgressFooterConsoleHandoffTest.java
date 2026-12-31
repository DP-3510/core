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
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressLineBuilderModule;
import io.github.dp3510.core.tools.progress.TerminalProgressMode;
import io.github.dp3510.core.tools.progress.TerminalProgressState;
import io.github.dp3510.core.tools.progress.TerminalProgressStatus;
import io.github.dp3510.core.tools.progress.TransientProgressFooterControllerModule;

// regression coverage for the pre-terminal -> interactive handoff: a
// progress session whose TransientProgressFooterControllerModule wrapper
// survives into interactive terminal lifetime must never paint its \r-frames
// on the line-editor input row; once ConsoleControllerModule streams are
// installed every footer operation is delegated to the console footer
// machinery, which owns the cursor truth
public class TransientProgressFooterConsoleHandoffTest {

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
        int percent
    ) {
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, percent, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, System.nanoTime(), null, -1, 0, System.nanoTime());

        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(state, 80);
        assertTrue(lineResult.getSuccess());
        return lineResult.getData();
    }

    private TerminalFooterBlock buildFooterBlock(
        TerminalFooterLine footerLine
    ) {
        return new TerminalFooterBlock(List.of(footerLine));
    }

    private String fetchOutput(
        ByteArrayOutputStream capturedBytes
    ) {
        return new String(capturedBytes.toByteArray(), StandardCharsets.UTF_8);
    }

    // a real ConsoleControllerModule whose stream-installation flag reports
    // true without touching stty/System streams; the footer lease machinery
    // stays fully real so delegation is exercised end to end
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

    private TransientProgressFooterControllerModule newController(
        ByteArrayOutputStream transientOutCapture
    ) {
        return new TransientProgressFooterControllerModule(new PrintStream(transientOutCapture));
    }

    // TESTS
    @Test
    public void testDelegatedFramePaintsThroughConsoleFooterNeverThroughTransientStream() {
        ByteArrayOutputStream consoleOutCapture = new ByteArrayOutputStream();
        ByteArrayOutputStream transientOutCapture = new ByteArrayOutputStream();

        TerminalModule terminal = new TerminalModule(true);
        terminal.setConsoleController(installedConsoleController(consoleOutCapture));
        ModuleManager.setTerminal(terminal);

        TransientProgressFooterControllerModule controller = newController(transientOutCapture);

        TerminalFooterLine footerLine = buildPercentLine(38);
        ProcessingResult<Boolean> renderResult = controller.renderFooterBlock(buildFooterBlock(footerLine));

        assertTrue(renderResult.getSuccess());

        // the frame reached the console footer slot (the console cursor is
        // at line start, so the block is drawn immediately) and the
        // transient stream received no \r-frame bytes at all
        String consoleOutput = fetchOutput(consoleOutCapture);
        assertTrue(consoleOutput.contains(footerLine.getColoredText()));
        assertEquals("", fetchOutput(transientOutCapture));
        assertFalse(controller.fetchFooterVisible());

        // the session still owns a live lease: a second frame updates the
        // same console footer block instead of installing the wrapper
        TerminalFooterLine secondLine = buildPercentLine(76);
        assertTrue(controller.renderFooterBlock(buildFooterBlock(secondLine)).getSuccess());
        assertEquals("", fetchOutput(transientOutCapture));

        ProcessingResult<Boolean> commitResult = controller.commit();
        assertTrue(commitResult.getSuccess());
        assertTrue(controller.fetchSessionCommitted());
        assertEquals("", fetchOutput(transientOutCapture));
    }

    @Test
    public void testDelegatedFrameIsStoredNotPaintedWhileConsoleCursorIsMidLine() {
        ByteArrayOutputStream consoleOutCapture = new ByteArrayOutputStream();
        ByteArrayOutputStream transientOutCapture = new ByteArrayOutputStream();

        ConsoleControllerModule consoleController = installedConsoleController(consoleOutCapture);

        TerminalModule terminal = new TerminalModule(true);
        terminal.setConsoleController(consoleController);
        ModuleManager.setTerminal(terminal);

        TransientProgressFooterControllerModule controller = newController(transientOutCapture);

        // the line editor has the cursor parked mid-prompt: the console
        // footer machinery stores the block and draws nothing, exactly
        // like the interactive renderer contract
        consoleController.fetchTerminalInputStream().markCursorAtLineStart(false);

        TerminalFooterLine footerLine = buildPercentLine(38);
        ProcessingResult<Boolean> renderResult = controller.renderFooterBlock(buildFooterBlock(footerLine));

        assertTrue(renderResult.getSuccess());
        assertFalse(renderResult.getData());

        // NOTHING was painted on either stream: no transient \r-frame over
        // the input row and no console footer bytes mid-line
        assertEquals("", fetchOutput(transientOutCapture));
        assertEquals("", fetchOutput(consoleOutCapture));

        // once the line completes the stored block becomes drawable and a
        // fresh frame paints through the console footer only
        consoleController.fetchTerminalInputStream().markCursorAtLineStart(true);
        TerminalFooterLine secondLine = buildPercentLine(76);
        assertTrue(controller.renderFooterBlock(buildFooterBlock(secondLine)).getSuccess());
        assertEquals("", fetchOutput(transientOutCapture));
        assertTrue(fetchOutput(consoleOutCapture).contains(secondLine.getColoredText()));

        assertTrue(controller.commit().getSuccess());
        assertTrue(controller.fetchSessionCommitted());
    }

    @Test
    public void testHideFooterDelegatesToConsoleLeaseRelease() {
        ByteArrayOutputStream consoleOutCapture = new ByteArrayOutputStream();
        ByteArrayOutputStream transientOutCapture = new ByteArrayOutputStream();

        ConsoleControllerModule consoleController = installedConsoleController(consoleOutCapture);

        TerminalModule terminal = new TerminalModule(true);
        terminal.setConsoleController(consoleController);
        ModuleManager.setTerminal(terminal);

        TransientProgressFooterControllerModule controller = newController(transientOutCapture);

        TerminalFooterLine footerLine = buildPercentLine(38);
        assertTrue(controller.renderFooterBlock(buildFooterBlock(footerLine)).getSuccess());
        assertTrue(consoleController.fetchFooterLineActive());

        ProcessingResult<Boolean> hideResult = controller.hideFooter();

        assertTrue(hideResult.getSuccess());
        assertFalse(consoleController.fetchFooterLineActive());
        assertEquals("", fetchOutput(transientOutCapture));

        assertTrue(controller.commit().getSuccess());
        assertTrue(controller.fetchSessionCommitted());
    }

    @Test
    public void testPreTerminalFrameStillPaintsWhenConsoleStreamsAreNotInstalled() {
        ByteArrayOutputStream consoleOutCapture = new ByteArrayOutputStream();
        ByteArrayOutputStream transientOutCapture = new ByteArrayOutputStream();

        // a console controller exists but its streams were never installed
        // (pre-terminal / batch context): the transient footer keeps its
        // legacy local painting path
        TerminalModule terminal = new TerminalModule(true);
        terminal.setConsoleController(new ConsoleControllerModule(
            new PrintStream(consoleOutCapture),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0])
        ));
        ModuleManager.setTerminal(terminal);

        TransientProgressFooterControllerModule controller = newController(transientOutCapture);

        TerminalFooterLine footerLine = buildPercentLine(38);
        assertTrue(controller.renderFooterBlock(buildFooterBlock(footerLine)).getSuccess());

        String transientOutput = fetchOutput(transientOutCapture);
        assertTrue(transientOutput.startsWith("\r"));
        assertTrue(transientOutput.contains(footerLine.getColoredText()));
        assertEquals("", fetchOutput(consoleOutCapture));
        assertTrue(controller.fetchFooterVisible());

        assertTrue(controller.commit().getSuccess());
        assertTrue(controller.fetchSessionCommitted());
    }
}
