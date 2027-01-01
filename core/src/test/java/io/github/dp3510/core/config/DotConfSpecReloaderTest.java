package io.github.dp3510.core.config;
// java
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleRebuildRegistry;
import io.github.dp3510.core.interfaces.modules.LxModuleRebuildInt;
import io.github.dp3510.core.interfaces.variables.LxVariableFileWriterInt;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// DotConfSpecReloaderTest — hermetic coverage of the universal reload
// fan-out: per-spec overlay resolve + publish into the registered
// VARIABLES module, the ModuleRebuildRegistry builder fan-out with
// per-builder isolation, honest empty (no specs / no variables), and
// per-spec failure independence. All filesystem access goes through
// @TempDir + test-only sysprops; registry, variables and the keyed
// modules are restored after every test.
public class DotConfSpecReloaderTest {

    @TempDir
    Path tempDir;

    private final String configProp = "test.reload.config.dir";
    private final String overlayProp = "test.reload.config.overlay";

    private final LxVariablesInt originalVariables =
        ModuleManager.getVariables();

    @AfterEach
    public void cleanup() {
        ModuleManager.setVariables(this.originalVariables);

        for (DotConfSpec spec : DotConfSpecRegistry.snapshot())
            DotConfSpecRegistry.unregister(spec);

        if (ModuleManager.existAdditionalModules(LxVariableFileWriterInt.MODULE_KEY))
            ModuleManager.removeAdditionalModule(LxVariableFileWriterInt.MODULE_KEY);
        if (ModuleManager.existAdditionalModules(ModuleRebuildRegistry.ADDITIONAL_MODULE_KEY))
            ModuleManager.removeAdditionalModule(ModuleRebuildRegistry.ADDITIONAL_MODULE_KEY);

        System.clearProperty(configProp);
        System.clearProperty(overlayProp);
    }

    // SUPPORT — a spec over test-only sysprop seams; `prefix` must be
    // unique across the registry under test
    private DotConfSpec reloadSpec(
        String appName,
        String prefix
    ) {
        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put(appName + ".conf", Set.of(prefix));

        return new DotConfSpec(
            appName,
            configProp,
            overlayProp,
            "config-overlay",
            manifest,
            Set.of(),
            "$ test-config-set",
            "$ test-config-reload");
    }

    private void installDirs(
        Path shippedDir,
        Path overlayDir
    ) throws Exception {
        if (shippedDir != null)
            Files.createDirectories(shippedDir);
        if (overlayDir != null)
            Files.createDirectories(overlayDir);

        if (shippedDir != null)
            System.setProperty(configProp, shippedDir.toString());
        if (overlayDir != null)
            System.setProperty(overlayProp, overlayDir.toString());
    }

    // ==================== honest empty ====================

    @Test
    public void reloadAllFailsHonestlyWithNoRegisteredSpecs() {
        ModuleManager.setVariables(VariablesModule.of(new HashMap<>()));

        ProcessingResult<String> result = DotConfSpecReloader.reloadAll();

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("No app .conf"));
    }

    @Test
    public void reloadAllFailsHonestlyWhenVariablesAreAbsent() {
        // a registered spec but no VARIABLES module — honest error,
        // never a fabricated base. setVariables(null) is a no-op by
        // contract, so this branch is only reachable when the module
        // was never installed; assume that precondition honestly.
        org.junit.jupiter.api.Assumptions.assumeTrue(
            ModuleManager.getVariables() == null);

        DotConfSpec spec = reloadSpec("app-a", "APP_A_");
        assertTrue(DotConfSpecRegistry.register(spec).getSuccess());

        ProcessingResult<String> result = DotConfSpecReloader.reloadAll();

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("VARIABLES"));
    }

    // ==================== resolve + publish ====================

    @Test
    public void reloadAllResolvesPublishesAndUpdatesVariables() throws Exception {
        Path shippedDir = tempDir.resolve("shipped");
        Path overlayDir = tempDir.resolve("overlay");
        installDirs(shippedDir, overlayDir);

        // shipped layer carries one managed key
        Files.writeString(shippedDir.resolve("app-a.conf"),
            "# shipped defaults\nAPP_A_THEME=\"midnight\"\n");

        DotConfSpec spec = reloadSpec("app-a", "APP_A_");
        assertTrue(DotConfSpecRegistry.register(spec).getSuccess());

        ModuleManager.setVariables(VariablesModule.of(new HashMap<>()));

        ProcessingResult<String> result = DotConfSpecReloader.reloadAll();

        assertTrue(result.getSuccess(), result.getMessage());

        // the published overlay is now the registered variables —
        // $ var/$ var-get would show the file-layer origin
        LxVariablesInt published = ModuleManager.getVariables();
        assertEquals("midnight", published.get("APP_A_THEME"));
        assertTrue(published.isOverridden("APP_A_THEME"),
            "the .conf-sourced key must carry the overridden marker");
    }

    @Test
    public void reloadAllLetsFileOverrideEnvSourcedKeys() throws Exception {
        Path shippedDir = tempDir.resolve("shipped");
        Path overlayDir = tempDir.resolve("overlay");
        installDirs(shippedDir, overlayDir);
        Files.writeString(shippedDir.resolve("app-a.conf"),
            "APP_A_THEME=\"midnight\"\n");

        DotConfSpec spec = reloadSpec("app-a", "APP_A_");
        assertTrue(DotConfSpecRegistry.register(spec).getSuccess());

        Map<String, String> vars = new HashMap<>();
        vars.put("APP_A_THEME", "env-value");
        ModuleManager.setVariables(VariablesModule.of(vars));

        assertTrue(DotConfSpecReloader.reloadAll().getSuccess());

        assertEquals("midnight",
            ModuleManager.getVariables().get("APP_A_THEME"),
            "the .conf layer beats an env-sourced value — env is the"
                + " fallback source");
    }

    // ==================== module-rebuild fan-out ====================

    @Test
    public void reloadAllInvokesEveryRegisteredModuleRebuilder() throws Exception {
        Path shippedDir = tempDir.resolve("shipped");
        Path overlayDir = tempDir.resolve("overlay");
        installDirs(shippedDir, overlayDir);

        DotConfSpec spec = reloadSpec("app-a", "APP_A_");
        assertTrue(DotConfSpecRegistry.register(spec).getSuccess());
        ModuleManager.setVariables(VariablesModule.of(new HashMap<>()));

        AtomicInteger counter = new AtomicInteger();
        ModuleRebuildRegistry registry = new ModuleRebuildRegistry();
        assertTrue(registry.register("app-builder",
            (LxModuleRebuildInt) () -> {
                counter.incrementAndGet();
                return ProcessingResult.successWithoutOutput(
                    LogStatus.INFO, "rebuilt.", true);
            }).getSuccess());
        assertTrue(ModuleManager.addAdditionalModule(
            ModuleRebuildRegistry.ADDITIONAL_MODULE_KEY, registry));

        ProcessingResult<String> result = DotConfSpecReloader.reloadAll();

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals(1, counter.get());
        assertTrue(result.getData().contains("module-rebuild:app-builder"));
    }

    @Test
    public void reloadAllIsolatesAFailingRebuilder() throws Exception {
        Path shippedDir = tempDir.resolve("shipped");
        Path overlayDir = tempDir.resolve("overlay");
        installDirs(shippedDir, overlayDir);

        DotConfSpec spec = reloadSpec("app-a", "APP_A_");
        assertTrue(DotConfSpecRegistry.register(spec).getSuccess());
        ModuleManager.setVariables(VariablesModule.of(new HashMap<>()));

        AtomicInteger okCounter = new AtomicInteger();
        ModuleRebuildRegistry registry = new ModuleRebuildRegistry();
        registry.register("bad-builder",
            (LxModuleRebuildInt) () -> ProcessingResult.error(
                LogStatus.ERROR, "builder exploded.", false));
        registry.register("good-builder",
            (LxModuleRebuildInt) () -> {
                okCounter.incrementAndGet();
                return ProcessingResult.successWithoutOutput(
                    LogStatus.INFO, "rebuilt.", true);
            });
        assertTrue(ModuleManager.addAdditionalModule(
            ModuleRebuildRegistry.ADDITIONAL_MODULE_KEY, registry));

        ProcessingResult<String> result = DotConfSpecReloader.reloadAll();

        // honest aggregate failure — but the good builder still ran
        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("bad-builder"));
        assertEquals(1, okCounter.get());
    }

    @Test
    public void reloadAllIsolatesAFailingSpec() throws Exception {
        // spec A is healthy; spec B's shipped file is malformed — B
        // fails honestly while A still resolves and publishes
        Path shippedA = tempDir.resolve("shipped-a");
        Path overlayA = tempDir.resolve("overlay-a");
        Path shippedB = tempDir.resolve("shipped-b");
        Path overlayB = tempDir.resolve("overlay-b");
        Files.createDirectories(shippedA);
        Files.createDirectories(overlayA);
        Files.createDirectories(shippedB);
        Files.createDirectories(overlayB);

        Files.writeString(shippedA.resolve("app-a.conf"),
            "APP_A_THEME=\"ok\"\n");
        // torn file: an unterminated quote the parser rejects
        Files.writeString(shippedB.resolve("app-b.conf"),
            "APP_B_THEME=\"unterminated\n");

        DotConfSpec specA = new DotConfSpec(
            "app-a", "test.reload.a.dir", "test.reload.a.overlay",
            "config-overlay",
            Map.of("app-a.conf", Set.of("APP_A_")), Set.of(),
            "$ t", "$ t");
        DotConfSpec specB = new DotConfSpec(
            "app-b", "test.reload.b.dir", "test.reload.b.overlay",
            "config-overlay",
            Map.of("app-b.conf", Set.of("APP_B_")), Set.of(),
            "$ t", "$ t");

        System.setProperty("test.reload.a.dir", shippedA.toString());
        System.setProperty("test.reload.a.overlay", overlayA.toString());
        System.setProperty("test.reload.b.dir", shippedB.toString());
        System.setProperty("test.reload.b.overlay", overlayB.toString());

        assertTrue(DotConfSpecRegistry.register(specA).getSuccess());
        assertTrue(DotConfSpecRegistry.register(specB).getSuccess());
        ModuleManager.setVariables(VariablesModule.of(new HashMap<>()));

        ProcessingResult<String> result = DotConfSpecReloader.reloadAll();

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("app-b"),
            "the failing spec must be named: " + result.getMessage());
        // spec A still published its value
        assertEquals("ok",
            ModuleManager.getVariables().get("APP_A_THEME"));
    }
}
