package io.github.dp3510.core.terminal.tools;
// java
// mvn
// own
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalWidthProbeModuleTest {

    // INNER TYPES
    private static class StubSttyCommandExecutorModule extends SttyCommandExecutorModule {

        // VARIABLES
        private final ProcessingResult<String> RESULT;

        // CONSTRUCTORS
        public StubSttyCommandExecutorModule(
            ProcessingResult<String> result
        ) {
            this.RESULT = result;
        }

        // IMPL
        @Override
        public ProcessingResult<String> processing(
            String arguments
        ) {
            return this.RESULT;
        }
    }

    // TOOLS
    private TerminalWidthProbeModule newProbe(
        ProcessingResult<String> sttyResult
    ) {
        return new TerminalWidthProbeModule(new StubSttyCommandExecutorModule(sttyResult));
    }

    // TESTS
    @Test
    public void testValidConsoleSizeReturnsParsedWidth() {
        TerminalWidthProbeModule probe = newProbe(ProcessingResult.success(LogStatus.INFO, "stubbed.", "24 80"));

        ProcessingResult<Integer> result = probe.processing();

        assertTrue(result.getSuccess());
        assertEquals(80, result.getData());
    }

    @Test
    public void testExecutorFailurePropagatesAsError() {
        TerminalWidthProbeModule probe = newProbe(ProcessingResult.error(LogStatus.ERROR, "stubbed failure."));

        ProcessingResult<Integer> result = probe.processing();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testMalformedConsoleSizeOutputIsRejected() {
        TerminalWidthProbeModule probe = newProbe(ProcessingResult.success(LogStatus.INFO, "stubbed.", "80"));

        ProcessingResult<Integer> result = probe.processing();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNonNumericWidthIsRejected() {
        TerminalWidthProbeModule probe = newProbe(ProcessingResult.success(LogStatus.INFO, "stubbed.", "24 abc"));

        ProcessingResult<Integer> result = probe.processing();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNonPositiveWidthIsRejected() {
        TerminalWidthProbeModule probeZero = newProbe(ProcessingResult.success(LogStatus.INFO, "stubbed.", "24 0"));
        TerminalWidthProbeModule probeNegative = newProbe(ProcessingResult.success(LogStatus.INFO, "stubbed.", "24 -5"));

        assertFalse(probeZero.processing().getSuccess());
        assertFalse(probeNegative.processing().getSuccess());
    }
}
