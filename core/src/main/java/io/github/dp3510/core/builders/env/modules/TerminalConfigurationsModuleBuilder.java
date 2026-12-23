package io.github.dp3510.core.builders.env.modules;
// java
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalConfigurationsModuleBuilder implements LxBuildableInt<TerminalConfigurationsModule> {

    private final LxEnvironmentInt environment;

    // CONSTRUCTORS
    public TerminalConfigurationsModuleBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public TerminalConfigurationsModuleBuilder(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    // VALIDATORS
    private boolean validateInputArgs(
        int historyMaxSize,
        int completionMaxRows,
        int completionMaxCandidates,
        int escapeSequenceTimeoutMs,
        int maxChainSegments,
        int maxSegmentTokens,
        int approvalMaxAttempts,
        int chainSegmentTimeoutMs,
        int commandTrackerMaxEntries,
        int maxConcurrentCommands,
        int widthWatchPollIntervalMs
    ) {
        if (historyMaxSize < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_HISTORY_MAX_SIZE] must be greater than or equal to [1].");
            return false;
        }

        if (completionMaxRows < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_COMPLETION_MAX_ROWS] must be greater than or equal to [1].");
            return false;
        }

        if (completionMaxCandidates < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_COMPLETION_MAX_CANDIDATES] must be greater than or equal to [1].");
            return false;
        }

        if (escapeSequenceTimeoutMs < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS] must be greater than or equal to [1].");
            return false;
        }

        if (maxChainSegments < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_MAX_CHAIN_SEGMENTS] must be greater than or equal to [1].");
            return false;
        }

        if (maxSegmentTokens < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_MAX_SEGMENT_TOKENS] must be greater than or equal to [1].");
            return false;
        }

        if (approvalMaxAttempts < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_APPROVAL_MAX_ATTEMPTS] must be greater than or equal to [1].");
            return false;
        }

        if (chainSegmentTimeoutMs < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS] must be greater than or equal to [1].");
            return false;
        }

        if (commandTrackerMaxEntries < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_COMMAND_TRACKER_MAX_ENTRIES] must be greater than or equal to [1].");
            return false;
        }

        if (maxConcurrentCommands < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_MAX_CONCURRENT_COMMANDS] must be greater than or equal to [1].");
            return false;
        }

        // the watcher floor is deliberately stricter than the sibling
        // >= 1 knobs: each tick spawns an `stty size` probe, so a
        // sub-100 ms cadence would be a busy subprocess loop
        if (widthWatchPollIntervalMs < 100) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS] must be greater than or equal to [100].");
            return false;
        }

        return true;
    }

    // IMPL
    private TerminalConfigurationsModule tryToBuild() {
        // defaults per plan/terminal-rework sections/terminal-loop.md §5
        ProcessingResult<Integer> historyMaxSizeResult = environment.parseInt("TERMINAL_HISTORY_MAX_SIZE", 100);
        ProcessingResult<Integer> completionMaxRowsResult = environment.parseInt("TERMINAL_COMPLETION_MAX_ROWS", 8);
        ProcessingResult<Integer> completionMaxCandidatesResult = environment.parseInt("TERMINAL_COMPLETION_MAX_CANDIDATES", 64);
        ProcessingResult<Integer> escapeSequenceTimeoutMsResult = environment.parseInt("TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS", 100);
        ProcessingResult<Integer> maxChainSegmentsResult = environment.parseInt("TERMINAL_MAX_CHAIN_SEGMENTS", 16);
        ProcessingResult<Integer> maxSegmentTokensResult = environment.parseInt("TERMINAL_MAX_SEGMENT_TOKENS", 64);
        ProcessingResult<Integer> approvalMaxAttemptsResult = environment.parseInt("TERMINAL_APPROVAL_MAX_ATTEMPTS", 3);
        ProcessingResult<Integer> chainSegmentTimeoutMsResult = environment.parseInt("TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS", 300000);
        ProcessingResult<Integer> commandTrackerMaxEntriesResult = environment.parseInt("TERMINAL_COMMAND_TRACKER_MAX_ENTRIES", 64);
        // conc-M5/S1 cap — same env name, default (32) and >= 1 rule as
        // the live resolver in TerminalConcurrencyGateModule, so the
        // latched module value and the gate's effective value agree
        ProcessingResult<Integer> maxConcurrentCommandsResult = environment.parseInt("TERMINAL_MAX_CONCURRENT_COMMANDS", 32);
        // width-watch knobs (known-issues ws-b): opt-in resize watcher —
        // default OFF, 2000 ms probe cadence; the floor is enforced in
        // validateInputArgs because each tick spawns an `stty size` probe
        ProcessingResult<Boolean> widthWatchEnabledResult = environment.parseBoolean("TERMINAL_WIDTH_WATCH_ENABLED", false);
        ProcessingResult<Integer> widthWatchPollIntervalMsResult = environment.parseInt("TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS", 2000);

        if (!historyMaxSizeResult.getSuccess() ||
            !completionMaxRowsResult.getSuccess() ||
            !completionMaxCandidatesResult.getSuccess() ||
            !escapeSequenceTimeoutMsResult.getSuccess() ||
            !maxChainSegmentsResult.getSuccess() ||
            !maxSegmentTokensResult.getSuccess() ||
            !approvalMaxAttemptsResult.getSuccess() ||
            !chainSegmentTimeoutMsResult.getSuccess() ||
            !commandTrackerMaxEntriesResult.getSuccess() ||
            !maxConcurrentCommandsResult.getSuccess() ||
            !widthWatchEnabledResult.getSuccess() ||
            !widthWatchPollIntervalMsResult.getSuccess()
        )
            return null;

        if (!validateInputArgs(
            historyMaxSizeResult.getData(),
            completionMaxRowsResult.getData(),
            completionMaxCandidatesResult.getData(),
            escapeSequenceTimeoutMsResult.getData(),
            maxChainSegmentsResult.getData(),
            maxSegmentTokensResult.getData(),
            approvalMaxAttemptsResult.getData(),
            chainSegmentTimeoutMsResult.getData(),
            commandTrackerMaxEntriesResult.getData(),
            maxConcurrentCommandsResult.getData(),
            widthWatchPollIntervalMsResult.getData()
        ))
            return null;

        return new TerminalConfigurationsModule(
            historyMaxSizeResult.getData(),
            completionMaxRowsResult.getData(),
            completionMaxCandidatesResult.getData(),
            escapeSequenceTimeoutMsResult.getData(),
            maxChainSegmentsResult.getData(),
            maxSegmentTokensResult.getData(),
            approvalMaxAttemptsResult.getData(),
            chainSegmentTimeoutMsResult.getData(),
            commandTrackerMaxEntriesResult.getData(),
            maxConcurrentCommandsResult.getData(),
            widthWatchEnabledResult.getData(),
            widthWatchPollIntervalMsResult.getData()
        );
    }

    @Override
    public ProcessingResult<TerminalConfigurationsModule> build() {
        try {
            TerminalConfigurationsModule TERMINAL_CONFIGURATIONS_MODULE = tryToBuild();
            if (TERMINAL_CONFIGURATIONS_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the terminal configurations module.");

            return ProcessingResult.success(LogStatus.INFO, "The terminal configurations module was built successfully.", TERMINAL_CONFIGURATIONS_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the terminal configurations module.", e);
        }
    }

    @Override
    public ProcessingResult<TerminalConfigurationsModule> buildDefaultPreset() {
        try {
            return new TerminalConfigurationsModuleBuilder(EnvironmentModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the terminal configurations module.", e);
        }
    }
}
