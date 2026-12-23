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
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.SecretEnvKeys;
import io.github.dp3510.core.tools.SecretEnvProbe;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class EnvironmentInspectorToolTest {

    private static final String PLAIN_VARIABLE_NAME = "TEST_INSPECT_PLAIN_VAR";
    private static final String PLAIN_VARIABLE_VALUE = "plain-inspect-value";
    private static final String SENSITIVE_VARIABLE_NAME = "TEST_INSPECT_SECRET_TOKEN";
    private static final String SENSITIVE_VARIABLE_VALUE = "super-secret-inspect-value";

    private final LxEnvironmentInt originalEnvironment = ModuleManager.getEnvironment();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setEnvironment(this.originalEnvironment);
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

    private void installTestEnvironment() {
        Map<String, String> environmentValues = new HashMap<>();
        environmentValues.put(PLAIN_VARIABLE_NAME, PLAIN_VARIABLE_VALUE);
        environmentValues.put(SENSITIVE_VARIABLE_NAME, SENSITIVE_VARIABLE_VALUE);
        ModuleManager.setEnvironment(EnvironmentModule.of(environmentValues));
    }

    // TESTS
    @Test
    public void testPrintVariableDetailRejectsNullName() {
        ProcessingResult<Boolean> result = EnvironmentInspectorTool.printVariableDetail(null);

        assertFalse(result.getSuccess());
    }

    @Test
    public void testPrintVariableDetailRejectsEmptyName() {
        ProcessingResult<Boolean> result = EnvironmentInspectorTool.printVariableDetail("");

        assertFalse(result.getSuccess());
    }

    @Test
    public void testPrintVariableDetailShowsAllFieldsForPlainVariable() {
        installTestEnvironment();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                ProcessingResult<Boolean> result = EnvironmentInspectorTool.printVariableDetail(PLAIN_VARIABLE_NAME);
                assertTrue(result.getSuccess());
            }
        });

        assertTrue(output.contains("=== Environment variable"));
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
        installTestEnvironment();
        ModuleManager.setEnvironmentVariable(PLAIN_VARIABLE_NAME, "overridden-inspect-value");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                EnvironmentInspectorTool.printVariableDetail(PLAIN_VARIABLE_NAME);
            }
        });

        assertTrue(output.contains("override"));
        assertTrue(output.contains("overridden-inspect-value"));
    }

    @Test
    public void testPrintVariableDetailRedactsSensitiveVariable() {
        installTestEnvironment();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                EnvironmentInspectorTool.printVariableDetail(SENSITIVE_VARIABLE_NAME);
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
        installTestEnvironment();

        final boolean[] successHolder = new boolean[1];
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                ProcessingResult<Boolean> result = EnvironmentInspectorTool.printVariableDetail("NO_SUCH_INSPECT_VAR_XYZ");
                successHolder[0] = result.getSuccess();
            }
        });

        assertTrue(successHolder[0]);
        assertTrue(output.contains("MISSING"));
    }

    // secret-zero s4: a declared secret key present in the snapshot
    // (e.g. injected via of()) is masked unconditionally — VALUE is
    // <redacted> and the raw value never reaches the output
    @Test
    public void testPrintVariableDetailMasksDeclaredSecretKey() {
        Map<String, String> environmentValues = new HashMap<>();
        environmentValues.put("NETWORK_MODULE_TRUST_STORE_PWD", "inspect-secret-trust-pwd");
        ModuleManager.setEnvironment(EnvironmentModule.of(environmentValues));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                EnvironmentInspectorTool.printVariableDetail("NETWORK_MODULE_TRUST_STORE_PWD");
            }
        });

        assertTrue(output.contains("NETWORK_MODULE_TRUST_STORE_PWD"));
        assertTrue(output.contains("SENSITIVE"));
        assertTrue(output.contains("yes"));
        assertTrue(output.contains("<redacted>"));
        assertFalse(output.contains("inspect-secret-trust-pwd"),
            "A declared secret env value must never be printed: " + output);
    }

    // secret-zero s4: a declared secret key present ONLY in the live
    // source renders a masked "secret-env" detail instead of MISSING
    @Test
    public void testPrintVariableDetailShowsLiveSecretEnvMasked() {
        String liveKey = null;
        for (String declaredKey : SecretEnvKeys.DECLARED_SECRET_ENV_KEYS) {
            if (SecretEnvProbe.exists(declaredKey)) {
                liveKey = declaredKey;
                break;
            }
        }
        assumeTrue(liveKey != null, "No declared secret env key is set in this process env.");

        // snapshot deliberately lacks the key — only the live probe sees it
        ModuleManager.setEnvironment(EnvironmentModule.of(new HashMap<String, String>()));

        ProcessingResult<char[]> liveValue = SecretEnvProbe.fetchCharArray(liveKey);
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
                ProcessingResult<Boolean> result = EnvironmentInspectorTool.printVariableDetail(inspectedKey);
                successHolder[0] = result.getSuccess() && Boolean.TRUE.equals(result.getData());
            }
        });

        assertTrue(successHolder[0], "A live declared secret key must inspect as present, not missing: " + output);
        assertTrue(output.contains("secret-env"), "Live secret detail must carry the secret-env state: " + output);
        assertTrue(output.contains("<redacted>"));
        assertFalse(output.contains("MISSING"));
        if (liveValueString != null && !liveValueString.isEmpty())
            assertFalse(output.contains(liveValueString),
                "The live secret value must never be printed: " + output);
    }
}
