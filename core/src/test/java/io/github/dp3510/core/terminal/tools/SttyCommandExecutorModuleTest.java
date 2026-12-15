package io.github.dp3510.core.terminal.tools;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class SttyCommandExecutorModuleTest {

    // TESTS
    @Test
    public void testEmptyArgumentsAreRejectedWithoutExecution() {
        SttyCommandExecutorModule executor = new SttyCommandExecutorModule();

        assertFalse(executor.processing("").getSuccess());
        assertFalse(executor.processing("   ").getSuccess());
        assertFalse(executor.processing(null).getSuccess());
    }

    @Test
    public void testControlCharacterArgumentsAreRejectedBeforeExecution() {
        SttyCommandExecutorModule executor = new SttyCommandExecutorModule();

        assertFalse(executor.processing("si\nze").getSuccess());
        assertFalse(executor.processing("size; rm -rf /\u0007").getSuccess());
    }
}
