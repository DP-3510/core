package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
// core
// sdk
// own
import io.github.dp3510.core.config.CoreVarBootstrap;
import io.github.dp3510.core.config.DotConfSpec;
import io.github.dp3510.core.config.DotConfSpecRegistry;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.modules.VariablesConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class VariablesStatsCommandTest {

    private static final String TEST_CONFIG_DIR_PROP = "test.varstats.config.dir";
    private static final String TEST_OVERLAY_DIR_PROP = "test.varstats.config.overlay";

    @TempDir
    Path tempDir;

    private DotConfSpec registeredSpec;

    private final VariablesConfigurationsModule originalVariablesConfigurations =
        ModuleManager.getModule(VariablesConfigurationsModule.class);

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    private ProcessingResult<Boolean> lastResult;

    @BeforeEach
    public void resetBootstrapState() {
        // the bootstrap report and runtime.conf latches are JVM-wide
        // statics — a previous test class's process() must never leak
        // into these assertions
        CoreVarBootstrap.resetReport();
        io.github.dp3510.core.config.RuntimeConfFile.reset();
    }

    @AfterEach
    public void restoreRuntimeState() {
        restoreModule(VariablesConfigurationsModule.class, this.originalVariablesConfigurations);
        restoreModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);

        if (this.registeredSpec != null) {
            DotConfSpecRegistry.unregister(this.registeredSpec);
            this.registeredSpec = null;
        }

        System.clearProperty(TEST_CONFIG_DIR_PROP);
        System.clearProperty(TEST_OVERLAY_DIR_PROP);

        CoreVarBootstrap.resetReport();
        io.github.dp3510.core.config.RuntimeConfFile.reset();
    }

    // SUPPORT
    private <T> void restoreModule(
        Class<T> type,
        T module
    ) {
        // typed addModule is putIfAbsent and typed replaceModule is
        // update-only, so a faithful restore is remove-then-add
        ModuleManager.removeModule(type);

        if (module != null)
            ModuleManager.addModule(type, module);
    }

    private <T> void installModule(
        Class<T> type,
        T module
    ) {
        ModuleManager.removeModule(type);
        ModuleManager.addModule(type, module);
    }

    private String runWithCapturedOutput(
        Runnable commandRun
    ) {
        PrintStream realOut = System.out;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            commandRun.run();
        }
        finally {
            System.setOut(realOut);
        }

        return outputCapture.toString(StandardCharsets.UTF_8);
    }

    private void uninstallStatsModules() {
        ModuleManager.removeModule(VariablesConfigurationsModule.class);
    }

    // TESTS
    @Test
    public void testCommandContractDeclaresStatusDocs() {
        VariablesStatsCommand command = new VariablesStatsCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("Prints every effective VARIABLES_* configuration value plus the var-source and config-file observability report.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testProcessingPrintsEveryEffectiveVariablesKnob() {
        uninstallStatsModules();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new VariablesStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        // the section prints even with the module absent — the
        // absent-module-defaults pattern falls back to hardcoded values
        assertTrue(output.contains("Variables configuration"));
        assertTrue(output.contains("[INACTIVE]"));

        // all VARIABLES_* knobs owned by VariablesConfigurationsModule
        assertTrue(output.contains("VARIABLES_CONFIGURATIONS_MODULE"));
        assertTrue(output.contains("VARIABLES_CONFIGURATIONS_ARE_SET"));
        assertTrue(output.contains("VARIABLES_MAX_FILE_PARSERS"));
        assertTrue(output.contains("VARIABLES_MAX_DOTCONF_SPECS"));
        assertTrue(output.contains("VARIABLES_MAX_SCAN_DEPTH"));
        assertTrue(output.contains("VARIABLES_PRECEDENCE_ORDER"));
        assertTrue(output.contains("args,file,env"));

        // absent-module defaults reproduce the legacy constants
        assertTrue(output.contains("32"));
        assertTrue(output.contains("8"));
        assertTrue(output.contains("2"));
    }

    @Test
    public void testProcessingReportsActiveModuleAndConfiguredValues() {
        uninstallStatsModules();
        installModule(VariablesConfigurationsModule.class,
            new VariablesConfigurationsModule(64, 16, 4, "file,args,env"));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new VariablesStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        // the latched module reports ACTIVE and its configured values
        // win over the absent-module defaults
        assertTrue(output.contains("[ACTIVE]"));
        assertTrue(output.contains("64"));
        assertTrue(output.contains("16"));
        assertTrue(output.contains("4"));
        assertTrue(output.contains("file,args,env"));
    }

    // TESTS — var sources + config file layers sections
    @Test
    public void testVarSourcesInactiveWhenBootstrapNeverRan() {
        CoreVarBootstrap.resetReport();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new VariablesStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(lastResult.getSuccess());

        // no fabricated env-only story — the section reports the
        // absent bootstrap honestly
        assertTrue(output.contains("Var sources"));
        assertTrue(output.contains("VAR_BOOTSTRAP"));
        assertTrue(output.contains("[INACTIVE]"));
        assertTrue(output.contains("never resolved"));
    }

    @Test
    public void testVarSourcesShowsActiveSourcesAndEffectiveOrder() {
        // env+args sources with an explicit --config-order: the
        // report must show BOTH the directive sources and the order
        // that was actually applied
        ProcessingResult<LxVariablesInt> bootstrap = CoreVarBootstrap.process(
            new String[] {
                "--config-source=env,args",
                "--config-order=args,env",
                "--VAR_STATS_TEST_ARG=present" });

        assertTrue(bootstrap.getSuccess(), "bootstrap must resolve: " + bootstrap.getMessage());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new VariablesStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(lastResult.getSuccess());
        assertTrue(output.contains("Var sources"));
        assertTrue(output.contains("VAR_ACTIVE_SOURCES"));
        // directive-declared source order preserved
        assertTrue(output.contains("env,args"));
        assertTrue(output.contains("VAR_PRECEDENCE_ORDER"));
        // args first per the explicit --config-order
        assertTrue(output.contains("args,env"));
        // no file source -> no runtime.conf root
        assertTrue(output.contains("VAR_RUNTIME_CONF"));
        assertTrue(output.contains("(none"));
    }

    @Test
    public void testVarSourcesListsConfigFilePaths() throws Exception {
        Path configDir = tempDir.resolve("configs");
        Files.createDirectories(configDir);

        Path varsFile = configDir.resolve("app.conf");
        Files.writeString(varsFile, "VAR_STATS_TEST_FILE_KEY=file-value\n");

        ProcessingResult<LxVariablesInt> bootstrap = CoreVarBootstrap.process(
            new String[] {
                "--config-source=env,file",
                "--config-dir=" + configDir,
                "--config-file=app.conf" });

        assertTrue(bootstrap.getSuccess(), "bootstrap must resolve: " + bootstrap.getMessage());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new VariablesStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(lastResult.getSuccess());

        // the consulted paths are shown: --config-dir raw value, the
        // --config-file spec resolved to its absolute path marked
        // EXISTS, and the runtime.conf root under the config dir
        assertTrue(output.contains("VAR_CONFIG_DIR"));
        assertTrue(output.contains(configDir.toString()));
        assertTrue(output.contains("app.conf -> " + varsFile + " [EXISTS]"));
        assertTrue(output.contains(configDir.resolve("runtime.conf").toString()));

        // file VALUES never leak into stats output — paths only
        assertFalse(output.contains("file-value"));
    }

    @Test
    public void testVarSourcesListsConfigManifestPaths() throws Exception {
        Path configDir = tempDir.resolve("configs");
        Files.createDirectories(configDir);

        Path listed = configDir.resolve("app.conf");
        Files.writeString(listed, "VAR_STATS_TEST_MANIFEST_KEY=manifest-value\n");

        Path manifest = configDir.resolve("files.manifest");
        Files.writeString(manifest, "# shipped read set\napp.conf\n");

        ProcessingResult<LxVariablesInt> bootstrap = CoreVarBootstrap.process(
            new String[] {
                "--config-source=env,file",
                "--config-dir=" + configDir,
                "--config-manifest=files.manifest" });

        assertTrue(bootstrap.getSuccess(), "bootstrap must resolve: " + bootstrap.getMessage());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new VariablesStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(lastResult.getSuccess());

        // the manifest entry itself resolves to its absolute path
        // marked EXISTS, and the expanded file spec resolves too —
        // the full read path is visible in "Var sources"
        assertTrue(output.contains("VAR_CONFIG_MANIFESTS"));
        assertTrue(output.contains("files.manifest -> " + manifest + " [EXISTS]"));
        assertTrue(output.contains("VAR_MANIFEST_FILES"));
        assertTrue(output.contains("app.conf -> " + listed + " [EXISTS]"));

        // file VALUES never leak into stats output — paths only
        assertFalse(output.contains("manifest-value"));
    }

    @Test
    public void testConfigFileLayersListsSpecDirsAndFiles() throws Exception {
        Path appRoot = tempDir.resolve("app");
        Path shipped = appRoot.resolve("configs");
        Path overlay = appRoot.resolve("config-overlay");
        Files.createDirectories(shipped.resolve("core"));
        Files.createDirectories(overlay);

        Files.writeString(shipped.resolve("core.conf"), "VARSTATS_CORE_TEST=x\n");
        Files.writeString(shipped.resolve("core").resolve("nested.conf"), "VARSTATS_NESTED_TEST=x\n");
        Files.writeString(overlay.resolve("ui.conf"), "VARSTATS_UI_TEST=y\n");
        // "missing.conf" stays absent from BOTH layers -> manifest_missing

        System.setProperty(TEST_CONFIG_DIR_PROP, shipped.toString());
        // overlay dir left UNSET on purpose: the in-tree default
        // <parent of shipped>/config-overlay must resolve on its own

        // VARSTATS_-prefixed manifest — disjoint from every other
        // test spec's prefix namespace (registry uniqueness is global)
        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("core.conf", Set.of("VARSTATS_CORE_"));
        manifest.put("core/nested.conf", Set.of("VARSTATS_NESTED_"));
        manifest.put("ui.conf", Set.of("VARSTATS_UI_"));
        manifest.put("missing.conf", Set.of("VARSTATS_MISSING_"));

        DotConfSpec spec = new DotConfSpec(
            "varstats-test-app",
            TEST_CONFIG_DIR_PROP,
            TEST_OVERLAY_DIR_PROP,
            "config-overlay",
            manifest,
            Set.of(),
            "$ test-config-set",
            "$ test-reload-all-config");

        ProcessingResult<Boolean> registered = DotConfSpecRegistry.register(spec);
        assertTrue(registered.getSuccess(), "spec registration must succeed: " + registered.getMessage());
        this.registeredSpec = spec;

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new VariablesStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(lastResult.getSuccess());

        assertTrue(output.contains("Config file layers"));
        // s08: the summary section stays command-layer styled; each
        // spec's detail block is its OWN section titled
        // "<appName> config file layers" and styled by the spec's
        // layer id (appName — the declared kebab-case layer identity)
        assertTrue(output.contains("DOTCONF_SPECS"));
        assertTrue(output.contains("varstats-test-app config file layers"));
        assertTrue(output.contains(LayerOutput.applyStyle(
            "varstats-test-app", "varstats-test-app config file layers")),
            "the per-spec section title must carry the spec layer style: " + output);
        // row keys drop the "<app>." prefix — the section title
        // already carries the app name
        assertTrue(output.contains("shipped_dir"));
        assertTrue(output.contains(shipped.toString()));
        assertTrue(output.contains("overlay_dir"));
        assertTrue(output.contains(overlay.toString()));

        // scanned .conf files per layer — flat AND nested relative paths
        assertTrue(output.contains("core.conf"));
        assertTrue(output.contains("core/nested.conf"));
        assertTrue(output.contains("ui.conf"));

        // the manifest entry absent from both layers is surfaced
        assertTrue(output.contains("missing.conf"));
        assertTrue(output.contains("manifest_missing"));

        // values never leak
        assertFalse(output.contains("file-value"));
        assertFalse(output.contains("=x"));
    }

    @Test
    public void testConfigFileLayersHonestWhenNoSpecRegistered() {
        // the registry may still hold specs from other tests — only
        // assert the section renders; an empty registry shows INACTIVE
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new VariablesStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(lastResult.getSuccess());
        assertTrue(output.contains("Config file layers"));
        assertTrue(output.contains("DOTCONF_SPECS"));
    }

    // TESTS — layer-colored-output s08: section titles carry the
    // command's resolved layer id ("core" -> cyan under the default
    // style map); TERMINAL_OUTPUT_STYLING_ENABLED=false is the plain
    // fallback
    @Test
    public void testSectionTitlesCarryCoreLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new VariablesStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(lastResult.getSuccess());

        // all three section titles are styled through the layer
        // overload — core resolves to the cyan SGR prefix
        assertTrue(output.contains("\u001B[36mVariables configuration"), output);
        assertTrue(output.contains("\u001B[36mVar sources"), output);
        assertTrue(output.contains("\u001B[36mConfig file layers"), output);
    }

    @Test
    public void testSectionTitlesPlainWhenStylingDisabled() {
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new VariablesStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(lastResult.getSuccess());

        // plain fallback intact: the titles render without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== Variables configuration"), output);
        assertTrue(output.contains("=== Var sources"), output);
        assertTrue(output.contains("=== Config file layers"), output);
        assertFalse(output.contains("\u001B[36mVariables configuration"), output);
        assertFalse(output.contains("\u001B[36mVar sources"), output);
        assertFalse(output.contains("\u001B[36mConfig file layers"), output);
    }
}
