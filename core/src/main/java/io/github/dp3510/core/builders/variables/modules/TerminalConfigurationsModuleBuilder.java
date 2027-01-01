package io.github.dp3510.core.builders.variables.modules;
// java
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalConfigurationsModuleBuilder implements LxBuildableInt<TerminalConfigurationsModule> {

    // style grammar (plan/layer-colored-output sections/config-knobs.md):
    // style := component ("+" component)* where component is one whitelisted
    // color OR one whitelisted flag — at most one color, no duplicate flags,
    // every component non-empty. Case-insensitive; the canonical stored form
    // is lowercase. The SGR emission order (color first, flags in whitelist
    // order) is a LayerOutput concern (s03) — this builder validates syntax
    // and canonicalizes the var string only.
    private static final Set<String> STYLE_COLORS = Set.of(
        "default", "black", "red", "green", "yellow", "blue", "magenta", "cyan", "white", "gray");
    private static final Set<String> STYLE_FLAGS = Set.of(
        "bold", "dim", "italic", "underline");
    private static final String LAYER_TOKEN_PATTERN = "[a-z0-9][a-z0-9-]*";

    private final LxVariablesInt variables;

    // CONSTRUCTORS
    public TerminalConfigurationsModuleBuilder() {
        this.variables = ModuleManager.getVariables();
    }

    public TerminalConfigurationsModuleBuilder(
        LxVariablesInt variables
    ) {
        this.variables = variables == null ? ModuleManager.getVariables() : variables;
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

    // normalize a single style value ("red", "green+bold", ...): every
    // +-separated component must be a whitelisted color or flag, at most
    // one color, no duplicate flags, nothing empty. Returns the canonical
    // lowercase "+"-joined form, or null on any violation.
    private static String normalizeStyle(
        String raw
    ) {
        if (raw == null || raw.isBlank())
            return null;

        boolean colorSeen = false;
        Set<String> flagsSeen = new LinkedHashSet<>();
        StringBuilder normalized = new StringBuilder();

        for (String component : raw.split("\\+", -1)) {
            String token = component.trim().toLowerCase(Locale.ROOT);

            if (token.isEmpty())
                return null;

            if (STYLE_COLORS.contains(token)) {
                if (colorSeen)
                    return null;
                colorSeen = true;
            }
            else if (STYLE_FLAGS.contains(token)) {
                if (!flagsSeen.add(token))
                    return null;
            }
            else
                return null;

            if (normalized.length() > 0)
                normalized.append('+');
            normalized.append(token);
        }

        return normalized.length() == 0 ? null : normalized.toString();
    }

    // normalize TERMINAL_OUTPUT_LAYER_STYLES: a comma-separated list of
    // layer=style pairs — layer tokens are opaque kebab ids
    // [a-z0-9][a-z0-9-]* (lowercased before validation), no duplicate
    // layers, every style must pass normalizeStyle. Returns the canonical
    // lowercase CSV ("layer=style" entries joined by ','), or null on any
    // malformed/unknown/duplicate entry.
    private static String normalizeLayerStyles(
        String raw
    ) {
        if (raw == null || raw.isBlank())
            return null;

        Set<String> seenLayers = new LinkedHashSet<>();
        StringBuilder normalized = new StringBuilder();

        for (String entry : raw.split(",", -1)) {
            String[] pair = entry.trim().split("=", -1);

            if (pair.length != 2)
                return null;

            String layer = pair[0].trim().toLowerCase(Locale.ROOT);
            String style = normalizeStyle(pair[1]);

            if (!layer.matches(LAYER_TOKEN_PATTERN) || style == null || !seenLayers.add(layer))
                return null;

            if (normalized.length() > 0)
                normalized.append(',');
            normalized.append(layer).append('=').append(style);
        }

        return normalized.length() == 0 ? null : normalized.toString();
    }

    // IMPL
    private TerminalConfigurationsModule tryToBuild() {
        // defaults per plan/terminal-rework sections/terminal-loop.md §5
        ProcessingResult<Integer> historyMaxSizeResult = variables.parseInt("TERMINAL_HISTORY_MAX_SIZE", 100);
        ProcessingResult<Integer> completionMaxRowsResult = variables.parseInt("TERMINAL_COMPLETION_MAX_ROWS", 8);
        ProcessingResult<Integer> completionMaxCandidatesResult = variables.parseInt("TERMINAL_COMPLETION_MAX_CANDIDATES", 64);
        ProcessingResult<Integer> escapeSequenceTimeoutMsResult = variables.parseInt("TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS", 100);
        ProcessingResult<Integer> maxChainSegmentsResult = variables.parseInt("TERMINAL_MAX_CHAIN_SEGMENTS", 16);
        ProcessingResult<Integer> maxSegmentTokensResult = variables.parseInt("TERMINAL_MAX_SEGMENT_TOKENS", 64);
        ProcessingResult<Integer> approvalMaxAttemptsResult = variables.parseInt("TERMINAL_APPROVAL_MAX_ATTEMPTS", 3);
        ProcessingResult<Integer> chainSegmentTimeoutMsResult = variables.parseInt("TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS", 300000);
        ProcessingResult<Integer> commandTrackerMaxEntriesResult = variables.parseInt("TERMINAL_COMMAND_TRACKER_MAX_ENTRIES", 64);
        // conc-M5/S1 cap — same var name, default (32) and >= 1 rule as
        // the live resolver in TerminalConcurrencyGateModule, so the
        // latched module value and the gate's effective value agree
        ProcessingResult<Integer> maxConcurrentCommandsResult = variables.parseInt("TERMINAL_MAX_CONCURRENT_COMMANDS", 32);
        // width-watch knobs (known-issues ws-b): opt-in resize watcher —
        // default OFF, 2000 ms probe cadence; the floor is enforced in
        // validateInputArgs because each tick spawns an `stty size` probe
        ProcessingResult<Boolean> widthWatchEnabledResult = variables.parseBoolean("TERMINAL_WIDTH_WATCH_ENABLED", false);
        ProcessingResult<Integer> widthWatchPollIntervalMsResult = variables.parseInt("TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS", 2000);
        // layer-colored-output s02 style knobs: master toggle (default
        // on), the canonical CSV of per-layer-id style overrides
        // (default "core=cyan"), and the single unclaimed/special-id
        // style (default "gray") — grammar-validated below
        ProcessingResult<Boolean> outputStylingEnabledResult = variables.parseBoolean("TERMINAL_OUTPUT_STYLING_ENABLED", true);
        ProcessingResult<String> outputLayerStylesResult = variables.parseString("TERMINAL_OUTPUT_LAYER_STYLES", "core=cyan");
        ProcessingResult<String> outputUnclaimedStyleResult = variables.parseString("TERMINAL_OUTPUT_UNCLAIMED_STYLE", "gray");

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
            !widthWatchPollIntervalMsResult.getSuccess() ||
            !outputStylingEnabledResult.getSuccess() ||
            !outputLayerStylesResult.getSuccess() ||
            !outputUnclaimedStyleResult.getSuccess()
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

        // style knobs: normalize to the canonical lowercase forms or fail
        // the whole build — all-or-nothing, same as every sibling knob
        String normalizedLayerStyles = normalizeLayerStyles(outputLayerStylesResult.getData());
        if (normalizedLayerStyles == null) {
            ProcessingResult.error(LogStatus.ERROR,
                "Variable [TERMINAL_OUTPUT_LAYER_STYLES] must be a comma-separated"
                    + " list of layer=style pairs; layer tokens are kebab ids"
                    + " [a-z0-9][a-z0-9-]* without duplicates and styles are"
                    + " '+'-joined whitelisted colors {default,black,red,green,"
                    + "yellow,blue,magenta,cyan,white,gray} and flags {bold,dim,"
                    + "italic,underline} with at most one color and no duplicate"
                    + " flags; got [" + outputLayerStylesResult.getData() + "].");
            return null;
        }

        String normalizedUnclaimedStyle = normalizeStyle(outputUnclaimedStyleResult.getData());
        if (normalizedUnclaimedStyle == null) {
            ProcessingResult.error(LogStatus.ERROR,
                "Variable [TERMINAL_OUTPUT_UNCLAIMED_STYLE] must be a single"
                    + " style: '+'-joined whitelisted colors {default,black,red,"
                    + "green,yellow,blue,magenta,cyan,white,gray} and flags"
                    + " {bold,dim,italic,underline} with at most one color and"
                    + " no duplicate flags; got [" + outputUnclaimedStyleResult.getData() + "].");
            return null;
        }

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
            widthWatchPollIntervalMsResult.getData(),
            outputStylingEnabledResult.getData(),
            normalizedLayerStyles,
            normalizedUnclaimedStyle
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
            return new TerminalConfigurationsModuleBuilder(VariablesModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the terminal configurations module.", e);
        }
    }
}
