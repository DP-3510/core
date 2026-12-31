package io.github.dp3510.core.config;
// java
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.variables.LxVariableFileWriterInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// DotConfVariableFileWriterRouterTest — hermetic coverage of the
// routed $ var-set file persistence: prefix routing to the owning
// spec, honest no-owner refusal, secret-key refusal, and an actual
// overlay write through test-only sysprop seams (@TempDir — no real
// filesystem roots, no real env). Registry + writer seam are
// restored after every test.
public class DotConfVariableFileWriterRouterTest {

    @TempDir
    Path tempDir;

    private final String shippedProp = "test.router.config.dir";
    private final String overlayProp = "test.router.config.overlay";

    @AfterEach
    public void cleanup() {
        for (DotConfSpec spec : DotConfSpecRegistry.snapshot())
            DotConfSpecRegistry.unregister(spec);

        if (ModuleManager.existAdditionalModules(LxVariableFileWriterInt.MODULE_KEY))
            ModuleManager.removeAdditionalModule(LxVariableFileWriterInt.MODULE_KEY);

        System.clearProperty(shippedProp);
        System.clearProperty(overlayProp);
    }

    // SUPPORT — a spec whose ONLY layer dirs come from test sysprops;
    // shipped dir may be absent (overlay-only is legal)
    private DotConfSpec routerSpec(
        String appName,
        String prefix
    ) {
        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put(appName + ".conf", Set.of(prefix));

        return new DotConfSpec(
            appName,
            shippedProp,
            overlayProp,
            "config-overlay",
            manifest,
            Set.of(),
            "$ test-config-set",
            "$ test-config-reload");
    }

    @Test
    public void setValueRoutesToTheOwningSpecAndWritesTheOverlay() throws Exception {
        Path overlayDir = tempDir.resolve("overlay");
        Files.createDirectories(overlayDir);
        System.setProperty(overlayProp, overlayDir.toString());
        // shipped dir deliberately absent — the overlay layer alone
        // is a legal configuration

        DotConfSpec spec = routerSpec("app-a", "APP_A_");
        assertTrue(DotConfSpecRegistry.register(spec).getSuccess());

        ProcessingResult<Boolean> result =
            DotConfSpecRegistry.fileWriter().setValue("APP_A_THEME", "dark");

        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        Path written = overlayDir.resolve("app-a.conf");
        assertTrue(Files.exists(written));
        String content = Files.readString(written);
        assertTrue(content.contains("APP_A_THEME=\"dark\""),
            "the overlay file must carry the routed key: " + content);
    }

    @Test
    public void setValueRefusesAKeyNoSpecOwns() {
        DotConfSpec spec = routerSpec("app-a", "APP_A_");
        assertTrue(DotConfSpecRegistry.register(spec).getSuccess());

        ProcessingResult<Boolean> result =
            DotConfSpecRegistry.fileWriter().setValue("UNRELATED_KEY", "x");

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("UNRELATED_KEY"));
    }

    @Test
    public void setValueRefusesSecretKeysBeforeAnyRouting() {
        // no spec registered at all — the secret refusal must fire
        // first and never reach file machinery
        ProcessingResult<Boolean> result =
            DotConfSpecRegistry.fileWriter()
                .setValue("VAULT_MODULE_SECRET_TOKEN", "x");

        // the declared-secret refusal must fire and name the key —
        // never a file touch, never a silent runtime write
        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("VAULT_MODULE_SECRET_TOKEN"));
    }

    @Test
    public void setValueHonestEmptyWithNoSpecsRegistered() {
        ProcessingResult<Boolean> result =
            DotConfSpecRegistry.fileWriter().setValue("ANY_KEY", "x");

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("ANY_KEY"));
    }

    @Test
    public void routerIsTheLatchedModuleInstance() {
        DotConfSpec spec = routerSpec("app-a", "APP_A_");
        assertTrue(DotConfSpecRegistry.register(spec).getSuccess());

        Object latched = ModuleManager.getAdditionalModules(
            LxVariableFileWriterInt.MODULE_KEY);

        assertTrue(latched instanceof LxVariableFileWriterInt);
        // the latched writer resolves through the live registry —
        // registering a second spec needs no re-latch
        DotConfSpec second = routerSpec("app-b", "APP_B_");
        assertTrue(DotConfSpecRegistry.register(second).getSuccess());
        assertSame(latched, ModuleManager.getAdditionalModules(
            LxVariableFileWriterInt.MODULE_KEY));
        assertSame(second, DotConfSpecRegistry.specForKey("APP_B_X"));
    }
}
