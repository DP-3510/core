package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.loaders.DataLoadControllerModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ ld-ntw-sec" — loads network secrets from the environment and the
// vault. Pure arg-map command: no declared args, never reads stdin.
// It was previously registered through the interactive LxCommandInt
// slot by mistake (a latent misclassification — it never consumed
// input); it now explicitly overrides fetchInteractiveInput() to false
// so it no longer occupies the single interactive-input slot
// (plan/terminal-rework builtin-commands.md §3 — documented behavior
// change: concurrent interactive commands are no longer blocked while
// secrets load).
public class LoadNetworkSecretsCommand implements LxCommandInt {

    // CONSTRUCTORS
    public LoadNetworkSecretsCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            DataLoadControllerModule dataLoadController = new DataLoadControllerModule();

            ProcessingResult<Boolean> envSecretsResult = dataLoadController.loadEnvSecrets();
            ProcessingResult<Boolean> remoteSecretsResult = dataLoadController.loadRemoteSecrets();

            // command banner goes through the console command-output channel (ur-12)
            LogOutputModule.getInstance().printCommandOutput("\n=== Network secret loading was invoked ===\n\n");

            boolean secretsLoaded =
                isSuccessfulLoad(envSecretsResult) &&
                isSuccessfulLoad(remoteSecretsResult);

            if (!secretsLoaded)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Network secret loading failed.", false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "Network secrets were loaded.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing [LoadNetworkSecretsCommand].", e);
        }
    }

    // a load step counts as succeeded only when the loader reported
    // success AND carried data=true — the same honest signal the &&
    // chain gate consumes
    private boolean isSuccessfulLoad(
        ProcessingResult<Boolean> loadResult
    ) {
        try {
            return loadResult != null &&
                loadResult.getSuccess() &&
                Boolean.TRUE.equals(loadResult.getData());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while evaluating the network secret loading result.", e);
            return false;
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // ld-ntw-sec never reads input — the old interactive registration was
    // a latent misclassification and is now an explicit opt-out
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Modules & secrets management",
            "loads network secrets from environment or Vault.",
            "Loads environment-defined network secrets and remote (Vault) secrets into the secret manager, then prints the \"Network secret loading was invoked\" marker.",
            null,
            null,
            null
        );
    }
}
