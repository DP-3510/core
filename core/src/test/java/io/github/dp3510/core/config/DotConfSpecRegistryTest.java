package io.github.dp3510.core.config;
// java
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.variables.LxVariableFileWriterInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// DotConfSpecRegistryTest — hermetic coverage of the universal
// app-config registration seam: registration discipline (idempotent
// same-instance, identity-checked appName, prefix-namespace
// uniqueness, declared bound), the routed file-writer latch and its
// rollback, unregister semantics, specForKey routing and the
// honest-empty reads. Every registered spec is unregistered after
// each test and the writer seam is restored so no state leaks into
// sibling test classes.
public class DotConfSpecRegistryTest {

    @AfterEach
    public void cleanupRegistry() {
        for (DotConfSpec spec : DotConfSpecRegistry.snapshot())
            DotConfSpecRegistry.unregister(spec);

        if (ModuleManager.existAdditionalModules(LxVariableFileWriterInt.MODULE_KEY))
            ModuleManager.removeAdditionalModule(LxVariableFileWriterInt.MODULE_KEY);
    }

    // SUPPORT — a spec with a unique appName, a unique prefix and
    // test-only sysprop seams; `prefix` must be unique across the
    // registry under test (prefix-namespace uniqueness is enforced)
    private static DotConfSpec spec(
        String appName,
        String prefix
    ) {
        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put(appName + ".conf", Set.of(prefix));

        return new DotConfSpec(
            appName,
            "test." + appName + ".config.dir",
            "test." + appName + ".config.overlay",
            "config-overlay",
            manifest,
            Set.of(appName.toUpperCase(java.util.Locale.ROOT) + "_SEAM"),
            "$ test-config-set",
            "$ test-config-reload");
    }

    // ==================== registration discipline ====================

    @Test
    public void registerRejectsNullSpec() {
        assertFalse(DotConfSpecRegistry.register(null).getSuccess());
        assertEquals(0, DotConfSpecRegistry.size());
    }

    @Test
    public void registerIsIdempotentForTheSameInstance() {
        DotConfSpec spec = spec("app-a", "APP_A_");

        assertTrue(DotConfSpecRegistry.register(spec).getSuccess());
        // same instance re-registered — idempotent success no-op
        assertTrue(DotConfSpecRegistry.register(spec).getSuccess());
        assertEquals(1, DotConfSpecRegistry.size());
        assertSame(spec, DotConfSpecRegistry.find("app-a"));
    }

    @Test
    public void registerRejectsADifferentSpecUnderTheSameAppName() {
        assertTrue(DotConfSpecRegistry.register(spec("app-a", "APP_A_")).getSuccess());

        // different instance, same appName — honest error
        assertFalse(DotConfSpecRegistry.register(spec("app-a", "APP_A_")).getSuccess());
        assertEquals(1, DotConfSpecRegistry.size());
    }

    @Test
    public void registerRejectsPrefixCollisions() {
        assertTrue(DotConfSpecRegistry.register(spec("app-a", "APP_")).getSuccess());

        // identical prefix — ambiguous routing rejected
        assertFalse(DotConfSpecRegistry.register(spec("app-b", "APP_")).getSuccess());
        // nested prefix (startsWith both directions) — also ambiguous
        assertFalse(DotConfSpecRegistry.register(spec("app-c", "APP_A_")).getSuccess());
        assertFalse(DotConfSpecRegistry.register(spec("app-d", "AP")).getSuccess());

        assertEquals(1, DotConfSpecRegistry.size());
        assertNull(DotConfSpecRegistry.find("app-b"));
        assertNull(DotConfSpecRegistry.find("app-c"));
        assertNull(DotConfSpecRegistry.find("app-d"));
    }

    @Test
    public void registerEnforcesTheDeclaredBound() {
        for (int i = 0; i < DotConfSpecRegistry.MAX_DOTCONF_SPECS; i++)
            assertTrue(DotConfSpecRegistry.register(
                spec("app-" + i, "APP_" + i + "_")).getSuccess());

        assertEquals(DotConfSpecRegistry.MAX_DOTCONF_SPECS,
            DotConfSpecRegistry.size());

        assertFalse(DotConfSpecRegistry.register(
            spec("app-overflow", "APP_OVERFLOW_")).getSuccess());
        assertEquals(DotConfSpecRegistry.MAX_DOTCONF_SPECS,
            DotConfSpecRegistry.size());
    }

    // ==================== file-writer latch ====================

    @Test
    public void registerLatchesTheRoutedFileWriter() {
        assertNull(ModuleManager.getAdditionalModules(
            LxVariableFileWriterInt.MODULE_KEY));

        assertTrue(DotConfSpecRegistry.register(spec("app-a", "APP_A_")).getSuccess());

        assertSame(DotConfSpecRegistry.fileWriter(),
            ModuleManager.getAdditionalModules(LxVariableFileWriterInt.MODULE_KEY));
    }

    @Test
    public void registerRollsBackWhenAForeignWriterOccupiesTheSeam() {
        LxVariableFileWriterInt foreign = (key, value) ->
            ProcessingResult.successWithoutOutput(
                ProcessingResult.LogStatus.INFO, "foreign.", true);
        assertTrue(ModuleManager.addAdditionalModule(
            LxVariableFileWriterInt.MODULE_KEY, foreign));

        // the registration must fail honestly AND leave no half state
        assertFalse(DotConfSpecRegistry.register(spec("app-a", "APP_A_")).getSuccess());
        assertEquals(0, DotConfSpecRegistry.size());
        assertNull(DotConfSpecRegistry.find("app-a"));
        // the foreign writer is never touched
        assertSame(foreign, ModuleManager.getAdditionalModules(
            LxVariableFileWriterInt.MODULE_KEY));
    }

    @Test
    public void unregisterReleasesTheWriterOnlyWhenTheLastSpecLeaves() {
        DotConfSpec first = spec("app-a", "APP_A_");
        DotConfSpec second = spec("app-b", "APP_B_");

        assertTrue(DotConfSpecRegistry.register(first).getSuccess());
        assertTrue(DotConfSpecRegistry.register(second).getSuccess());
        assertTrue(DotConfSpecRegistry.unregister(first).getSuccess());

        // one spec remains — the router must stay latched
        assertSame(DotConfSpecRegistry.fileWriter(),
            ModuleManager.getAdditionalModules(LxVariableFileWriterInt.MODULE_KEY));

        assertTrue(DotConfSpecRegistry.unregister(second).getSuccess());
        assertNull(ModuleManager.getAdditionalModules(
            LxVariableFileWriterInt.MODULE_KEY));
    }

    // ==================== unregister + reads ====================

    @Test
    public void unregisterIsIdentityChecked() {
        DotConfSpec spec = spec("app-a", "APP_A_");
        assertTrue(DotConfSpecRegistry.register(spec).getSuccess());

        assertFalse(DotConfSpecRegistry.unregister(spec("app-a", "APP_A_")).getSuccess());
        assertFalse(DotConfSpecRegistry.unregister(spec("app-x", "APP_X_")).getSuccess());
        assertFalse(DotConfSpecRegistry.unregister(null).getSuccess());

        assertTrue(DotConfSpecRegistry.unregister(spec).getSuccess());
        assertEquals(0, DotConfSpecRegistry.size());
    }

    @Test
    public void readsAreHonestEmpty() {
        assertEquals(0, DotConfSpecRegistry.size());
        assertTrue(DotConfSpecRegistry.snapshot().isEmpty());
        assertNull(DotConfSpecRegistry.find("app-a"));
        assertNull(DotConfSpecRegistry.specForKey("APP_A_KEY"));
        assertNull(DotConfSpecRegistry.specForKey(null));
        assertNull(DotConfSpecRegistry.specForKey("  "));
    }

    @Test
    public void specForKeyRoutesByManifestPrefix() {
        DotConfSpec first = spec("app-a", "APP_A_");
        DotConfSpec second = spec("app-b", "APP_B_");
        assertTrue(DotConfSpecRegistry.register(first).getSuccess());
        assertTrue(DotConfSpecRegistry.register(second).getSuccess());

        assertSame(first, DotConfSpecRegistry.specForKey("APP_A_THEME"));
        assertSame(second, DotConfSpecRegistry.specForKey("APP_B_POOL"));
        // a key no manifest claims routes nowhere — honest null
        assertNull(DotConfSpecRegistry.specForKey("UNRELATED_KEY"));
    }

    @Test
    public void snapshotIsRegistrationOrderedAndDetached() {
        DotConfSpec first = spec("app-a", "APP_A_");
        DotConfSpec second = spec("app-b", "APP_B_");
        assertTrue(DotConfSpecRegistry.register(first).getSuccess());
        assertTrue(DotConfSpecRegistry.register(second).getSuccess());

        List<DotConfSpec> snapshot = DotConfSpecRegistry.snapshot();
        assertEquals(2, snapshot.size());
        assertSame(first, snapshot.get(0));
        assertSame(second, snapshot.get(1));

        // mutating the registry afterwards must not tear the snapshot
        assertTrue(DotConfSpecRegistry.unregister(first).getSuccess());
        assertEquals(2, snapshot.size());
    }
}
