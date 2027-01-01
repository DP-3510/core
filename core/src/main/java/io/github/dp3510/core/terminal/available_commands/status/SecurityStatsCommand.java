package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.SecurityModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ tok-stats" — prints EVERY effective SECURITY_* value owned by
// SecurityModule (audit B6b): the token-secret length and the token-id
// collision-retry budget. The module is resolved lazily through
// ModuleManager; an absent module falls back to its no-arg defaults (the
// absent-module-defaults pattern) and the section reports the module as
// INACTIVE so the operator can tell var-resolved values from hardcoded
// defaults. This command never reads interactive input.
public class SecurityStatsCommand implements LxCommandInt {

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            printSecuritySection();

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The security stats were printed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [SecurityStatsCommand].", e);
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
            "Prints every effective SECURITY_* configuration value.",
            "Prints the \"Security\" section: every effective SECURITY_* var knob owned by SecurityModule (token secret length, token id generation attempts) with module registration state and ARE_SET flag. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private void printSecuritySection() {
        try {
            SecurityModule securityModule = ModuleManager.getModule(SecurityModule.class);

            boolean moduleRegistered = securityModule != null;

            if (!moduleRegistered)
                securityModule = new SecurityModule();

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("SECURITY_MODULE",
                moduleRegistered ? Output.OutputStatus.ACTIVE : Output.OutputStatus.INACTIVE);
            rows.put("SECURITY_MODULE_ARE_SET", securityModule.ARE_SET);
            rows.put("SECURITY_TOKEN_SECRET_LENGTH_CHARS", securityModule.SECURITY_TOKEN_SECRET_LENGTH_CHARS);
            rows.put("SECURITY_TOKEN_ID_GENERATION_ATTEMPTS", securityModule.SECURITY_TOKEN_ID_GENERATION_ATTEMPTS);

            Output.printSection(LayerOutput.resolveCommand(this), "Security", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the security stats section.", e);
        }
    }
}
