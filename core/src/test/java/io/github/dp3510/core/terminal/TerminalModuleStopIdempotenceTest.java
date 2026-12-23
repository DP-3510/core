package io.github.dp3510.core.terminal;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening b-03 — TerminalModule.stop() coverage: the
// operator surface stops LATE in CORE_INFRA (+20, after the progress
// controller whose final frames it renders), stop() is re-entrant and
// bounded (synchronized, interrupt-only — never an unbounded join),
// and a never-started terminal stops cleanly.
public class TerminalModuleStopIdempotenceTest {

    @Test
    public void testStopNeverStartedIsSuccess() {
        TerminalModule terminal = new TerminalModule();

        ProcessingResult<Boolean> stopResult = terminal.stop();
        assertTrue(stopResult.getSuccess());
    }

    @Test
    public void testStopIsIdempotent() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.stop().getSuccess());
        assertTrue(terminal.stop().getSuccess());
        assertTrue(terminal.stop().getSuccess());
    }

    @Test
    public void testStopAndWaitOnNeverStartedTerminal() {
        TerminalModule terminal = new TerminalModule();

        // no terminal thread was ever spawned — the bounded wait
        // returns immediately
        assertTrue(terminal.stopAndWait(100L));
    }

    @Test
    public void testTeardownContractSurface() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal instanceof LxTeardownInt);
        assertEquals(TeardownOwnership.CORE_INFRA, ((LxTeardownInt) terminal).teardownOwnership());
        // +20: the terminal is the operator surface — it stops AFTER
        // the progress controller (+10) whose final frames it renders
        // and BEFORE the metrics registry (+30) / log pipeline (+40)
        assertEquals(20, ((LxTeardownInt) terminal).teardownOrder());
    }
}
