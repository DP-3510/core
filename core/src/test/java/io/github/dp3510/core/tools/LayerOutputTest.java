package io.github.dp3510.core.tools;
// java
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.LayerDescriptorRegistry;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.tools.AnsiText;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.infra_plane_integration_sdk.commands.FakeInfraSdkCommand;
import io.github.dp3510.zeta_app.commands.FakeZetaAppCommand;

// hermetic LayerOutput contract tests (plan/layer-colored-output
// sections/api-contract.md §1/§3/§4 + verification.md s03 list): generic
// identity resolution, style grammar, the FULL precedence chain,
// auto-palette determinism, unclaimed path, disabled passthrough,
// absent-module/absent-registry defaults and a concurrent-applyStyle
// smoke. The TerminalConfigurationsModule is installed/removed through
// the standard typed-module seam exactly like TerminalStatsCommandTest.
public class LayerOutputTest {

    private final TerminalConfigurationsModule originalModule =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        if (this.originalModule != null)
            ModuleManager.addModule(TerminalConfigurationsModule.class, this.originalModule);
        // the keyed "layer-output" registry is test-local state too —
        // never leak a latched descriptor registry into sibling classes
        if (ModuleManager.existAdditionalModules(LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY))
            ModuleManager.removeAdditionalModule(LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY);
    }

    // SUPPORT

    // minimal LxCommandInt fixture — its package is this test's package
    // (io.github.dp3510.core.tools), so resolveCommand must yield "core"
    private static class CorePackageCommand implements LxCommandInt {
        @Override
        public ProcessingResult<Boolean> processing(
            TerminalCommandInvocation invocation
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Done.", true);
        }
    }

    // declared-id fixture — same core package (package inference would
    // yield "core") but fetchCommandLayer() declares a different id;
    // resolveCommand must return the DECLARED id verbatim
    private static class DeclaredLayerCommand implements LxCommandInt {
        private final String declaredLayer;

        DeclaredLayerCommand(
            String declaredLayer
        ) {
            this.declaredLayer = declaredLayer;
        }

        @Override
        public String fetchCommandLayer() {
            return this.declaredLayer;
        }

        @Override
        public ProcessingResult<Boolean> processing(
            TerminalCommandInvocation invocation
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Done.", true);
        }
    }

    // 15-arg module fixture: (9 engine ints, maxConcurrent, widthWatch
    // pair, styling trio) — only the styling trio varies per test
    private static TerminalConfigurationsModule module(
        boolean stylingEnabled,
        String layerStyles,
        String unclaimedStyle
    ) {
        return new TerminalConfigurationsModule(
            100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
            false, 2000,
            stylingEnabled, layerStyles, unclaimedStyle);
    }

    private static void installModule(
        TerminalConfigurationsModule module
    ) {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class, module);
    }

    // the 12-style append-only auto-palette, mirrored from the contract so
    // the test pins the SPEC (not the implementation's private constant)
    private static final String[] EXPECTED_PALETTE = {
        "red", "green", "yellow", "blue", "magenta", "cyan", "white",
        "red+bold", "green+bold", "yellow+bold", "blue+bold", "magenta+bold"
    };

    private static String expectedPaletteSgr(
        String layerId
    ) {
        String style = EXPECTED_PALETTE[Math.floorMod(layerId.hashCode(), EXPECTED_PALETTE.length)];
        return LayerOutput.isValidStyleSyntax(style) ? styleToExpectedSgr(style) : "";
    }

    // minimal spec-side style->SGR mirror (whitelist order color then
    // bold,dim,italic,underline) — asserts the EMITTED bytes, not internals
    private static String styleToExpectedSgr(
        String style
    ) {
        String color = "";
        boolean bold = false, dim = false, italic = false, underline = false;

        for (String component : style.split("\\+")) {
            switch (component) {
                case "default" -> color = "";
                case "black" -> color = AnsiText.BLACK;
                case "red" -> color = AnsiText.RED;
                case "green" -> color = AnsiText.GREEN;
                case "yellow" -> color = AnsiText.YELLOW;
                case "blue" -> color = AnsiText.BLUE;
                case "magenta" -> color = AnsiText.MAGENTA;
                case "cyan" -> color = AnsiText.CYAN;
                case "white" -> color = AnsiText.WHITE;
                case "gray" -> color = AnsiText.GRAY;
                case "bold" -> bold = true;
                case "dim" -> dim = true;
                case "italic" -> italic = true;
                case "underline" -> underline = true;
                default -> { }
            }
        }

        StringBuilder sgr = new StringBuilder(color);
        if (bold) sgr.append(AnsiText.BOLD);
        if (dim) sgr.append(AnsiText.DIM);
        if (italic) sgr.append(AnsiText.ITALIC);
        if (underline) sgr.append(AnsiText.UNDERLINE);
        return sgr.toString();
    }

    // TESTS — identity: generic resolution table

    @Test
    public void testResolvePackageNameGenericTable() {
        // core namespace -> "core" (exact and sub-packages)
        assertEquals("core", LayerOutput.resolvePackageName("io.github.dp3510.core"));
        assertEquals("core", LayerOutput.resolvePackageName("io.github.dp3510.core.tools"));
        assertEquals("core", LayerOutput.resolvePackageName("io.github.dp3510.core.terminal.available_commands.main"));

        // generic first-segment rule: '_' -> '-', first segment only
        assertEquals("gpu", LayerOutput.resolvePackageName("io.github.dp3510.gpu.sdk.commands"));
        assertEquals("ui", LayerOutput.resolvePackageName("io.github.dp3510.ui.rebuild"));
        assertEquals("infra-plane-integration-sdk",
            LayerOutput.resolvePackageName("io.github.dp3510.infra_plane_integration_sdk.commands"));
        assertEquals("zeta-app", LayerOutput.resolvePackageName("io.github.dp3510.zeta_app.commands"));
        assertEquals("ui-component-lab", LayerOutput.resolvePackageName("io.github.dp3510.ui_component_lab"));

        // namespace-boundary honesty: a segment merely PREFIXED like "core"
        // is NOT the core layer — it is its own generic id
        assertEquals("corex", LayerOutput.resolvePackageName("io.github.dp3510.corex.tools"));

        // foreign namespace -> "app"; unresolvable -> "unknown"
        assertEquals("app", LayerOutput.resolvePackageName("com.example.consumer"));
        assertEquals("app", LayerOutput.resolvePackageName("io.github.other.thing"));
        assertEquals("app", LayerOutput.resolvePackageName("io.github.dp3510"));
        assertEquals("unknown", LayerOutput.resolvePackageName(null));
        assertEquals("unknown", LayerOutput.resolvePackageName(""));
        assertEquals("unknown", LayerOutput.resolvePackageName("   "));
    }

    @Test
    public void testResolveCommandUsesCommandClassPackage() {
        // a command class inside the core namespace resolves "core"
        assertEquals("core", LayerOutput.resolveCommand(new CorePackageCommand()));

        // test-fixture commands in other dp3510 packages resolve their
        // generic segment ids ('_' -> '-')
        assertEquals("zeta-app", LayerOutput.resolveCommand(new FakeZetaAppCommand()));
        assertEquals("infra-plane-integration-sdk",
            LayerOutput.resolveCommand(new FakeInfraSdkCommand()));

        // foreign object -> "app"; null -> "unknown"
        assertEquals("app", LayerOutput.resolveCommand(new Object()));
        assertEquals("unknown", LayerOutput.resolveCommand(null));
    }

    @Test
    public void testResolveCommandDeclaredIdWinsOverPackageInference() {
        // s05a: a non-blank LxCommandInt.fetchCommandLayer() is returned
        // VERBATIM — it beats package inference even though this
        // fixture's package (io.github.dp3510.core.tools) would infer
        // "core"
        assertEquals("my-layer",
            LayerOutput.resolveCommand(new DeclaredLayerCommand("my-layer")));
        assertEquals("gpu-sdk",
            LayerOutput.resolveCommand(new DeclaredLayerCommand("gpu-sdk")));

        // null/blank declarations (the interface default) fall back to
        // the generic package rule honestly
        assertEquals("core", LayerOutput.resolveCommand(new DeclaredLayerCommand(null)));
        assertEquals("core", LayerOutput.resolveCommand(new DeclaredLayerCommand("")));
        assertEquals("core", LayerOutput.resolveCommand(new DeclaredLayerCommand("   ")));

        // non-command objects never consult the declared branch
        assertEquals("app", LayerOutput.resolveCommand(new Object()));
    }

    @Test
    public void testResolveManifestPathLayer() {
        assertEquals("core", LayerOutput.resolveManifestPathLayer("core/terminal.conf"));
        assertEquals("gpu-sdk", LayerOutput.resolveManifestPathLayer("gpu-sdk/gpu-sdk.conf"));
        assertEquals("ui-sdk", LayerOutput.resolveManifestPathLayer("ui-sdk/ui-sdk.conf"));
        assertEquals("my-app", LayerOutput.resolveManifestPathLayer("my-app/my-app.conf"));

        // no usable leading segment -> null (caller treats as unclaimed)
        assertNull(LayerOutput.resolveManifestPathLayer(null));
        assertNull(LayerOutput.resolveManifestPathLayer(""));
        assertNull(LayerOutput.resolveManifestPathLayer("   "));
        assertNull(LayerOutput.resolveManifestPathLayer("runtime.conf"));
        assertNull(LayerOutput.resolveManifestPathLayer("/leading-slash.conf"));
    }

    // TESTS — style grammar

    @Test
    public void testIsValidStyleSyntaxGrammar() {
        // valid: single color, color+flags, flags-only, flag order free,
        // case-insensitive, "default" color
        assertTrue(LayerOutput.isValidStyleSyntax("red"));
        assertTrue(LayerOutput.isValidStyleSyntax("red+bold"));
        assertTrue(LayerOutput.isValidStyleSyntax("green+bold+dim"));
        assertTrue(LayerOutput.isValidStyleSyntax("bold+dim+italic+underline"));
        assertTrue(LayerOutput.isValidStyleSyntax("underline+bold"));
        assertTrue(LayerOutput.isValidStyleSyntax("RED+BOLD"));
        assertTrue(LayerOutput.isValidStyleSyntax("default"));
        assertTrue(LayerOutput.isValidStyleSyntax("gray"));
        assertTrue(LayerOutput.isValidStyleSyntax("cyan+italic"));

        // invalid: two colors, duplicate flag, empty component, unknown
        // token, injection-shaped token, empty/null
        assertFalse(LayerOutput.isValidStyleSyntax("red+blue"));
        assertFalse(LayerOutput.isValidStyleSyntax("bold+bold"));
        assertFalse(LayerOutput.isValidStyleSyntax("red++bold"));
        assertFalse(LayerOutput.isValidStyleSyntax("+red"));
        assertFalse(LayerOutput.isValidStyleSyntax("blink"));
        assertFalse(LayerOutput.isValidStyleSyntax("red;rm -rf"));
        assertFalse(LayerOutput.isValidStyleSyntax("\u001B[31m"));
        assertFalse(LayerOutput.isValidStyleSyntax(""));
        assertFalse(LayerOutput.isValidStyleSyntax(null));
        assertFalse(LayerOutput.isValidStyleSyntax("   "));
    }

    // TESTS — style resolution: FULL precedence chain

    @Test
    public void testStyleResolutionFullPrecedenceChain() {
        // module: CSV override on two ids, custom unclaimed style
        installModule(module(true, "my-layer=green+bold,core=red", "yellow"));

        // 3. CSV hit beats EVERYTHING — including the core built-in and
        //    the auto-palette an unconfigured id would get
        assertEquals(AnsiText.GREEN + AnsiText.BOLD, LayerOutput.fetchStyleSgr("my-layer"));
        assertEquals(AnsiText.RED, LayerOutput.fetchStyleSgr("core"));

        // 5. built-in core->cyan is unreachable while the CSV claims core;
        //    a CSV WITHOUT a core entry still yields cyan via step 5
        installModule(module(true, "other=blue", "yellow"));
        assertEquals(AnsiText.CYAN, LayerOutput.fetchStyleSgr("core"));

        // 6. app/unknown/null/blank -> unclaimed style (custom "yellow")
        assertEquals(AnsiText.YELLOW, LayerOutput.fetchStyleSgr("app"));
        assertEquals(AnsiText.YELLOW, LayerOutput.fetchStyleSgr("unknown"));
        assertEquals(AnsiText.YELLOW, LayerOutput.fetchStyleSgr(null));
        assertEquals(AnsiText.YELLOW, LayerOutput.fetchStyleSgr("   "));

        // 3 (re-check on fresh module): CSV "other=blue" wins for "other"
        assertEquals(AnsiText.BLUE, LayerOutput.fetchStyleSgr("other"));

        // 7. every other id -> deterministic auto-palette (spec-mirrored)
        assertEquals(expectedPaletteSgr("zeta-app"), LayerOutput.fetchStyleSgr("zeta-app"));
        assertEquals(expectedPaletteSgr("infra-plane-integration-sdk"),
            LayerOutput.fetchStyleSgr("infra-plane-integration-sdk"));
        assertEquals(expectedPaletteSgr("some-unconfigured-layer"),
            LayerOutput.fetchStyleSgr("some-unconfigured-layer"));
    }

    @Test
    public void testDescriptorStyleHintPrecedence() {
        // absent module -> DEFAULT_MODULE sentinel (defaults: enabled,
        // CSV "core=cyan", unclaimed "gray"); absent registry -> honest
        // fall-through to the auto-palette for an unconfigured id
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        assertNull(LayerOutput.fetchDescriptorStyleHint("hinted-layer"));
        assertEquals(expectedPaletteSgr("hinted-layer"),
            LayerOutput.fetchStyleSgr("hinted-layer"));

        // latch a registry: descriptor styleHint (step 4) beats the
        // auto-palette for an id no CSV entry claims
        LayerDescriptorRegistry registry = new LayerDescriptorRegistry();
        registry.register(new LayerDescriptorRegistry.Descriptor(
            "hinted-layer", "HINTED", "blue+bold"));
        registry.register(new LayerDescriptorRegistry.Descriptor(
            "named-only", "NAMED-ONLY", null));
        ModuleManager.addAdditionalModule(
            LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY, registry);

        assertEquals("blue+bold", LayerOutput.fetchDescriptorStyleHint("hinted-layer"));
        assertEquals(AnsiText.BLUE + AnsiText.BOLD,
            LayerOutput.fetchStyleSgr("hinted-layer"));

        // a displayName-only descriptor yields NO hint — the chain
        // falls through to the auto-palette honestly
        assertNull(LayerOutput.fetchDescriptorStyleHint("named-only"));
        assertEquals(expectedPaletteSgr("named-only"),
            LayerOutput.fetchStyleSgr("named-only"));

        // an unregistered id -> null hint -> fall-through
        assertNull(LayerOutput.fetchDescriptorStyleHint("never-registered"));

        // step 3: the operator CSV override still beats the descriptor
        // hint (highest precedence)
        installModule(module(true, "hinted-layer=green", "gray"));
        assertEquals(AnsiText.GREEN, LayerOutput.fetchStyleSgr("hinted-layer"));

        // absent registry again -> honest null; with the CSV module
        // still installed the id falls through to the CSV/palette path
        ModuleManager.removeAdditionalModule(LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY);
        assertNull(LayerOutput.fetchDescriptorStyleHint("hinted-layer"));
        assertEquals(AnsiText.GREEN, LayerOutput.fetchStyleSgr("hinted-layer"));
    }

    @Test
    public void testAutoPaletteDeterminismAndCollisionSafety() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);

        // absent module -> DEFAULT_MODULE sentinel (defaults: enabled,
        // "core=cyan", unclaimed "gray"); auto-palette ids still resolve
        // deterministically and identically across repeated calls
        String first = LayerOutput.fetchStyleSgr("repeat-me");
        for (int i = 0; i < 50; i++)
            assertEquals(first, LayerOutput.fetchStyleSgr("repeat-me"));
        assertEquals(expectedPaletteSgr("repeat-me"), first);

        // same id -> same style; distinct ids MAY collide (12 slots) but
        // every result must be one of the 12 palette SGRs — never raw text
        List<String> paletteSgrs = new ArrayList<>();
        for (String style : EXPECTED_PALETTE)
            paletteSgrs.add(styleToExpectedSgr(style));

        for (String id : new String[] {"a", "b", "c", "layer-1", "layer-2", "x-y-z"}) {
            String sgr = LayerOutput.fetchStyleSgr(id);
            assertTrue(paletteSgrs.contains(sgr),
                "auto-palette id [" + id + "] emitted non-palette SGR [" + sgr + "]");
        }
    }

    @Test
    public void testUnclaimedDefaultAndCoreDefault() {
        // absent module -> shared defaults: unclaimed "gray" = [90m]
        ModuleManager.removeModule(TerminalConfigurationsModule.class);

        assertTrue(LayerOutput.isStylingEnabled());
        assertEquals(AnsiText.CYAN, LayerOutput.fetchStyleSgr("core"));
        assertEquals(AnsiText.GRAY, LayerOutput.fetchStyleSgr("app"));
        assertEquals(AnsiText.GRAY, LayerOutput.fetchStyleSgr("unknown"));
        assertEquals(AnsiText.GRAY, LayerOutput.fetchStyleSgr(null));
        // an unconfigured non-special id is NOT unclaimed — it takes the
        // deterministic auto-palette (covered by the palette tests)
        assertEquals(expectedPaletteSgr("unconfigured-id"),
            LayerOutput.fetchStyleSgr("unconfigured-id"));
    }

    @Test
    public void testStylingDisabledPassthrough() {
        installModule(module(false, "my-layer=green+bold", "yellow"));

        assertFalse(LayerOutput.isStylingEnabled());
        assertEquals("", LayerOutput.fetchStyleSgr("my-layer"));
        assertEquals("", LayerOutput.fetchStyleSgr("core"));
        assertEquals("", LayerOutput.fetchStyleSgr(null));
        assertEquals("", LayerOutput.fetchStyleSgr("anything"));

        // applyStyle returns the text UNCHANGED — no SGR, no RESET
        assertEquals("plain", LayerOutput.applyStyle("my-layer", "plain"));
        assertEquals("plain", LayerOutput.applyStyle("core", "plain"));
        assertEquals("plain", LayerOutput.applyStyle(null, "plain"));
    }

    @Test
    public void testApplyStyleEmissionContract() {
        installModule(module(true, "styled=red+bold", "gray"));

        // SGR + text + single RESET
        assertEquals(AnsiText.RED + AnsiText.BOLD + "hello" + AnsiText.RESET,
            LayerOutput.applyStyle("styled", "hello"));

        // style "default" emits no code -> plain text (no stray RESET)
        installModule(module(true, "plain-id=default", "gray"));
        assertEquals("", LayerOutput.fetchStyleSgr("plain-id"));
        assertEquals("hello", LayerOutput.applyStyle("plain-id", "hello"));

        // null text -> empty styled payload; null layerId -> unclaimed
        installModule(module(true, "core=cyan", "gray"));
        assertEquals(AnsiText.CYAN + AnsiText.RESET, LayerOutput.applyStyle("core", null));
        assertEquals(AnsiText.GRAY + "x" + AnsiText.RESET, LayerOutput.applyStyle(null, "x"));

        // style->SGR canonical order: flags emit bold,dim,italic,underline
        // regardless of their order inside the style string
        installModule(module(true, "flags=underline+dim+bold", "gray"));
        assertEquals(AnsiText.BOLD + AnsiText.DIM + AnsiText.UNDERLINE + "f" + AnsiText.RESET,
            LayerOutput.applyStyle("flags", "f"));

        // injection-shaped config values can never reach output raw: an
        // invalid CSV style is skipped by the whitelist -> plain text
        installModule(module(true, "evil=red;\u001B[2J+bold", "gray"));
        String evil = LayerOutput.applyStyle("evil", "x");
        assertFalse(evil.contains("\u001B[2J"), "raw escape bytes leaked: " + escape(evil));
    }

    @Test
    public void testModuleIdentityCacheReparsesOnSwap() {
        // the single-slot cache keys on module IDENTITY: swapping in a new
        // module instance with different values must reparse on next print
        installModule(module(true, "swapped=red", "gray"));
        assertEquals(AnsiText.RED, LayerOutput.fetchStyleSgr("swapped"));

        installModule(module(true, "swapped=blue", "gray"));
        assertEquals(AnsiText.BLUE, LayerOutput.fetchStyleSgr("swapped"));

        // removing the module falls back to DEFAULT_MODULE — stable ==
        // identity, defaults apply, no reparse-per-print pathology
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        assertEquals(AnsiText.CYAN, LayerOutput.fetchStyleSgr("core"));
        assertEquals(expectedPaletteSgr("swapped"), LayerOutput.fetchStyleSgr("swapped"));
    }

    @Test
    public void testConcurrentApplyStyleSmoke() throws Exception {
        installModule(module(true, "hot=green+bold", "gray"));

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < 64; i++) {
                final int index = i;
                futures.add(pool.submit((Callable<String>) () ->
                    LayerOutput.applyStyle(
                        index % 3 == 0 ? "hot" : index % 3 == 1 ? "core" : "other-" + index,
                        "t" + index)));
            }

            for (Future<String> future : futures) {
                String result = future.get();
                assertNotNull(result);
                // every styled result is SGR-prefixed text + RESET, or the
                // plain text for unstyled paths — never interleaved garbage
                assertTrue(result.startsWith("\u001B[") || result.matches("t\\d+"),
                    "unexpected applyStyle output: " + escape(result));
            }
        }
        finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void testSourceContainsNoConsumerLayerNames() throws IOException {
        // api-contract hard rule: ZERO consumer names anywhere in
        // LayerOutput.java — source included (comments/javadoc too).
        // Reads the .java source relative to the module basedir, the same
        // working directory surefire uses for `mvn test`.
        Path source = Paths.get("src/main/java/io/github/dp3510/core/tools/LayerOutput.java");
        assertTrue(Files.isRegularFile(source), "LayerOutput.java source not found at " + source.toAbsolutePath());

        String content = Files.readString(source, StandardCharsets.UTF_8);
        for (String forbidden : new String[] {"gpu-sdk", "ui-sdk", "infra-plane", "ipi-sdk"}) {
            assertFalse(content.toLowerCase(java.util.Locale.ROOT).contains(forbidden),
                "LayerOutput.java contains consumer layer name [" + forbidden + "]");
        }
    }

    private static String escape(
        String text
    ) {
        return text.replace("\u001B", "<ESC>");
    }
}
