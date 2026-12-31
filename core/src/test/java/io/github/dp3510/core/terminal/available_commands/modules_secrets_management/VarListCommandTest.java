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
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.tools.AnsiText;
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

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setVariables(this.originalVariables);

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

        assertTrue(output.contains("=== Variables"));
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

        assertTrue(output.contains("=== Variables"));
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

    // the legend line under the table explains the green-row
    // application-variable classification — it prints unconditionally
    // (an absent registry simply means no row is green)
    @Test
    public void testProcessingPrintsApplicationVariableLegend() {
        installTestVariables();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("Legend:"), "legend line missing: " + output);
        assertTrue(output.contains("green"), "legend must name the green marker: " + output);
        assertTrue(output.contains("application-layer variables"),
            "legend must explain the application-layer classification: " + output);
    }

    // application-variable classification is manifest ownership: a key
    // claimed through a manifest file under the spec's own appName dir
    // renders its whole row GREEN; a key claimed through a core-layer
    // file of the SAME spec and an unclaimed process variable stay
    // uncolored
    @Test
    public void testProcessingColorsOnlyApplicationLayerVariablesGreen() {
        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("varlist-app/varlist-app.conf", Set.of("TEST_VARLIST_APP_"));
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

        Map<String, String> variablesValues = new HashMap<>();
        variablesValues.put("TEST_VARLIST_APP_FLAG", "app-on");
        variablesValues.put("TEST_VARLIST_CORE_FLAG", "core-on");
        variablesValues.put(PLAIN_VARIABLE_NAME, PLAIN_VARIABLE_VALUE);
        ModuleManager.setVariables(VariablesModule.of(variablesValues));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the app-layer key's NAME cell is wrapped in the ANSI green
        // sequence; the core-layer and unclaimed keys are not
        assertTrue(output.contains(AnsiText.GREEN + "TEST_VARLIST_APP_FLAG" + AnsiText.RESET),
            "application variable row must render green: " + output);
        assertFalse(output.contains(AnsiText.GREEN + "TEST_VARLIST_CORE_FLAG"),
            "a core-layer manifest key must NOT render green: " + output);
        assertFalse(output.contains(AnsiText.GREEN + PLAIN_VARIABLE_NAME),
            "an unclaimed process variable must NOT render green: " + output);
    }

    // with NO registered DotConfSpec nothing is an application
    // variable — the table stays uncolored but the legend still
    // prints (honest empty classification)
    @Test
    public void testProcessingWithoutSpecsColorsNothing() {
        installTestVariables();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the legend itself embeds the green marker, so assert on the
        // wrapped variable names — no row may carry it
        assertFalse(output.contains(AnsiText.GREEN + PLAIN_VARIABLE_NAME),
            "no spec registered -> no green rows: " + output);
        assertFalse(output.contains(AnsiText.GREEN + OVERRIDDEN_VARIABLE_NAME),
            "no spec registered -> no green rows: " + output);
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
