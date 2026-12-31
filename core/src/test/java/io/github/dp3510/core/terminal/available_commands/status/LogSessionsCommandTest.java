package io.github.dp3510.core.terminal.available_commands.status;
// java
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.audit.LogAuditSessionInfo;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

public class LogSessionsCommandTest {

    @TempDir
    Path tempDir;

    private final FileLoggingModule originalModule = ModuleManager.getFileLoggingModule();
    private final LogSessionsCommand command = new LogSessionsCommand();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setFileLoggingModule(this.originalModule);
    }

    // SUPPORT
    private String runWithCapturedOutput(
        Runnable commandRun
    ) {
        PrintStream realOut = System.out;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            commandRun.run();
        }
        finally {
            System.setOut(realOut);
        }

        return outputCapture.toString(StandardCharsets.UTF_8);
    }

    private void installFileLoggingModule() {
        ModuleManager.setFileLoggingModule(new FileLoggingModule(
            true,
            this.tempDir.toString(),
            FileLoggingModule.MODE_PER_TYPE,
            "core.log",
            true,
            true,
            true,
            true,
            true,
            true,
            false,
            "terminal-session.log",
            "tasks",
            true
        ));
    }

    // TESTS
    @Test
    public void testBuildSessionRowsFormatsAllColumns() {
        LogAuditSessionInfo session = new LogAuditSessionInfo(
            this.tempDir.resolve("app-2026.01.15-120000"),
            "app-2026.01.15-120000",
            1737000000000L,
            2,
            true,
            5,
            2048
        );

        List<LogAuditSessionInfo> sessions = new ArrayList<>();
        sessions.add(session);

        ArrayList<ArrayList<String>> rows = LogSessionsCommand.buildSessionRows(sessions, false);
        assertEquals(1, rows.size());

        ArrayList<String> row = rows.get(0);
        assertEquals("app-2026.01.15-120000", row.get(0));
        assertNotEquals("-", row.get(1));
        assertEquals("2", row.get(2));
        assertEquals("yes", row.get(3));
        assertEquals("5", row.get(4));
        assertEquals("2.0 KB", row.get(5));

        ArrayList<ArrayList<String>> numberedRows = LogSessionsCommand.buildSessionRows(sessions, true);
        assertEquals("1", numberedRows.get(0).get(0));
        assertEquals("app-2026.01.15-120000", numberedRows.get(0).get(1));
    }

    @Test
    public void testFormatSessionStartedAtHandlesUnparseableTimestamp() {
        assertEquals("-", LogSessionsCommand.formatSessionStartedAt(-1));
        assertNotEquals("-", LogSessionsCommand.formatSessionStartedAt(1737000000000L));
    }

    @Test
    public void testProcessingPrintsSessionTableOnFixtureTree() throws Exception {
        Path olderAppSession = Files.createDirectories(this.tempDir.resolve("app-2026.01.15-100000"));
        Files.createDirectories(olderAppSession.resolve("2026.01.15-01"));
        Files.write(olderAppSession.resolve("2026.01.15-01").resolve("info.log"), new byte[]{1, 2, 3});

        Path newerAppSession = Files.createDirectories(this.tempDir.resolve("app-2026.01.16-100000"));
        Files.createDirectories(newerAppSession.resolve("current-run"));
        Files.createDirectories(newerAppSession.resolve("2026.01.16-01"));
        Files.write(newerAppSession.resolve("current-run").resolve("core.log"), new byte[]{1});

        // flat-layout leftovers under the base are not app sessions
        Files.createDirectories(this.tempDir.resolve("2026.01.20-01"));

        this.installFileLoggingModule();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                ProcessingResult<Boolean> result = LogSessionsCommandTest.this.command.processing(TerminalCommandInvocation.EMPTY);
                assertTrue(result.getSuccess());
                assertEquals(Boolean.TRUE, result.getData());
            }
        });

        assertTrue(output.contains("Log sessions"));
        assertTrue(output.contains("app-2026.01.16-100000"));
        assertTrue(output.contains("app-2026.01.15-100000"));
        // newest session first
        assertTrue(output.indexOf("app-2026.01.16-100000") < output.indexOf("app-2026.01.15-100000"));
        assertFalse(output.contains("2026.01.20-01"));
        assertTrue(output.contains("yes"));
    }

    @Test
    public void testProcessingPrintsInfoOnEmptyBase() throws Exception {
        this.installFileLoggingModule();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                ProcessingResult<Boolean> result = LogSessionsCommandTest.this.command.processing(TerminalCommandInvocation.EMPTY);
                assertTrue(result.getSuccess());
                assertEquals(Boolean.TRUE, result.getData());
            }
        });

        assertTrue(output.contains("No auditable log sessions found"));
    }

    @Test
    public void testProcessingHandlesUnsetBaseDirectory() {
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        // must abort through the error result instead of throwing
        ProcessingResult<Boolean> result = this.command.processing(TerminalCommandInvocation.EMPTY);
        assertFalse(result.getSuccess());
        assertEquals(Boolean.FALSE, result.getData());
    }

    // CONTRACT
    @Test
    public void testContractDeclaresNonInteractiveSlotAndStatusDocs() {
        // log-sessions never reads stdin: the interactive flag is an
        // explicit false (the LxCommandInt default is true — no reliance
        // on defaults, critic round-3 C4r2-N1)
        assertFalse(this.command.fetchInteractiveInput());

        TerminalCommandDocs docs = this.command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Logging", docs.fetchGroup());
        assertEquals("lists auditable root log-session directories.", docs.fetchShortDescription());
        assertTrue(docs.fetchArgs().isEmpty());
    }
}
