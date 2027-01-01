package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.builders.ModuleBuilderControllerModule;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ rb-tools" — rebuilds core tools and HTTP clients. Pure arg-map
// command: no declared args, never reads stdin, so it explicitly
// overrides fetchInteractiveInput() to false (the LxCommandInt default
// is false since 2.0.0). The printed
// section IS the command output; the returned result aggregates the
// two rebuild outcomes for the && chain gate.
public class RebuildToolsCommand implements LxCommandInt {

    // CONSTRUCTORS
    public RebuildToolsCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            ModuleBuilderControllerModule moduleBuilderController =
                new ModuleBuilderControllerModule();

            ProcessingResult<Boolean> basicToolsResult =
                moduleBuilderController.buildBasicToolsWithResult();
            ProcessingResult<Boolean> httpClientsResult =
                moduleBuilderController.buildHttpClientsWithResult();

            boolean rebuildSucceeded =
                isSuccessfulRebuild(basicToolsResult) &&
                isSuccessfulRebuild(httpClientsResult);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("CORE_TOOLS",
                rebuildSucceeded ? Output.OutputStatus.LOADED : Output.OutputStatus.FAILED);
            Output.printSection(LayerOutput.resolveCommand(this), "Core tools rebuild", outputRows);

            if (!rebuildSucceeded)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Core tools rebuild failed.", false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "Core tools were rebuilt.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing [RebuildToolsCommand].", e);
        }
    }

    // a rebuild step counts as succeeded only when the builder reported
    // success AND carried data=true — the same honest signal the &&
    // chain gate consumes
    private boolean isSuccessfulRebuild(
        ProcessingResult<Boolean> rebuildResult
    ) {
        try {
            return rebuildResult != null &&
                rebuildResult.getSuccess() &&
                Boolean.TRUE.equals(rebuildResult.getData());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while evaluating the core tools rebuild result.", e);
            return false;
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // rb-tools never reads input and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Modules",
            "rebuilds tools used by core and the application.",
            "Rebuilds the basic core tools and the HTTP client set from the current variables, then prints the \"Core tools rebuild\" section. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }
}
