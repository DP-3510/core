package io.github.dp3510.core.tools.progress;
// java
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ProgressModule;
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

import static org.junit.jupiter.api.Assertions.*;

// progress-module env wiring: the TERMINAL_PROGRESS_* knobs must reach
// the line layout through the latched ProgressModule while an absent
// module reproduces the previous hardcoded defaults exactly
public class ProgressModuleWiringTest {

    @BeforeEach
    public void setUp() {
        ModuleManager.resetForTests();
    }

    @AfterEach
    public void tearDown() {
        ModuleManager.resetForTests();
    }

    @Test
    public void testAbsentModuleKeepsBuiltInDefaults() {
        assertNull(ModuleManager.getModule(ProgressModule.class));

        TerminalFooterLine footerLine = buildLine(250);

        // effectiveWidth = min(max(250 - 1, 71), 120) = 120 without config
        assertEquals(120, footerLine.getAllocatedVisibleWidth());
    }

    @Test
    public void testConfiguredMaxLineWidthIsHonored() {
        ProgressModule progressModule = new ProgressModule(
            80,
            13,
            71,
            200,
            24,
            48,
            500,
            8
        );
        assertTrue(ModuleManager.addModule(ProgressModule.class, progressModule));

        TerminalFooterLine footerLine = buildLine(250);

        // effectiveWidth = min(max(250 - 1, 71), 200) = 199 with config;
        // the plain text can exceed the effective width by a cell, so the
        // assertion is that the configured cap lifted the line past the
        // built-in MAX_LINE_WIDTH of 120 — impossible without the module
        assertTrue(footerLine.getAllocatedVisibleWidth() > TerminalProgressLineBuilderModule.MAX_LINE_WIDTH,
            "The configured TERMINAL_PROGRESS_MAX_LINE_WIDTH must lift the rendered line past the built-in cap. Actual width: [" + footerLine.getAllocatedVisibleWidth() + "]");
    }

    @Test
    public void testConfiguredMinLineWidthIsHonored() {
        ProgressModule progressModule = new ProgressModule(
            80,
            13,
            100,
            200,
            24,
            48,
            500,
            8
        );
        assertTrue(ModuleManager.addModule(ProgressModule.class, progressModule));

        TerminalFooterLine footerLine = buildLine(50);

        // effectiveWidth = min(max(50 - 1, 100), 200) = 100 with config;
        // the built-in floor of 71 would have produced 71
        assertEquals(100, footerLine.getAllocatedVisibleWidth());
    }

    @Test
    public void testConfiguredNameMaxLengthIsHonored() {
        ProgressModule progressModule = new ProgressModule(
            80,
            13,
            71,
            120,
            10,
            48,
            500,
            8
        );
        assertTrue(ModuleManager.addModule(ProgressModule.class, progressModule));

        TerminalProgressState state = new TerminalProgressState(
            "terminal-progress-1",
            "a-very-long-progress-name",
            TerminalProgressMode.PERCENT,
            50,
            0,
            0,
            0,
            TerminalProgressStatus.RUNNING,
            false,
            1,
            System.nanoTime(),
            null,
            -1,
            0,
            System.nanoTime()
        );

        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(state, 120, false);
        assertTrue(lineResult.getSuccess());

        String plainText = lineResult.getData().getPlainText();
        // the name column is truncated to 9 visible chars + '~' marker and
        // padded to the configured 10 chars, followed by the " [" separator
        assertTrue(plainText.startsWith("a-very-lo~ ["), "The progress name column must honor TERMINAL_PROGRESS_NAME_MAX_LENGTH. Actual line: [" + plainText + "]");
    }

    // SUPPORT
    private TerminalFooterLine buildLine(
        int terminalWidth
    ) {
        TerminalProgressState state = new TerminalProgressState(
            "terminal-progress-1",
            "test-progress",
            TerminalProgressMode.PERCENT,
            50,
            0,
            0,
            0,
            TerminalProgressStatus.RUNNING,
            false,
            1,
            System.nanoTime(),
            null,
            -1,
            0,
            System.nanoTime()
        );

        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(state, terminalWidth, false);
        assertTrue(lineResult.getSuccess());
        assertNotNull(lineResult.getData());
        return lineResult.getData();
    }
}
