package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
// mvn
// own
import io.github.dp3510.core.builders.ModuleBuilderControllerModule;
import io.github.dp3510.core.core.ModuleRebuildRegistry;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ rb-modules" — rebuilds EVERYTHING from the variables in one
// command: the core basic and additional module groups AND every
// consumer-registered LxModuleRebuildInt builder latched in the
// ModuleRebuildRegistry keyed module [module-rebuild] (application
// configuration layers — e.g. an L2 app's *.conf overlay fan-out —
// register there; an absent/empty register keeps the pre-registry
// core-only behavior). Pure arg-map command: no declared args, never
// reads stdin, so it explicitly overrides fetchInteractiveInput() to
// false (explicit for clarity — the LxCommandInt default is false
// since 2.0.0). The printed section IS the command output; the
// returned result reports the combined core+registered rebuild
// outcome for the && chain gate.
public class BuildModulesCommand implements LxCommandInt {

    // CONSTRUCTORS
    public BuildModulesCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            ModuleBuilderControllerModule moduleBuilderController = new ModuleBuilderControllerModule();

            FileLoggingModule previousFileLoggingModule = ModuleManager.getFileLoggingModule();

            ProcessingResult<Boolean> basicModuleResult = moduleBuilderController.buildBasicModulesWithResult();
            ProcessingResult<Boolean> additionalModuleResult = moduleBuilderController.buildAdditionalModulesWithResult();

            restartFileLoggingIfNeeded(previousFileLoggingModule, ModuleManager.getFileLoggingModule());

            // consumer-registered module rebuilders run AFTER the core
            // pass — application configuration layers reload from the
            // same variables through their own honest seams; an
            // absent/empty register is the pre-registry core-only path
            ModuleRebuildRegistry rebuildRegistry = ModuleRebuildRegistry.resolve();
            List<ModuleRebuildRegistry.Entry> rebuilders =
                rebuildRegistry == null ? List.of() : rebuildRegistry.snapshot();

            boolean rebuildSucceeded =
                isSuccessfulRebuild(basicModuleResult) &&
                isSuccessfulRebuild(additionalModuleResult);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("MODULES",
                rebuildSucceeded ? Output.OutputStatus.LOADED : Output.OutputStatus.FAILED);

            int reloaderFailures = 0;
            StringBuilder reloaderFailureDetail = new StringBuilder();

            for (ModuleRebuildRegistry.Entry entry : rebuilders) {
                ProcessingResult<Boolean> reloaderResult = invokeRebuilder(entry);

                boolean reloaderOk = reloaderResult != null
                    && reloaderResult.getSuccess();

                outputRows.put("MODULE_REBUILD_" + sanitizeKey(entry.key()),
                    reloaderOk ? Output.OutputStatus.LOADED
                        : Output.OutputStatus.FAILED);

                if (!reloaderOk) {
                    reloaderFailures++;

                    if (reloaderFailureDetail.length() > 0)
                        reloaderFailureDetail.append("; ");

                    reloaderFailureDetail.append("[").append(entry.key()).append("] ")
                        .append(reloaderResult != null && reloaderResult.getMessage() != null
                            ? reloaderResult.getMessage()
                            : "the reloader returned no result");
                }
            }

            if (rebuildRegistry != null)
                outputRows.put("MODULE_REBUILD_BUILDERS", rebuilders.size());

            Output.printSection(LayerOutput.resolveCommand(this),
                "Modules rebuild", outputRows);

            if (!rebuildSucceeded)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Modules rebuild failed.", false);

            if (reloaderFailures > 0)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Modules rebuild finished with " + reloaderFailures + " of "
                        + rebuilders.size() + " registered module reloader(s) failed: "
                        + reloaderFailureDetail, false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "Core modules were rebuilt.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing [BuildModulesCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // rb-modules never reads input and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Modules",
            "rebuilds modules and registered reloaders from variables.",
            "Rebuilds the basic and additional core modules from the current variables (picking up changes made via [$ var-set] or secret loading), restarts file logging when its settings changed, then invokes every consumer-registered module rebuild builder (keyed module [module-rebuild]) so application configuration layers reload from the same variables — one command rebuilds everything. Prints the \"Modules rebuild\" section with per-builder outcomes; a failing reloader never vetoes the others. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    // one registered reloader invocation, fully isolated — an
    // exception is an honest per-builder failure, never a command
    // abort and never a veto over the remaining builders
    private ProcessingResult<Boolean> invokeRebuilder(
        ModuleRebuildRegistry.Entry entry
    ) {
        try {
            ProcessingResult<Boolean> result = entry.builder().rebuild();

            if (result == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "The module reloader returned no result.", false);

            return result;
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while running the module reloader [" + entry.key() + "].", e);
        }
    }

    // section-row keys stay uppercase-token safe — consumer keys are
    // kebab-case by convention but the sanitizer keeps ANY key
    // printable inside the row name
    private static String sanitizeKey(
        String key
    ) {
        try {
            return key == null ? "UNKNOWN"
                : key.toUpperCase(Locale.ROOT)
                    .replaceAll("[^A-Z0-9]+", "_");
        }
        catch (Exception e) {
            return "UNKNOWN";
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
                "Exception while evaluating the modules rebuild result.", e);
            return false;
        }
    }

    private void restartFileLoggingIfNeeded(
        FileLoggingModule previousModule,
        FileLoggingModule currentModule
    ) {
        try {
            if (currentModule == null)
                return;
            if (previousModule != null && previousModule.hasSameSettings(currentModule))
                return;

            FileLoggingControllerModule activeController = ModuleManager.getFileLoggingControllerModule();
            if (activeController != null &&
                activeController.isRunning() &&
                previousModule != null &&
                previousModule.hasSameLifecycleSettings(currentModule) &&
                currentModule.FILE_LOGGING_ENABLED
            ) {
                activeController.updateModule(currentModule);
                ProcessingResult.success(LogStatus.INFO, "File logging modules were updated without restarting the run folder.", true);
                return;
            }

            if (activeController != null)
                activeController.stop();

            FileLoggingControllerModule replacementController = new FileLoggingControllerModule(currentModule);
            ProcessingResult<Boolean> startResult = replacementController.start();
            if (!startResult.getSuccess()) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot restart file logging after modules rebuild.");
                return;
            }

            ModuleManager.setFileLoggingControllerModule(replacementController);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while restarting file logging after modules rebuild.", e);
        }
    }
}
