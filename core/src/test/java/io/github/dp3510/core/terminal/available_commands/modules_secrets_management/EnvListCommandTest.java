package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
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
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.SecretEnvKeys;
import io.github.dp3510.core.tools.SecretEnvProbe;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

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

    // secret-zero s4: declared secret keys are masked unconditionally —
    // a runtime override of a declared key stays in the snapshot but
    // must never render its value
    @Test
    public void testProcessingMasksDeclaredSecretKeyOverride() {
        Map<String, String> environmentValues = new HashMap<>();
        environmentValues.put("NETWORK_MODULE_KEY_STORE_PWD", "env-list-super-secret-pwd");
        ModuleManager.setEnvironment(EnvironmentModule.of(environmentValues));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EnvListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("NETWORK_MODULE_KEY_STORE_PWD"));
        assertFalse(output.contains("env-list-super-secret-pwd"),
            "A declared secret env value must never be printed: " + output);
        assertTrue(output.contains("<redacted>"));
    }

    // secret-zero s4: declared secret keys absent from the snapshot but
    // present in the LIVE source render as masked "secret-env" rows —
    // VALUE=<hidden>, LEN=-, and the probed char[] is wiped
    @Test
    public void testProcessingListsLiveDeclaredSecretAsMaskedRow() {
        String liveKey = null;
        for (String declaredKey : SecretEnvKeys.DECLARED_SECRET_ENV_KEYS) {
            if (SecretEnvProbe.exists(declaredKey)) {
                liveKey = declaredKey;
                break;
            }
        }
        assumeTrue(liveKey != null, "No declared secret env key is set in this process env.");

        // the snapshot deliberately lacks the key — only the live probe
        // can see it
        ModuleManager.setEnvironment(EnvironmentModule.of(new HashMap<String, String>()));

        // fetch the live value ONLY to prove it never reaches the output
        ProcessingResult<char[]> liveValue = SecretEnvProbe.fetchCharArray(liveKey);
        String liveValueString = liveValue.getSuccess() && liveValue.getData() != null
            ? new String(liveValue.getData())
            : null;
        if (liveValue.getData() != null)
            java.util.Arrays.fill(liveValue.getData(), '\0');

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EnvListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains(liveKey), "Live secret key must be listed: " + output);
        assertTrue(output.contains("secret-env"), "Live secret row must carry the secret-env state: " + output);
        assertTrue(output.contains("<hidden>"), "Live secret row must mask the value: " + output);
        if (liveValueString != null && !liveValueString.isEmpty())
            assertFalse(output.contains(liveValueString),
                "The live secret value must never be printed: " + output);
    }

    // secret-zero s4: declared secret keys absent from BOTH the snapshot
    // and the live source are simply not listed
    @Test
    public void testProcessingOmitsDeclaredSecretsAbsentEverywhere() {
        ModuleManager.setEnvironment(EnvironmentModule.of(new HashMap<String, String>()));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new EnvListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        for (String declaredKey : SecretEnvKeys.DECLARED_SECRET_ENV_KEYS) {
            if (!SecretEnvProbe.exists(declaredKey))
                assertFalse(output.contains(declaredKey),
                    "An unset declared secret key must not be listed: " + output);
        }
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
