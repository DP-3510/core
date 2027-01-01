package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.LogRetentionHousekeeper;
import io.github.dp3510.core.tools.debugging.LogRetentionPolicy;
import io.github.dp3510.core.tools.debugging.LogRetentionReport;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

// "$ log-retention [dry-run]" — runs one retention pass over the
// level-1 app-session directories of FILE_LOGGING_BASE_DIRECTORY using
// the effective FILE_LOGGING_RETENTION_* policy of the live
// FileLoggingModule. Without arguments the pass DELETES per policy
// (bounded by FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS); the optional
// positional "dry-run" argument computes the identical plan with zero
// deletes. The command builds its own LogRetentionHousekeeper per call:
// the housekeeper is stateless-per-call by design (core-log-retention
// architecture concurrency contract), so a fresh instance IS the same
// engine the FileLoggingControllerModule uses — the controller's
// instance is private to tools.debugging and there is no shared mutable
// state to protect, which is why this pass deliberately runs WITHOUT
// LIFECYCLE_LOCK (idempotent-tolerant: a concurrent start()/updateModule
// pass double-delete surfaces as an honest WARNING, never corruption).
// Every honest state is a success result with a printed report:
// module absent -> error, retention disabled -> SKIPPED=DISABLED,
// base dir unset -> SKIPPED=NO_BASE_DIR, unknown arg -> failure.
public class LogRetentionCommand implements LxCommandInt {

    private static final String ARG_DRY_RUN = "dry-run";

    // CONSTRUCTORS
    public LogRetentionCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            FileLoggingModule module = ModuleManager.getFileLoggingModule();

            if (module == null) {
                return ProcessingResult.error(LogStatus.ERROR, "The FILE_LOGGING_MODULE module is not registered.", false);
            }

            ProcessingResult<Boolean> argsResult = fetchDryRun(invocation);
            if (!argsResult.getSuccess())
                return argsResult;

            boolean dryRun = Boolean.TRUE.equals(argsResult.getData());
            LogRetentionPolicy policy = LogRetentionPolicy.fromModule(module);

            // disabled retention never needs the base directory — the
            // honest DISABLED report echoes every effective knob so the
            // operator can see the policy that would apply once enabled
            if (!policy.enabled) {
                printRetentionSection(policy, null, LogRetentionReport.SKIPPED_DISABLED, dryRun);
                return ProcessingResult.success(LogStatus.INFO,
                    "Log retention is disabled; nothing was deleted. Effective FILE_LOGGING_RETENTION_* values are printed above.", true);
            }

            String baseDirectoryName = module.FILE_LOGGING_BASE_DIRECTORY;
            if (baseDirectoryName == null || baseDirectoryName.isEmpty() || "not-set".equals(baseDirectoryName)) {
                printRetentionSection(policy, null, LogRetentionReport.SKIPPED_NO_BASE_DIR, dryRun);
                return ProcessingResult.success(LogStatus.INFO,
                    "Log retention skipped: FILE_LOGGING_BASE_DIRECTORY is not set; nothing was deleted.", true);
            }

            Path baseDirectory = Paths.get(baseDirectoryName);

            LxProgressSessionInt progress = startPassProgress(baseDirectory, dryRun);
            boolean passFailed = false;

            try {
                ProcessingResult<LogRetentionReport> retentionResult =
                    new LogRetentionHousekeeper().apply(baseDirectory, policy, dryRun);

                if (!retentionResult.getSuccess() || retentionResult.getData() == null) {
                    passFailed = true;
                    return ProcessingResult.error(LogStatus.ERROR,
                        "Cannot proceed, the log retention pass failed: " + retentionResult.getMessage(), false);
                }

                LogRetentionReport report = retentionResult.getData();
                printRetentionSection(policy, report, report.getSkippedReason(), dryRun);
                printDeletedPathsTable(report);

                return ProcessingResult.success(LogStatus.MESSAGE, retentionResult.getMessage(), true);
            }
            catch (Exception e) {
                passFailed = true;
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running the log retention pass.", e, false);
            }
            finally {
                finalizePassProgress(progress, passFailed);
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [LogRetentionCommand].", e, false);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // log-retention only prints reports and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        ArrayList<TerminalCommandArgSpec> args = new ArrayList<>();
        args.add(new TerminalCommandArgSpec(
            ARG_DRY_RUN,
            null,
            false,
            true,
            false,
            "compute the would-delete plan without deleting anything; omit to apply the retention policy for real",
            "dry-run"
        ));

        ArrayList<String> examples = new ArrayList<>();
        examples.add("$ log-retention");
        examples.add("$ log-retention dry-run");
        examples.add("$ log-retention --dry-run=true");

        ArrayList<String> notes = new ArrayList<>();
        notes.add("Runs one bounded pass over the level-1 app-session directories of FILE_LOGGING_BASE_DIRECTORY using the effective FILE_LOGGING_RETENTION_* policy; retention disabled (the default) reports SKIPPED=DISABLED and deletes nothing.");
        notes.add("Deletes are capped per pass by FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS; excess candidates are reported as deferred and picked up by the next pass.");

        return TerminalCommandDocs.of(
            "Logging",
            "runs a log-retention pass over the file-logging session tree.",
            "Applies the configured FILE_LOGGING_RETENTION_* policy to the app-session directories under FILE_LOGGING_BASE_DIRECTORY: the newest FILE_LOGGING_RETENTION_KEEP_RUNS sessions and sessions younger than FILE_LOGGING_RETENTION_KEEP_DAYS survive; older sessions are deleted (bounded by FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS, scan bounded by FILE_LOGGING_RETENTION_SCAN_LIMIT). With the optional [dry-run] argument the identical plan is computed and printed with zero deletes. Sessions containing an active run are always protected. Every section and table title is styled by the owning layer.",
            args,
            examples,
            notes
        );
    }

    // TOOLS
    // parses the optional positional "dry-run" arg; every other key or
    // an unrecognized dry-run value is a usage failure. Boolean-ish
    // values follow the documented "true"/"false"/"" convention; the
    // bare positional token itself counts as an explicit request
    private ProcessingResult<Boolean> fetchDryRun(
        TerminalCommandInvocation invocation
    ) {
        try {
            Map<String, String> arguments = invocation == null
                ? null
                : invocation.fetchArguments();

            if (arguments == null || arguments.isEmpty())
                return ProcessingResult.success(LogStatus.INFO, "No arguments supplied; the retention pass applies for real.", false);

            for (Map.Entry<String, String> entry : arguments.entrySet()) {
                String key = entry.getKey();
                if (key == null || !ARG_DRY_RUN.equals(key))
                    return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.", false);
            }

            String value = arguments.get(ARG_DRY_RUN);
            if (value == null || value.isEmpty()
                || "true".equalsIgnoreCase(value)
                || "dry-run".equalsIgnoreCase(value)
                || "yes".equalsIgnoreCase(value)
                || "1".equals(value))
                return ProcessingResult.success(LogStatus.INFO, "Dry-run requested; the retention pass deletes nothing.", true);

            if ("false".equalsIgnoreCase(value)
                || "no".equalsIgnoreCase(value)
                || "0".equals(value))
                return ProcessingResult.success(LogStatus.INFO, "Dry-run explicitly disabled; the retention pass applies for real.", false);

            return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while parsing the log-retention arguments.", e, false);
        }
    }

    // prints the honest report: mode, effective policy echo (all five
    // knobs), skip reason when present and every report counter; the
    // deleted/would-delete paths follow in their own bounded table
    private void printRetentionSection(
        LogRetentionPolicy policy,
        LogRetentionReport report,
        String skippedReason,
        boolean dryRun
    ) {
        try {
            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("MODE", dryRun ? "DRY-RUN (nothing is deleted)" : "APPLY");
            rows.put("FILE_LOGGING_RETENTION_ENABLED", policy.enabled);
            rows.put("FILE_LOGGING_RETENTION_KEEP_RUNS", policy.keepRuns);
            rows.put("FILE_LOGGING_RETENTION_KEEP_DAYS", policy.keepDays);
            rows.put("FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS", policy.maxDeletePerPass);
            rows.put("FILE_LOGGING_RETENTION_SCAN_LIMIT", policy.scanLimit);

            if (skippedReason != null)
                rows.put("SKIPPED", skippedReason);

            if (report != null) {
                rows.put("SCANNED", report.getScanned());
                rows.put("SCAN_TRUNCATED", report.isScanTruncated());
                rows.put("RECOGNIZED", report.getRecognized());
                rows.put("SKIPPED_ACTIVE", report.getSkippedActive());
                rows.put("KEPT", report.getKept());
                rows.put("DELETED", report.getDeletedCount());
                rows.put("DEFERRED", report.getDeferred());
                rows.put("FAILED", report.getFailed());
            }

            Output.printSection(LayerOutput.resolveCommand(this), "Log retention", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the log retention section.", e);
        }
    }

    // bounded path listing: the report already caps recorded paths at
    // MAX_RECORDED_DELETED_PATHS; the true total stays honest through
    // DELETED plus an explicit "and N more" row
    private void printDeletedPathsTable(
        LogRetentionReport report
    ) {
        try {
            List<Path> paths = report.getDeletedPaths();
            if (paths == null || paths.isEmpty())
                return;

            ArrayList<String> headers = new ArrayList<>();
            headers.add("PATH");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            for (Path path : paths) {
                ArrayList<String> row = new ArrayList<>();
                row.add(String.valueOf(path));
                rows.add(row);
            }

            int remaining = report.getDeletedCount() - paths.size();
            if (remaining > 0) {
                ArrayList<String> row = new ArrayList<>();
                row.add("... and " + remaining + " more");
                rows.add(row);
            }

            Output.printTable(
                LayerOutput.resolveCommand(this),
                report.isDryRun() ? "Log retention — would delete" : "Log retention — deleted",
                headers,
                rows
            );
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the log retention deleted-paths table.", e);
        }
    }

    private LxProgressSessionInt startPassProgress(
        Path baseDirectory,
        boolean dryRun
    ) {
        try {
            ModuleManager.initTerminalProgressController();
            LxProgressControllerInt progressController = ModuleManager.getTerminalProgressController();
            if (progressController == null)
                return null;

            ProcessingResult<LxProgressSessionInt> progressStartResult = progressController.startProgress(
                "log-retention-pass",
                (dryRun ? "Dry-running log retention on [" : "Running log retention on [") + baseDirectory + "]");
            if (!progressStartResult.getSuccess() || progressStartResult.getData() == null)
                return null;

            return progressStartResult.getData();
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the log retention pass progress.", e);
            return null;
        }
    }

    private void finalizePassProgress(
        LxProgressSessionInt progress,
        boolean passFailed
    ) {
        try {
            if (progress == null)
                return;

            TerminalProgressState currentState = progress.fetchState();
            boolean interruptionWasRequested = Thread.currentThread().isInterrupted();
            if (currentState != null && currentState.getInterrupted())
                interruptionWasRequested = true;

            if (interruptionWasRequested)
                progress.completeInterrupted();
            else if (passFailed)
                progress.completeFailed();
            else
                progress.complete();
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing the log retention pass progress.", e);
        }
    }
}
