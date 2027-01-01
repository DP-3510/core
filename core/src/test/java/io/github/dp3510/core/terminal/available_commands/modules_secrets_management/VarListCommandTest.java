package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.config.DotConfSpec;
import io.github.dp3510.core.config.DotConfSpecRegistry;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.variables.LxVariableFileWriterInt;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.tools.AnsiText;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.SecretVarKeys;
import io.github.dp3510.core.tools.SecretVarProbe;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class VarListCommandTest {

    private static final String PLAIN_VARIABLE_NAME = "TEST_ENV_LIST_PLAIN";
    private static final String PLAIN_VARIABLE_VALUE = "var-list-plain-value";
    private static final String SENSITIVE_VARIABLE_NAME = "TEST_ENV_LIST_API_KEY";
    private static final String SENSITIVE_VARIABLE_VALUE = "var-list-secret-value";
    private static final String OVERRIDDEN_VARIABLE_NAME = "TEST_ENV_LIST_OVERRIDDEN";
    private static final String OVERRIDDEN_VARIABLE_VALUE = "var-list-overridden-value";

    private final LxVariablesInt originalVariables = ModuleManager.getVariables();
    private final TerminalConfigurationsModule originalTerminalModule =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setVariables(this.originalVariables);

        // the TerminalConfigurationsModule is JVM-global too — the
        // styling-toggle test installs a disabled instance; restore the
        // pre-test state (absent or the original module) afterwards
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        if (this.originalTerminalModule != null)
            ModuleManager.addModule(TerminalConfigurationsModule.class, this.originalTerminalModule);

        // the DotConfSpecRegistry is JVM-global — every spec this
        // test class registers must leave with it, and the routed
        // file-writer latch goes with the last spec (same cleanup
        // discipline as DotConfSpecRegistryTest)
        for (DotConfSpec spec : DotConfSpecRegistry.snapshot())
            DotConfSpecRegistry.unregister(spec);

        if (ModuleManager.existAdditionalModules(LxVariableFileWriterInt.MODULE_KEY))
            ModuleManager.removeAdditionalModule(LxVariableFileWriterInt.MODULE_KEY);
    }

    // SUPPORT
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

    private void installTestVariables() {
        Map<String, String> variablesValues = new HashMap<>();
        variablesValues.put(PLAIN_VARIABLE_NAME, PLAIN_VARIABLE_VALUE);
        variablesValues.put(SENSITIVE_VARIABLE_NAME, SENSITIVE_VARIABLE_VALUE);
        variablesValues.put(OVERRIDDEN_VARIABLE_NAME, OVERRIDDEN_VARIABLE_VALUE);

        LxVariablesInt variables = VariablesModule.of(variablesValues)
            .with(OVERRIDDEN_VARIABLE_NAME, OVERRIDDEN_VARIABLE_VALUE);
        ModuleManager.setVariables(variables);
    }

    // asserts the NAME cell of a row is wrapped as
    // <layer SGR>name<RESET> — the expected bytes come from the public
    // LayerOutput.fetchStyleSgr resolver (layerId null = unclaimed),
    // so the test pins the command's spec->manifest->layer->style
    // wiring rather than a hardcoded hue. A style resolving to ""
    // (e.g. "default") emits no bytes and the bare name is expected.
    private static void assertStyledNameCell(
        String output,
        String layerId,
        String name
    ) {
        String sgr = LayerOutput.fetchStyleSgr(layerId);
        if (sgr.isEmpty()) {
            assertTrue(output.contains(name),
                "unstyled NAME cell for [" + name + "] missing: " + output);
        }
        else {
            assertTrue(output.contains(sgr + name + AnsiText.RESET),
                "NAME cell for [" + name + "] must carry the resolved style of layer ["
                    + layerId + "]: " + output);
        }
    }

    // TESTS
    @Test
    public void testProcessingPrintsVariablesTable() {
        installTestVariables();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("Variables"),
            "styled table title must still render the Variables name: " + output);
        assertTrue(output.contains("| NAME"));
        assertTrue(output.contains("| VALUE"));
        assertTrue(output.contains("| LEN"));
        assertTrue(output.contains("| STATE"));

        // plain variable: raw name, raw value, real length, system state
        assertTrue(output.contains(PLAIN_VARIABLE_NAME));
        assertTrue(output.contains(PLAIN_VARIABLE_VALUE));
        assertTrue(output.contains(String.valueOf(PLAIN_VARIABLE_VALUE.length())));

        // sensitive variable: raw name kept, value redacted, length hidden
        assertTrue(output.contains(SENSITIVE_VARIABLE_NAME));
        assertFalse(output.contains(SENSITIVE_VARIABLE_VALUE));

        // overridden variable is marked as override
        assertTrue(output.contains("override"));
        assertTrue(output.contains("system"));
    }

    @Test
    public void testProcessingPrintsTableForEmptyVariables() {
        ModuleManager.setVariables(VariablesModule.of(new HashMap<String, String>()));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("Variables"),
            "styled table title must still render the Variables name: " + output);
        assertTrue(output.contains("| NAME"));
        assertTrue(output.contains("| VALUE"));
        assertTrue(output.contains("| LEN"));
        assertTrue(output.contains("| STATE"));
    }

    // secret-zero s4: declared secret keys are masked unconditionally —
    // a runtime override of a declared key stays in the snapshot but
    // must never render its value
    @Test
    public void testProcessingMasksDeclaredSecretKeyOverride() {
        Map<String, String> variablesValues = new HashMap<>();
        variablesValues.put("NETWORK_MODULE_KEY_STORE_PWD", "var-list-super-secret-pwd");
        ModuleManager.setVariables(VariablesModule.of(variablesValues));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("NETWORK_MODULE_KEY_STORE_PWD"));
        assertFalse(output.contains("var-list-super-secret-pwd"),
            "A declared secret var value must never be printed: " + output);
        assertTrue(output.contains("<redacted>"));
    }

    // secret-zero s4: declared secret keys absent from the snapshot but
    // present in the LIVE source render as masked "secret-var" rows —
    // VALUE=<hidden>, LEN=-, and the probed char[] is wiped
    @Test
    public void testProcessingListsLiveDeclaredSecretAsMaskedRow() {
        String liveKey = null;
        for (String declaredKey : SecretVarKeys.DECLARED_SECRET_VAR_KEYS) {
            if (SecretVarProbe.exists(declaredKey)) {
                liveKey = declaredKey;
                break;
            }
        }
        assumeTrue(liveKey != null, "No declared secret var key is set in this process variables.");

        // the snapshot deliberately lacks the key — only the live probe
        // can see it
        ModuleManager.setVariables(VariablesModule.of(new HashMap<String, String>()));

        // fetch the live value ONLY to prove it never reaches the output
        ProcessingResult<char[]> liveValue = SecretVarProbe.fetchCharArray(liveKey);
        String liveValueString = liveValue.getSuccess() && liveValue.getData() != null
            ? new String(liveValue.getData())
            : null;
        if (liveValue.getData() != null)
            java.util.Arrays.fill(liveValue.getData(), '\0');

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains(liveKey), "Live secret key must be listed: " + output);
        assertTrue(output.contains("secret-var"), "Live secret row must carry the secret-var state: " + output);
        assertTrue(output.contains("<hidden>"), "Live secret row must mask the value: " + output);
        if (liveValueString != null && !liveValueString.isEmpty())
            assertFalse(output.contains(liveValueString),
                "The live secret value must never be printed: " + output);
    }

    // secret-zero s4: declared secret keys absent from BOTH the snapshot
    // and the live source are simply not listed
    @Test
    public void testProcessingOmitsDeclaredSecretsAbsentEverywhere() {
        ModuleManager.setVariables(VariablesModule.of(new HashMap<String, String>()));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        for (String declaredKey : SecretVarKeys.DECLARED_SECRET_VAR_KEYS) {
            if (!SecretVarProbe.exists(declaredKey))
                assertFalse(output.contains(declaredKey),
                    "An unset declared secret key must not be listed: " + output);
        }
    }

    // var-layer visibility: a key supplied through withFileLayer (the
    // app-owned .conf/application.properties overlay set) renders the
    // "file" STATE — distinct from "override" (runtime edit) and
    // "system" (real var); a runtime edit flips it back to "override"
    @Test
    public void testProcessingMarksFileLayerVariables() {
        Map<String, String> variablesValues = new HashMap<>();
        variablesValues.put(PLAIN_VARIABLE_NAME, PLAIN_VARIABLE_VALUE);

        Map<String, String> fileLayerValues = new HashMap<>();
        fileLayerValues.put("TEST_ENV_LIST_DOTCONF", "conf-file-value");
        fileLayerValues.put("TEST_ENV_LIST_EDITED_DOTCONF", "edited-file-value");

        LxVariablesInt variables = VariablesModule.of(variablesValues)
            .withFileLayer(fileLayerValues)
            .with("TEST_ENV_LIST_EDITED_DOTCONF", "runtime-edited-value");
        ModuleManager.setVariables(variables);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("TEST_ENV_LIST_DOTCONF"));
        assertTrue(output.contains("conf-file-value"));
        assertTrue(output.contains("file"), "file-layer state must be rendered: " + output);
        // the var-set file-layer key reports "override", not "file"
        assertTrue(output.contains("runtime-edited-value"));
        assertTrue(output.contains("override"));
    }

    // the legend line under the table explains the manifest-layer
    // styling scheme — it prints unconditionally (an absent registry
    // simply means every row falls back to the unclaimed style)
    @Test
    public void testProcessingPrintsLayerStyleLegend() {
        installTestVariables();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("Legend:"), "legend line missing: " + output);
        assertTrue(output.contains("manifest layer"),
            "legend must explain the manifest-layer styling: " + output);
        assertTrue(output.contains("unclaimed"),
            "legend must name the unclaimed style: " + output);
        assertTrue(output.contains("TERMINAL_OUTPUT_STYLING_ENABLED"),
            "legend must document the styling kill-switch: " + output);
    }

    // row styling is manifest provenance: each key's layer id is the
    // first '/'-segment of the manifest file claiming it, and EVERY
    // cell of the row renders through LayerOutput.applyStyle for that
    // id — core//gpu-sdk//ui-sdk//<app> manifest files each resolve
    // their own layer; unclaimed process variables get the unclaimed
    // style (layerId null), never a name-prefix guess
    @Test
    public void testProcessingStylesRowsByManifestLayer() {
        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("core/core.conf", Set.of("TEST_VARLIST_CORE_"));
        manifest.put("gpu-sdk/gpu-sdk.conf", Set.of("TEST_VARLIST_GPU_"));
        manifest.put("ui-sdk/ui-sdk.conf", Set.of("TEST_VARLIST_UI_"));
        manifest.put("varlist-app/varlist-app.conf", Set.of("TEST_VARLIST_APP_"));

        DotConfSpec spec = new DotConfSpec(
            "varlist-app",
            "test.varlist.config.dir",
            "test.varlist.config.overlay",
            "config-overlay",
            manifest,
            Set.of(),
            "$ test-config-set",
            "$ test-config-reload");
        assertTrue(DotConfSpecRegistry.register(spec).getSuccess());

        Map<String, String> variablesValues = new HashMap<>();
        variablesValues.put("TEST_VARLIST_CORE_FLAG", "core-on");
        variablesValues.put("TEST_VARLIST_GPU_FLAG", "gpu-on");
        variablesValues.put("TEST_VARLIST_UI_FLAG", "ui-on");
        variablesValues.put("TEST_VARLIST_APP_FLAG", "app-on");
        variablesValues.put(PLAIN_VARIABLE_NAME, PLAIN_VARIABLE_VALUE);
        ModuleManager.setVariables(VariablesModule.of(variablesValues));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // each manifest layer's NAME cell is wrapped in that layer's
        // resolved SGR — the expected bytes come from the same public
        // LayerOutput resolver the command uses, so the assertion pins
        // the WIRING (spec -> manifest file -> first segment -> style),
        // not a hardcoded hue
        assertStyledNameCell(output, "core", "TEST_VARLIST_CORE_FLAG");
        assertStyledNameCell(output, "gpu-sdk", "TEST_VARLIST_GPU_FLAG");
        assertStyledNameCell(output, "ui-sdk", "TEST_VARLIST_UI_FLAG");
        assertStyledNameCell(output, "varlist-app", "TEST_VARLIST_APP_FLAG");
        assertStyledNameCell(output, null, PLAIN_VARIABLE_NAME);

        // sanity: the resolved styles are distinct buckets under the
        // shipped defaults — core pins cyan, unclaimed pins gray, and
        // the manifest layers resolve through the auto-palette/CSV
        assertEquals(AnsiText.CYAN, LayerOutput.fetchStyleSgr("core"));
        assertEquals(AnsiText.GRAY, LayerOutput.fetchStyleSgr(null));
    }

    // MASKED-SECRET POLICY (pinned): a declared secret key claimed by a
    // manifest still renders its row in the owning layer's style, but
    // the VALUE cell stays masked — styling exposes origin only, never
    // the secret
    @Test
    public void testProcessingStylesMaskedSecretRowButKeepsValueMasked() {
        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("varlist-app/varlist-app.conf", Set.of("NETWORK_MODULE_"));

        DotConfSpec spec = new DotConfSpec(
            "varlist-app",
            "test.varlist.config.dir",
            "test.varlist.config.overlay",
            "config-overlay",
            manifest,
            Set.of(),
            "$ test-config-set",
            "$ test-config-reload");
        assertTrue(DotConfSpecRegistry.register(spec).getSuccess());

        Map<String, String> variablesValues = new HashMap<>();
        variablesValues.put("NETWORK_MODULE_KEY_STORE_PWD", "var-list-super-secret-pwd");
        ModuleManager.setVariables(VariablesModule.of(variablesValues));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the NAME cell carries the manifest layer's style ...
        assertStyledNameCell(output, "varlist-app", "NETWORK_MODULE_KEY_STORE_PWD");
        // ... the VALUE stays masked and the secret never prints ...
        assertTrue(output.contains("<redacted>"), "masked value missing: " + output);
        assertFalse(output.contains("var-list-super-secret-pwd"),
            "A declared secret var value must never be printed: " + output);
    }

    // with NO registered DotConfSpec every row is unclaimed — the
    // cells still render, wrapped in the unclaimed style, and the
    // legend still prints (honest empty classification)
    @Test
    public void testProcessingWithoutSpecsStylesEverythingUnclaimed() {
        installTestVariables();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertStyledNameCell(output, null, PLAIN_VARIABLE_NAME);
        assertStyledNameCell(output, null, OVERRIDDEN_VARIABLE_NAME);
        assertTrue(output.contains("Legend:"));
    }

    // TERMINAL_OUTPUT_STYLING_ENABLED=false -> LayerOutput.applyStyle
    // passthrough -> NO layer styling anywhere: no SGR bytes at all in
    // the table or legend (the documented $ var green-retirement delta)
    @Test
    public void testProcessingWithStylingDisabledPrintsNoAnsi() {
        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("core/core.conf", Set.of("TEST_VARLIST_CORE_"));

        DotConfSpec spec = new DotConfSpec(
            "varlist-app",
            "test.varlist.config.dir",
            "test.varlist.config.overlay",
            "config-overlay",
            manifest,
            Set.of(),
            "$ test-config-set",
            "$ test-config-reload");
        assertTrue(DotConfSpecRegistry.register(spec).getSuccess());

        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));

        Map<String, String> variablesValues = new HashMap<>();
        variablesValues.put("TEST_VARLIST_CORE_FLAG", "core-on");
        variablesValues.put(PLAIN_VARIABLE_NAME, PLAIN_VARIABLE_VALUE);
        ModuleManager.setVariables(VariablesModule.of(variablesValues));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertFalse(output.contains("\u001B["),
            "styling disabled -> no ANSI escapes may be emitted: " + output);
        assertTrue(output.contains("TEST_VARLIST_CORE_FLAG"));
        assertTrue(output.contains(PLAIN_VARIABLE_NAME));
        assertTrue(output.contains("Legend:"));
    }

    @Test
    public void testCommandContractDeclaresNonInteractiveDocs() {
        VarListCommand command = new VarListCommand();

        assertFalse(command.fetchInteractiveInput());

        TerminalCommandDocs docs = command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Variables & configuration", docs.fetchGroup());
        assertEquals("lists variables visible to core.", docs.fetchShortDescription());
        assertTrue(docs.fetchArgs().isEmpty());
    }
}
