package io.github.dp3510.core.tools.debugging.audit;
// java
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.tools.debugging.FileLoggingController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

public class LogAuditTargetResolverTest {

    @TempDir
    Path tempDir;

    private final LogAuditTargetResolver resolver = new LogAuditTargetResolver();

    @Test
    public void testIsRunDirectoryNameMatchesActiveAndArchivedNames() {
        assertTrue(LogAuditTargetResolver.isRunDirectoryName("current-run"));
        assertTrue(LogAuditTargetResolver.isRunDirectoryName("current-run-2"));
        assertTrue(LogAuditTargetResolver.isRunDirectoryName("current-run-10"));
        assertTrue(LogAuditTargetResolver.isRunDirectoryName("<run>"));
        assertTrue(LogAuditTargetResolver.isRunDirectoryName("<run>-3"));
        assertTrue(LogAuditTargetResolver.isRunDirectoryName("2026.01.15-01"));
        assertTrue(LogAuditTargetResolver.isRunDirectoryName("2026.12.31-12"));
        assertTrue(LogAuditTargetResolver.isRunDirectoryName("!2026.01.15-01"));
        assertTrue(LogAuditTargetResolver.isRunDirectoryName("!2026.01.15-99"));

        assertFalse(LogAuditTargetResolver.isRunDirectoryName(null));
        assertFalse(LogAuditTargetResolver.isRunDirectoryName(""));
        assertFalse(LogAuditTargetResolver.isRunDirectoryName("current-run-1"));
        assertFalse(LogAuditTargetResolver.isRunDirectoryName("current-run-02"));
        assertFalse(LogAuditTargetResolver.isRunDirectoryName("current-run-2-extra"));
        assertFalse(LogAuditTargetResolver.isRunDirectoryName("<run>-1"));
        assertFalse(LogAuditTargetResolver.isRunDirectoryName("2026.01.15-1"));
        assertFalse(LogAuditTargetResolver.isRunDirectoryName("2026.01.15-00"));
        assertFalse(LogAuditTargetResolver.isRunDirectoryName("2026.13.15-01"));
        assertFalse(LogAuditTargetResolver.isRunDirectoryName("2026.01.32-01"));
        assertFalse(LogAuditTargetResolver.isRunDirectoryName("random-dir"));
        assertFalse(LogAuditTargetResolver.isRunDirectoryName("core.log"));
    }

    @Test
    public void testResolveRunDirectoryPrefersActiveControllerDirectory() throws Exception {
        Path controllerRunDirectory = Files.createDirectories(tempDir.resolve("current-run"));
        Files.createDirectories(tempDir.resolve("2026.01.15-01"));

        FileLoggingController controller = new FileLoggingController(fetchConfigurations(FileLoggingConfigurations.MODE_PER_TYPE));
        setRunDirectory(controller, controllerRunDirectory);

        ProcessingResult<Path> result = this.resolver.resolveRunDirectory(controller, fetchConfigurations(FileLoggingConfigurations.MODE_PER_TYPE));

        assertTrue(result.getSuccess());
        assertEquals(controllerRunDirectory, result.getData());
    }

    @Test
    public void testResolveRunDirectoryPicksNewestMatchingDirectory() throws Exception {
        Path olderDirectory = Files.createDirectories(tempDir.resolve("2026.01.15-01"));
        Path newerDirectory = Files.createDirectories(tempDir.resolve("2026.01.16-01"));
        Files.createDirectories(tempDir.resolve("not-a-run-dir"));
        Files.createDirectories(tempDir.resolve("current-run-2"));

        // explicit mtimes make the winner deterministic regardless of creation order
        Files.setLastModifiedTime(olderDirectory, FileTime.from(Instant.ofEpochMilli(1000)));
        Files.setLastModifiedTime(newerDirectory, FileTime.from(Instant.ofEpochMilli(2000)));
        Files.setLastModifiedTime(tempDir.resolve("current-run-2"), FileTime.from(Instant.ofEpochMilli(3000)));

        ProcessingResult<Path> result = this.resolver.resolveRunDirectory(null, fetchConfigurations(FileLoggingConfigurations.MODE_PER_TYPE));

        assertTrue(result.getSuccess());
        assertEquals(tempDir.resolve("current-run-2"), result.getData());
    }

    @Test
    public void testResolveRunDirectoryFailsWithoutMatchingDirectories() {
        ProcessingResult<Path> result = this.resolver.resolveRunDirectory(null, fetchConfigurations(FileLoggingConfigurations.MODE_PER_TYPE));

        assertFalse(result.getSuccess());
    }

    @Test
    public void testSelectLogFilesPerTypeExcludesSessionFile() throws Exception {
        Path runDirectory = Files.createDirectories(tempDir.resolve("current-run"));
        Files.write(runDirectory.resolve("info.log"), new byte[]{1});
        Files.write(runDirectory.resolve("error.log"), new byte[]{1});
        Files.write(runDirectory.resolve("terminal-session.log"), new byte[]{1});
        Files.write(runDirectory.resolve("notes.txt"), new byte[]{1});

        ProcessingResult<List<Path>> result = this.resolver.selectLogFiles(runDirectory, fetchConfigurations(FileLoggingConfigurations.MODE_PER_TYPE));

        assertTrue(result.getSuccess());
        assertEquals(2, result.getData().size());
        assertEquals("error.log", result.getData().get(0).getFileName().toString());
        assertEquals("info.log", result.getData().get(1).getFileName().toString());
    }

    @Test
    public void testSelectLogFilesMixedModeAuditsOnlyAllInOneFile() throws Exception {
        Path runDirectory = Files.createDirectories(tempDir.resolve("current-run"));
        Files.write(runDirectory.resolve("core.log"), new byte[]{1});
        Files.write(runDirectory.resolve("error.log"), new byte[]{1});
        Files.write(runDirectory.resolve("terminal-session.log"), new byte[]{1});

        ProcessingResult<List<Path>> result = this.resolver.selectLogFiles(runDirectory, fetchConfigurations(FileLoggingConfigurations.MODE_MIXED));

        assertTrue(result.getSuccess());
        assertEquals(1, result.getData().size());
        assertEquals("core.log", result.getData().get(0).getFileName().toString());
    }

    @Test
    public void testSelectLogFilesAllInOneModeAuditsOnlyAllInOneFile() throws Exception {
        Path runDirectory = Files.createDirectories(tempDir.resolve("current-run"));
        Files.write(runDirectory.resolve("core.log"), new byte[]{1});
        Files.write(runDirectory.resolve("warning.log"), new byte[]{1});

        ProcessingResult<List<Path>> result = this.resolver.selectLogFiles(runDirectory, fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE));

        assertTrue(result.getSuccess());
        assertEquals(1, result.getData().size());
        assertEquals("core.log", result.getData().get(0).getFileName().toString());
    }

    @Test
    public void testSelectLogFilesReturnsEmptyWhenChosenFileIsMissing() throws Exception {
        Path runDirectory = Files.createDirectories(tempDir.resolve("current-run"));
        Files.write(runDirectory.resolve("error.log"), new byte[]{1});

        ProcessingResult<List<Path>> result = this.resolver.selectLogFiles(runDirectory, fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE));

        assertTrue(result.getSuccess());
        assertTrue(result.getData().isEmpty());
    }

    private FileLoggingConfigurations fetchConfigurations(
        String mode
    ) {
        return new FileLoggingConfigurations(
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
            "terminal-session.log"
        );
    }

    private void setRunDirectory(
        FileLoggingController controller,
        Path runDirectory
    ) throws Exception {
        java.lang.reflect.Field runDirectoryField = FileLoggingController.class.getDeclaredField("runDirectory");
        runDirectoryField.setAccessible(true);
        runDirectoryField.set(controller, runDirectory);

        java.lang.reflect.Field runningField = FileLoggingController.class.getDeclaredField("running");
        runningField.setAccessible(true);
        runningField.setBoolean(controller, true);
    }
}
