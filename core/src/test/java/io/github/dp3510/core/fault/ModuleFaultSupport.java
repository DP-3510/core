package io.github.dp3510.core.fault;
// java
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.network.LxNetworkClientInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.TestSupport;

// mat-09a fault-injection harness — ModuleManager install/restore
// helpers for the throwing/recording fakes. Fixed-root types
// (LxNetworkClientInt, LxProgressControllerInt) go through their typed
// fixed-root store paths; ordinary typed modules go through
// storeModule/removeModule. Every install must be paired with the
// captured restore (or ModuleManager.resetForTests()) in @AfterEach —
// the same hygiene the existing tests apply by hand.
//
// Usage:
//   private final LxNetworkClientInt original = ModuleFaultSupport.captureNetworkClient();
//   ...
//   ModuleFaultSupport.installNetworkClient(new FakeNetworkClient());
//   ...
//   @AfterEach restore: ModuleFaultSupport.restoreNetworkClient(original);
public final class ModuleFaultSupport {

    // CONSTRUCTORS
    private ModuleFaultSupport(

    ) {
    }

    // TYPED MODULES — ordinary (non-fixed-root) role interfaces
    public static <T> T captureTyped(
        Class<T> type
    ) {
        return ModuleManager.getModule(type);
    }

    public static <T> void installTyped(
        Class<T> type,
        T module
    ) {
        ModuleManager.getModuleRegistry().storeModule(type, module);
    }

    // restores the captured original; a null original removes the entry
    // so the absent-state is reproduced faithfully
    public static <T> void restoreTyped(
        Class<T> type,
        T original
    ) {
        if (original == null)
            ModuleManager.removeModule(type);
        else
            installTyped(type, original);
    }

    // FIXED ROOT — LxNetworkClientInt (NETWORK_REQUEST_SENDER_KEY)
    public static LxNetworkClientInt captureNetworkClient(

    ) {
        return ModuleManager.getModule(LxNetworkClientInt.class);
    }

    public static void installNetworkClient(
        LxNetworkClientInt networkClient
    ) {
        ModuleManager.setNetworkClient(networkClient);
    }

    public static void restoreNetworkClient(
        LxNetworkClientInt original
    ) {
        if (original == null)
            TestSupport.uninstallFixedRootModule(LxNetworkClientInt.class, ModuleManagerModule.NETWORK_REQUEST_SENDER_KEY);
        else
            ModuleManager.setNetworkClient(original);
    }

    // FIXED ROOT — LxProgressControllerInt (TERMINAL_PROGRESS_CONTROLLER_KEY)
    public static LxProgressControllerInt captureProgressController(

    ) {
        return ModuleManager.getModule(LxProgressControllerInt.class);
    }

    public static void installProgressController(
        LxProgressControllerInt progressController
    ) {
        ModuleManager.setTerminalProgressController(progressController);
    }

    public static void restoreProgressController(
        LxProgressControllerInt original
    ) {
        if (original == null)
            TestSupport.uninstallFixedRootModule(LxProgressControllerInt.class, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY);
        else
            ModuleManager.setTerminalProgressController(original);
    }

    // HYGIENE — restores the shared registry to its post-seed state;
    // prefer per-field capture/restore, use this in @AfterEach when a
    // test installs several fakes at once
    public static void resetModuleManager(

    ) {
        ModuleManager.resetForTests();
    }
}
