package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ProgressModule;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.engine.TerminalConcurrencyGateModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ term-stats" — prints EVERY effective TERMINAL_* value: the module
// knobs owned by TerminalConfigurationsModule (step config-01,
// plan/terminal-rework §5, plus the known-issues ws-b width-watch pair)
// plus the existing
// TERMINAL_PROGRESS_* knobs owned by ProgressModule. Both modules are
// resolved lazily through ModuleManager; an absent module falls back
// to its no-arg defaults (the absent-module-defaults pattern) and the
// section reports the module as INACTIVE so the operator can tell
// var-resolved values from hardcoded defaults. This command never
// reads interactive input, so it explicitly overrides
// fetchInteractiveInput() to false (explicit for clarity — the
// LxCommandInt default is false since 2.0.0).
public class TerminalStatsCommand implements LxCommandInt {

    // CONSTRUCTORS
    public TerminalStatsCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            printTerminalConfigurationSection();
            printTerminalProgressSection();

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The terminal stats were printed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [TerminalStatsCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // term-stats is a pure arg-map stats dump and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "Prints every effective TERMINAL_* configuration value.",
            "Prints the \"Terminal configuration\" and \"Terminal progress\" sections: every effective TERMINAL_* var knob (terminal editor/engine/width-watch/output-styling knobs from TerminalConfigurationsModule plus TERMINAL_PROGRESS_* knobs from ProgressModule) with module registration state and ARE_SET flags. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private void printTerminalConfigurationSection() {
        try {
            TerminalConfigurationsModule terminalConfigurationsModule =
                ModuleManager.getModule(TerminalConfigurationsModule.class);

            boolean moduleRegistered = terminalConfigurationsModule != null;

            if (!moduleRegistered)
                terminalConfigurationsModule = new TerminalConfigurationsModule();

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("TERMINAL_CONFIGURATIONS_MODULE",
                moduleRegistered ? Output.OutputStatus.ACTIVE : Output.OutputStatus.INACTIVE);
            rows.put("TERMINAL_CONFIGURATIONS_ARE_SET", terminalConfigurationsModule.ARE_SET);
            rows.put("TERMINAL_HISTORY_MAX_SIZE", terminalConfigurationsModule.TERMINAL_HISTORY_MAX_SIZE);
            rows.put("TERMINAL_COMPLETION_MAX_ROWS", terminalConfigurationsModule.TERMINAL_COMPLETION_MAX_ROWS);
            rows.put("TERMINAL_COMPLETION_MAX_CANDIDATES", terminalConfigurationsModule.TERMINAL_COMPLETION_MAX_CANDIDATES);
            rows.put("TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS", terminalConfigurationsModule.TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS);
            rows.put("TERMINAL_MAX_CHAIN_SEGMENTS", terminalConfigurationsModule.TERMINAL_MAX_CHAIN_SEGMENTS);
            rows.put("TERMINAL_MAX_SEGMENT_TOKENS", terminalConfigurationsModule.TERMINAL_MAX_SEGMENT_TOKENS);
            rows.put("TERMINAL_APPROVAL_MAX_ATTEMPTS", terminalConfigurationsModule.TERMINAL_APPROVAL_MAX_ATTEMPTS);
            rows.put("TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS", terminalConfigurationsModule.TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS);
            rows.put("TERMINAL_COMMAND_TRACKER_MAX_ENTRIES", terminalConfigurationsModule.TERMINAL_COMMAND_TRACKER_MAX_ENTRIES);
            // conc-M5/S1: the concurrency cap is resolved live from the
            // variables (terminal-local gate pending formal
            // TerminalConfigurationsModule wiring) — print the EFFECTIVE
            // value plus the live in-flight count
            rows.put("TERMINAL_MAX_CONCURRENT_COMMANDS",
                TerminalConcurrencyGateModule.resolveMaxConcurrentCommands());
            rows.put("TERMINAL_CONCURRENT_COMMANDS_IN_FLIGHT",
                TerminalConcurrencyGateModule.fetchInFlightCommandCount());
            // known-issues ws-b: the opt-in width watcher knobs — printed
            // from the latched module like every sibling knob (absent
            // module already fell back to the no-arg defaults above)
            rows.put("TERMINAL_WIDTH_WATCH_ENABLED", terminalConfigurationsModule.TERMINAL_WIDTH_WATCH_ENABLED);
            rows.put("TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS", terminalConfigurationsModule.TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS);
            // layer-colored-output s02: the three TERMINAL_OUTPUT_* style
            // knobs — canonical values straight from the latched module
            rows.put("TERMINAL_OUTPUT_STYLING_ENABLED", terminalConfigurationsModule.TERMINAL_OUTPUT_STYLING_ENABLED);
            rows.put("TERMINAL_OUTPUT_LAYER_STYLES", terminalConfigurationsModule.TERMINAL_OUTPUT_LAYER_STYLES);
            rows.put("TERMINAL_OUTPUT_UNCLAIMED_STYLE", terminalConfigurationsModule.TERMINAL_OUTPUT_UNCLAIMED_STYLE);

            Output.printSection(LayerOutput.resolveCommand(this), "Terminal configuration", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the terminal configuration stats section.", e);
        }
    }

    private void printTerminalProgressSection() {
        try {
            ProgressModule progressModule = ModuleManager.getModule(ProgressModule.class);

            boolean moduleRegistered = progressModule != null;

            if (!moduleRegistered)
                progressModule = new ProgressModule();

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("TERMINAL_PROGRESS_MODULE",
                moduleRegistered ? Output.OutputStatus.ACTIVE : Output.OutputStatus.INACTIVE);
            rows.put("TERMINAL_PROGRESS_ARE_SET", progressModule.ARE_SET);
            rows.put("TERMINAL_PROGRESS_DEFAULT_WIDTH", progressModule.TERMINAL_PROGRESS_DEFAULT_WIDTH);
            rows.put("TERMINAL_PROGRESS_MIN_WIDTH", progressModule.TERMINAL_PROGRESS_MIN_WIDTH);
            rows.put("TERMINAL_PROGRESS_MIN_LINE_WIDTH", progressModule.TERMINAL_PROGRESS_MIN_LINE_WIDTH);
            rows.put("TERMINAL_PROGRESS_MAX_LINE_WIDTH", progressModule.TERMINAL_PROGRESS_MAX_LINE_WIDTH);
            rows.put("TERMINAL_PROGRESS_NAME_MAX_LENGTH", progressModule.TERMINAL_PROGRESS_NAME_MAX_LENGTH);
            rows.put("TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH", progressModule.TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH);
            rows.put("TERMINAL_PROGRESS_BLINK_PERIOD_MS", progressModule.TERMINAL_PROGRESS_BLINK_PERIOD_MS);
            rows.put("TERMINAL_PROGRESS_MAX_VISIBLE_ROWS", progressModule.TERMINAL_PROGRESS_MAX_VISIBLE_ROWS);

            Output.printSection(LayerOutput.resolveCommand(this), "Terminal progress", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the terminal progress stats section.", e);
        }
    }
}
