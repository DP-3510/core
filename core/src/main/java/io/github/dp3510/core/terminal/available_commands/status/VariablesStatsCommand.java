package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.VariablesConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ var-stats" — prints EVERY effective VARIABLES_* value: the
// knobs owned by VariablesConfigurationsModule (the
// variables/.conf machinery's own configurations module — residency
// bounds plus the default precedence order). The module
// is resolved lazily through ModuleManager; an absent module falls
// back to its no-arg defaults (the absent-module-defaults pattern)
// and the section reports the module as INACTIVE so the operator can
// tell var-resolved values from hardcoded defaults. This command
// never reads interactive input, so it explicitly overrides
// fetchInteractiveInput() to false (explicit for clarity — the
// LxCommandInt default is false since 2.0.0).
public class VariablesStatsCommand implements LxCommandInt {

    // CONSTRUCTORS
    public VariablesStatsCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            printVariablesConfigurationSection();

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The variables stats were printed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [VariablesStatsCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // var-stats is a pure arg-map stats dump and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "Prints every effective VARIABLES_* configuration value.",
            "Prints the \"Variables configuration\" section: every effective VARIABLES_* var knob (residency bounds and the default precedence order from VariablesConfigurationsModule) with module registration state and the ARE_SET flag.",
            null,
            null,
            null
        );
    }

    private void printVariablesConfigurationSection() {
        try {
            VariablesConfigurationsModule variablesConfigurationsModule =
                ModuleManager.getVariablesConfigurations();

            // getVariablesConfigurations() falls back to a shared
            // default instance when the module is absent — distinguish
            // the latched module from the fallback by checking the
            // registry entry itself (peek-based, never constructs it)
            io.github.dp3510.core.core.ModuleManagerModule registry =
                ModuleManager.peekModuleRegistry();
            boolean moduleRegistered = registry != null
                && registry.getModule(VariablesConfigurationsModule.class) != null;

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("VARIABLES_CONFIGURATIONS_MODULE",
                moduleRegistered ? Output.OutputStatus.ACTIVE : Output.OutputStatus.INACTIVE);
            rows.put("VARIABLES_CONFIGURATIONS_ARE_SET", variablesConfigurationsModule.ARE_SET);
            rows.put("VARIABLES_MAX_FILE_PARSERS", variablesConfigurationsModule.VARIABLES_MAX_FILE_PARSERS);
            rows.put("VARIABLES_MAX_DOTCONF_SPECS", variablesConfigurationsModule.VARIABLES_MAX_DOTCONF_SPECS);
            rows.put("VARIABLES_MAX_SCAN_DEPTH", variablesConfigurationsModule.VARIABLES_MAX_SCAN_DEPTH);
            rows.put("VARIABLES_PRECEDENCE_ORDER", variablesConfigurationsModule.VARIABLES_PRECEDENCE_ORDER);

            Output.printSection("Variables configuration", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the variables configuration stats section.", e);
        }
    }
}
