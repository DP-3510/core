package consumer_example;
// java
import java.util.Collections;
// mvn
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.main.CoreBootstrap;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
// sdk
// own

public class CoreBootstrapConsumerTest {

    @Test
    public void testZeroEnvironmentBootstrapSucceeds() {
        ProcessingResult<Boolean> bootstrapResult = CoreBootstrap.builder()
            .appVersion("consumer-example-test")
            .environment(Environment.of(Collections.emptyMap()))
            .startTerminal(false)
            .build()
            .start();

        Assertions.assertTrue(bootstrapResult.getSuccess());
    }
}
