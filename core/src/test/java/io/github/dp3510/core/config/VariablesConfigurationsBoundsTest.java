package io.github.dp3510.core.config;
// java
import java.io.IOException;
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
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.interfaces.variables.LxVarFileParserInt;
import io.github.dp3510.core.modules.VariablesConfigurationsModule;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// VariablesConfigurationsBoundsTest — hermetic proof that the three
// VARIABLES_* knobs on VariablesConfigurationsModule drive the
// config machinery's residency bounds: VarFileParserRegistry's
// format cap, DotConfSpecRegistry's spec cap and DotConfOverlay's
// scan-depth bound. Each consumer resolves the latched module
// lazily at use time; an absent module reproduces the legacy
// constants (covered by the sibling builder/registry tests).
class VariablesConfigurationsBoundsTest {

    @TempDir
    Path tempDir;

    private VariablesConfigurationsModule originalModule;

    @AfterEach
    public void restoreRuntimeState() {
        restoreModule();
        for (DotConfSpec spec : DotConfSpecRegistry.snapshot())
            DotConfSpecRegistry.unregister(spec);
    }

    // SUPPORT
    private void restoreModule() {
        ModuleManager.removeModule(VariablesConfigurationsModule.class);
        if (this.originalModule != null)
            ModuleManager.addModule(VariablesConfigurationsModule.class,
                this.originalModule);
    }

    private void installModule(
        int maxFileParsers,
        int maxDotConfSpecs,
        int maxScanDepth
    ) {
        if (this.originalModule == null)
            this.originalModule = ModuleManager.getModule(
                VariablesConfigurationsModule.class);

        ModuleManager.removeModule(VariablesConfigurationsModule.class);
        ModuleManager.addModule(VariablesConfigurationsModule.class,
            new VariablesConfigurationsModule(
                maxFileParsers, maxDotConfSpecs, maxScanDepth));
    }

    private static DotConfSpec registrySpec(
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
            Set.of(),
            "$ t",
            "$ t");
    }

    private static LxVarFileParserInt stubParser(
        String formatId
    ) {
        return new LxVarFileParserInt() {
            @Override public String formatId() { return formatId; }
            @Override public ProcessingResult<Map<String, String>> parseFile(Path file) {
                return ProcessingResult.success("x", Map.of());
            }
        };
    }

    // TESTS — VARIABLES_MAX_FILE_PARSERS drives the parser cap
    @Test
    void fileParserBoundFollowsTheKnob() {
        int currentSize = VarFileParserRegistry.size();
        // bound == current residency: the NEXT registration must fail
        installModule(currentSize, 8, 2);

        ProcessingResult<Boolean> rejected = VarFileParserRegistry.register(
            stubParser("bound-test-format"));

        assertFalse(rejected.getSuccess(),
            "VARIABLES_MAX_FILE_PARSERS must cap registrations at the knob value");
        assertNull(VarFileParserRegistry.find("bound-test-format"));
    }

    @Test
    void fileParserBoundAboveCurrentSizeStillRegisters() {
        installModule(VarFileParserRegistry.MAX_VAR_FILE_PARSERS + 1, 8, 2);

        ProcessingResult<Boolean> accepted = VarFileParserRegistry.register(
            stubParser("bound-test-format-ok"), ".boundok");

        assertTrue(accepted.getSuccess(), accepted.getMessage());
        assertNotNull(VarFileParserRegistry.find("bound-test-format-ok"));
    }

    // TESTS — VARIABLES_MAX_DOTCONF_SPECS drives the spec cap
    @Test
    void dotConfSpecBoundFollowsTheKnob() {
        int currentSize = DotConfSpecRegistry.size();
        // the consumer clamps the knob to >= 1 — with an empty
        // registry, knob=1 still leaves one free slot, so fill it
        // first; the NEXT registration must then hit the bound
        installModule(32, Math.max(1, currentSize), 2);
        if (currentSize == 0)
            DotConfSpecRegistry.register(registrySpec("bound-filler", "FILLER_"));

        ProcessingResult<Boolean> rejected = DotConfSpecRegistry.register(
            registrySpec("bound-app", "BOUND_APP_"));

        assertFalse(rejected.getSuccess(),
            "VARIABLES_MAX_DOTCONF_SPECS must cap registrations at the knob value");
        assertNull(DotConfSpecRegistry.find("bound-app"));
    }

    // TESTS — VARIABLES_MAX_SCAN_DEPTH drives the overlay scan bound
    @Test
    void scanDepthBoundFollowsTheKnob() throws IOException {
        Path shipped = tempDir.resolve("shipped");
        Path overlay = tempDir.resolve("overlay");
        Files.createDirectories(shipped.resolve("l1/l2"));
        Files.createDirectories(overlay);

        // l1/x.conf sits at depth 1, l1/l2/x.conf at depth 2 — the
        // legacy bound (2) scans both; a knob of 1 must stop at l1
        Files.writeString(shipped.resolve("l1/x.conf"), "K_SHALLOW=yes\n");
        Files.writeString(shipped.resolve("l1/l2/x.conf"), "K_DEEP=yes\n");

        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("l1/x.conf", Set.of("K_"));
        manifest.put("l1/l2/x.conf", Set.of("K_"));

        DotConfSpec spec = new DotConfSpec(
            "depth-knob", "unused.shipped", "unused.overlay",
            "config-overlay", manifest, Set.of(), "$ t", "$ t");

        LxVariablesInt base = VariablesModule.of(Map.of());

        // control: absent module -> legacy bound 2 -> both files scan
        ProcessingResult<LxVariablesInt> legacy =
            DotConfOverlay.resolveOverlay(base, shipped, overlay, spec);
        assertTrue(legacy.getSuccess(), legacy.getMessage());
        assertEquals("yes", legacy.getData().get("K_SHALLOW"));
        assertEquals("yes", legacy.getData().get("K_DEEP"));

        installModule(32, 8, 1);

        ProcessingResult<LxVariablesInt> narrowed =
            DotConfOverlay.resolveOverlay(base, shipped, overlay, spec);
        assertTrue(narrowed.getSuccess(), narrowed.getMessage());
        assertEquals("yes", narrowed.getData().get("K_SHALLOW"),
            "depth-1 files still scan under the narrowed bound");
        assertNull(narrowed.getData().get("K_DEEP"),
            "depth-2 files are out of contract under VARIABLES_MAX_SCAN_DEPTH=1");
    }
}
