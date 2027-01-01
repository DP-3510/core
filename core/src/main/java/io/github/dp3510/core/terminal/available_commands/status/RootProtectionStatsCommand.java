package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.RootProtectionModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ root-stats" — prints EVERY effective ROOT_PROTECTION_* value owned by
// RootProtectionModule (audit B6b): the protection mode and the
// active-root-token cap. The module is resolved lazily through
// ModuleManager; an absent module falls back to its no-arg defaults (the
// absent-module-defaults pattern) and the section reports the module as
// INACTIVE so the operator can tell var-resolved values from hardcoded
// defaults. This command never reads interactive input.
public class RootProtectionStatsCommand implements LxCommandInt {

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            printRootProtectionSection();

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The root protection stats were printed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [RootProtectionStatsCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // a stats dump must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "Prints every effective ROOT_PROTECTION_* configuration value.",
            "Prints the \"Root protection\" section: every effective ROOT_PROTECTION_* var knob owned by RootProtectionModule (protection mode, max active tokens) with module registration state and ARE_SET flag. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private void printRootProtectionSection() {
        try {
            RootProtectionModule rootProtectionModule = ModuleManager.getModule(RootProtectionModule.class);

            boolean moduleRegistered = rootProtectionModule != null;

            if (!moduleRegistered)
                rootProtectionModule = new RootProtectionModule();

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("ROOT_PROTECTION_MODULE",
                moduleRegistered ? Output.OutputStatus.ACTIVE : Output.OutputStatus.INACTIVE);
            rows.put("ROOT_PROTECTION_ARE_SET", rootProtectionModule.ARE_SET);
            rows.put("ROOT_PROTECTION_MODE", rootProtectionModule.ROOT_PROTECTION_MODE);
            rows.put("ROOT_PROTECTION_MAX_ACTIVE_TOKENS", rootProtectionModule.ROOT_PROTECTION_MAX_ACTIVE_TOKENS);

            Output.printSection(LayerOutput.resolveCommand(this), "Root protection", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the root protection stats section.", e);
        }
    }
}
