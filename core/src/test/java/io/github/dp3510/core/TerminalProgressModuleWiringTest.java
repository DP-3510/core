package io.github.dp3510.core;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.tools.progress.TerminalProgressControllerModule;

public class TerminalProgressModuleWiringTest {

    private final LxProgressControllerInt originalProgressController = ModuleManager.getTerminalProgressController();

    @AfterEach
    public void restoreProgressController() {
        if (this.originalProgressController != null)
            ModuleManager.setTerminalProgressController(this.originalProgressController);
        else
            TestSupport.uninstallFixedRootModule(LxProgressControllerInt.class, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY);
    }

    @Test
    public void testInitializerCreatesDefaultControllerExactlyOnce() {
        TestSupport.uninstallFixedRootModule(LxProgressControllerInt.class, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY);
        assertNull(ModuleManager.getTerminalProgressController());

        ModuleManager.initTerminalProgressController();

        LxProgressControllerInt initialized = ModuleManager.getTerminalProgressController();
        assertNotNull(initialized);
        assertTrue(initialized instanceof TerminalProgressControllerModule);

        ModuleManager.initTerminalProgressController();
        assertSame(initialized, ModuleManager.getTerminalProgressController());
    }

    @Test
    public void testReplacementControllerIsPreservedByInitializer() {
        TerminalProgressControllerModule replacement = new TerminalProgressControllerModule(
            new RecordingTerminalProgressRendererResolver(80),
            new io.github.dp3510.core.tools.progress.TerminalProgressLineBuilderModule()
        );

        ModuleManager.setTerminalProgressController(replacement);
        ModuleManager.initTerminalProgressController();

        assertSame(replacement, ModuleManager.getTerminalProgressController());
    }

    @Test
    public void testProgressControllerIsRegisteredAsFixedRoot() {
        TestSupport.uninstallFixedRootModule(LxProgressControllerInt.class, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY);
        ModuleManager.initTerminalProgressController();

        LxProgressControllerInt controller = ModuleManager.getTerminalProgressController();
        assertNotNull(controller);

        assertSame(controller, ModuleManager.getAdditionalModules(ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY));

        assertFalse(ModuleManager.addAdditionalModule(ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY, new TerminalProgressControllerModule()));
        assertFalse(ModuleManager.replaceAdditionalModule(ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY, new TerminalProgressControllerModule()));
        assertFalse(ModuleManager.removeAdditionalModule(ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY));

        assertSame(controller, ModuleManager.getAdditionalModules(ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY));
        assertSame(controller, ModuleManager.getTerminalProgressController());
    }

    @Test
    public void testNullSetterIsRejectedAndKeepsInstalledModule() {
        TerminalProgressControllerModule installed = new TerminalProgressControllerModule();
        ModuleManager.setTerminalProgressController(installed);
        ModuleManager.setTerminalProgressController(null);

        // fix-11 (D7): fixed roots cannot be cleared — the null setter is a no-op
        assertSame(installed, ModuleManager.getTerminalProgressController());
        assertSame(installed, ModuleManager.getAdditionalModules(ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY));

        ModuleManager.initTerminalProgressController();
        assertSame(installed, ModuleManager.getTerminalProgressController());
    }
}
