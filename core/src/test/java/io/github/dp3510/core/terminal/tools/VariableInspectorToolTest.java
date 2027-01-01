package io.github.dp3510.core.terminal.tools;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.SecretVarKeys;
import io.github.dp3510.core.tools.SecretVarProbe;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class VariableInspectorToolTest {

    private static final String PLAIN_VARIABLE_NAME = "TEST_INSPECT_PLAIN_VAR";
    private static final String PLAIN_VARIABLE_VALUE = "plain-inspect-value";
    private static final String SENSITIVE_VARIABLE_NAME = "TEST_INSPECT_SECRET_TOKEN";
    private static final String SENSITIVE_VARIABLE_VALUE = "super-secret-inspect-value";

    private final LxVariablesInt originalVariables = ModuleManager.getVariables();

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setVariables(this.originalVariables);
        // typed addModule is putIfAbsent and typed replaceModule is
        // update-only, so a faithful restore is remove-then-add
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        if (this.originalTerminalConfigurations != null)
            ModuleManager.addModule(TerminalConfigurationsModule.class,
                this.originalTerminalConfigurations);
    }

    // SUPPORT
    private String runWithCapturedOutput(
        Runnable toolRun
    ) {
        PrintStream realOut = System.out;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            toolRun.run();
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
        ModuleManager.setVariables(VariablesModule.of(variablesValues));
    }

    // pins TERMINAL_OUTPUT_STYLING_ENABLED=false so content assertions
    // on the plain "=== Variable ===" header stay deterministic —
    // layer styling itself is covered by the dedicated s08 tests
    private void installPlainOutputStyling() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));
    }

    // TESTS
    @Test
    public void testPrintVariableDetailRejectsNullName() {
        ProcessingResult<Boolean> result = VariableInspectorTool.printVariableDetail(null);

        assertFalse(result.getSuccess());
    }

    @Test
    public void testPrintVariableDetailRejectsEmptyName() {
        ProcessingResult<Boolean> result = VariableInspectorTool.printVariableDetail("");

        assertFalse(result.getSuccess());
    }

    @Test
    public void testPrintVariableDetailShowsAllFieldsForPlainVariable() {
        installPlainOutputStyling();
        installTestVariables();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                ProcessingResult<Boolean> result = VariableInspectorTool.printVariableDetail(PLAIN_VARIABLE_NAME);
                assertTrue(result.getSuccess());
            }
        });

        assertTrue(output.contains("=== Variable"));
        assertTrue(output.contains("NAME"));
        assertTrue(output.contains(PLAIN_VARIABLE_NAME));
        assertTrue(output.contains("STATE"));
        assertTrue(output.contains("system"));
        assertTrue(output.contains("SET"));
        assertTrue(output.contains("yes"));
        assertTrue(output.contains("LENGTH"));
        assertTrue(output.contains(String.valueOf(PLAIN_VARIABLE_VALUE.length())));
        assertTrue(output.contains("SENSITIVE"));
        assertTrue(output.contains("no"));
        assertTrue(output.contains("VALUE"));
        assertTrue(output.contains(PLAIN_VARIABLE_VALUE));
    }

    @Test
    public void testPrintVariableDetailMarksOverriddenVariable() {
        installTestVariables();
        ModuleManager.setVariable(PLAIN_VARIABLE_NAME, "overridden-inspect-value");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                VariableInspectorTool.printVariableDetail(PLAIN_VARIABLE_NAME);
            }
        });

        assertTrue(output.contains("override"));
        assertTrue(output.contains("overridden-inspect-value"));
    }

    @Test
    public void testPrintVariableDetailRedactsSensitiveVariable() {
        installTestVariables();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                VariableInspectorTool.printVariableDetail(SENSITIVE_VARIABLE_NAME);
            }
        });

        assertTrue(output.contains(SENSITIVE_VARIABLE_NAME));
        assertTrue(output.contains("SENSITIVE"));
        assertTrue(output.contains("yes"));
        assertTrue(output.contains("<redacted>"));
        assertFalse(output.contains(SENSITIVE_VARIABLE_VALUE));
    }

    @Test
    public void testPrintVariableDetailReportsMissingVariable() {
        installTestVariables();

        final boolean[] successHolder = new boolean[1];
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                ProcessingResult<Boolean> result = VariableInspectorTool.printVariableDetail("NO_SUCH_INSPECT_VAR_XYZ");
                successHolder[0] = result.getSuccess();
            }
        });

        assertTrue(successHolder[0]);
        assertTrue(output.contains("MISSING"));
    }

    // var-layer visibility: a key supplied through withFileLayer
    // reports STATE "file"; a subsequent runtime edit reports
    // "override" instead
    @Test
    public void testPrintVariableDetailMarksFileLayerVariable() {
        Map<String, String> fileLayerValues = new HashMap<>();
        fileLayerValues.put("TEST_INSPECT_FILE_VAR", "inspect-file-value");
        ModuleManager.setVariables(VariablesModule.of(new HashMap<String, String>())
            .withFileLayer(fileLayerValues));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                VariableInspectorTool.printVariableDetail("TEST_INSPECT_FILE_VAR");
            }
        });

        assertTrue(output.contains("file"), "file-layer state must be rendered: " + output);
        assertTrue(output.contains("inspect-file-value"));

        ModuleManager.setVariable("TEST_INSPECT_FILE_VAR", "inspect-edited-value");

        String editedOutput = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                VariableInspectorTool.printVariableDetail("TEST_INSPECT_FILE_VAR");
            }
        });

        assertTrue(editedOutput.contains("override"), "edited file-layer key must report override: " + editedOutput);
        assertTrue(editedOutput.contains("inspect-edited-value"));
    }

    // secret-zero s4: a declared secret key present in the snapshot
    // (e.g. injected via of()) is masked unconditionally — VALUE is
    // <redacted> and the raw value never reaches the output
    @Test
    public void testPrintVariableDetailMasksDeclaredSecretKey() {
        Map<String, String> variablesValues = new HashMap<>();
        variablesValues.put("NETWORK_MODULE_TRUST_STORE_PWD", "inspect-secret-trust-pwd");
        ModuleManager.setVariables(VariablesModule.of(variablesValues));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                VariableInspectorTool.printVariableDetail("NETWORK_MODULE_TRUST_STORE_PWD");
            }
        });

        assertTrue(output.contains("NETWORK_MODULE_TRUST_STORE_PWD"));
        assertTrue(output.contains("SENSITIVE"));
        assertTrue(output.contains("yes"));
        assertTrue(output.contains("<redacted>"));
        assertFalse(output.contains("inspect-secret-trust-pwd"),
            "A declared secret var value must never be printed: " + output);
    }

    // layer-colored-output s08: the "Variable" section title resolves
    // the inspector tool's own package layer ("core" -> cyan under the
    // default style map); TERMINAL_OUTPUT_STYLING_ENABLED=false is the
    // plain fallback
    @Test
    public void testSectionTitleCarriesCoreLayerStyle() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());
        installTestVariables();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                VariableInspectorTool.printVariableDetail(PLAIN_VARIABLE_NAME);
            }
        });

        assertTrue(output.contains("\u001B[36mVariable"), output);
        assertTrue(output.contains(PLAIN_VARIABLE_VALUE), output);
    }

    @Test
    public void testSectionTitlePlainWhenStylingDisabled() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));
        installTestVariables();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                VariableInspectorTool.printVariableDetail(PLAIN_VARIABLE_NAME);
            }
        });

        assertTrue(output.contains("=== Variable"), output);
        assertFalse(output.contains("\u001B[36mVariable"), output);
    }

    // secret-zero s4: a declared secret key present ONLY in the live
    // source renders a masked "secret-var" detail instead of MISSING
    @Test
    public void testPrintVariableDetailShowsLiveSecretVarMasked() {
        String liveKey = null;
        for (String declaredKey : SecretVarKeys.DECLARED_SECRET_VAR_KEYS) {
            if (SecretVarProbe.exists(declaredKey)) {
                liveKey = declaredKey;
                break;
            }
        }
        assumeTrue(liveKey != null, "No declared secret var key is set in this process variables.");

        // snapshot deliberately lacks the key — only the live probe sees it
        ModuleManager.setVariables(VariablesModule.of(new HashMap<String, String>()));

        ProcessingResult<char[]> liveValue = SecretVarProbe.fetchCharArray(liveKey);
        String liveValueString = liveValue.getSuccess() && liveValue.getData() != null
            ? new String(liveValue.getData())
            : null;
        if (liveValue.getData() != null)
            java.util.Arrays.fill(liveValue.getData(), '\0');

        final boolean[] successHolder = new boolean[1];
        final String inspectedKey = liveKey;
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                ProcessingResult<Boolean> result = VariableInspectorTool.printVariableDetail(inspectedKey);
                successHolder[0] = result.getSuccess() && Boolean.TRUE.equals(result.getData());
            }
        });

        assertTrue(successHolder[0], "A live declared secret key must inspect as present, not missing: " + output);
        assertTrue(output.contains("secret-var"), "Live secret detail must carry the secret-var state: " + output);
        assertTrue(output.contains("<redacted>"));
        assertFalse(output.contains("MISSING"));
        if (liveValueString != null && !liveValueString.isEmpty())
            assertFalse(output.contains(liveValueString),
                "The live secret value must never be printed: " + output);
    }
}
