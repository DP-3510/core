package io.github.dp3510.infra_plane_integration_sdk.commands;
// java
// mvn
// core
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// hermetic fixture for HelpCommandTest: a command whose class package
// resolves to the infra-plane-integration-sdk layer, proving upper-layer
// commands list under their own layer section
public class FakeInfraSdkCommand implements LxCommandInt {

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Done.", true);
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "fake infra-plane-integration-sdk command for the help listing test.",
            null, null, null, null);
    }
}
