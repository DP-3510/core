package io.github.dp3510.core.interfaces.logging;
// java
// mvn
// core
// sdk
// own
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract-shape tests for the ur-10 logging pipeline SPI: the four
 * stage contracts must stay distinct interfaces (no god-interface, no
 * inheritance coupling between stages).
 */
public class LogEventPipelineContractsTest {

    @Test
    public void testStageContractsAreDistinctInterfaces() {
        assertTrue(LxLogEventGeneratorInt.class.isInterface());
        assertTrue(LxLogInterceptorInt.class.isInterface());
        assertTrue(LxLogProcessorInt.class.isInterface());
        assertTrue(LxLogRouterInt.class.isInterface());

        Class<?>[] stages = {
            LxLogEventGeneratorInt.class,
            LxLogInterceptorInt.class,
            LxLogProcessorInt.class,
            LxLogRouterInt.class
        };

        for (int i = 0; i < stages.length; i++) {
            for (int j = i + 1; j < stages.length; j++) {
                assertFalse(
                    stages[i].isAssignableFrom(stages[j]),
                    stages[i].getSimpleName() + " must not be a supertype of " + stages[j].getSimpleName()
                );
                assertFalse(
                    stages[j].isAssignableFrom(stages[i]),
                    stages[j].getSimpleName() + " must not be a supertype of " + stages[i].getSimpleName()
                );
            }
        }
    }

    @Test
    public void testInterceptorAndProcessorAreNotSinksOrLoggers() {
        // interception/processing must not silently absorb the legacy
        // sink/logger contracts — routing keeps sink access separate
        assertFalse(LxLogInterceptorInt.class.isAssignableFrom(LxLogSinkInt.class));
        assertFalse(LxLogProcessorInt.class.isAssignableFrom(LxLogSinkInt.class));
        assertFalse(LxLogRouterInt.class.isAssignableFrom(LxLogSinkInt.class));
    }
}
