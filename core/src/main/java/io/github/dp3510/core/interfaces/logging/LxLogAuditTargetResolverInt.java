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

public interface LxLogAuditTargetResolverInt {

    public ProcessingResult<Path> resolveRunDirectory(
        FileLoggingControllerModule fileLoggingController,
        FileLoggingModule module
    );

    public ProcessingResult<List<Path>> selectLogFiles(
        Path runDirectory,
        FileLoggingModule module
    );

    // lists the level-1 app-session directories under the file logging base
    // directory with per-session audit statistics, newest first
    public ProcessingResult<List<LogAuditSessionInfo>> listAuditableSessions(
        Path baseDirectory
    );

    // lists the level-2 date-session directories inside one app-session
    // directory (active current-run names and archived yyyy.MM.dd-NN names),
    // newest first
    public ProcessingResult<List<Path>> listDateSessionDirectories(
        Path appSessionDir
    );

    // resolves the single date-session directory to audit inside the selected
    // app-session: the live controller's run directory wins when it belongs to
    // the app-session, then an in-progress date-session, then the newest
    // archived date-session
    public ProcessingResult<Path> resolveDateSessionDirectory(
        Path appSessionDir,
        FileLoggingControllerModule fileLoggingController
    );
}
