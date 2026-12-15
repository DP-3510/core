package consumer_example;
// java
import java.util.Collections;
// mvn
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
// sdk
// own

public class CoreBootstrapConsumerTest {

    @Test
    public void testZeroEnvironmentBootstrapSucceeds() {
        ProcessingResult<Boolean> bootstrapResult = CoreBootstrapModule.builder()
            .appVersion("consumer-example-test")
            .environment(EnvironmentModule.of(Collections.emptyMap()))
            .startTerminal(false)
            .build()
            .start();

        Assertions.assertTrue(bootstrapResult.getSuccess());
    }
}
