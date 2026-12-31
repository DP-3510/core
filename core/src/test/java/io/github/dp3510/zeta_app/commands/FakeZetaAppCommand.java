package io.github.dp3510.zeta_app.commands;
// java
// mvn
// core
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// hermetic fixture for HelpCommandTest: a command whose class package
// resolves to an L2-app layer that sorts alphabetically after the known
// SDK layers, proving non-core layers get their own trailing sections
public class FakeZetaAppCommand implements LxCommandInt {

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Done.", true);
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Application",
            "fake zeta-app command for the help listing test.",
            null, null, null, null);
    }
}
