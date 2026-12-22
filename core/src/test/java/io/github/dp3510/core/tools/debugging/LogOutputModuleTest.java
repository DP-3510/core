package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.util.concurrent.BlockingQueue;
import org.junit.jupiter.api.Test;

public class LogOutputModuleTest {

    @Test
    public void testStreamFailureQueueStaysBoundedUnderFlood() throws Exception {
        LogOutputModule logOutput = LogOutputModule.getInstance();

        // flood far past the queue capacity: the drop-oldest policy must
        // keep the producer non-blocking and the resident queue bounded
        for (int i = 0; i < 5000; i++)
            logOutput.printStreamFailure("stream failure flood " + i);

        Field queueField = LogOutputModule.class.getDeclaredField("STREAM_FAILURE_QUEUE");
        queueField.setAccessible(true);
        BlockingQueue<?> failureQueue = (BlockingQueue<?>) queueField.get(logOutput);

        assertTrue(failureQueue.size() <= 1024, "The stream failure queue must never exceed its declared capacity; size was [" + failureQueue.size() + "].");
    }
}
