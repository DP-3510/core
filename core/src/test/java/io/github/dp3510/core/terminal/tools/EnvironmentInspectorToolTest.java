package io.github.dp3510.core.terminal.tools;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;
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
}
