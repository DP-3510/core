package consumer_example;
// java
import java.util.Collections;
// mvn
// core
import io.github.dp3510.core.main.CoreBootstrap;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
// sdk
// own

public class Main {

    public static void main(
        String[] args
    ) {
        ProcessingResult<Boolean> bootstrapResult = CoreBootstrap.builder()
            .appVersion("example")
            .environment(Environment.of(Collections.emptyMap()))
            .startTerminal(false)
            .build()
            .start();

        if (!bootstrapResult.getSuccess())
            System.exit(1);

        ProcessingResult<Boolean> progressResult = TerminalProgressExample.runStepProgressExample();

        if (!progressResult.getSuccess())
            System.exit(1);
    }
}
