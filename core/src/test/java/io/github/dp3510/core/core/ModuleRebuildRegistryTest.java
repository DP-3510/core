package io.github.dp3510.core.core;
// java
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.modules.LxModuleRebuildInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// ModuleRebuildRegistryTest — hermetic coverage of the keyed
// additional-module registry behind "$ rb-modules": registration
// discipline (identity-checked, bounded), the detached ordered
// snapshot, unregister semantics, and the absent-module resolve()
// contract ("$ rb-modules" then rebuilds core modules only). The
// keyed slot is removed after every test so no state leaks into
// sibling test classes.
public class ModuleRebuildRegistryTest {

    @AfterEach
    public void ensureKeyAbsent() {
        if (ModuleManager.existAdditionalModules(ModuleRebuildRegistry.ADDITIONAL_MODULE_KEY))
            ModuleManager.removeAdditionalModule(ModuleRebuildRegistry.ADDITIONAL_MODULE_KEY);
    }

    private static LxModuleRebuildInt okBuilder(
        AtomicInteger counter
    ) {
        return () -> {
            counter.incrementAndGet();
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "reloaded.", true);
        };
    }

    // ==================== registration discipline ====================

    @Test
    public void registerRejectsBlankKeyAndNullBuilder() {
        ModuleRebuildRegistry registry = new ModuleRebuildRegistry();
        LxModuleRebuildInt builder = okBuilder(new AtomicInteger());

        assertFalse(registry.register(null, builder).getSuccess());
        assertFalse(registry.register("  ", builder).getSuccess());
        assertFalse(registry.register("app", null).getSuccess());
        assertEquals(0, registry.size());
    }

    @Test
    public void registerIsIdentityChecked() {
        ModuleRebuildRegistry registry = new ModuleRebuildRegistry();
        LxModuleRebuildInt builder = okBuilder(new AtomicInteger());

        assertTrue(registry.register("app", builder).getSuccess());
        // same instance under the same key — warning-level no-op
        ProcessingResult<Boolean> same = registry.register("app", builder);
        assertFalse(same.getSuccess());
        // a DIFFERENT builder under an existing key — honest error
        assertFalse(registry.register("app", okBuilder(new AtomicInteger())).getSuccess());
        assertSame(builder, registry.getBuilder("app"));
        assertEquals(1, registry.size());
    }

    @Test
    public void snapshotIsRegistrationOrderedAndDetached() {
        ModuleRebuildRegistry registry = new ModuleRebuildRegistry();
        registry.register("gpu-sdk", okBuilder(new AtomicInteger()));
        registry.register("ui-component-lab", okBuilder(new AtomicInteger()));

        var entries = registry.snapshot();

        assertEquals(2, entries.size());
        assertEquals("gpu-sdk", entries.get(0).key());
        assertEquals("ui-component-lab", entries.get(1).key());

        // mutating the registry afterwards must not tear the snapshot
        registry.register("other", okBuilder(new AtomicInteger()));
        assertEquals(2, entries.size());
    }

    @Test
    public void unregisterRequiresTheRegisteredInstance() {
        ModuleRebuildRegistry registry = new ModuleRebuildRegistry();
        LxModuleRebuildInt builder = okBuilder(new AtomicInteger());
        registry.register("app", builder);

        assertFalse(registry.unregister("app", okBuilder(new AtomicInteger())).getSuccess());
        assertTrue(registry.contains("app"));

        assertTrue(registry.unregister("app", builder).getSuccess());
        assertFalse(registry.contains("app"));
        assertFalse(registry.unregister("app", null).getSuccess());
    }

    // ==================== keyed-module seam ====================

    @Test
    public void resolveReturnsNullWhenKeyIsAbsent() {
        assertNull(ModuleRebuildRegistry.resolve(),
            "an absent keyed module is the honest empty register");
    }

    @Test
    public void resolveReturnsTheLatchedRegistry() {
        ModuleRebuildRegistry registry = new ModuleRebuildRegistry();
        assertTrue(ModuleManager.addAdditionalModule(
            ModuleRebuildRegistry.ADDITIONAL_MODULE_KEY, registry));

        assertSame(registry, ModuleRebuildRegistry.resolve());

        AtomicInteger counter = new AtomicInteger();
        registry.register("app", okBuilder(counter));
        for (ModuleRebuildRegistry.Entry entry : ModuleRebuildRegistry.resolve().snapshot())
            assertTrue(entry.builder().rebuild().getSuccess());
        assertEquals(1, counter.get());
    }

    @Test
    public void registrySurvivesReplaceAdditionalModuleSwap() {
        ModuleRebuildRegistry first = new ModuleRebuildRegistry();
        ModuleRebuildRegistry second = new ModuleRebuildRegistry();
        assertTrue(ModuleManager.addAdditionalModule(
            ModuleRebuildRegistry.ADDITIONAL_MODULE_KEY, first));
        assertTrue(ModuleManager.replaceAdditionalModule(
            ModuleRebuildRegistry.ADDITIONAL_MODULE_KEY, second));

        assertSame(second, ModuleRebuildRegistry.resolve());
    }
}
