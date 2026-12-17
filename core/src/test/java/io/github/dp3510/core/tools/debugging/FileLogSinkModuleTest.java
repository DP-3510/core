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

    @Test
    public void testCoreCategoryWarningWritesToCoreEventsFileRegardlessOfStatusToggles() throws Exception {
        // PER_TYPE would route a ROUTINE WARNING to warning.log gated by
        // FILE_LOGGING_WARNING_OUT_PUT; the CORE-category WARNING must land
        // in the dedicated core-events.log file instead, with the per-status
        // WARNING toggle off
        FileLoggingModule module = new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_PER_TYPE,
            "core.log",
            "core-events.log",
            true,
            true,
            false,
            true,
            true,
            false,
            true,
            true,
            false,
            "terminal-session.log",
            "tasks",
            false
        );

        FileLogSinkModule sink = new FileLogSinkModule(tempDir, module);

        sink.print("core category warning entry", false, LogStatus.WARNING, LogEventCategory.CORE);
        sink.print("routine warning entry", false, LogStatus.WARNING, LogEventCategory.ROUTINE);
        sink.print("routine message entry", false, LogStatus.MESSAGE, LogEventCategory.ROUTINE);
        sink.close();

        String coreEventsContent = new String(Files.readAllBytes(tempDir.resolve("core-events.log")), StandardCharsets.UTF_8);
        assertTrue(coreEventsContent.contains("core category warning entry"));
        assertFalse(coreEventsContent.contains("routine warning entry"));
        assertFalse(coreEventsContent.contains("routine message entry"));

        // the per-status WARNING toggle stays authoritative for ROUTINE events
        assertFalse(Files.exists(tempDir.resolve("warning.log")));

        String messageContent = new String(Files.readAllBytes(tempDir.resolve("message.log")), StandardCharsets.UTF_8);
        assertTrue(messageContent.contains("routine message entry"));
        assertFalse(messageContent.contains("core category warning entry"));
    }

    @Test
    public void testCoreCategoryEventWritesToCoreEventsFileInEveryMode() throws Exception {
        String[] modes = { FileLoggingModule.MODE_ALL_IN_ONE, FileLoggingModule.MODE_PER_TYPE, FileLoggingModule.MODE_MIXED };

        for (int i = 0; i < modes.length; i++) {
            Path modeDirectory = Files.createDirectories(tempDir.resolve("mode-" + i));
            FileLogSinkModule sink = new FileLogSinkModule(modeDirectory, fetchFileLoggingModule(modes[i]));

            sink.print("core event in mode " + modes[i], false, LogStatus.WARNING, LogEventCategory.CORE);
            sink.close();

            String content = new String(Files.readAllBytes(modeDirectory.resolve("core-events.log")), StandardCharsets.UTF_8);
            assertTrue(content.contains("core event in mode " + modes[i]), "CORE-category event was not written in mode " + modes[i] + ".");
        }
    }

    @Test
    public void testCoreCategoryEventIsDroppedWhenCoreEventOutputDisabled() throws Exception {
        FileLoggingModule module = new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "combined.log",
            "core-events.log",
            true,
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

        sink.print("dropped core event", false, LogStatus.WARNING, LogEventCategory.CORE);
        sink.print("kept routine warning", false, LogStatus.WARNING, LogEventCategory.ROUTINE);
        sink.close();

        // the dedicated channel toggle drops only the file write; the event
        // itself was still created and routed upstream (covered by CORE-1)
        assertFalse(Files.exists(tempDir.resolve("core-events.log")));

        String content = new String(Files.readAllBytes(tempDir.resolve("combined.log")), StandardCharsets.UTF_8);
        assertFalse(content.contains("dropped core event"));
        assertTrue(content.contains("kept routine warning"));
    }

    @Test
    public void testDisabledCoreEventOutputStillRoutesEventWithoutFileWrite() {
        FileLoggingModule module = new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "combined.log",
            "core-events.log",
            true,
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

        LogOutputModule logOutput = LogOutputModule.getInstance();
        FileLogSinkModule sink = new FileLogSinkModule(tempDir, module);
        logOutput.setFileSink(sink);

        try {
            LogEventRouterModule router = new LogEventRouterModule(logOutput);
            LogEvent<Object> event = new LogEvent<>(
                null,
                LogStatus.WARNING,
                false,
                "routed core event probe.",
                null,
                null,
                null,
                false,
                LogEventCategory.CORE
            );

            // the event is created and routed regardless of the file-channel
            // toggle; only the file write is dropped
            ProcessingResult<Boolean> routeResult = router.route(event);
            assertTrue(routeResult.getSuccess());
        }
        finally {
            logOutput.setFileSink(null);
            sink.close();
        }

        assertFalse(Files.exists(tempDir.resolve("core-events.log")));
    }

    @Test
    public void testCoreCategoryEventFlushesBufferedLinesImmediately() throws Exception {
        FileLogSinkModule sink = new FileLogSinkModule(tempDir, fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE));

        sink.print("buffered routine line", false, LogStatus.MESSAGE);
        sink.print("immediate core event", false, LogStatus.INFO, LogEventCategory.CORE);

        // no close yet: the CORE event must have flushed every pending writer
        String coreEventsContent = new String(Files.readAllBytes(tempDir.resolve("core-events.log")), StandardCharsets.UTF_8);
        assertTrue(coreEventsContent.contains("immediate core event"));

        String allInOneContent = new String(Files.readAllBytes(tempDir.resolve("core.log")), StandardCharsets.UTF_8);
        assertTrue(allInOneContent.contains("buffered routine line"));

        sink.close();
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
