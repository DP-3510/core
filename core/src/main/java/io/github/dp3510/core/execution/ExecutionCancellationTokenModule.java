package io.github.dp3510.core.execution;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// cancellation token module (sections/05 §5.4): the module instance IS the
// global root token — requestCancellation on it cascades to every descendant
// token through the parent linkage — and the factory for per-scope tokens
// (workload token per run, task token per task run). Engine internals fetch
// the module via ModuleManager and call createToken/createChildToken; the
// global token itself satisfies LxCancellationTokenInt for uniform handling.
public class ExecutionCancellationTokenModule extends ExecutionCancellationToken {

    // CONSTRUCTORS
    public ExecutionCancellationTokenModule(

    ) {
        super("global-root", null);
    }

    // FACTORY
    public ProcessingResult<ExecutionCancellationToken> createToken(
        String ownerId
    ) {
        try {
            // workload-scope token: direct child of the global root so a
            // module-level cancel reaches every active workload
            return this.createChildToken(ownerId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating cancellation token.", e);
        }
    }

    public ProcessingResult<ExecutionCancellationToken> createChildToken(
        LxCancellationTokenInt parentToken,
        String childTokenId
    ) {
        try {
            if (parentToken == null || !(parentToken instanceof ExecutionCancellationToken)) {
                ProcessingResult.error(LogStatus.ERROR, "Parent token is null or not an execution cancellation token.");
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
            }

            ExecutionCancellationToken executionParent = (ExecutionCancellationToken) parentToken;

            return executionParent.createChildToken(childTokenId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating child cancellation token.", e);
        }
    }
}
