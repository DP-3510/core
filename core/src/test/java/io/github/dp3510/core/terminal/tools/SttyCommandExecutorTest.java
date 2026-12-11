package io.github.dp3510.core.terminal.tools;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class SttyCommandExecutorTest {

    // TESTS
    @Test
    public void testEmptyArgumentsAreRejectedWithoutExecution() {
        SttyCommandExecutor executor = new SttyCommandExecutor();

        assertFalse(executor.processing("").getSuccess());
        assertFalse(executor.processing("   ").getSuccess());
        assertFalse(executor.processing(null).getSuccess());
    }

    @Test
    public void testControlCharacterArgumentsAreRejectedBeforeExecution() {
        SttyCommandExecutor executor = new SttyCommandExecutor();

        assertFalse(executor.processing("si\nze").getSuccess());
        assertFalse(executor.processing("size; rm -rf /\u0007").getSuccess());
    }
}
