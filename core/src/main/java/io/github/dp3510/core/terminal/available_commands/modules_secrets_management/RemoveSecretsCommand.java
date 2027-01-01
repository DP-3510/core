package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.secrets.LxSecretStoreInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ rm-sec" — removes every secret from the secret manager. Pure
// arg-map command: no declared args, never reads stdin, so it
// explicitly overrides fetchInteractiveInput() to false (explicit
// for clarity — the LxCommandInt default is false since 2.0.0).
// The printed section IS the command output; the
// returned result feeds the && chain gate. Secret VALUES never appear
// in the output — only key names (redacted by Output's sensitive-name
// detection) and counts.
public class RemoveSecretsCommand implements LxCommandInt {

    // CONSTRUCTORS
    public RemoveSecretsCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
            if (secretManager == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot remove secrets because the SECRET_MANAGER module is null.", false);

            List<String> keys = new ArrayList<>(secretManager.keySet());

            for (int i = 0; i < keys.size(); i++) {
                secretManager.remove(keys.get(i));
            }

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("ACTION", "Removed all secrets from secret manager.");
            outputRows.put("REMOVED_SECRET_KEYS", keys);
            outputRows.put("REMAINING_SECRETS", secretManager.keySet().size());

            Output.printSection(LayerOutput.resolveCommand(this), "Remove secrets", outputRows);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "All secrets were removed from the secret manager.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing [RemoveSecretsCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // rm-sec never reads input and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Secrets",
            "removes secrets from the secret manager.",
            "Removes every secret currently held by the SECRET_MANAGER module and prints the \"Remove secrets\" section with the removed key names and remaining count. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }
}
