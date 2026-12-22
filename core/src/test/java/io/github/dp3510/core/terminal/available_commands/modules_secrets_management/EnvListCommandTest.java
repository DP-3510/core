package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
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
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.EnvironmentModule;

public class EnvListCommandTest {

    private static final String PLAIN_VARIABLE_NAME = "TEST_ENV_LIST_PLAIN";
    private static final String PLAIN_VARIABLE_VALUE = "env-list-plain-value";
    private static final String SENSITIVE_VARIABLE_NAME = "TEST_ENV_LIST_API_KEY";
    private static final String SENSITIVE_VARIABLE_VALUE = "env-list-secret-value";
    private static final String OVERRIDDEN_VARIABLE_NAME = "TEST_ENV_LIST_OVERRIDDEN";
    private static final String OVERRIDDEN_VARIABLE_VALUE = "env-list-overridden-value";

    private final LxEnvironmentInt originalEnvironment = ModuleManager.getEnvironment();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setEnvironment(this.originalEnvironment);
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

    private void installTestEnvironment() {
        Map<String, String> environmentValues = new HashMap<>();
        environmentValues.put(PLAIN_VARIABLE_NAME, PLAIN_VARIABLE_VALUE);
        environmentValues.put(SENSITIVE_VARIABLE_NAME, SENSITIVE_VARIABLE_VALUE);
        environmentValues.put(OVERRIDDEN_VARIABLE_NAME, OVERRIDDEN_VARIABLE_VALUE);

        LxEnvironmentInt environment = EnvironmentModule.of(environmentValues)
            .with(OVERRIDDEN_VARIABLE_NAME, OVERRIDDEN_VARIABLE_VALUE);
        ModuleManager.setEnvironment(environment);
    }

    // TESTS
    @Test
    public void testProcessingPrintsEnvironmentTable() {
        installTestEnvironment();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EnvListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Environment"));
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
    public void testProcessingPrintsTableForEmptyEnvironment() {
        ModuleManager.setEnvironment(EnvironmentModule.of(new HashMap<String, String>()));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EnvListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Environment"));
        assertTrue(output.contains("| NAME"));
        assertTrue(output.contains("| VALUE"));
        assertTrue(output.contains("| LEN"));
        assertTrue(output.contains("| STATE"));
    }

    @Test
    public void testCommandContractDeclaresNonInteractiveDocs() {
        EnvListCommand command = new EnvListCommand();

        assertFalse(command.fetchInteractiveInput());

        TerminalCommandDocs docs = command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Modules & secrets management", docs.fetchGroup());
        assertEquals("lists environment variables visible to core.", docs.fetchShortDescription());
        assertTrue(docs.fetchArgs().isEmpty());
    }
}
