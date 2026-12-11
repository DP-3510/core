package consumer_example;
// java
// mvn
// core
import io.github.dp3510.core.interfaces.LxTerminalProgressInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressTaskInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.progress.TerminalProgressRunner;
import io.github.dp3510.core.tools.progress.TerminalProgressState;
// sdk
// own

public class TerminalProgressExample {

    public static ProcessingResult<Boolean> runStepProgressExample() {
        try {
            ModuleManager.initTerminalProgressController();

            TerminalProgressRunner progressRunner = new TerminalProgressRunner(ModuleManager.getTerminalProgressController());

            LxTerminalProgressTaskInt exampleTask = new LxTerminalProgressTaskInt() {
                @Override
                public ProcessingResult<Boolean> processing(
                    LxTerminalProgressInt progress
                ) {
                    for (int step = 0; step < 4; step++) {
                        ProcessingResult<TerminalProgressState> advanceResult = progress.advanceStep();

                        if (!advanceResult.getSuccess())
                            return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to advance terminal progress.");
                    }

                    return ProcessingResult.success(LogStatus.INFO, "Example progress task completed.", true);
                }
            };

            return progressRunner.processing("consumer-example", 4, exampleTask);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running the terminal progress example.", e);
        }
    }
}
