package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.modules.ModuleBuildingModule;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ main-stats" — prints the "Main modules" section. Pure arg-map stats
// dump: no declared args, never reads stdin, so it explicitly overrides
// fetchInteractiveInput() to false (the LxCommandInt default is false since 2.0.0).
// The printed section IS the
// command output, so the returned result is a quiet success that only
// feeds the && chain gate.
public class MainStatusCommand implements LxCommandInt {
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            MainModule mainModule = ModuleManager.getMainModule();

            if (mainModule == null) {
                LinkedHashMap<String, Object> missingRows = new LinkedHashMap<>();
                missingRows.put("MAIN_MODULE", Output.OutputStatus.MISSING);
                Output.printSection(LayerOutput.resolveCommand(this), "Main modules", missingRows);
                return fetchPrintedResult();
            }

            LinkedHashMap<String, Object> coreRows = new LinkedHashMap<>();
            coreRows.put("CORE_VERSION", mainModule.CORE_VERSION);
            coreRows.put("MAIN_MODULE_CORE_AUTO_START", mainModule.CORE_AUTO_START);
            coreRows.put("MAIN_MODULE_FAILSAFE_MODE", mainModule.FAILSAFE_MODE);
            coreRows.put("MAIN_MODULE_NEVER_TERMINATE_MODE", mainModule.NEVER_TERMINATE_MODE);
            coreRows.put("CORE_STATE", ModuleManager.getCoreLifecycleStatus().getState());
            coreRows.put("CORE_STATE_MESSAGE", ModuleManager.getCoreLifecycleStatus().getMessage());

            // CORE_DEFAULT_PRESET_FALLBACK effective value (audit B6a) —
            // owned by ModuleBuildingModule; an absent module reads as the
            // safe default (fallback disabled)
            ModuleBuildingModule moduleBuildingModule = ModuleManager.getModule(ModuleBuildingModule.class);
            coreRows.put("CORE_DEFAULT_PRESET_FALLBACK",
                moduleBuildingModule != null && moduleBuildingModule.CORE_DEFAULT_PRESET_FALLBACK);

            LinkedHashMap<String, Object> applicationRows = new LinkedHashMap<>();
            applicationRows.put("MAIN_MODULE_IS_APP_ACTIVE", mainModule.IS_APP_ACTIVE);
            applicationRows.put("MAIN_MODULE_APP_NAME", mainModule.APP_NAME);
            applicationRows.put("APP_VERSION", ModuleManager.getAppVersion());

            LinkedHashMap<String, Object> moduleIntegrationRows = new LinkedHashMap<>();
            moduleIntegrationRows.put("CORE", fetchCoreStatus(ModuleManager.getCoreLifecycleStatus().getState()));
            moduleIntegrationRows.put("APPLICATION", mainModule.IS_APP_ACTIVE ? Output.OutputStatus.ACTIVE : Output.OutputStatus.INACTIVE);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Module integration", moduleIntegrationRows);
            outputRows.put("Core", coreRows);
            outputRows.put("Application", applicationRows);

            Output.printSection(LayerOutput.resolveCommand(this), "Main modules", outputRows);

            return fetchPrintedResult();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [MainStatusCommand].", e);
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
            "outputs main modules.",
            "Prints the \"Main modules\" section: core version/state, application name/version and module-integration status. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private ProcessingResult<Boolean> fetchPrintedResult() {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The main modules stats were printed.", true);
    }

    private Output.OutputStatus fetchCoreStatus(
        CoreLifecycleState state
    ) {
        if (state == CoreLifecycleState.STARTED || state == CoreLifecycleState.BASIC_STARTED)
            return Output.OutputStatus.ACTIVE;
        if (state == CoreLifecycleState.FAILED)
            return Output.OutputStatus.FAILED;
        if (state == CoreLifecycleState.NOT_STARTED)
            return Output.OutputStatus.INACTIVE;

        return Output.OutputStatus.UNKNOWN;
    }
}
