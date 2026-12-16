package io.github.dp3510.core.interfaces.logging;
// java
import java.nio.file.Path;
import java.util.List;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.audit.LogAuditSessionInfo;

/**
 * Log-audit target resolution contract: locates the run directory and log
 * files to audit, and enumerates the file-logging session directory
 * layout (level-1 app-session directories containing level-2
 * date-session directories).
 *
 * <p>Implemented by {@code LogAuditTargetResolverModule}. All methods
 * return {@link ProcessingResult}-wrapped values; directory listings are
 * newest-first.
 *
 * @since 2.0.0-beta
 */
public interface LxLogAuditTargetResolverInt {

    /**
     * Resolves the run directory of the current file-logging session.
     *
     * @param fileLoggingController the file-logging controller
     * @param module the file-logging module configuration
     * @return the run directory path; an error {@link ProcessingResult}
     *         when it cannot be resolved
     */
    public ProcessingResult<Path> resolveRunDirectory(
        FileLoggingControllerModule fileLoggingController,
        FileLoggingModule module
    );

    /**
     * Selects the log files inside a run directory according to the
     * module's file-naming configuration.
     *
     * @param runDirectory the resolved run directory
     * @param module the file-logging module configuration
     * @return the selected log file paths; an error
     *         {@link ProcessingResult} when selection fails
     */
    public ProcessingResult<List<Path>> selectLogFiles(
        Path runDirectory,
        FileLoggingModule module
    );

    /**
     * Lists the level-1 app-session directories under the file logging
     * base directory with per-session audit statistics, newest first.
     *
     * @param baseDirectory the file-logging base directory
     * @return the auditable session infos; an error
     *         {@link ProcessingResult} when listing fails
     */
    public ProcessingResult<List<LogAuditSessionInfo>> listAuditableSessions(
        Path baseDirectory
    );

    /**
     * Lists the level-2 date-session directories inside one app-session
     * directory (active current-run names and archived
     * {@code yyyy.MM.dd-NN} names), newest first.
     *
     * @param appSessionDir the app-session directory
     * @return the date-session directory paths; an error
     *         {@link ProcessingResult} when listing fails
     */
    public ProcessingResult<List<Path>> listDateSessionDirectories(
        Path appSessionDir
    );

    /**
     * Resolves the single date-session directory to audit inside the
     * selected app-session: the live controller's run directory wins when
     * it belongs to the app-session, then an in-progress date-session,
     * then the newest archived date-session.
     *
     * @param appSessionDir the app-session directory
     * @param fileLoggingController the file-logging controller
     * @return the resolved date-session directory; an error
     *         {@link ProcessingResult} when none can be resolved
     */
    public ProcessingResult<Path> resolveDateSessionDirectory(
        Path appSessionDir,
        FileLoggingControllerModule fileLoggingController
    );
}
