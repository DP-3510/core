package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
import java.util.Set;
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

// "$ sec-stats" — prints the "Loaded secrets" section (key names only —
// secret VALUES are never rendered). Pure arg-map stats dump: no declared
// args, never reads stdin, so it explicitly overrides
// fetchInteractiveInput() to false (the LxCommandInt default is false since 2.0.0).
public class AllSecretsStatusCommand implements LxCommandInt {
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            LxSecretStoreInt secretManager = ModuleManager.getSecretManager();

            if (secretManager == null) {
                LinkedHashMap<String, Object> missingRows = new LinkedHashMap<>();
                missingRows.put("SECRET_MANAGER", Output.OutputStatus.MISSING);
                Output.printSection(LayerOutput.resolveCommand(this), "Loaded secrets", missingRows);
                return fetchPrintedResult();
            }

            Set<String> keys = secretManager.keySet();

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("TOTAL_ELEMENTS", keys.size());
            outputRows.put("SECRET_KEYS", keys);

            Output.printSection(LayerOutput.resolveCommand(this), "Loaded secrets", outputRows);

            return fetchPrintedResult();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [AllSecretsStatusCommand].", e);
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
            "outputs secrets status.",
            "Prints the \"Loaded secrets\" section: the secret-manager key count and key names only — secret values are never rendered. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private ProcessingResult<Boolean> fetchPrintedResult() {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The secrets status was printed.", true);
    }
}
