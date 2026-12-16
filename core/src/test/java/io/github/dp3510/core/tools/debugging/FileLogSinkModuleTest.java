package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class FileLogSinkModuleTest {

    @TempDir
    Path tempDir;

    @Test
    public void testWrittenLinesAreStrippedOfConsoleColors() throws Exception {
        FileLogSinkModule sink = new FileLogSinkModule(tempDir, fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE));

        sink.print("\u001B[31mcolored sink entry\u001B[0m", false, LogStatus.MESSAGE);
        sink.close();

        String content = new String(Files.readAllBytes(tempDir.resolve("core.log")), StandardCharsets.UTF_8);
        assertTrue(content.contains("colored sink entry"));
        assertFalse(content.contains("\u001B["));
    }

    @Test
    public void testMixedModeKeepsWritingToHealthyFilesWhenOneTargetFails() throws Exception {
        // error.log is a directory, so its writer cannot be opened; core.log
        // must still receive the error line
        Files.createDirectory(tempDir.resolve("error.log"));

        FileLogSinkModule sink = new FileLogSinkModule(tempDir, fetchFileLoggingModule(FileLoggingModule.MODE_MIXED));

        sink.print("Mixed error entry.", false, LogStatus.ERROR);
        sink.print("Mixed message entry.", false, LogStatus.MESSAGE);
        sink.close();

        String allInOneContent = new String(Files.readAllBytes(tempDir.resolve("core.log")), StandardCharsets.UTF_8);
        assertTrue(allInOneContent.contains("Mixed error entry."));
        assertTrue(allInOneContent.contains("Mixed message entry."));

        String messageContent = new String(Files.readAllBytes(tempDir.resolve("message.log")), StandardCharsets.UTF_8);
        assertTrue(messageContent.contains("Mixed message entry."));
        assertFalse(messageContent.contains("Mixed error entry."));
    }

    @Test
    public void testLinesBelowFlushThresholdStayBufferedUntilThresholdReached() throws Exception {
        FileLogSinkModule sink = new FileLogSinkModule(tempDir, fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE));

        for (int i = 1; i <= 9; i++)
            sink.print("buffered line " + i, false, LogStatus.MESSAGE);

        Path logFile = tempDir.resolve("core.log");
        String bufferedContent = new String(Files.readAllBytes(logFile), StandardCharsets.UTF_8);
        assertFalse(bufferedContent.contains("buffered line 9"));

        sink.print("buffered line 10", false, LogStatus.MESSAGE);

        String flushedContent = new String(Files.readAllBytes(logFile), StandardCharsets.UTF_8);
        assertTrue(flushedContent.contains("buffered line 1"));
        assertTrue(flushedContent.contains("buffered line 10"));

        sink.close();
    }

    @Test
    public void testSevereStatusFlushesPendingLinesImmediately() throws Exception {
        FileLogSinkModule sink = new FileLogSinkModule(tempDir, fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE));

        sink.print("pending line 1", false, LogStatus.MESSAGE);
        sink.print("pending line 2", false, LogStatus.MESSAGE);

        Path logFile = tempDir.resolve("core.log");
        String bufferedContent = new String(Files.readAllBytes(logFile), StandardCharsets.UTF_8);
        assertFalse(bufferedContent.contains("pending line 2"));

        sink.print("severe line", false, LogStatus.ERROR);

        String flushedContent = new String(Files.readAllBytes(logFile), StandardCharsets.UTF_8);
        assertTrue(flushedContent.contains("pending line 1"));
        assertTrue(flushedContent.contains("pending line 2"));
        assertTrue(flushedContent.contains("severe line"));

        sink.close();
    }

    @Test
    public void testCloseFlushesPendingBufferedLines() throws Exception {
        FileLogSinkModule sink = new FileLogSinkModule(tempDir, fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE));

        sink.print("pending close line 1", false, LogStatus.MESSAGE);
        sink.print("pending close line 2", false, LogStatus.MESSAGE);
        sink.close();

        String content = new String(Files.readAllBytes(tempDir.resolve("core.log")), StandardCharsets.UTF_8);
        assertTrue(content.contains("pending close line 1"));
        assertTrue(content.contains("pending close line 2"));
    }

    @Test
    public void testCoreStatusWritesToCoreDotLogInPerTypeMode() throws Exception {
        // PER_TYPE names the CORE file core.log (logStatus.name().toLowerCase()
        // + ".log"); the CORE toggle defaults on, so the milestone line lands
        // in its own file and nowhere else
        FileLogSinkModule sink = new FileLogSinkModule(tempDir, fetchFileLoggingModule(FileLoggingModule.MODE_PER_TYPE));

        sink.print("core milestone entry", false, LogStatus.CORE);
        sink.print("message entry", false, LogStatus.MESSAGE);
        sink.close();

        String coreContent = new String(Files.readAllBytes(tempDir.resolve("core.log")), StandardCharsets.UTF_8);
        assertTrue(coreContent.contains("core milestone entry"));
        assertFalse(coreContent.contains("message entry"));

        String messageContent = new String(Files.readAllBytes(tempDir.resolve("message.log")), StandardCharsets.UTF_8);
        assertTrue(messageContent.contains("message entry"));
        assertFalse(messageContent.contains("core milestone entry"));
    }

    @Test
    public void testCoreStatusIsDroppedWhenCoreFileToggleDisabled() throws Exception {
        FileLoggingModule module = new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "combined.log",
            false,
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
        );

        FileLogSinkModule sink = new FileLogSinkModule(tempDir, module);

        sink.print("dropped core milestone", false, LogStatus.CORE);
        sink.print("kept message entry", false, LogStatus.MESSAGE);
        sink.close();

        String content = new String(Files.readAllBytes(tempDir.resolve("combined.log")), StandardCharsets.UTF_8);
        assertFalse(content.contains("dropped core milestone"));
        assertTrue(content.contains("kept message entry"));
    }

    private FileLoggingModule fetchFileLoggingModule(
        String mode
    ) {
        return new FileLoggingModule(
            true,
            tempDir.toString(),
            mode,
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
        );
    }
}
