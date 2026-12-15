package io.github.dp3510.core.tools.debugging.audit;
// java
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.tools.debugging.FileLoggingController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// resolves which run directory and which *.log files the $ log-audit command
// audits; the directory-name rules mirror the private naming logic of
// FileLoggingController (current-run/<run> active names and
// yyyy.MM.dd-NN/!yyyy.MM.dd-NN archived names) so pre-rename runs stay auditable
public class LogAuditTargetResolver {

    // VARIABLES
    private static final String ACTIVE_RUN_FOLDER_NAME = "current-run";
    private static final String LEGACY_RUN_FOLDER_NAME = "<run>";
    private static final DateTimeFormatter ARCHIVED_RUN_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy.MM.dd");

    // CONSTRUCTORS
    public LogAuditTargetResolver(

    ) {

    }

    // READ
    public ProcessingResult<Path> resolveRunDirectory(
        FileLoggingController fileLoggingController,
        FileLoggingConfigurations configurations
    ) {
        try {
            if (!validateInputArgs(configurations))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            // a live controller knows its own run directory (current-run or a
            // current-run-N collision sibling); it wins over directory scanning
            // because archived dirs of previous runs may be newer by mtime rules
            if (fileLoggingController != null
                && fileLoggingController.isRunning()
                && fileLoggingController.getRunDirectory() != null)
                return ProcessingResult.success(LogStatus.INFO, "Run directory resolved from the active file logging controller.", fileLoggingController.getRunDirectory());

            Path baseDirectory = Paths.get(configurations.FILE_LOGGING_BASE_DIRECTORY);
            if (!Files.isDirectory(baseDirectory))
                return ProcessingResult.error(LogStatus.ERROR, "File logging base directory [" + baseDirectory + "] does not exist or is not a directory.");

            ProcessingResult<Path> newestDirectoryResult = fetchNewestRunDirectory(baseDirectory);
            if (!newestDirectoryResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to find a log run directory.");

            return newestDirectoryResult;
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the log run directory.", e);
        }
    }

    public ProcessingResult<List<Path>> selectLogFiles(
        Path runDirectory,
        FileLoggingConfigurations configurations
    ) {
        try {
            if (!validateInputArgs(runDirectory, configurations))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (!Files.isDirectory(runDirectory))
                return ProcessingResult.error(LogStatus.ERROR, "Run directory [" + runDirectory + "] does not exist or is not a directory.");

            String sessionFileName = configurations.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME;
            if (sessionFileName == null || sessionFileName.isEmpty())
                sessionFileName = "terminal-session.log";

            String allInOneFileName = configurations.FILE_LOGGING_ALL_IN_ONE_FILE_NAME;
            boolean auditAllInOneOnly = FileLoggingConfigurations.MODE_MIXED.equals(configurations.FILE_LOGGING_MODE)
                || FileLoggingConfigurations.MODE_ALL_IN_ONE.equals(configurations.FILE_LOGGING_MODE);

            ArrayList<Path> logFiles = new ArrayList<>();

            if (auditAllInOneOnly) {
                // MIXED writes each record twice (per-type + all-in-one), so only
                // the all-in-one file is audited to avoid double counting
                if (allInOneFileName != null && !allInOneFileName.isEmpty()) {
                    Path allInOneFile = runDirectory.resolve(allInOneFileName);
                    if (Files.isRegularFile(allInOneFile))
                        logFiles.add(allInOneFile);
                }
            }
            else {
                DirectoryStream<Path> stream = Files.newDirectoryStream(runDirectory, "*.log");
                try {
                    Iterator<Path> iterator = stream.iterator();
                    while (iterator.hasNext()) {
                        Path logFile = iterator.next();
                        if (!Files.isRegularFile(logFile))
                            continue;

                        String fileName = logFile.getFileName().toString();
                        if (fileName.equals(sessionFileName))
                            continue;

                        logFiles.add(logFile);
                    }
                }
                finally {
                    stream.close();
                }

                Collections.sort(logFiles, new Comparator<Path>() {
                    @Override
                    public int compare(
                        Path first,
                        Path second
                    ) {
                        return first.getFileName().toString().compareTo(second.getFileName().toString());
                    }
                });
            }

            return ProcessingResult.success(LogStatus.INFO, "Log files selected.", logFiles);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while selecting log files.", e);
        }
    }

    // TOOLS
    // directory names are matched with the same rules FileLoggingController uses
    // for active runs (current-run/current-run-N and legacy <run>/<run>-N) plus
    // the archived yyyy.MM.dd-NN/!yyyy.MM.dd-NN names it produces on finish
    static boolean isRunDirectoryName(
        String directoryName
    ) {
        try {
            if (directoryName == null || directoryName.isEmpty())
                return false;

            return isActiveRunDirectoryName(directoryName) || isArchivedRunDirectoryName(directoryName);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while matching run directory name.", e);
            return false;
        }
    }

    private ProcessingResult<Path> fetchNewestRunDirectory(
        Path baseDirectory
    ) {
        try {
            ArrayList<Path> runDirectories = new ArrayList<>();

            DirectoryStream<Path> stream = Files.newDirectoryStream(baseDirectory);
            try {
                Iterator<Path> iterator = stream.iterator();
                while (iterator.hasNext()) {
                    Path path = iterator.next();
                    if (!Files.isDirectory(path))
                        continue;

                    String directoryName = path.getFileName().toString();
                    if (isRunDirectoryName(directoryName))
                        runDirectories.add(path);
                }
            }
            finally {
                stream.close();
            }

            if (runDirectories.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "No log run directories found in [" + baseDirectory + "].");

            // newest = greatest last-modified time; name comparison breaks ties so
            // the result stays deterministic on filesystems with coarse timestamps
            Collections.sort(runDirectories, new Comparator<Path>() {
                @Override
                public int compare(
                    Path first,
                    Path second
                ) {
                    int byTime = Long.compare(fetchLastModifiedMillis(second), fetchLastModifiedMillis(first));
                    if (byTime != 0)
                        return byTime;

                    return second.getFileName().toString().compareTo(first.getFileName().toString());
                }
            });

            return ProcessingResult.success(LogStatus.INFO, "Newest run directory resolved.", runDirectories.get(0));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the newest run directory.", e);
        }
    }

    private static long fetchLastModifiedMillis(
        Path path
    ) {
        try {
            FileTime lastModifiedTime = Files.getLastModifiedTime(path);
            if (lastModifiedTime == null)
                return 0;

            return lastModifiedTime.toMillis();
        }
        catch (IOException e) {
            return 0;
        }
    }

    private static boolean isActiveRunDirectoryName(
        String directoryName
    ) {
        return isRunDirectoryName(directoryName, ACTIVE_RUN_FOLDER_NAME)
            || isRunDirectoryName(directoryName, LEGACY_RUN_FOLDER_NAME);
    }

    private static boolean isRunDirectoryName(
        String directoryName,
        String folderName
    ) {
        if (folderName.equals(directoryName))
            return true;

        String collisionPrefix = folderName + "-";
        if (!directoryName.startsWith(collisionPrefix))
            return false;

        String collisionIndex = directoryName.substring(collisionPrefix.length());
        return isActiveRunCollisionIndex(collisionIndex);
    }

    private static boolean isActiveRunCollisionIndex(
        String collisionIndex
    ) {
        if (!containsOnlyDigits(collisionIndex))
            return false;
        if (collisionIndex.length() > 1 && collisionIndex.startsWith("0"))
            return false;

        try {
            return Integer.parseInt(collisionIndex) >= 2;
        }
        catch (NumberFormatException e) {
            return false;
        }
    }

    private static boolean isArchivedRunDirectoryName(
        String directoryName
    ) {
        String name = directoryName;

        // abnormal (interrupted) runs are archived under a leading '!'
        if (name.startsWith("!"))
            name = name.substring(1);

        int separatorIndex = name.lastIndexOf('-');
        if (separatorIndex <= 0 || separatorIndex == name.length() - 1)
            return false;

        String datePart = name.substring(0, separatorIndex);
        String indexPart = name.substring(separatorIndex + 1);

        if (!isValidArchivedDate(datePart))
            return false;

        return isCanonicalArchivedIndex(indexPart);
    }

    private static boolean isValidArchivedDate(
        String datePart
    ) {
        try {
            LocalDate.parse(datePart, ARCHIVED_RUN_DATE_FORMATTER);
            return true;
        }
        catch (DateTimeParseException e) {
            return false;
        }
    }

    // archived indexes are formatted by FileLoggingController.formatRunIndex:
    // values below 10 get a leading zero ("01".."09"), larger values are plain
    private static boolean isCanonicalArchivedIndex(
        String indexPart
    ) {
        if (!containsOnlyDigits(indexPart) || indexPart.length() < 2)
            return false;

        try {
            int runIndex = Integer.parseInt(indexPart);
            if (runIndex < 1)
                return false;

            String expectedIndex = runIndex < 10 ? "0" + runIndex : Integer.toString(runIndex);
            return expectedIndex.equals(indexPart);
        }
        catch (NumberFormatException e) {
            return false;
        }
    }

    private static boolean containsOnlyDigits(
        String value
    ) {
        if (value == null || value.isEmpty())
            return false;

        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) < '0' || value.charAt(i) > '9')
                return false;
        }

        return true;
    }

    // VALIDATORS
    private boolean validateInputArgs(
        FileLoggingConfigurations configurations
    ) {
        try {
            if (configurations == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [configurations] is null.");
                return false;
            }

            String baseDirectory = configurations.FILE_LOGGING_BASE_DIRECTORY;
            if (baseDirectory == null || baseDirectory.isEmpty() || "not-set".equals(baseDirectory)) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_BASE_DIRECTORY] is not set.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating input args.", e);
            return false;
        }
    }

    private boolean validateInputArgs(
        Path runDirectory,
        FileLoggingConfigurations configurations
    ) {
        try {
            if (runDirectory == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [runDirectory] is null.");
                return false;
            }

            if (configurations == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [configurations] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating input args.", e);
            return false;
        }
    }
}
