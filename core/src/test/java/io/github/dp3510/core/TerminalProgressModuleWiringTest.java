package io.github.dp3510.core;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.LxTerminalProgressControllerInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.progress.TerminalProgressController;

public class TerminalProgressModuleWiringTest {

    private final LxTerminalProgressControllerInt originalProgressController = ModuleManager.getTerminalProgressController();

    @AfterEach
    public void restoreProgressController() {
        ModuleManager.setTerminalProgressController(originalProgressController);
    }

    @Test
    public void testInitializerCreatesDefaultControllerExactlyOnce() {
        ModuleManager.setTerminalProgressController(null);
        assertNull(ModuleManager.getTerminalProgressController());

        ModuleManager.initTerminalProgressController();

        LxTerminalProgressControllerInt initialized = ModuleManager.getTerminalProgressController();
        assertNotNull(initialized);
        assertTrue(initialized instanceof TerminalProgressController);

        ModuleManager.initTerminalProgressController();
        assertSame(initialized, ModuleManager.getTerminalProgressController());
    }

    @Test
    public void testReplacementControllerIsPreservedByInitializer() {
        TerminalProgressController replacement = new TerminalProgressController(
            new RecordingTerminalProgressRendererResolver(80),
            new io.github.dp3510.core.tools.progress.TerminalProgressLineBuilder()
        );

        ModuleManager.setTerminalProgressController(replacement);
        ModuleManager.initTerminalProgressController();

        assertSame(replacement, ModuleManager.getTerminalProgressController());
    }

    @Test
    public void testNullSetterClearsModuleForLaterInitialization() {
        ModuleManager.setTerminalProgressController(new TerminalProgressController());
        ModuleManager.setTerminalProgressController(null);

        assertNull(ModuleManager.getTerminalProgressController());

        ModuleManager.initTerminalProgressController();
        assertNotNull(ModuleManager.getTerminalProgressController());
    }
}
