package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Scanner;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.interfaces.variables.LxVariableFileWriterInt;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.SecretVarKeys;
import io.github.dp3510.core.tools.SecretVarProbe;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class SetVariableCommandTest {

    private static final String TEST_VARIABLE_NAME = "TEST_SET_VAR";
    private static final String TEST_VARIABLE_VALUE = "test-set-var-value";

    private final LxVariablesInt originalVariables = ModuleManager.getVariables();
    private final Scanner originalScanner = ModuleManager.getScanner();

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setVariables(this.originalVariables);
        ModuleManager.setScanner(this.originalScanner);
        ModuleManager.removeAdditionalModule(LxVariableFileWriterInt.MODULE_KEY);
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        if (this.originalTerminalConfigurations != null)
            ModuleManager.addModule(TerminalConfigurationsModule.class,
                this.originalTerminalConfigurations);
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

    private void installScannerInput(
        String input
    ) {
        ModuleManager.setScanner(new Scanner(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8))));
    }

    private void installTestVariables() {
        Map<String, String> variablesValues = new HashMap<>();
        variablesValues.put(TEST_VARIABLE_NAME, TEST_VARIABLE_VALUE);
        ModuleManager.setVariables(VariablesModule.of(variablesValues));
    }

    // pins TERMINAL_OUTPUT_STYLING_ENABLED=false so the plain
    // "=== Variable ===" header assertion stays deterministic —
    // layer styling itself is covered by the dedicated s08 test
    private void installPlainOutputStyling() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));
    }

    private void installRecordingFileWriter(
        Map<String, String> writtenValues
    ) {
        ModuleManager.addAdditionalModule(LxVariableFileWriterInt.MODULE_KEY,
            new LxVariableFileWriterInt() {
                @Override
                public ProcessingResult<Boolean> setValue(
                    String key,
                    String value
                ) {
                    writtenValues.put(key, value);
                    return ProcessingResult.success(LogStatus.INFO,
                        "Written.", true);
                }
            });
    }

    // TESTS
    @Test
    public void testVarCommandsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ var") instanceof VarListCommand);
        assertTrue(terminal.fetchCommand("$ var-get") instanceof VarGetCommand);
        assertTrue(terminal.fetchCommand("$ var-set") instanceof SetVariableCommand);
        assertNull(terminal.fetchCommand("$ edit-var"));
        assertNull(terminal.fetchCommand("$ var-var"));
        assertNull(terminal.fetchCommand("$ var-edit"));
    }

    @Test
    public void testProcessingTerminatesOnQuitInput() {
        installScannerInput("quit\n");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new SetVariableCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("Variable setter"));
        assertTrue(output.contains("Enter the variable name:"));
        assertTrue(output.contains("Terminated."));
    }

    @Test
    public void testProcessingCreatesMissingVariable() {
        installTestVariables();
        installScannerInput("BRAND_NEW_VAR_XYZ\ncreated-value\n");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new SetVariableCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // var-set creates: no existence gate, the missing var is announced
        assertTrue(output.contains("Variable [BRAND_NEW_VAR_XYZ] is not set yet; it will be created."));
        assertTrue(output.contains("Variable [BRAND_NEW_VAR_XYZ] was set in the runtime register."));
        // no file-layer writer registered in tests: honest runtime-only report
        assertTrue(output.contains("[$ var-sync]"));
        assertEquals("created-value",
            ModuleManager.getVariables().get("BRAND_NEW_VAR_XYZ"));
        assertTrue(ModuleManager.getVariables().isOverridden("BRAND_NEW_VAR_XYZ"));
    }

    @Test
    public void testProcessingSetsExistingVariable() {
        installPlainOutputStyling();
        installTestVariables();
        installScannerInput(TEST_VARIABLE_NAME + "\nupdated-test-value\n");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new SetVariableCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("Current value:"));
        assertTrue(output.contains(TEST_VARIABLE_VALUE));
        assertTrue(output.contains("Variable [" + TEST_VARIABLE_NAME + "] was set in the runtime register."));
        assertTrue(output.contains("[$ rb-modules] to rebuild modules."));
        assertTrue(output.contains("=== Variable"));
        assertTrue(output.contains("SENSITIVE"));
        assertTrue(output.contains("updated-test-value"));
        assertEquals("updated-test-value", ModuleManager.getVariables().get(TEST_VARIABLE_NAME));
    }

    @Test
    public void testProcessingHandlesMissingScanner() {
        ModuleManager.setScanner(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new SetVariableCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the command prints its intro and aborts through the error result
        // instead of throwing or hanging
        assertTrue(output.contains("Variable setter"));
    }

    @Test
    public void testProcessingWithNameAndValueArgumentsSetsDirectly() {
        installTestVariables();
        // no scanner input installed: both supplied args must bypass the
        // interactive prompt loop entirely
        ModuleManager.setScanner(null);

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", TEST_VARIABLE_NAME);
        arguments.put("value", "arg-supplied-set-value");
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-var-set-args",
            "var-set",
            arguments,
            true,
            "$ var-set " + TEST_VARIABLE_NAME + " arg-supplied-set-value"
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new SetVariableCommand().processing(invocation);
            }
        });

        assertTrue(output.contains("Variable [" + TEST_VARIABLE_NAME + "] was set in the runtime register."));
        assertFalse(output.contains("Enter the variable name:"));
        assertFalse(output.contains("Enter the new variable value:"));
        assertEquals("arg-supplied-set-value",
            ModuleManager.getVariables().get(TEST_VARIABLE_NAME));
    }

    @Test
    public void testProcessingWithNameArgumentOnlyPromptsForValue() {
        installTestVariables();
        installScannerInput("prompted-set-value\n");

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", TEST_VARIABLE_NAME);
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-var-set-name-only",
            "var-set",
            arguments,
            true,
            "$ var-set " + TEST_VARIABLE_NAME
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new SetVariableCommand().processing(invocation);
            }
        });

        // the name prompt is skipped but the missing value is still asked
        assertFalse(output.contains("Enter the variable name:"));
        assertTrue(output.contains("Enter the new variable value:"));
        assertTrue(output.contains("Variable [" + TEST_VARIABLE_NAME + "] was set in the runtime register."));
        assertEquals("prompted-set-value",
            ModuleManager.getVariables().get(TEST_VARIABLE_NAME));
    }

    // secret-zero s4: setting a declared secret key that lives in the
    // snapshot (e.g. injected via of()) works end-to-end and never
    // prints the new value
    @Test
    public void testProcessingSetsDeclaredSecretKeyFromSnapshot() {
        Map<String, String> variablesValues = new HashMap<>();
        variablesValues.put("NETWORK_MODULE_KEY_STORE_PWD", "var-set-old-pwd");
        ModuleManager.setVariables(VariablesModule.of(variablesValues));
        installScannerInput("NETWORK_MODULE_KEY_STORE_PWD\nvar-set-new-secret-pwd\n");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new SetVariableCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("Variable [NETWORK_MODULE_KEY_STORE_PWD] was set in the runtime register."), output);
        assertFalse(output.contains("var-set-new-secret-pwd"),
            "The new secret value must never be printed: " + output);
        assertEquals("var-set-new-secret-pwd",
            ModuleManager.getVariables().get("NETWORK_MODULE_KEY_STORE_PWD"));
        assertTrue(ModuleManager.getVariables().isOverridden("NETWORK_MODULE_KEY_STORE_PWD"));
    }

    // secret-zero s4: a declared secret key is NEVER written to any
    // file layer — var-set edits RAM only and never consults the
    // writer at all; "$ var-sync" applies the same refusal
    @Test
    public void testProcessingNeverPersistsDeclaredSecretKey() {
        Map<String, String> writtenValues = new HashMap<>();
        installRecordingFileWriter(writtenValues);

        Map<String, String> variablesValues = new HashMap<>();
        variablesValues.put("NETWORK_MODULE_KEY_STORE_PWD", "var-set-old-pwd");
        ModuleManager.setVariables(VariablesModule.of(variablesValues));
        ModuleManager.setScanner(null);

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", "NETWORK_MODULE_KEY_STORE_PWD");
        arguments.put("value", "var-set-secret-not-persisted");
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-var-set-secret-no-persist",
            "var-set",
            arguments,
            true,
            "$ var-set NETWORK_MODULE_KEY_STORE_PWD ***"
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new SetVariableCommand().processing(invocation);
            }
        });

        assertTrue(writtenValues.isEmpty(),
            "var-set must never reach the file writer: " + writtenValues);
        assertEquals("var-set-secret-not-persisted",
            ModuleManager.getVariables().get("NETWORK_MODULE_KEY_STORE_PWD"));
    }

    // secret-zero s4: a declared secret key present ONLY in the live
    // source (absent from the snapshot) still resolves through the
    // live probe and the override then serves readSecretCharArray
    @Test
    public void testProcessingSetsLiveDeclaredSecretKey() {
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
        ModuleManager.setScanner(null);

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", liveKey);
        arguments.put("value", "var-set-live-secret-value");
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-var-set-live-secret",
            "var-set",
            arguments,
            true,
            "$ var-set " + liveKey + " ***"
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new SetVariableCommand().processing(invocation);
            }
        });

        assertTrue(output.contains("Variable [" + liveKey + "] was set in the runtime register."), output);
        assertFalse(output.contains("var-set-live-secret-value"),
            "The new secret value must never be printed: " + output);

        LxVariablesInt updated = ModuleManager.getVariables();
        assertEquals("var-set-live-secret-value", updated.get(liveKey));
        assertTrue(updated.isOverridden(liveKey));

        // the override branch of readSecretCharArray serves the new value
        ProcessingResult<char[]> secret = updated.readSecretCharArray(liveKey);
        assertTrue(secret.getSuccess(), secret.getMessage());
        assertEquals("var-set-live-secret-value", new String(secret.getData()));
        java.util.Arrays.fill(secret.getData(), '\0');
    }

    // var-visibility mandate: "$ var-set NAME VALUE" must be
    // visible to "$ var" IMMEDIATELY — the set lands through
    // ModuleManager.setVariable and VarListCommand reads
    // the same registered module, so the new value and the "override"
    // state render on the very next $ var with no rebuild
    @Test
    public void testProcessingSetThenVarListShowsNewValue() {
        installTestVariables();
        ModuleManager.setScanner(null);

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", TEST_VARIABLE_NAME);
        arguments.put("value", "var-list-visible-set");
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-var-set-then-var",
            "var-set",
            arguments,
            true,
            "$ var-set " + TEST_VARIABLE_NAME + " var-list-visible-set"
        );

        new SetVariableCommand().processing(invocation);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains(TEST_VARIABLE_NAME), output);
        assertTrue(output.contains("var-list-visible-set"),
            "The set value must be visible to $ var immediately: " + output);
        assertTrue(output.contains("override"),
            "A runtime set must render the override state: " + output);
    }

    // var-visibility mandate: a variable that exists ONLY through the
    // app .conf file layer (withFileLayer — no OS var entry) IS
    // settable: the set flips its origin from "file" to "override", and
    // $ var shows the new value
    @Test
    public void testProcessingSetsFileLayerVariableToOverride() {
        String fileOnlyKey = "TEST_VAR_SET_FILE_ONLY";
        Map<String, String> fileValues = new HashMap<>();
        fileValues.put(fileOnlyKey, "file-supplied-value");

        ModuleManager.setVariables(
            VariablesModule.of(new HashMap<String, String>())
                .withFileLayer(fileValues));
        ModuleManager.setScanner(null);

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", fileOnlyKey);
        arguments.put("value", "post-set-value");
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-var-set-file-layer",
            "var-set",
            arguments,
            true,
            "$ var-set " + fileOnlyKey + " post-set-value"
        );

        ProcessingResult<Boolean> setResult =
            new SetVariableCommand().processing(invocation);

        assertNotNull(setResult);
        assertTrue(setResult.getSuccess(), setResult.getMessage());

        LxVariablesInt updated = ModuleManager.getVariables();
        assertEquals("post-set-value", updated.get(fileOnlyKey));
        assertTrue(updated.isOverridden(fileOnlyKey));
        assertFalse(updated.fetchFileLayerKeys().contains(fileOnlyKey),
            "A runtime set must drop the file-layer origin");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VarListCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains(fileOnlyKey), output);
        assertTrue(output.contains("post-set-value"), output);
        assertTrue(output.contains("override"), output);
    }

    // RAM-only edit: even with a registered LxVariableFileWriterInt
    // the set lands in the register ONLY — the writer is never
    // consulted ("$ var-sync" is the explicit persistence gesture)
    @Test
    public void testProcessingNeverTouchesTheFileWriter() {
        installTestVariables();
        ModuleManager.setScanner(null);

        Map<String, String> writtenValues = new HashMap<>();
        installRecordingFileWriter(writtenValues);

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", TEST_VARIABLE_NAME);
        arguments.put("value", "ram-only-set-value");
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-var-set-ram-only",
            "var-set",
            arguments,
            true,
            "$ var-set " + TEST_VARIABLE_NAME + " ram-only-set-value"
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new SetVariableCommand().processing(invocation);
            }
        });

        assertTrue(output.contains("[$ var-sync]"), output);
        assertTrue(writtenValues.isEmpty(),
            "var-set must never write to the file layer: " + writtenValues);
        assertEquals("ram-only-set-value",
            ModuleManager.getVariables().get(TEST_VARIABLE_NAME));
    }

    // RAM-only edit: a failing writer is irrelevant to var-set — the
    // runtime set lands and nothing is offered to the file layer
    @Test
    public void testProcessingIgnoresFileWriterFailures() {
        installTestVariables();
        ModuleManager.setScanner(null);

        ModuleManager.addAdditionalModule(LxVariableFileWriterInt.MODULE_KEY,
            new LxVariableFileWriterInt() {
                @Override
                public ProcessingResult<Boolean> setValue(
                    String key,
                    String value
                ) {
                    return ProcessingResult.error(LogStatus.ERROR,
                        "overlay dir is read-only.", false);
                }
            });

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", TEST_VARIABLE_NAME);
        arguments.put("value", "runtime-only-despite-writer");
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-var-set-writer-fails",
            "var-set",
            arguments,
            true,
            "$ var-set " + TEST_VARIABLE_NAME + " runtime-only-despite-writer"
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new SetVariableCommand().processing(invocation);
            }
        });

        assertFalse(output.contains("file-layer write did not succeed"), output);
        assertEquals("runtime-only-despite-writer",
            ModuleManager.getVariables().get(TEST_VARIABLE_NAME));
    }

    // layer-colored-output s08: var-set itself emits only plain
    // printCommandOutput prompts (in scope: untouched), but the
    // post-set detail block comes from VariableInspectorTool, whose
    // "Variable" section title resolves the tool's own "core" layer —
    // cyan under the default style map
    @Test
    public void testDetailSectionTitleCarriesCoreLayerStyle() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());
        installTestVariables();
        ModuleManager.setScanner(null);

        Map<String, String> arguments = new HashMap<>();
        arguments.put("name", TEST_VARIABLE_NAME);
        arguments.put("value", "layer-style-set-value");
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "test-var-set-layer",
            "var-set",
            arguments,
            true,
            "$ var-set " + TEST_VARIABLE_NAME + " layer-style-set-value"
        );

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new SetVariableCommand().processing(invocation);
            }
        });

        assertTrue(output.contains("\u001B[36mVariable"), output);
        assertTrue(output.contains("layer-style-set-value"), output);
    }

    @Test
    public void testCommandContractDeclaresInteractiveDocsAndSensitiveValueArg() {
        SetVariableCommand command = new SetVariableCommand();

        // var-set keeps the interactive prompt fallback for missing args
        assertTrue(command.fetchInteractiveInput());

        TerminalCommandDocs docs = command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Variables & configuration", docs.fetchGroup());
        assertEquals("sets a variable value, creating it when missing.", docs.fetchShortDescription());

        assertEquals(2, docs.fetchArgs().size());

        TerminalCommandArgSpec nameArg = docs.fetchArgs().get(0);
        assertEquals("name", nameArg.fetchName());
        assertTrue(nameArg.fetchPositional());
        assertFalse(nameArg.fetchRequired());
        assertFalse(nameArg.fetchSensitive());

        TerminalCommandArgSpec valueArg = docs.fetchArgs().get(1);
        assertEquals("value", valueArg.fetchName());
        assertTrue(valueArg.fetchPositional());
        assertFalse(valueArg.fetchRequired());
        // cmd-04-owned masking contract: the value arg MUST be declared
        // sensitive so approval rendering, --help examples,
        // --change-args echoes and session maskedSegment all mask it
        assertTrue(valueArg.fetchSensitive());
        // the declared example must never show a real secret value
        assertEquals("***", valueArg.fetchExample());
    }
}
